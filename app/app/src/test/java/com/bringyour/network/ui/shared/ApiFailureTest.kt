package com.bringyour.network.ui.shared

import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.API_IN_PROGRESS_HOLD_MILLIS
import com.bringyour.network.ui.shared.models.API_RETRY_SHORTLY_HOLD_MILLIS
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.network.ui.shared.models.apiFailureCommonLineRes
import com.bringyour.network.ui.shared.models.apiFailureHoldMillis
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app's reading of the sdk's kind of an api call's failure
 * (Sdk.apiErrorKindFor): which kinds may have taken effect, how long a screen
 * holds a new attempt, and the lines every screen shares. The kinds are the
 * sdk's constants, inlined, so no native sdk loads.
 */
class ApiFailureTest {

    @Test
    fun outcomeUnknownCoversInProgress() {
        assertTrue(ApiFailure(Sdk.ApiErrorKindOutcomeUnknown).outcomeUnknown)
        assertTrue(ApiFailure(Sdk.ApiErrorKindInProgress).outcomeUnknown)
        assertTrue(ApiFailure(Sdk.ApiErrorKindInProgress).inProgress)
        assertFalse(ApiFailure(Sdk.ApiErrorKindOutcomeUnknown).inProgress)
        for (kind in listOf(Sdk.ApiErrorKindNotSent, Sdk.ApiErrorKindRetryShortly, Sdk.ApiErrorKindFailed)) {
            assertFalse(kind, ApiFailure(kind).outcomeUnknown)
        }
        assertNull(ApiFailure.ofKind(""))
        assertEquals(ApiFailure(Sdk.ApiErrorKindRetryShortly, 1_000), ApiFailure.ofKind(Sdk.ApiErrorKindRetryShortly, 1_000))
    }

    @Test
    fun holdWaitsOutAFirstCopyAndABusyServer() {
        assertEquals(0L, apiFailureHoldMillis(null))
        assertEquals(0L, apiFailureHoldMillis(ApiFailure(Sdk.ApiErrorKindOutcomeUnknown)))
        assertEquals(0L, apiFailureHoldMillis(ApiFailure(Sdk.ApiErrorKindFailed)))
        assertEquals(API_IN_PROGRESS_HOLD_MILLIS, apiFailureHoldMillis(ApiFailure(Sdk.ApiErrorKindInProgress, 1_000)))
        assertEquals(20_000L, apiFailureHoldMillis(ApiFailure(Sdk.ApiErrorKindInProgress, 20_000)))
        assertEquals(API_RETRY_SHORTLY_HOLD_MILLIS, apiFailureHoldMillis(ApiFailure(Sdk.ApiErrorKindRetryShortly, 1_000)))
    }

    @Test
    fun busyAndSignInAgainAreShared() {
        assertEquals(R.string.api_error_busy, apiFailureCommonLineRes(ApiFailure(Sdk.ApiErrorKindRetryShortly)))
        assertEquals(R.string.api_error_sign_in_again, apiFailureCommonLineRes(ApiFailure(Sdk.ApiErrorKindNotSent)))
        assertNull(apiFailureCommonLineRes(ApiFailure(Sdk.ApiErrorKindOutcomeUnknown)))
        assertNull(apiFailureCommonLineRes(ApiFailure(Sdk.ApiErrorKindFailed)))
        assertNull(apiFailureCommonLineRes(null))
    }
}
