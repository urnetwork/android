package com.bringyour.network.ui.settings

import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Subscription pages say why they did not open (PortalPages): Manage
 * subscription's billing portal by the sdk's kind of the call's error, and the
 * delete dialog's cancel page by the controller's error id. The billing portal
 * needs the network credential; a portal refused before it was sent for want
 * of it (not_sent), or one the controller says needs a new sign-in
 * (sign_in_again), reads "Sign in again, then try once more." (owner
 * 2026-12-17). Both read the portal's own line, or nothing at all.
 */
class PortalPagesTest {

    private val portalLine = PortalPage.Failed(R.string.subscription_portal_open_failed)

    @Test
    fun aPortalRefusedBeforeItWasSentSaysSignInAgain() {
        assertEquals(
            PortalPage.Failed(R.string.api_error_sign_in_again),
            PortalPages.customerPortal(null, false, ApiFailure(Sdk.ApiErrorKindNotSent)),
        )
        assertEquals(
            PortalPage.Failed(R.string.api_error_busy),
            PortalPages.customerPortal(null, false, ApiFailure(Sdk.ApiErrorKindRetryShortly)),
        )
        assertEquals(portalLine, PortalPages.customerPortal(null, false, ApiFailure(Sdk.ApiErrorKindFailed)))
    }

    @Test
    fun aPortalOpensOnlyWithAUrlTheServerDidNotRefuse() {
        val url = "https://billing-portal.example/session/synthetic"
        assertEquals(PortalPage.Opened(url), PortalPages.customerPortal(url, false, null))
        assertEquals(portalLine, PortalPages.customerPortal(url, true, null))
        assertEquals(portalLine, PortalPages.customerPortal("", false, null))
        assertEquals(portalLine, PortalPages.customerPortal(null, false, null))
    }

    @Test
    fun theCancelPageReadsTheControllersErrorId() {
        val url = "https://billing-portal.example/session/synthetic"
        assertEquals(PortalPage.Opened(url), PortalPages.cancelPage(url, Sdk.AccountDeletionCancelPageErrorNone))
        assertEquals(
            PortalPage.Failed(R.string.api_error_sign_in_again),
            PortalPages.cancelPage("", Sdk.AccountDeletionCancelPageErrorSignInAgain),
        )
        assertEquals(portalLine, PortalPages.cancelPage("", Sdk.AccountDeletionCancelPageErrorFailed))
        assertEquals(portalLine, PortalPages.cancelPage("", Sdk.AccountDeletionCancelPageErrorNone))
        assertEquals("sign_in_again", Sdk.AccountDeletionCancelPageErrorSignInAgain)
    }
}
