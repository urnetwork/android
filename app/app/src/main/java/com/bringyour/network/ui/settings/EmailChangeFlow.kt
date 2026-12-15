package com.bringyour.network.ui.settings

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
 * only once both codes are confirmed. `onChanged` runs once the change
 * completed, so the network user is read again; the sheet stays on its done
 * step. Closing the sheet while its codes wait cancels the change.
 *
 * Not thread safe: driven from the main thread.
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

    /** Milliseconds until a request may go again, null when it may now. */
    fun holdWaitMillis(): Long? = null

    /** A line the sheet decided itself, such as an address the sdk's check refused. */
    fun showLine(shown: EmailChangeLine?) {
        line = shown
        changed()
    }

    /** Send codes, for [address], which the sheet already checked. */
    fun send(address: String) {
        if (busy) {
            return
        }
        line = null
        busy = true
        changed()
        session.send(address) { answer ->
            busy = false
            if (answer.errorKind.isNotEmpty()) {
                line = EmailChangeLine.SomethingWentWrong
            } else if (answer.refusalCode != null) {
                line = EmailChangeLine.Refused(answer.refusalCode, answer.refusalMessage)
            } else {
                codesStep(answer.currentEmail, answer.newEmail)
            }
            changed()
        }
    }

    /** Confirm, with the codes the fields hold. */
    fun confirm(currentCode: String, newCode: String) {
        if (busy || !codesEntered(currentCode, newCode)) {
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
            busy = false
            confirmed(answer)
            changed()
        }
    }

    /** Both needed codes are entered. */
    fun codesEntered(currentCode: String, newCode: String): Boolean =
        (needsCurrentCode || needsNewCode) &&
            (!needsCurrentCode || currentCode.isNotBlank()) &&
            (!needsNewCode || newCode.isNotBlank())

    /** The sheet closes: a change whose codes wait is cancelled, so they stop working. */
    fun close() {
        if (step == EmailChangeStep.ENTER_CODES) {
            session.cancel()
        }
    }

    private fun confirmed(answer: EmailChangeConfirmAnswer) {
        if (answer.errorKind.isNotEmpty()) {
            line = EmailChangeLine.SomethingWentWrong
            return
        }
        val refusal = answer.refusalCode
        if (refusal != null && answer.endsRequest) {
            // the request ended (expired, too many wrong codes, or the new
            // address was taken meanwhile): start again from the new address
            line = EmailChangeLine.Refused(refusal, answer.refusalMessage)
            step = EmailChangeStep.ENTER_EMAIL
            return
        }
        if (answer.complete) {
            done(answer.email, answer.otherSessionsSignedOut)
            return
        }
        // a right code confirmed its side, which stays done; a wrong one keeps its field
        needsCurrentCode = needsCurrentCode && answer.needsCurrentCode
        needsNewCode = needsNewCode && answer.needsNewCode
        if (refusal != null) {
            line = EmailChangeLine.Refused(refusal, answer.refusalMessage)
        }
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
