package com.bringyour.network.ui.login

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
 * The instant (recovery phrase) sign-up (android audit AND-7; owner
 * 2026-12-14, decision 2). A create whose answer was lost said "Unable to
 * connect", and the next Create, with whatever the form then said, made a
 * second account while the first one's phrase was lost. Now an unknown
 * outcome says it couldn't confirm, and Create sends the waiting sign-up's
 * details again, so the sdk resends its first request with its key and the
 * server answers with the first account and its phrase. A busy server and a
 * first copy still running hold Create.
 *
 * The requester answers by hand and records what it was sent; the
 * classifier stands in for the sdk's, and the clock is injected.
 */
class InstantSignUpFlowTest {

    private class Clock(var nowMillis: Long = 1_000_000L)

    // the account the server made with the first copy of a sign-up, keyed by its details
    private class FakeServer {
        val sent = mutableListOf<InstantSignUpArgs>()
        val answers = ArrayDeque<InstantSignUpAnswer>()
        val persisted = mutableListOf<String>()

        val requester = InstantSignUpRequester { args, done ->
            sent += args
            done(answers.removeFirstOrNull() ?: InstantSignUpAnswer.NoAnswer)
        }

        val persist: (String, (Boolean) -> Unit) -> Unit = { byJwt, done ->
            persisted += byJwt
            done(true)
        }
    }

    private val outcomeUnknown = Exception(
        "the operation failed and may or may not have taken effect: 409 Conflict: " +
            "{\"error\":\"A request with this idempotency key ended without an answer.\",\"code\":\"idempotency_outcome_unknown\"}"
    )
    private val inProgress = Exception(
        "the operation failed and may or may not have taken effect: Post \"https://api.example/auth/network-create\": context deadline exceeded"
    )
    private val busy = Exception("503 Service Unavailable: {\"code\":\"idempotency_unavailable\"}")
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

    private val first = InstantSignUpArgs(terms = true, productUpdatesOptOut = false, referralCode = "")

    // the form after the first try: product updates turned off, a referral code typed
    private val changed = InstantSignUpArgs(terms = true, productUpdatesOptOut = true, referralCode = "FRIEND")

    private val phrase = "abandon ability able about above absent absorb abstract absurd abuse access accident"

    @Test
    fun anUnknownOutcomeResumesTheFirstSignUpAndItsPhrase() {
        val server = FakeServer()
        val flow = InstantSignUpFlow(classifier) { 0L }
        server.answers += InstantSignUpAnswer.CallFailed(outcomeUnknown)
        // the sdk resends the first request with its key: the first copy's account and phrase
        server.answers += InstantSignUpAnswer.Created("network-jwt", phrase)

        flow.create(first, server.requester, server.persist)

        assertEquals(InstantSignUpLine.OutcomeUnknown, flow.line.value)
        assertTrue(flow.pending.value)
        assertFalse(flow.inProgress.value)
        assertNull(flow.seedphrase.value)

        flow.create(changed, server.requester, server.persist)

        assertEquals(
            "a resumed sign-up must send its first details, or it is a second account",
            listOf(first, first),
            server.sent,
        )
        assertEquals(phrase, flow.seedphrase.value)
        assertEquals(listOf("network-jwt"), server.persisted)
        assertFalse(flow.pending.value)
        assertNull(flow.line.value)
    }

    @Test
    fun aDefinitiveAnswerEndsTheWait() {
        val server = FakeServer()
        val flow = InstantSignUpFlow(classifier) { 0L }
        server.answers += InstantSignUpAnswer.CallFailed(outcomeUnknown)
        server.answers += InstantSignUpAnswer.Refused("", "Too many accounts from this network today.")
        server.answers += InstantSignUpAnswer.Created("network-jwt", phrase)

        flow.create(first, server.requester, server.persist)
        flow.create(changed, server.requester, server.persist)
        assertEquals(InstantSignUpLine.Refused("", "Too many accounts from this network today."), flow.line.value)
        assertFalse(flow.pending.value)

        flow.create(changed, server.requester, server.persist)
        assertEquals(listOf(first, first, changed), server.sent)
    }

