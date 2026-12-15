package com.bringyour.network.ui.login

import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A wallet or code sign-in whose outcome is unknown (android audit AND-10;
 * owner 2026-12-14): its proof can't be sent again, since a wallet's
 * challenge or a single-use code is spent if the first copy ran. Every wallet
 * sign-in, and the code link, says it couldn't confirm the sign-in and to sign
 * again or get a new code (signInUnknownOutcomeLine); any other failure keeps
 * its words. The classifier stands in for the sdk's.
 */
class SignInUnknownOutcomeLineTest {

    private val outcomeUnknown = Exception("the operation failed and may or may not have taken effect")
    private val inProgress = Exception("the operation failed and may or may not have taken effect: context deadline exceeded")
    private val busy = Exception("503 Service Unavailable")
    private val offline = Exception("Post \"https://api.example/auth/login\": dial tcp 192.0.2.1:443: connect: network is unreachable")

    private val classifier = ApiErrorClassifier { err ->
        when (err) {
            null -> null
            outcomeUnknown -> ApiFailure(Sdk.ApiErrorKindOutcomeUnknown)
            inProgress -> ApiFailure(Sdk.ApiErrorKindInProgress)
            busy -> ApiFailure(Sdk.ApiErrorKindRetryShortly)
            else -> ApiFailure(Sdk.ApiErrorKindFailed)
        }
    }

    private val signAgain = "We couldn't confirm the sign-in. Sign with your wallet again."

    @Test
    fun anUnknownOutcomeSignsAgain() {
        assertEquals(signAgain, signInUnknownOutcomeLine(outcomeUnknown, signAgain, classifier))
        assertEquals(signAgain, signInUnknownOutcomeLine(inProgress, signAgain, classifier))
    }

    @Test
    fun anyOtherFailureKeepsItsWords() {
        assertNull(signInUnknownOutcomeLine(busy, signAgain, classifier))
        assertNull(signInUnknownOutcomeLine(offline, signAgain, classifier))
        assertNull(signInUnknownOutcomeLine(null, signAgain, classifier))
    }
}
