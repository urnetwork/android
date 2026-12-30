package com.bringyour.network.ui.login

import com.bringyour.network.LoginClientCompletion
import com.bringyour.network.LoginStartupFailure
import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.API_IN_PROGRESS_HOLD_MILLIS
import com.bringyour.network.ui.shared.models.API_RETRY_SHORTLY_HOLD_MILLIS
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sign-up screen's flow (android audit AND-1, AND-2; owner 2026-12-14).
 *
 * AND-1: once networkCreate made the network, a failed client step was
 * retried by creating the network again, a new sign-up the server refuses
 * for the person's own account; Continue must only sign in again.
 *
 * AND-2: a create whose answer was lost read as a plain failure, and the
 * retry after the sdk's resume window was refused ("name not available")
 * about the person's own account. An unknown outcome says it couldn't
 * confirm, Continue resumes with the same details, a refusal after it is
 * checked by the discovery sign-in, and a busy server or a first copy still
 * running holds Continue.
 *
 * The session answers by hand and records its calls; the classifier stands
 * in for the sdk's (its kinds are the sdk's inlined constants), so no native
 * sdk loads. The clock is injected.
 */
class CreateNetworkFlowTest {

    // answers in order; one not scripted is an empty answer, so a call the
    // flow should not make shows in `calls` rather than as a crash
    private class FakeSession : CreateNetworkSession<String> {
        val calls = mutableListOf<String>()
        val createAnswers = ArrayDeque<CreateNetworkAnswer>()
        val authenticateAnswers = ArrayDeque<LoginClientCompletion>()
        val discoveries = ArrayDeque<CreateNetworkDiscovery>()

        // runs while a create is out, before its answer
        var whileCreating: () -> Unit = {}

        override fun create(args: String, done: (CreateNetworkAnswer) -> Unit) {
            calls += "create:$args"
            whileCreating()
            done(createAnswers.removeFirstOrNull() ?: CreateNetworkAnswer.NoAnswer)
        }

        override fun authenticate(byJwt: String, done: (LoginClientCompletion) -> Unit) {
            calls += "authenticate:$byJwt"
            done(authenticateAnswers.removeFirstOrNull() ?: LoginClientCompletion.Failed(LoginStartupFailure.STALE_ATTEMPT))
        }

        override fun discover(args: String, done: (CreateNetworkDiscovery) -> Unit) {
            calls += "discover:$args"
            done(discoveries.removeFirstOrNull() ?: CreateNetworkDiscovery.Unknown)
        }
    }

    private class Clock(var nowMillis: Long = 1_000_000L)

    // the call errors, each the kind the sdk's classifier reads off its Go error
    private val outcomeUnknown = Exception(
        "the operation failed and may or may not have taken effect: 409 Conflict: " +
            "{\"error\":\"A request with this idempotency key ended without an answer.\",\"code\":\"idempotency_outcome_unknown\"}"
    )
    private val inProgress = Exception(
        "the operation failed and may or may not have taken effect: Post \"https://api.example/auth/network-create\": context deadline exceeded"
    )
    private val busy = Exception(
        "503 Service Unavailable: {\"error\":\"Temporarily unavailable. Retry shortly with the same idempotency key.\",\"code\":\"idempotency_unavailable\"}"
    )
    private val offline = Exception("Post \"https://api.example/auth/network-create\": dial tcp 192.0.2.1:443: connect: network is unreachable")

    private val classifier = ApiErrorClassifier { err ->
        when (err) {
            null -> null
            outcomeUnknown -> ApiFailure(Sdk.ApiErrorKindOutcomeUnknown)
            inProgress -> ApiFailure(Sdk.ApiErrorKindInProgress, 1_000)
            busy -> ApiFailure(Sdk.ApiErrorKindRetryShortly, 1_000)
            else -> ApiFailure(Sdk.ApiErrorKindFailed)
        }
    }

    private val nameTaken = CreateNetworkAnswer.Refused("", "Network name not available.")

    private fun flow(session: FakeSession, clock: Clock = Clock()) =
        CreateNetworkFlow(session, classifier) { clock.nowMillis }