    @Test
    fun aBusyServerHoldsCreate() {
        val server = FakeServer()
        val clock = Clock()
        val flow = InstantSignUpFlow(classifier) { clock.nowMillis }
        server.answers += InstantSignUpAnswer.CallFailed(busy)
        server.answers += InstantSignUpAnswer.Created("network-jwt", phrase)

        flow.create(first, server.requester, server.persist)
        assertEquals(InstantSignUpLine.Busy, flow.line.value)
        assertEquals(API_RETRY_SHORTLY_HOLD_MILLIS, flow.holdWaitMillis())

        flow.create(first, server.requester, server.persist)
        assertEquals("a tap while the server is busy sends nothing", listOf(first), server.sent)

        clock.nowMillis += API_RETRY_SHORTLY_HOLD_MILLIS
        flow.create(first, server.requester, server.persist)
        assertEquals(listOf(first, first), server.sent)
        assertEquals(phrase, flow.seedphrase.value)
    }

    @Test
    fun aFirstCopyThatMayStillRunHoldsCreateAndKeepsTheDetails() {
        val server = FakeServer()
        val clock = Clock()
        val flow = InstantSignUpFlow(classifier) { clock.nowMillis }
        server.answers += InstantSignUpAnswer.CallFailed(inProgress)

        flow.create(first, server.requester, server.persist)

        assertEquals(InstantSignUpLine.OutcomeUnknown, flow.line.value)
        assertTrue(flow.pending.value)
        assertEquals(API_IN_PROGRESS_HOLD_MILLIS, flow.holdWaitMillis())
        flow.create(changed, server.requester, server.persist)
        assertEquals(listOf(first), server.sent)

        clock.nowMillis += API_IN_PROGRESS_HOLD_MILLIS
        flow.create(changed, server.requester, server.persist)
        assertEquals(listOf(first, first), server.sent)
    }

    @Test
    fun aPlainFailureKeepsTheFormsDetails() {
        val server = FakeServer()
        val flow = InstantSignUpFlow(classifier) { 0L }
        server.answers += InstantSignUpAnswer.CallFailed(offline)

        flow.create(first, server.requester, server.persist)
        assertEquals(InstantSignUpLine.CallFailed(offline), flow.line.value)
        assertFalse(flow.pending.value)

        flow.create(changed, server.requester, server.persist)
        assertEquals(listOf(first, changed), server.sent)
    }

    @Test
    fun aSupersededSignInStillPublishesThePhrase() {
        val server = FakeServer()
        val flow = InstantSignUpFlow(classifier) { 0L }
        server.answers += InstantSignUpAnswer.Created("network-jwt", phrase)

        flow.create(first, server.requester, persist = { _, done -> done(false) })

        assertEquals(phrase, flow.seedphrase.value)
        assertEquals(InstantSignUpLine.SignInChanged, flow.line.value)
    }

    // the sdk keeps a recovery-phrase sign-up across a restart (Api.pendingSignUp,
    // the contract's item 6): the screen opens on it, holds the form to its
    // details, and Create resumes it, whatever the fresh form says
    @Test
    fun aSignUpWaitingFromARestartIsHeldAndResumed() {
        val server = FakeServer()
        val clock = Clock()
        val flow = InstantSignUpFlow(classifier) { clock.nowMillis }
        server.answers += InstantSignUpAnswer.Created("network-jwt", phrase)

        flow.resumeWaiting(InstantSignUpWaiting(first, remainingMillis = 120_000))

        assertEquals(InstantSignUpLine.Waiting, flow.line.value)
        assertTrue(flow.pending.value)
        assertEquals(first, flow.pendingDetails.value)
        assertEquals(120_000L, flow.pendingWaitMillis())

        flow.create(changed, server.requester, server.persist)
        assertEquals(listOf(first), server.sent)
        assertEquals(phrase, flow.seedphrase.value)
        assertNull(flow.pendingDetails.value)
    }

    @Test
    fun theWaitEndsWithTheResumeWindow() {
        val server = FakeServer()
        val clock = Clock()
        val flow = InstantSignUpFlow(classifier) { clock.nowMillis }
        server.answers += InstantSignUpAnswer.CallFailed(outcomeUnknown)

        flow.create(first, server.requester, server.persist, waitingAfter = { 240_000L })
        assertEquals(240_000L, flow.pendingWaitMillis())

        clock.nowMillis += 240_000
        assertNull(flow.pendingWaitMillis())
        assertFalse("past the window a create is a new sign-up: the form unlocks", flow.pending.value)
        flow.create(changed, server.requester, server.persist)
        assertEquals(listOf(first, changed), server.sent)
    }

    @Test
    fun noSignUpWaitingLeavesTheFormAsItIs() {
        val flow = InstantSignUpFlow(classifier) { 0L }

        flow.resumeWaiting(null)

        assertFalse(flow.pending.value)
        assertNull(flow.line.value)
    }
}
