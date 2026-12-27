package com.bringyour.network.sidecar

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.browser.customtabs.CustomTabsIntent
import com.bringyour.network.MainApplication
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * The page of a sign-in to someone else's service, open in the person's
 * browser over the app, one at a time. It comes back by the link that the
 * service sends the browser to, or is left when the person closes it.
 */
object SidecarConnectPages {
    private class Waiting(val url: Uri, val redirect: Uri, val answer: CompletableFuture<String?>)

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var waiting: Waiting? = null

    /**
     * Opens [url] and waits for the link that begins with [redirect], for
     * [timeoutMillis] at most: null when the person left. A page opened before
     * is left. Not on the main thread.
     */
    internal fun open(context: Context, url: Uri, redirect: Uri, timeoutMillis: Long): String? {
        val page = Waiting(url, redirect, CompletableFuture())
        synchronized(this) { waiting.also { waiting = page } }?.answer?.complete(null)
        mainHandler.post {
            try {
                context.startActivity(Intent(context, SidecarConnectActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: RuntimeException) {
                page.answer.completeExceptionally(e)
            }
        }
        return try {
            page.answer.get(timeoutMillis, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            null
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        } finally {
            synchronized(this) { if (waiting === page) waiting = null }
        }
    }

    /**
     * Takes [link] for the page that waits for it, whose browser then closes. False for a link no page waits for. A sign-in to a
     * cloud goes on waiting after its page was closed, so [takeCloudLink] is asked first. Nothing here keeps or logs the link.
     */
    fun cameBack(context: Context, link: Uri, takeCloudLink: (String) -> Boolean = { cloudLinkOf(context, it) }): Boolean {
        val taken = link.scheme == "ur" && link.host == "cloud" && takeCloudLink(link.toString())
        val page = waiting?.takeIf { isRedirect(link, it.redirect) }
        if (page == null) {
            if (taken) context.packageManager.getLaunchIntentForPackage(context.packageName)?.let(context::startActivity)
            return taken
        }
        page.answer.complete(link.toString())
        // the browser is above the activity that opened it, which this brings to the front
        context.startActivity(
            Intent(context, SidecarConnectActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        return true
    }

    private fun cloudLinkOf(context: Context, link: String): Boolean =
        (context.applicationContext as? MainApplication)?.sidecarHost?.takeCloudLink(link) == true

    internal fun url(): Uri? = waiting?.url

    internal fun leave() {
        waiting?.answer?.complete(null)
    }

    internal fun fail(reason: Throwable) {
        waiting?.answer?.completeExceptionally(reason)
    }
}

/** Whether [link] is [redirect] with what the service adds to it. */
internal fun isRedirect(link: Uri, redirect: Uri): Boolean =
    link.scheme == redirect.scheme && link.authority == redirect.authority && link.path == redirect.path

/** Opens [url] in the person's browser, over this app where the browser can. */
internal fun openPage(context: Context, url: Uri, newTask: Boolean) {
    val tab = CustomTabsIntent.Builder().build()
    if (newTask) tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        tab.launchUrl(context, url)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(tab.intent.setAction(Intent.ACTION_VIEW).setData(url).setPackage(null))
    }
}

/** Holds the browser that [SidecarConnectPages] opened: it draws nothing, and the person who comes back to it without the link has left. */
class SidecarConnectActivity : ComponentActivity() {
    private var opened = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        opened = savedInstanceState?.getBoolean(STATE_OPENED) == true
    }

    override fun onResume() {
        super.onResume()
        val url = SidecarConnectPages.url()
        if (opened || url == null) {
            // the link was taken before this came to the front
            SidecarConnectPages.leave()
            finish()
            return
        }
        opened = true
        try {
            openPage(this, url, newTask = false)
        } catch (e: RuntimeException) {
            SidecarConnectPages.fail(e)
            finish()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_OPENED, opened)
    }

    private companion object {
        const val STATE_OPENED = "opened"
    }
}

/** Takes a service's link back to this app by its own scheme (RFC 8252 section 7.1). One that no page waits for only opens the app. */
class SidecarConnectRedirectActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.data?.let { SidecarConnectPages.cameBack(this, it) } != true) {
            packageManager.getLaunchIntentForPackage(packageName)?.let(::startActivity)
        }
        finish()
    }
}