    @Test
    fun aFailedClientStepSignsInAgainAndNeverCreatesTheNetworkAgain() {
        val session = FakeSession()
        val flow = flow(session)
        var signedIn = 0
        flow.onSignedIn = { signedIn += 1 }
        val failed = LoginClientCompletion.Failed(
            LoginStartupFailure.AUTH_CLIENT_REQUEST_FAILED,
            "We couldn't confirm this device was signed in. Try again.",
        )
        session.createAnswers += CreateNetworkAnswer.Created("network-jwt")
        session.authenticateAnswers += failed
        session.authenticateAnswers += LoginClientCompletion.Ready("client-1")

        flow.continueTapped { "args" }
        assertEquals(CreateNetworkLine.ClientFailed(failed), flow.line)
        assertFalse(flow.inProgress)

        flow.continueTapped { "args" }

        assertEquals(
            "a retry after the client step must not create the network again",
            listOf("create:args", "authenticate:network-jwt", "authenticate:network-jwt"),
            session.calls,
        )
        assertEquals(1, signedIn)
        assertNull(flow.line)
    }

    @Test
    fun aClientCallThatFailedIsWordedByItsKindNeverItsText() {
        val text: (Int) -> String = { "string resource $it" }
        assertEquals(
            "string resource ${R.string.login_client_outcome_unknown}",
            authClientCallFailureWords(outcomeUnknown, classifier, text),
        )
        assertEquals(
            "string resource ${R.string.login_client_outcome_unknown}",
            authClientCallFailureWords(inProgress, classifier, text),
        )
        assertEquals("string resource ${R.string.api_error_busy}", authClientCallFailureWords(busy, classifier, text))
        assertEquals("string resource ${R.string.login_client_error}", authClientCallFailureWords(offline, classifier, text))
    }

    @Test
    fun anUnknownOutcomeSaysItCouldNotConfirmAndContinueResumesTheSameSignUp() {
        val session = FakeSession()
        val flow = flow(session)
        var signedIn = 0
        flow.onSignedIn = { signedIn += 1 }
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)
        // the sdk resends the first request with its key: the server answers with the first copy's network
        session.createAnswers += CreateNetworkAnswer.Created("network-jwt")
        session.authenticateAnswers += LoginClientCompletion.Ready("client-1")

        flow.continueTapped { "args" }

        assertEquals(CreateNetworkLine.OutcomeUnknown, flow.line)
        assertFalse(flow.inProgress)
        assertNull("nothing holds a retry once no copy can still run", flow.holdWaitMillis())
        assertEquals("nothing is sent again on its own", listOf("create:args"), session.calls)

        flow.continueTapped { "args" }

