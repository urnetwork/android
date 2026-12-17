package com.bringyour.network.ui.settings

import com.bringyour.network.ui.shared.models.API_IN_PROGRESS_HOLD_MILLIS
import com.bringyour.network.ui.shared.models.API_RETRY_SHORTLY_HOLD_MILLIS
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The account's email change sheet (android audit AND-4, AND-5; owner
 * 2026-12-14). A request whose answer was lost said "Something went wrong.",
 * and Send codes made a second change that voided the codes already on their
 * way; a confirmation whose answer was lost said the same, and the next tap
 * was told the change "ended before it was confirmed" after it had completed.
 *
 * The session answers in the shape of the sdk's re-check helpers
 * (authEmailChangeAndRecheck, authEmailChangeConfirmAndRecheck), whose own
 * rules the sdk's Go tests pin; these pin what the sheet does with them. The
 * kinds and outcomes are the sdk's inlined constants, so no native sdk loads,
 * and the clock is injected.
 */
class EmailChangeFlowTest {

    private class Clock(var nowMillis: Long = 1_000_000L)

    private class FakeSession : EmailChangeSession {
        val calls = mutableListOf<String>()
        val sends = ArrayDeque<EmailChangeSendAnswer>()
        val confirms = ArrayDeque<EmailChangeConfirmAnswer>()
        val signInEmails = ArrayDeque<String?>()

        override fun send(newEmail: String, done: (EmailChangeSendAnswer) -> Unit) {
            calls += "send:$newEmail"
            done(sends.removeFirstOrNull() ?: EmailChangeSendAnswer(Sdk.RecheckOutcomeNotDone, errorKind = Sdk.ApiErrorKindFailed))
        }

        override fun confirm(currentCode: String, newCode: String, newEmail: String, done: (EmailChangeConfirmAnswer) -> Unit) {
            calls += "confirm:$currentCode:$newCode:$newEmail"
            done(confirms.removeFirstOrNull() ?: EmailChangeConfirmAnswer(Sdk.RecheckOutcomeNotDone, errorKind = Sdk.ApiErrorKindFailed))
        }

        override fun cancel() {
            calls += "cancel"
        }

        override fun signInEmail(done: (String?) -> Unit) {
            calls += "signInEmail"
            done(signInEmails.removeFirstOrNull())
        }
    }

    private val newAddress = "new@example.com"
    private val maskedCurrent = "o***@example.com"

    private val codesSent = EmailChangeSendAnswer(Sdk.RecheckOutcomeDone, currentEmail = maskedCurrent, newEmail = newAddress)

    private fun flow(session: FakeSession, clock: Clock = Clock()) = EmailChangeFlow(session) { clock.nowMillis }

    // the sheet on its code step, for the confirmation's cases
    private fun onCodes(session: FakeSession, clock: Clock = Clock()): EmailChangeFlow {
        val flow = flow(session, clock)
        session.sends += codesSent
        flow.send(newAddress)
        assertEquals(EmailChangeStep.ENTER_CODES, flow.step)
        session.calls.clear()
        return flow
    }

    @Test
    fun aRequestTheRecheckFoundWaitingGoesToTheCodesWithoutSendingAgain() {
        val session = FakeSession()
        val flow = flow(session)
        // the request's answer was lost; the status shows the change waiting for this address
        session.sends += EmailChangeSendAnswer(
            Sdk.RecheckOutcomeDone,
            currentEmail = maskedCurrent,
            newEmail = newAddress,
            errorKind = Sdk.ApiErrorKindOutcomeUnknown,
        )

        flow.send(newAddress)

        assertEquals(EmailChangeStep.ENTER_CODES, flow.step)
        assertEquals(maskedCurrent, flow.currentEmailSent)
        assertEquals(newAddress, flow.newEmailSent)
        assertNull(flow.line)
        assertEquals("a second request would void the codes on their way", listOf("send:$newAddress"), session.calls)
    }

    @Test
    fun aRequestThatCannotBeConfirmedSaysSoWaitsAndIsCancelledOnClose() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.sends += EmailChangeSendAnswer(Sdk.RecheckOutcomeUnknown, errorKind = Sdk.ApiErrorKindInProgress)

        flow.send(newAddress)
        assertEquals(EmailChangeLine.SendOutcomeUnknown, flow.line)
        assertEquals(EmailChangeStep.ENTER_EMAIL, flow.step)
        assertEquals(API_IN_PROGRESS_HOLD_MILLIS, flow.holdWaitMillis())

        flow.send(newAddress)
        assertEquals("a tap while a first copy may run sends nothing", listOf("send:$newAddress"), session.calls)

