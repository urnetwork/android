package com.bringyour.network.goapp

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Base64
import android.webkit.ConsoleMessage
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * The hidden web view that builds and runs Go apps (sidecar DESIGN-COMPUTE.md section 58, CO-194). It loads one page, the
 * sdk's, which it is given; every other address is answered here with nothing. The page has an opaque origin, so it has no
 * storage and no cookies, and its policy and this web view's settings each let no connection out. It has no file and no
 * content access. It speaks by messages alone, and [toolchain] is the only thing of the app that it can ask for: the
 * compiler and its library, by name, and only in an engine that was opened to build.
 *
 * Runs in the engine's own process (GoAppEngineService), on its main thread.
 */
internal class GoAppWebView(
    context: Context,
    private val page: ByteArray,
    private val toolchain: GoAppToolchain?,
    private val received: (ByteArray) -> Unit,
    private val ended: (String) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val files = Executors.newSingleThreadExecutor { task -> Thread(task, "goapp-files").apply { isDaemon = true } }
    private val webView = WebView(context)
    private var reply: JavaScriptReplyProxy? = null
    private val waiting = ArrayDeque<ByteArray>()
    private var stopAsked = false
    private var gone = false
    private val lost = Runnable { terminate() }

    init {
        configure(webView.settings)
        webView.webViewClient = PageClient()
        webView.webChromeClient = SilentChrome()
        // the page is never shown, and what it does is what the person waits for
        webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        // an opaque origin has no name, so no rule narrower than this one matches it; nothing but the page ever loads
        WebViewCompat.addWebMessageListener(webView, "urEngine", setOf("*")) { _, message, _, isMainFrame, replyProxy ->
            if (isMainFrame && !gone) {
                reply = replyProxy
                receive(bytesOf(message))
            }
        }
        webView.loadUrl(PAGE_URL)
    }

    /** Hands one message to the page, or keeps it until the page has said that it is ready. */
    fun send(message: ByteArray) {
        if (gone) {
            return
        }
        val reply = reply
        if (reply == null) {
            waiting.add(message)
            return
        }
        if (typeOf(message) == "stop") {
            // the page ends its Worker and answers; where even the page doesn't answer, the renderer goes
            stopAsked = true
            handler.removeCallbacks(lost)
            handler.postDelayed(lost, STOP_WAIT_MILLIS)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_ARRAY_BUFFER)) {
            reply.postMessage(message)
        } else {
            reply.postMessage(Base64.encodeToString(message, Base64.NO_WRAP))
        }
    }

    fun close() {
        if (gone) {
            return
        }
        gone = true
        handler.removeCallbacks(lost)
        files.shutdownNow()
        webView.destroy()
    }

    private fun receive(message: ByteArray) {
        val type = typeOf(message)
        if (stopAsked && type == "ended") {
            stopAsked = false
            handler.removeCallbacks(lost)
        }
        if (type == "want") {
            give(headOf(message))
            return
        }
        received(message)
        if (type == "ready") {
            while (waiting.isNotEmpty()) {
                send(waiting.removeFirst())
            }
        }
    }

    /** Sends the toolchain's file that the page asks for, in parts, or says that there is none. */
    private fun give(head: JSONObject) {
        val name = head.getString("name")
        files.execute {
            val input = toolchain?.open(name)
            if (input == null) {
                handler.post { send(messageOf(JSONObject().put("type", "file").put("name", name).put("missing", true))) }
                return@execute
            }
            input.use {
                var part = readPart(input)
                while (true) {
                    val next = readPart(input)
                    val last = next.isEmpty()
                    val message = messageOf(JSONObject().put("type", "file").put("name", name).put("last", last), part)
                    handler.post { send(message) }
                    if (last) {
                        break
                    }
                    part = next
                }
            }
        }
    }

    private fun readPart(input: InputStream): ByteArray {
        val part = ByteArray(FILE_PART_BYTE_COUNT)
        var byteCount = 0
        while (byteCount < part.size) {
            val read = input.read(part, byteCount, part.size - byteCount)
            if (read < 0) {
                break
            }
            byteCount += read
        }
        return if (byteCount == part.size) part else part.copyOf(byteCount)
    }

    /** Ends the renderer, and with it every web view of this process. */
    private fun terminate() {
        if (Build.VERSION_CODES.Q <= Build.VERSION.SDK_INT) {
            // onRenderProcessGone follows
            if (webView.webViewRenderProcess?.terminate() == true) {
                return
            }
        }
        Process.killProcess(Process.myPid())
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(settings: WebSettings) {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        @Suppress("DEPRECATION")
        settings.databaseEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.blockNetworkLoads = true
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.setGeolocationEnabled(false)
        settings.setSupportMultipleWindows(false)
        settings.javaScriptCanOpenWindowsAutomatically = false
        // it would send addresses to Google to check them, and there is one, ours
        settings.safeBrowsingEnabled = false
    }

    private inner class PageClient : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            val isPage = request.isForMainFrame && request.method == "GET" && request.url.toString() == PAGE_URL
            return if (isPage) response(200, "OK", page) else response(403, "Forbidden", ByteArray(0))
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (!gone) {
                close()
                ended(GoAppEngineEnd.LOST)
            }
            return true
        }
    }

    private class SilentChrome : WebChromeClient() {
        // the console would go to the phone's log, with whatever stands in the message
        override fun onConsoleMessage(message: ConsoleMessage): Boolean = true

        override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
            result.cancel()
            return true
        }

        override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
            result.cancel()
            return true
        }

        override fun onJsPrompt(view: WebView, url: String?, message: String?, value: String?, result: JsPromptResult): Boolean {
            result.cancel()
            return true
        }
    }

    companion object {
        private val PAGE_URL = Uri.Builder().scheme("https").authority("goapp.invalid").path("/engine.html").build().toString()
        private const val STOP_WAIT_MILLIS = 600L
        private const val FILE_PART_BYTE_COUNT = 1024 * 1024

        /** Whether the phone's web view can hold an engine: it needs messages (2021), and wasm under a policy (2022). */
        fun isSupported(context: Context): Boolean {
            val version = WebViewCompat.getCurrentWebViewPackage(context)?.versionName ?: return false
            val major = version.substringBefore('.').toIntOrNull() ?: return false
            return MIN_WEB_VIEW_MAJOR <= major && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        }

        // 'wasm-unsafe-eval', which lets wasm in without letting eval in, came with Chromium 97
        private const val MIN_WEB_VIEW_MAJOR = 97

        private fun response(status: Int, reason: String, bytes: ByteArray) = WebResourceResponse(
            "text/html",
            "utf-8",
            status,
            reason,
            // the page's own policy stands in it; this one makes its origin opaque, which only a header can
            mapOf("Content-Security-Policy" to "sandbox allow-scripts", "Cache-Control" to "no-store"),
            ByteArrayInputStream(bytes),
        )

        private fun bytesOf(message: WebMessageCompat): ByteArray =
            if (message.type == WebMessageCompat.TYPE_ARRAY_BUFFER) message.arrayBuffer else Base64.decode(message.data ?: "", Base64.DEFAULT)

        /** The head of a message (sdk goapp/message.mjs): its length, little endian, then JSON. */
        fun headOf(message: ByteArray): JSONObject {
            val byteCount = ByteBuffer.wrap(message).order(ByteOrder.LITTLE_ENDIAN).int
            return JSONObject(String(message, 4, byteCount, Charsets.UTF_8))
        }

        private fun typeOf(message: ByteArray): String = headOf(message).optString("type")

        fun messageOf(head: JSONObject, bytes: ByteArray = ByteArray(0)): ByteArray {
            val headBytes = head.toString().toByteArray(Charsets.UTF_8)
            return ByteBuffer.allocate(4 + headBytes.size + bytes.size).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(headBytes.size).put(headBytes).put(bytes).array()
        }
    }
}
