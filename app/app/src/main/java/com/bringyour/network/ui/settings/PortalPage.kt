package com.bringyour.network.ui.settings

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.network.ui.shared.models.apiFailureCommonLineRes
import com.bringyour.sdk.Sdk

/*
 * A subscription page a tap asks for: Manage subscription's Stripe billing
 * portal, or the delete dialog's Cancel subscription page. A Stripe portal
 * link expires minutes after it is made, so each is made on the tap and opened
 * at once. A page that could not be made says why, never nothing.
 *
 * The billing portal needs the network credential (POST /stripe/customer-portal
 * is an App admin route). When the server rejects that credential at a renewal
 * (a 401), the sdk drops it, and the portal is refused before it is sent
 * (not_sent) until the person signs in again, so the line says to sign in
 * again, as on Windows, Linux, Apple and ur.io (owner 2026-12-17).
 */

/** The page a tap asked for: its url, or the line that says why there is none. */
sealed interface PortalPage {
    data class Opened(val url: String) : PortalPage

    data class Failed(@StringRes val line: Int) : PortalPage
}

object PortalPages {

    /**
     * Manage subscription's billing portal from the call's answer: its url,
     * whether the server refused it (result.error), and the sdk's kind of the
     * call's own error (null when the server answered). A call that failed
     * reads the line every screen shares for its kind (busy, sign in again),
     * else the portal's own line.
     */
    fun customerPortal(url: String?, refused: Boolean, failure: ApiFailure?): PortalPage = when {
        failure != null -> PortalPage.Failed(apiFailureCommonLineRes(failure) ?: R.string.subscription_portal_open_failed)
        !refused && !url.isNullOrEmpty() -> PortalPage.Opened(url)
        else -> PortalPage.Failed(R.string.subscription_portal_open_failed)
    }

    /**
     * The delete dialog's Cancel subscription page from the controller's answer
     * (AccountDeletionViewController.cancelPage): its url, or sign in again
     * when the network credential stops the portal
     * (AccountDeletionCancelPageErrorSignInAgain), else the portal's own line.
     */
    fun cancelPage(url: String?, errorId: String): PortalPage = when {
        errorId == Sdk.AccountDeletionCancelPageErrorNone && !url.isNullOrEmpty() -> PortalPage.Opened(url)
        errorId == Sdk.AccountDeletionCancelPageErrorSignInAgain -> PortalPage.Failed(R.string.api_error_sign_in_again)
        else -> PortalPage.Failed(R.string.subscription_portal_open_failed)
    }

    /** Opens nothing: a screen without an account, or a preview. */
    val unavailable: (onPage: (PortalPage) -> Unit) -> Unit = { onPage ->
        onPage(PortalPage.Failed(R.string.subscription_portal_open_failed))
    }
}