        assertEquals(listOf("create:args", "create:args", "authenticate:network-jwt"), session.calls)
        assertEquals(1, signedIn)
    }

    @Test
    fun aRefusalPastTheResumeWindowChecksTheAccountFirst() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        val passwordSignIns = mutableListOf<String>()
        flow.onPasswordSignIn = { passwordSignIns += it }
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)
        // past the sdk's resume window the retry is a new sign-up, refused for the person's own network
        session.createAnswers += nameTaken
        session.discoveries += CreateNetworkDiscovery.PasswordSignIn("user@example.com")

        flow.continueTapped { "args" }
        clock.nowMillis += CreateNetworkFlow.SIGN_UP_RESUME_WINDOW_MILLIS
        flow.continueTapped { "args" }

        assertEquals(listOf("create:args", "create:args", "discover:args"), session.calls)
        assertEquals(CreateNetworkLine.AccountMayExist, flow.line)
        assertEquals(listOf("user@example.com"), passwordSignIns)
    }

    @Test
    fun aSingleSignOnAccountTheDiscoveryFindsSignsIn() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        var signedIn = 0
        flow.onSignedIn = { signedIn += 1 }
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)
        session.createAnswers += nameTaken
        session.discoveries += CreateNetworkDiscovery.SignedIn("found-jwt")
        session.authenticateAnswers += LoginClientCompletion.Ready("client-1")

        flow.continueTapped { "sso-args" }
        clock.nowMillis += CreateNetworkFlow.SIGN_UP_RESUME_WINDOW_MILLIS
        flow.continueTapped { "sso-args" }

        assertEquals(
            listOf("create:sso-args", "create:sso-args", "discover:sso-args", "authenticate:found-jwt"),
            session.calls,
        )
        assertEquals(1, signedIn)
    }

    @Test
    fun aRefusalIsShownWhenNoAccountHasTheIdentity() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)
        session.createAnswers += nameTaken
        session.discoveries += CreateNetworkDiscovery.NoAccount
        session.createAnswers += nameTaken

        flow.continueTapped { "args" }
        clock.nowMillis += CreateNetworkFlow.SIGN_UP_RESUME_WINDOW_MILLIS
        flow.continueTapped { "args" }
        assertEquals(CreateNetworkLine.Refused(nameTaken.code, nameTaken.message), flow.line)

        // checked once: the next refusal is the server's own
        flow.continueTapped { "args" }
        assertEquals(listOf("create:args", "create:args", "discover:args", "create:args"), session.calls)
        assertEquals(CreateNetworkLine.Refused(nameTaken.code, nameTaken.message), flow.line)
    }

    @Test
    fun aDiscoveryThatCannotTellNeverShowsTheRefusal() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)
        session.createAnswers += nameTaken
        session.discoveries += CreateNetworkDiscovery.Unknown

        flow.continueTapped { "args" }
        clock.nowMillis += CreateNetworkFlow.SIGN_UP_RESUME_WINDOW_MILLIS
        flow.continueTapped { "args" }

        assertEquals(CreateNetworkLine.AccountMayExist, flow.line)
    }

    // owner decision 6: within the sdk's resume window a wallet sign-up sends
    // its signed request again unchanged and never asks the wallet to sign
    // again; the resend is answered with the first copy's own answer
    @Test
    fun aWalletSignUpWithinTheWindowResendsItsSignedRequestAndNeverAsksToSignAgain() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)
        session.createAnswers += CreateNetworkAnswer.Refused("", "That wallet is already linked to another account.")
        session.discoveries += CreateNetworkDiscovery.WalletSignIn

        flow.continueTapped { "wallet-signed-request" }
        clock.nowMillis += CreateNetworkFlow.SIGN_UP_RESUME_WINDOW_MILLIS - 1
        flow.continueTapped { "wallet-signed-request" }

        assertEquals(
            "within the window nothing asks the wallet to sign again",
            listOf("create:wallet-signed-request", "create:wallet-signed-request"),
            session.calls,
        )
        assertEquals(CreateNetworkLine.Refused("", "That wallet is already linked to another account."), flow.line)
    }

    // past the window a create is a new sign-up: the discovery for a wallet is
    // a new wallet sign-in, with a new challenge
    @Test
    fun aWalletSignUpPastTheWindowSignsAgain() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)
        session.createAnswers += CreateNetworkAnswer.Refused("", "That signature was already used.")
        session.discoveries += CreateNetworkDiscovery.WalletSignIn

        flow.continueTapped { "wallet-signed-request" }
        clock.nowMillis += CreateNetworkFlow.SIGN_UP_RESUME_WINDOW_MILLIS
        flow.continueTapped { "wallet-signed-request" }

        assertEquals(CreateNetworkLine.WalletSignInAgain, flow.line)
    }

    // the sdk counts its window from the first request, and a lost answer is
    // given up a minute after it: a retry just past the window is a new sign-up,
    // refused for the person's own network
    @Test
    fun theWindowRunsFromTheRequestNotFromItsLostAnswer() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.whileCreating = { clock.nowMillis += 60_000 }
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)
        session.createAnswers += nameTaken
        session.discoveries += CreateNetworkDiscovery.PasswordSignIn("user@example.com")

        flow.continueTapped { "args" }
        assertEquals(CreateNetworkFlow.SIGN_UP_RESUME_WINDOW_MILLIS - 60_000, flow.detailsLockedMillis())

        session.whileCreating = {}
        clock.nowMillis += CreateNetworkFlow.SIGN_UP_RESUME_WINDOW_MILLIS - 60_000
        flow.continueTapped { "args" }

        assertEquals(CreateNetworkLine.AccountMayExist, flow.line)
        assertEquals(listOf("create:args", "create:args", "discover:args"), session.calls)
    }

    // the sdk resumes the same request alone, byte for byte: a referral code
    // whose check ended meanwhile must not make another
    @Test
    fun aResentSignUpIsTheRequestAsItWasSent() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)

        flow.continueTapped { "with a code" }
        flow.continueTapped { "without a code" }
        assertEquals(listOf("create:with a code", "create:with a code"), session.calls)

        // past the window the form is the person's again
        clock.nowMillis += CreateNetworkFlow.SIGN_UP_RESUME_WINDOW_MILLIS
        flow.continueTapped { "without a code" }
        assertEquals("create:without a code", session.calls.last())
    }

    // while the sdk resends the sign-up the form holds its details and the
    // password typed for it, so the resend is the same request
    @Test
    fun theFormHoldsTheSignUpWhileItResumes() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.createAnswers += CreateNetworkAnswer.CallFailed(outcomeUnknown)
        session.createAnswers += CreateNetworkAnswer.VerificationRequired("user@example.com", null)

        flow.continueTapped { "args" }
        assertEquals(CreateNetworkFlow.SIGN_UP_RESUME_WINDOW_MILLIS, flow.detailsLockedMillis())
        assertTrue(flow.passwordLocked)

        flow.continueTapped { "args" }
        assertNull("a definitive answer frees the form", flow.detailsLockedMillis())
        assertFalse(flow.passwordLocked)
    }

    @Test
    fun aRefusalWithNoUnknownOutcomeBeforeItIsShownAsIs() {
        val session = FakeSession()
        val flow = flow(session)
        session.createAnswers += nameTaken

        flow.continueTapped { "args" }

        assertEquals(listOf("create:args"), session.calls)
        assertEquals(CreateNetworkLine.Refused(nameTaken.code, nameTaken.message), flow.line)
    }

    @Test
    fun aBusyServerHoldsContinue() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.createAnswers += CreateNetworkAnswer.CallFailed(busy)
        session.createAnswers += CreateNetworkAnswer.VerificationRequired("user@example.com", null)

        flow.continueTapped { "args" }
        assertEquals(CreateNetworkLine.Busy, flow.line)
        assertEquals(API_RETRY_SHORTLY_HOLD_MILLIS, flow.holdWaitMillis())

        flow.continueTapped { "args" }
        assertEquals("a tap while the server is busy sends nothing", listOf("create:args"), session.calls)

        clock.nowMillis += API_RETRY_SHORTLY_HOLD_MILLIS
        assertNull(flow.holdWaitMillis())
        flow.continueTapped { "args" }
        assertEquals(listOf("create:args", "create:args"), session.calls)
    }

    @Test
    fun aFirstCopyThatMayStillRunHoldsContinue() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.createAnswers += CreateNetworkAnswer.CallFailed(inProgress)

        flow.continueTapped { "args" }

        assertEquals(CreateNetworkLine.OutcomeUnknown, flow.line)
        assertEquals(API_IN_PROGRESS_HOLD_MILLIS, flow.holdWaitMillis())
        flow.continueTapped { "args" }
        assertEquals(listOf("create:args"), session.calls)
        assertTrue(flow.holdWaitMillis() != null)
    }

    @Test
    fun aPlainFailureKeepsTheSdkWording() {
        val session = FakeSession()
        val flow = flow(session)
        session.createAnswers += CreateNetworkAnswer.CallFailed(offline)

        flow.continueTapped { "args" }

        assertEquals(CreateNetworkLine.CallFailed(offline), flow.line)
        assertNull(flow.holdWaitMillis())
    }

    // a sign-up of this email from before the screen opened waits in the sdk
    // (Api.pendingSignUp, the contract's item 6): the form holds its details
    // until it no longer resumes, Continue finishes it, and a refusal is
    // checked by the discovery first
    @Test
    fun aSignUpWaitingWhenTheScreenOpensIsHeldThenCheckedFirst() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        val passwordSignIns = mutableListOf<String>()
        flow.onPasswordSignIn = { passwordSignIns += it }
        session.createAnswers += nameTaken
        session.discoveries += CreateNetworkDiscovery.PasswordSignIn("user@example.com")

        flow.waiting(60_000)
        assertEquals(CreateNetworkLine.Waiting, flow.line)
        assertEquals(60_000L, flow.detailsLockedMillis())
        // the app never keeps the password: it is typed again
        assertFalse(flow.passwordLocked)

        clock.nowMillis += 60_000
        assertNull("past the resume window the form unlocks", flow.detailsLockedMillis())

        flow.continueTapped { "args" }
        assertEquals(listOf("create:args", "discover:args"), session.calls)
        assertEquals(listOf("user@example.com"), passwordSignIns)
    }

    // another password makes another request, which is refused for the network
    // that the waiting one may have made
    @Test
    fun aRefusalOfAWaitingSignUpIsCheckedWithinTheWindowToo() {
        val session = FakeSession()
        val flow = flow(session)
        session.createAnswers += nameTaken
        session.discoveries += CreateNetworkDiscovery.PasswordSignIn("user@example.com")

        flow.waiting(60_000)
        flow.continueTapped { "another password" }

        assertEquals(CreateNetworkLine.AccountMayExist, flow.line)
        assertEquals(listOf("create:another password", "discover:another password"), session.calls)
    }
}
