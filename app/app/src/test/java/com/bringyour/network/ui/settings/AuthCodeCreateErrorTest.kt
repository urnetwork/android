package com.bringyour.network.ui.settings

import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Settings' auth code dialog when no code came (android audit AND-12,
 * AND-13; owner 2026-12-14). A failed create left the dialog's spinner
 * running, and a call without the network credential failed the same way on
 * every retry. The dialog now says why, by the sdk's kind of the call's
 * error, and the view model checks the credential before sending. The kinds
 * are the sdk's inlined constants.
 */
class AuthCodeCreateErrorTest {

    @Test
    fun aCallNeverSentSaysToSignInAgain() {
        assertEquals(R.string.api_error_sign_in_again, authCodeCreateErrorRes(ApiFailure(Sdk.ApiErrorKindNotSent)))
    }

    @Test
    fun anUnknownOutcomeSaysItCouldNotConfirm() {
        assertEquals(R.string.auth_code_create_outcome_unknown, authCodeCreateErrorRes(ApiFailure(Sdk.ApiErrorKindOutcomeUnknown)))
        assertEquals(R.string.auth_code_create_outcome_unknown, authCodeCreateErrorRes(ApiFailure(Sdk.ApiErrorKindInProgress)))
    }

    @Test
    fun aBusyServerOrAnyOtherFailureSaysSo() {
        assertEquals(R.string.api_error_busy, authCodeCreateErrorRes(ApiFailure(Sdk.ApiErrorKindRetryShortly)))
        assertEquals(R.string.auth_code_create_failed, authCodeCreateErrorRes(ApiFailure(Sdk.ApiErrorKindFailed)))
        assertEquals(R.string.auth_code_create_failed, authCodeCreateErrorRes(null))
    }
}
