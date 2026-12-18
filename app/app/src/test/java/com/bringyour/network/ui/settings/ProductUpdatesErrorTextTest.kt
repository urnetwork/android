package com.bringyour.network.ui.settings

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The product updates row's line for the sdk's error code (android audit
 * AND-9; owner 2026-12-14). A change whose outcome was unknown read "Couldn't
 * save. Check your connection and try again." while the change may have
 * taken effect, inviting a retry that mails a second link or is refused as
 * rate limited. The sdk's view controller now re-reads the row and reports
 * outcome_unknown only when the read didn't show the change; not_sent and
 * retry_shortly changed nothing. The codes are the sdk's inlined constants.
 */
class ProductUpdatesErrorTextTest {

    @Test
    fun anUnknownOutcomeSaysTheRowShowsWhatIsSaved() {
        assertEquals(
            R.string.product_updates_email_outcome_unknown,
            productUpdatesErrorTextId(Sdk.ProductUpdatesEmailErrorOutcomeUnknown),
        )
    }

    @Test
    fun aChangeNeverSentOrRefusedByABusyServerSaysWhy() {
        assertEquals(R.string.api_error_sign_in_again, productUpdatesErrorTextId(Sdk.ProductUpdatesEmailErrorNotSent))
        assertEquals(R.string.api_error_busy, productUpdatesErrorTextId(Sdk.ProductUpdatesEmailErrorRetryShortly))
    }

    @Test
    fun theOtherCodesReadAsBefore() {
        assertNull(productUpdatesErrorTextId(""))
        assertNull(productUpdatesErrorTextId(Sdk.ProductUpdatesEmailErrorEmailLogin))
        assertEquals(R.string.product_updates_email_rate_limited, productUpdatesErrorTextId(Sdk.ProductUpdatesEmailErrorRateLimited))
        assertEquals(R.string.product_updates_email_failed, productUpdatesErrorTextId(Sdk.ProductUpdatesEmailErrorFailed))
        assertEquals(R.string.product_updates_email_failed, productUpdatesErrorTextId("a_newer_code"))
    }
}
