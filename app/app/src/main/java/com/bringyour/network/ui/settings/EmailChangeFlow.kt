package com.bringyour.network.ui.settings

import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.network.ui.shared.models.apiFailureHoldMillis
import com.bringyour.sdk.Sdk

/**
 * What the email change request answered: the sdk's re-check shape
 * (AuthEmailChangeRecheck), read off its objects where it arrived.
 */
data class EmailChangeSendAnswer(
    // Sdk.RecheckOutcome*: done, not_done or outcome_unknown
    val outcome: String,
    // where the codes went, set when done: the current email as the server masked it, and the new one
    val currentEmail: String = "",
    val newEmail: String = "",
    // the server's refusal (Sdk.AuthEmailChangeErrorCode*), null for none
    val refusalCode: String? = null,
    val refusalMessage: String = "",
    // the call's own failure (Sdk.ApiErrorKind*), "" when the server answered
    val errorKind: String = "",
    // milliseconds the server asked to wait, 0 for none
    val retryAfterMillis: Long = 0,
)

/**
 * What the email change confirmation answered: the sdk's re-check shape
 * (AuthEmailChangeConfirmRecheck), read off its objects where it arrived.
 */
data class EmailChangeConfirmAnswer(
    // Sdk.RecheckOutcome*: done, not_done or outcome_unknown
    val outcome: String,
    // both codes are confirmed: the email sign-in is `email`
    val complete: Boolean = false,
    val email: String = "",
    val otherSessionsSignedOut: Boolean = false,
    // a side still waits for its code; false once the server confirmed it
    val needsCurrentCode: Boolean = true,
    val needsNewCode: Boolean = true,
    // the answer carried the confirmation's state (a refusal of one code, or the status)
    val answered: Boolean = false,
    // the server's refusal (Sdk.AuthEmailChangeErrorCode*), null for none, and whether it ended the request
    val refusalCode: String? = null,
    val refusalMessage: String = "",
    val endsRequest: Boolean = false,
    // the call's own failure (Sdk.ApiErrorKind*), "" when the server answered
    val errorKind: String = "",
    // milliseconds the server asked to wait, 0 for none
    val retryAfterMillis: Long = 0,
)

/** What the email change sheet needs from the app. Every answer arrives on the main thread. */
interface EmailChangeSession {
    /** asks for the change to [newEmail]: a code to each address */
    fun send(newEmail: String, done: (EmailChangeSendAnswer) -> Unit)

    /**
     * Confirms the codes ("" for a side already confirmed). [newEmail] is the
     * address the change is to, which tells a completed change from an ended one.
     */
    fun confirm(currentCode: String, newCode: String, newEmail: String, done: (EmailChangeConfirmAnswer) -> Unit)

    /** ends a waiting change, so its codes stop working (fire and forget) */
    fun cancel()

    /** reads the network user's email sign-in; null when the read failed */
    fun signInEmail(done: (String?) -> Unit)
}

/** The email change sheet's error line; the sheet words each with its strings. */
sealed class EmailChangeLine {
    object SomethingWentWrong : EmailChangeLine()

    // the server's refusal: a store key for a known code, else its words
    data class Refused(val code: String, val message: String) : EmailChangeLine()

    // the call needs the network credential: sign in again
    object SignInRequired : EmailChangeLine()

    // the server is busy; nothing ran
    object Busy : EmailChangeLine()

    // the request may have sent its codes, and the re-check can't tell
    object SendOutcomeUnknown : EmailChangeLine()

    // the confirmation may have changed the email, and the re-check can't tell
    object ConfirmOutcomeUnknown : EmailChangeLine()

    // the confirmation did not complete, and the change still waits for its codes
    object ConfirmAgain : EmailChangeLine()
}

/**
 * The account's verified email change (EmailChangeSheet): the new address,
 * then the code sent to each address, then done. The email sign-in changes
 * only once both codes are confirmed. `onEmailChanged` runs once the change
 * completed, so the network user is read again; the sheet stays on its done
 * step. Closing the sheet while its codes wait cancels the change.
 *
 * Both steps are keyed, and the session makes them with the sdk's re-check
 * helpers (authEmailChangeAndRecheck, authEmailChangeConfirmAndRecheck),
 * which read the change's status, and the network user's email, when a
 * call's outcome is unknown, and answer what the call did (android audit
 * AND-4, AND-5; owner 2026-12-14). The sheet words those answers:
 * - a request the re-check found waiting goes to the code step with the
 *   status's addresses, and never sends again, which would void the codes
 *   already on their way, owe a second notice and spend a daily change;
 * - a confirmation the re-check found complete is done, never "ended";
 * - one it found still waiting stays on the code step with the sides the
 *   status confirmed, since a code that wasn't used still works;
 * - when the re-check can't tell, the sheet says it couldn't confirm, holds
 *   the next request a few seconds, and closing the sheet cancels a change
 *   that may wait;
 * - a server answer that the change ended (no_change) after a confirmation
 *   whose outcome was unknown reads the network user first: the change the
 *   first copy made is done, not ended;
 * - a busy server holds the next request, and a call without the network
 *   credential says to sign in again.
 *
 * Not thread safe: driven from the main thread. Times come from `nowMillis`
 * so tests inject the clock.
 */
