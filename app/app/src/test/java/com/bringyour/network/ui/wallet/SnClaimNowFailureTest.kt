package com.bringyour.network.ui.wallet

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Claim now's failure line (android audit AND-11; owner 2026-12-14). A claim
 * call whose outcome was unknown read as a server error with the call's own
 * text under it, the 503 body included ("...Retry shortly with the same
 * idempotency key..."). The sdk now answers the call's kind as its SnError
 * code, and the dialog words it: couldn't confirm while the status is read
 * again, sign in again, busy, and a plain line for any other failed call,
 * whose text is never shown. The codes are the sdk's inlined constants.
 */
class SnClaimNowFailureTest {

    // the sdk's words with each code, never shown
    private fun failed(code: String, detail: String = "the claim may or may not have been asked for; check its status") =
        ClaimsReadFailure(kind = "other", detail = detail, code = code)

    @Test
    fun anUnknownOutcomeSaysItCouldNotConfirmTheClaim() {
        assertEquals(R.string.sn_claim_now_outcome_unknown, snClaimNowFailureRes(failed(Sdk.SnErrorCodeOutcomeUnknown)))
        assertEquals(R.string.sn_claim_now_outcome_unknown, snClaimNowFailureRes(failed(Sdk.SnErrorCodeInProgress)))
    }

    @Test
    fun aClaimNeverSentOrRefusedByABusyServerSaysWhy() {
        assertEquals(R.string.api_error_sign_in_again, snClaimNowFailureRes(failed(Sdk.SnErrorCodeNotSent)))
        assertEquals(R.string.api_error_busy, snClaimNowFailureRes(failed(Sdk.SnErrorCodeRetryShortly)))
    }

    @Test
    fun aFailedCallNeverShowsItsText() {
        val busyBody = "503 Service Unavailable: {\"error\":\"Temporarily unavailable. Retry shortly with the same idempotency key.\"}"
        assertEquals(R.string.sn_claim_now_failed, snClaimNowFailureRes(failed(Sdk.SnErrorCodeServer, busyBody)))
    }

    @Test
    fun theReadKindsReadAsBefore() {
        assertEquals(
            R.string.chain_rpc_unreachable,
            snClaimNowFailureRes(ClaimsReadFailure(Sdk.SnClaimsReadErrorKindUnreachable, "", "")),
        )
        assertNull(snClaimNowFailureRes(ClaimsReadFailure("other", "That coldkey claimed this period.", "rate_limited")))
    }
}
