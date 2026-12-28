package com.bringyour.network.goapp

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.webkit.CookieManager
import android.webkit.WebView
import com.bringyour.network.AppProcessPipe
import com.bringyour.network.appProcessBinder
import com.bringyour.network.isAppProcess
import java.io.File

/**
 * The process that Go apps are built and run in, apart from the app's own (sidecar DESIGN-COMPUTE.md section 58, CO-194 and
 * CO-198). A web view's storage belongs to its process, so this one's is its own, and empty. The VPN service runs in the app's
 * process, which therefore never loads a web view for a Go app, and loses nothing when one takes too much memory: this process
 * goes, or its renderer.
 *
 * The app binds it (GoAppEngines) and sends one end of a pipe for each engine. The process ends with the last engine.
 * It runs none of the app: MainApplication stops at [isItsProcess].
 */
class GoAppEngineService : Service() {
    private val engines = HashSet<GoAppWebView>()

    override fun onCreate() {
        super.onCreate()
        // before the first web view of the process, or it uses the app's own folder. Android 8 has one folder for all: there
        // the page's opaque origin alone keeps it apart
        if (Build.VERSION_CODES.P <= Build.VERSION.SDK_INT) {
            File(dataDir, "app_webview_$DATA_SUFFIX").deleteRecursively()
            WebView.setDataDirectorySuffix(DATA_SUFFIX)
        }
    }

    override fun onBind(intent: Intent): IBinder = appProcessBinder(::open)

    private fun open(input: ParcelFileDescriptor, output: ParcelFileDescriptor, extras: Bundle) {
        val toolchain = if (extras.getBoolean(TOOLCHAIN)) GoAppToolchain(assets, extras.getString(PACK).orEmpty()) else null
        val handler = Handler(Looper.getMainLooper())
        // the pipe's reader starts before `pipe` is set, but what it reads runs on this thread, after
        lateinit var pipe: AppProcessPipe
        var engine: GoAppWebView? = null
        pipe = AppProcessPipe(
            input,
            output,
            "goapp-engine",
            received = { kind, bytes ->
                handler.post {
                    if (kind == GoAppFrame.PAGE && engine == null) {
                        engine = openWebView(bytes, toolchain, pipe)
                    } else if (kind == GoAppFrame.MESSAGE) {
                        engine?.send(bytes)
                    }
                }
            },
            ended = {
                handler.post { engine?.let { engines.remove(it); it.close() } }
            },
        )
    }

    private fun openWebView(page: ByteArray, toolchain: GoAppToolchain?, pipe: AppProcessPipe): GoAppWebView? {
        if (!GoAppWebView.isSupported(this)) {
            pipe.send(GoAppFrame.ENDED, GoAppEngineEnd.UNSUPPORTED.toByteArray())
            pipe.close()
            return null
        }
        CookieManager.getInstance().setAcceptCookie(false)
        return GoAppWebView(
            applicationContext,
            page,
            toolchain,
            received = { pipe.send(GoAppFrame.MESSAGE, it) },
            ended = { reason ->
                pipe.send(GoAppFrame.ENDED, reason.toByteArray())
                pipe.close()
            },
        ).also(engines::add)
    }

    override fun onDestroy() {
        super.onDestroy()
        // nobody is bound any more. The web view's own threads and its renderer would stay as long as the process does
        Process.killProcess(Process.myPid())
    }

    companion object {
        internal const val TOOLCHAIN = "toolchain"
        internal const val PACK = "toolchain_pack"
        private const val DATA_SUFFIX = "goapp"
        private const val PROCESS_SUFFIX = ":goapp"

        /** Whether this is the engine's process, where nothing else of the app may start. */
        fun isItsProcess(context: Context): Boolean = isAppProcess(context, PROCESS_SUFFIX)
    }
}