        flow.close()
        assertEquals("closing ends a change the request may have left", listOf("send:$newAddress", "cancel"), session.calls)
    }

    @Test
    fun aRequestThatDidNotHappenMayBeSentAgain() {
        val session = FakeSession()
        val flow = flow(session)
        session.sends += EmailChangeSendAnswer(Sdk.RecheckOutcomeNotDone, errorKind = Sdk.ApiErrorKindOutcomeUnknown)
        session.sends += codesSent

        flow.send(newAddress)
        assertEquals(EmailChangeLine.SomethingWentWrong, flow.line)
        assertNull(flow.holdWaitMillis())

        flow.send(newAddress)
        assertEquals(EmailChangeStep.ENTER_CODES, flow.step)
    }

    @Test
    fun aConfirmationTheRecheckFoundCompleteIsDone() {
        val session = FakeSession()
        val flow = onCodes(session)
        var changed = 0
        flow.onEmailChanged = { changed += 1 }
        // the confirmation's answer was lost; nothing waits, and the email sign-in is the new address
        session.confirms += EmailChangeConfirmAnswer(
            Sdk.RecheckOutcomeDone,
            complete = true,
            email = newAddress,
            answered = true,
            errorKind = Sdk.ApiErrorKindOutcomeUnknown,
        )

        flow.confirm("111111", "222222")

        assertEquals(EmailChangeStep.DONE, flow.step)
        assertEquals(newAddress, flow.changedEmail)
        assertEquals(1, changed)
        assertNull(flow.line)
    }

    @Test
    fun aConfirmationThatStillWaitsKeepsTheCodesTheStatusConfirmed() {
        val session = FakeSession()
        val flow = onCodes(session)
        // the status: the current address's code was confirmed, the new one's waits
        session.confirms += EmailChangeConfirmAnswer(
            Sdk.RecheckOutcomeNotDone,
            needsCurrentCode = false,
            needsNewCode = true,
            answered = true,
            errorKind = Sdk.ApiErrorKindOutcomeUnknown,
        )

        flow.confirm("111111", "222222")

        assertEquals(EmailChangeStep.ENTER_CODES, flow.step)
        assertFalse(flow.needsCurrentCode)
        assertEquals(EmailChangeLine.ConfirmAgain, flow.line)

        session.confirms += EmailChangeConfirmAnswer(Sdk.RecheckOutcomeDone, complete = true, email = newAddress, answered = true)
        flow.confirm("", "222222")
        assertEquals("confirm::222222:$newAddress", session.calls.last())
        assertEquals(EmailChangeStep.DONE, flow.step)
    }

    @Test
    fun anEndedAnswerAfterAnUnknownConfirmationReadsTheEmailFirst() {
        val session = FakeSession()
        val clock = Clock()
        val flow = onCodes(session, clock)
        var changed = 0
        flow.onEmailChanged = { changed += 1 }
        // the first copy was still running: the re-check can't tell
        session.confirms += EmailChangeConfirmAnswer(Sdk.RecheckOutcomeUnknown, errorKind = Sdk.ApiErrorKindInProgress)
        // it then made the change, so the next confirmation is told the change ended
        session.confirms += EmailChangeConfirmAnswer(
            Sdk.RecheckOutcomeNotDone,
            answered = true,
            refusalCode = Sdk.AuthEmailChangeErrorCodeNoChange,
            refusalMessage = "No email change is waiting.",
            endsRequest = true,
        )
        session.signInEmails += newAddress

        flow.confirm("111111", "222222")
        assertEquals(EmailChangeLine.ConfirmOutcomeUnknown, flow.line)
        assertEquals(API_IN_PROGRESS_HOLD_MILLIS, flow.holdWaitMillis())

        clock.nowMillis += API_IN_PROGRESS_HOLD_MILLIS
        flow.confirm("111111", "222222")

        assertEquals(
            listOf("confirm:111111:222222:$newAddress", "confirm:111111:222222:$newAddress", "signInEmail"),
            session.calls,
        )
        assertEquals("a change the first copy made is done, not ended", EmailChangeStep.DONE, flow.step)
        assertEquals(1, changed)
    }

    @Test
    fun anEndedAnswerWithNoUnknownBeforeItEndsTheRequest() {
        val session = FakeSession()
        val flow = onCodes(session)
        session.confirms += EmailChangeConfirmAnswer(
            Sdk.RecheckOutcomeNotDone,
            answered = true,
            refusalCode = Sdk.AuthEmailChangeErrorCodeNoChange,
            refusalMessage = "No email change is waiting.",
            endsRequest = true,
        )

        flow.confirm("111111", "222222")

        assertEquals(EmailChangeStep.ENTER_EMAIL, flow.step)
        assertEquals(EmailChangeLine.Refused(Sdk.AuthEmailChangeErrorCodeNoChange, "No email change is waiting."), flow.line)
        assertEquals(listOf("confirm:111111:222222:$newAddress"), session.calls)
    }

    @Test
    fun aBusyServerHoldsTheNextRequest() {
        val session = FakeSession()
        val clock = Clock()
        val flow = flow(session, clock)
        session.sends += EmailChangeSendAnswer(Sdk.RecheckOutcomeNotDone, errorKind = Sdk.ApiErrorKindRetryShortly, retryAfterMillis = 1_000)

        flow.send(newAddress)
        assertEquals(EmailChangeLine.Busy, flow.line)
        assertEquals(API_RETRY_SHORTLY_HOLD_MILLIS, flow.holdWaitMillis())

        flow.send(newAddress)
        assertEquals(listOf("send:$newAddress"), session.calls)
    }

    @Test
    fun aCallWithoutTheCredentialSaysToSignInAgain() {
        val session = FakeSession()
        val flow = flow(session)
        session.sends += EmailChangeSendAnswer(Sdk.RecheckOutcomeNotDone, errorKind = Sdk.ApiErrorKindNotSent)

        flow.send(newAddress)

        assertEquals(EmailChangeLine.SignInRequired, flow.line)
    }
}
