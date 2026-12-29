package com.bringyour.network.ui.upgrade

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Message
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.bringyour.sdk.Sdk

/**
 * The pay page's web view (PayPageDialog), and the windows it opens.
 *
 * Stripe asks the card's bank to authenticate the buyer (3D Secure) while the buyer
 * is still on the page: Stripe.js puts the bank's challenge in a frame over the
 * page, and some banks' challenge opens a window of its own on the buyer's tap (an
 * approval page, a "verify in another window" link) that reports back to the
 * challenge through `window.opener` and closes itself. A web view without
 * multiple windows loads such a window in the pay page's place: `window.open`
 * hands back the top window, which goes to the window's url (or to
 * about:blank#blocked), so the page and the challenge waiting on the window are
 * gone, and the purchase with them.
 *
 * So the pay page's web view supports multiple windows: a window opened by a tap
 * (never by a script on its own: JavaScriptCanOpenWindowsAutomatically stays
 * false, as in a browser's popup blocker) becomes a second web view, which
 * PayPageDialog shows over the pay page, in the app, with the pay page and its
 * `window.opener` link kept underneath. It closes itself (`window.close()`), the
 * challenge closes it, or the reader does (PayPageDialog's close). The window is
 * held to the pay page's own rules and to no more: JavaScript and DOM storage (the
 * bank's pages need them), no file or content access, no bridge into the app, no
 * windows of its own, and no third-party cookies (the web view's default). Stripe
 * redirects (a payment method that leaves the page and comes back to it with
 * `complete=1`) stay top-level loads of the pay page itself, as before, and an
 * app's own link (a bank app's scheme) loads nowhere, as before.
 *
 * Every navigation, the page's and a window's, follows the sdk's pay web view
 * rules (Sdk.payWebViewNavigationFor, sdk pay_web_view.go): the return url hands
 * back only from a document on the pay pages' origin (never from a bank's page or
 * any other page the view reached); the pay pages, Stripe and a payment step's own
 * pages load; a link the reader follows off the pay page opens in the system
 * browser, and only a web or mail link ever does (Sdk.isPayWebViewSystemBrowserUri);
 * the checkout itself, its pages and the windows it opens, stays in this app (the
 * tunnel leaves this app out); and no other scheme loads (file, content, data,
 * javascript, intent, another app's link). There is no bridge into the app: no
 * JavaScript interface or message listener, so no frame or page can speak for the
 * payment; the page's return url is the only hand-back.
 */
internal object PayPageWebView {

    /**
     * The pay page's web view: [onReturn] runs once, when the page or a window it
     * opened first navigates to [returnUrl]; [onPopup] shows a window the page
     * opened, [onPopupClosed] removes it. Main thread.
     */
    fun create(
        context: Context,
        returnUrl: String,
        onReturn: () -> Unit,
        onPopup: (WebView) -> Unit,
        onPopupClosed: (WebView) -> Unit,
    ): WebView = WebView(context).apply {
        var returned = false
        val returnOnce = {
            if (!returned) {
                returned = true
                onReturn()
            }
        }
        configure(this, multipleWindows = true)
        webViewClient = ReturnClient(returnUrl, returnOnce, window = false)
        webChromeClient = object : QuietChromeClient() {
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                // only a window the reader's tap opened
                if (!isUserGesture) {
                    return false
                }
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                val popup = WebView(view.context)
                configure(popup, multipleWindows = false)
                popup.webViewClient = ReturnClient(returnUrl, returnOnce, window = true)
                popup.webChromeClient = object : QuietChromeClient() {
                    override fun onCloseWindow(window: WebView) {
                        onPopupClosed(window)
                    }
                }
                transport.webView = popup
                resultMsg.sendToTarget()
                onPopup(popup)
                return true
            }
        }
    }

    /**
     * Takes the pages' console messages, which a web view otherwise writes to the
     * device's log, each with the address of the page or script it is from: the pay
     * page's address has the payment's client secret in its query, and a payment
     * step's pages have their own.
     */
    private open class QuietChromeClient : WebChromeClient() {
        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(webView: WebView, multipleWindows: Boolean) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(multipleWindows)
            javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false
            allowContentAccess = false
        }
    }

    /**
     * Hands control back when the page, or a window it opened, reaches the return url
     * from the pay pages' own document, and holds every other navigation to the sdk's
     * pay web view rules. [window] is a window the page opened (a bank's 3D Secure
     * window): its pages are a payment step's own, so a tap there is never a link off
     * the pay page.
     */
    private class ReturnClient(
        private val returnUrl: String,
        private val onReturn: () -> Unit,
        private val window: Boolean,
    ) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val navigation = request ?: return true
            val uri = navigation.url?.toString() ?: return true
            // the document showing until this navigation commits; a frame's own
            // navigation never speaks for the page
            val document = if (navigation.isForMainFrame) view?.url ?: "" else ""
            // a link the reader followed in the pay page: a tap, not a script's or
            // the server's redirect
            val userLink = !window && navigation.isForMainFrame && navigation.hasGesture() && !navigation.isRedirect
            return when (Sdk.payWebViewNavigationFor(uri, document, userLink)) {
                Sdk.PayWebViewNavigationLoad -> false
                Sdk.PayWebViewNavigationHandBack -> {
                    if (uri.startsWith(returnUrl)) {
                        onReturn()
                    }
                    true
                }
                Sdk.PayWebViewNavigationSystemBrowser -> {
                    openInBrowser(view, navigation.url)
                    true
                }
                // refused: loads nowhere
                else -> true
            }
        }
    }

    /**
     * A link the reader followed off the pay pages, in the system browser: only a web
     * or mail link (Sdk.isPayWebViewSystemBrowserUri), and only to an app that takes
     * browsable links; never another scheme a page names.
     */
    private fun openInBrowser(view: WebView?, uri: Uri) {
        val context = view?.context ?: return
        if (!Sdk.isPayWebViewSystemBrowserUri(uri.toString())) {
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, uri)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // no browser: the link opens nowhere
        }
    }
}