class EmailChangeFlow(
    private val session: EmailChangeSession,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    // called after every state change
    var onChanged: () -> Unit = {}

    // the change completed: the network user is read again
    var onEmailChanged: () -> Unit = {}

    var step: EmailChangeStep = EmailChangeStep.ENTER_EMAIL
        private set

    // a request is out
    var busy: Boolean = false
        private set

    var line: EmailChangeLine? = null
        private set

    // where the codes went: the current email as the server masked it, and the new one
    var currentEmailSent: String = ""
        private set
    var newEmailSent: String = ""
        private set

    // a side whose code the server confirmed is done for the rest of the request
    var needsCurrentCode: Boolean = true
        private set
    var needsNewCode: Boolean = true
        private set

    // the sign-in email once the change completed, and whether other sessions were signed out
    var changedEmail: String = ""
        private set
    var othersSignedOut: Boolean = false
        private set

    // the code fields start empty: the step's answer bumps this
    var codesGeneration: Int = 0
        private set

    // a request whose outcome is unknown may have left a change waiting
    private var sendWasUnknown = false

    // a confirmation whose outcome is unknown may have made the change
    private var confirmWasUnknown = false

    // the next request waits until then: a first copy may still run, or the server is busy
    private var holdUntilMillis: Long? = null

    /** Milliseconds until a request may go again, null when it may now. */
    fun holdWaitMillis(): Long? = holdUntilMillis?.let { it - nowMillis() }?.takeIf { 0 < it }

    /** A line the sheet decided itself, such as an address the sdk's check refused. */
    fun showLine(shown: EmailChangeLine?) {
        line = shown
        changed()
    }

    /** Send codes, for [address], which the sheet already checked. */
    fun send(address: String) {
        if (busy || holdWaitMillis() != null) {
            return
        }
        line = null
        busy = true
        changed()
        session.send(address) { answer ->
            busy = false
            hold(answer.outcome, answer.errorKind, answer.retryAfterMillis)
            when (answer.outcome) {
                // answered, or the re-check found the change waiting for this address
                Sdk.RecheckOutcomeDone -> {
                    sendWasUnknown = false
                    codesStep(answer.currentEmail, answer.newEmail)
                }
                Sdk.RecheckOutcomeUnknown -> {
                    sendWasUnknown = true
                    line = EmailChangeLine.SendOutcomeUnknown
                }
                else -> line = answer.refusalCode?.let { EmailChangeLine.Refused(it, answer.refusalMessage) }
                    ?: failedLine(answer.errorKind)
            }
            changed()
        }
    }

    /** Confirm, with the codes the fields hold. */
    fun confirm(currentCode: String, newCode: String) {
        if (busy || holdWaitMillis() != null || !codesEntered(currentCode, newCode)) {
            return
        }
        line = null
        busy = true
        changed()
        // a side already confirmed sends no code; the sdk normalizes the others
        session.confirm(
            if (needsCurrentCode) currentCode else "",
            if (needsNewCode) newCode else "",
            newEmailSent,
        ) { answer ->
            hold(answer.outcome, answer.errorKind, answer.retryAfterMillis)
            confirmed(answer)
        }
    }

    /** Both needed codes are entered. */
    fun codesEntered(currentCode: String, newCode: String): Boolean =
        (needsCurrentCode || needsNewCode) &&
            (!needsCurrentCode || currentCode.isNotBlank()) &&
            (!needsNewCode || newCode.isNotBlank())

    /**
     * The sheet closes: a change whose codes wait is cancelled, so they stop
     * working, and so is one a request whose outcome is unknown may have left.
     */
    fun close() {
        if (step == EmailChangeStep.ENTER_CODES || (step == EmailChangeStep.ENTER_EMAIL && sendWasUnknown)) {
            session.cancel()
        }
    }

    private fun confirmed(answer: EmailChangeConfirmAnswer) {
        val refusal = answer.refusalCode
        when {
            // answered complete, or the re-check found the email changed
            answer.outcome == Sdk.RecheckOutcomeDone && answer.complete -> {
                confirmWasUnknown = false
                finish { done(answer.email, answer.otherSessionsSignedOut) }
            }
            answer.outcome == Sdk.RecheckOutcomeUnknown -> {
                confirmWasUnknown = true
                finish { line = EmailChangeLine.ConfirmOutcomeUnknown }
            }
            // the server says the change ended, after a confirmation that may have made it
            refusal == Sdk.AuthEmailChangeErrorCodeNoChange && answer.errorKind.isEmpty() && confirmWasUnknown ->
                session.signInEmail { email ->
                    confirmWasUnknown = false
                    finish {
                        when {
                            email != null && email.equals(newEmailSent, ignoreCase = true) -> done(email, false)
                            email == null -> {
                                confirmWasUnknown = true
                                line = EmailChangeLine.ConfirmOutcomeUnknown
                            }
                            else -> ended(Sdk.AuthEmailChangeErrorCodeNoChange, answer.refusalMessage)
                        }
                    }
                }
            refusal != null && answer.endsRequest -> finish {
                confirmWasUnknown = false
                ended(refusal, answer.refusalMessage)
            }
            else -> finish {
                // a right code confirmed its side, which stays done; a wrong one keeps
                // its field; a re-check reads the sides from the change's status
                if (answer.answered) {
                    needsCurrentCode = needsCurrentCode && answer.needsCurrentCode
                    needsNewCode = needsNewCode && answer.needsNewCode
                }
                line = when {
                    refusal != null -> EmailChangeLine.Refused(refusal, answer.refusalMessage)
                    answer.errorKind == Sdk.ApiErrorKindOutcomeUnknown || answer.errorKind == Sdk.ApiErrorKindInProgress ->
                        EmailChangeLine.ConfirmAgain
                    answer.errorKind.isNotEmpty() -> failedLine(answer.errorKind)
                    else -> null
                }
            }
        }
    }

    // the request ended (expired, too many wrong codes, or the new address was
    // taken meanwhile): start again from the new address
    private fun ended(code: String, message: String) {
        line = EmailChangeLine.Refused(code, message)
        step = EmailChangeStep.ENTER_EMAIL
    }

    private fun finish(update: () -> Unit) {
        busy = false
        update()
        changed()
    }

    // a call whose failure changed nothing
    private fun failedLine(errorKind: String): EmailChangeLine = when (errorKind) {
        Sdk.ApiErrorKindNotSent -> EmailChangeLine.SignInRequired
        Sdk.ApiErrorKindRetryShortly -> EmailChangeLine.Busy
        else -> EmailChangeLine.SomethingWentWrong
    }

    // a step that didn't happen holds the next for as long as its failure asks
    private fun hold(outcome: String, errorKind: String, retryAfterMillis: Long) {
        val failure = if (outcome == Sdk.RecheckOutcomeDone) null else ApiFailure.ofKind(errorKind, retryAfterMillis)
        holdUntilMillis = apiFailureHoldMillis(failure).takeIf { 0 < it }?.let { nowMillis() + it }
    }

    private fun codesStep(currentEmail: String, newEmail: String) {
        currentEmailSent = currentEmail
        newEmailSent = newEmail
        needsCurrentCode = true
        needsNewCode = true
        codesGeneration += 1
        step = EmailChangeStep.ENTER_CODES
    }

    private fun done(email: String, signedOut: Boolean) {
        changedEmail = email
        othersSignedOut = signedOut
        step = EmailChangeStep.DONE
        onEmailChanged()
    }

    private fun changed() {
        onChanged()
    }
}

/**
 * The app's email change flow (MainApplication.emailChangeFlows), so the
 * sheet's request goes on when the sheet closes, and its late answer still
 * applies (owner decision 8): the next open shows the step the answer left,
 * such as the codes the server sent, rather than a new request that would
 * void them. A flow with no request out goes with its sheet. Main thread.
 */
class EmailChangeFlowHolder(private val newFlow: () -> EmailChangeFlow) {
    private var kept: EmailChangeFlow? = null

    /** The sheet opens: the flow a closed sheet left running, or a new one. */
    fun open(): EmailChangeFlow = kept ?: newFlow().also { kept = it }

    /** The sheet closed: a flow with a request out stays for its answer and the next open. */
    fun closed() {
        if (kept?.busy != true) {
            kept = null
        }
    }

    /** A sign-out: nothing of the last account's change stays. */
    fun reset() {
        kept = null
    }
}
