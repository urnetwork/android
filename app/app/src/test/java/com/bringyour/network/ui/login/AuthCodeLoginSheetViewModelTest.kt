package com.bringyour.network.ui.login

import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

/**
 * A code sign-in whose outcome is unknown (android audit AND-10;
 * owner 2026-12-14). A code sign-in whose answer was lost said the code
 * failed and kept it in the field, so the retry sent the same code: a
 * single-use code the first copy used is refused as used, and a multi-use one
 * makes a second session. The sheet now says it couldn't confirm the sign-in
 * and clears the code for a new one.
 *
 * The requester answers by hand; the classifier stands in for the sdk's, so
 * no native sdk loads, and the main dispatcher runs at once.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthCodeLoginSheetViewModelTest {

    private val outcomeUnknown = Exception("the operation failed and may or may not have taken effect: context deadline exceeded")
    private val busy = Exception("503 Service Unavailable: {\"code\":\"idempotency_unavailable\"}")
    private val offline = Exception("Post \"https://api.example/auth/code-login\": dial tcp 192.0.2.1:443: connect: network is unreachable")

    private val classifier = ApiErrorClassifier { err ->
        when (err) {
            null -> null
            outcomeUnknown -> ApiFailure(Sdk.ApiErrorKindInProgress)
            busy -> ApiFailure(Sdk.ApiErrorKindRetryShortly, 1_000)
            else -> ApiFailure(Sdk.ApiErrorKindFailed)
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = AuthCodeLoginSheetViewModel().also {
        it.classifier = classifier
        it.setAuthCode(TextFieldValue("ABC123"))
    }

    // signs in once with the code the field holds, answering `answer`
    private fun signIn(viewModel: AuthCodeLoginSheetViewModel, answer: AuthCodeLoginAnswer): List<String> {
        val sent = mutableListOf<String>()
        viewModel.authCodeLogin(
            AuthCodeLoginRequester { code, done ->
                sent += code
                done(answer)
                true
            },
            {},
            {},
        )
        return sent
    }

    @Test
    fun anUnknownOutcomeSaysItCouldNotConfirmAndAsksForANewCode() {
        val viewModel = viewModel()

        val sent = signIn(viewModel, AuthCodeLoginAnswer.CallFailed(outcomeUnknown))

        assertEquals(listOf("ABC123"), sent)
        assertEquals(AuthCodeLoginLine.OutcomeUnknown, viewModel.authCodeLoginLine)
        assertEquals("the code the first copy may have used is cleared", "", viewModel.authCode.text)
        assertFalse(viewModel.isLoading)
    }

    @Test
    fun aBusyServerSaysSoAndKeepsTheCode() {
        val viewModel = viewModel()

        signIn(viewModel, AuthCodeLoginAnswer.CallFailed(busy))

        assertEquals(AuthCodeLoginLine.Busy, viewModel.authCodeLoginLine)
        assertEquals("ABC123", viewModel.authCode.text)
    }

    @Test
    fun aPlainFailureKeepsTheCodeAndTheSdkWording() {
        val viewModel = viewModel()

        signIn(viewModel, AuthCodeLoginAnswer.CallFailed(offline))

        assertEquals(AuthCodeLoginLine.CallFailed(offline), viewModel.authCodeLoginLine)
        assertEquals("ABC123", viewModel.authCode.text)
    }
}
