package com.bringyour.network.ui.burner

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import java.text.Normalizer
import java.util.Locale

/** What the sdk says of the name being typed. */
internal sealed interface BurnerCheck {
    // nothing typed, or nothing asked yet
    data object None : BurnerCheck

    data object Checking : BurnerCheck

    data object Available : BurnerCheck

    // it cannot be made, and why in our words
    data class Refused(@StringRes val lineId: Int) : BurnerCheck

    // it could not be checked; the sdk's message
    data class Failed(val message: String) : BurnerCheck
}

/** What the last try to create came to, where it did not simply work. */
internal sealed interface BurnerCreateResult {
    // another device has to approve it: nothing was made yet
    data object Waiting : BurnerCreateResult

    // The exact personal name will be created on approval without a second press.
    data object AwaitingApproval : BurnerCreateResult

    // refused: our words, and the sdk's where the code is one we have none for
    data class Refused(@StringRes val lineId: Int, val message: String) : BurnerCreateResult

    // an answer the app cannot read: the address may have been made
    data object Unreadable : BurnerCreateResult
}

/** A form that makes an address, as the person sees it. */
internal data class BurnerAddressForm(
    // the name before the @
    val text: String = "",
    // "@<net>.<root>", "" while it is not known
    val suffix: String = "",
    val check: BurnerCheck = BurnerCheck.None,
    val creating: Boolean = false,
    val result: BurnerCreateResult? = null,
) {
    // the button works: the name is free, or a try waits to be asked again
    val canCreate: Boolean
        get() = !creating && result != BurnerCreateResult.AwaitingApproval && check == BurnerCheck.Available
}

/** Runs a block later. [cancel] drops one that has not run. */
internal fun interface BurnerTimer {
    fun cancel()
}

internal typealias BurnerSchedule = (delayMillis: Long, block: () -> Unit) -> BurnerTimer

/**
 * The state machine of a form that makes an address: B2's Create your address
 * and B9's New inbox. Main-thread confined; its owner posts each answer.
 *
 * The sdk decides what may be made. The form folds the name to lower case,
 * since addresses have no capitals, and asks once the typing rests; an answer
 * for an earlier name is dropped. Create works only for the very name the sdk
 * said is free, and CreateAddress checks it again.
 *
 * An approval leaves the address to a second press of Create, for which the
 * form holds the name. It makes the address by itself only where the person
 * asked for that before they pressed (QD-2011); editing first withdraws it.
 */
internal class BurnerAddressFormModel(
    private val settings: BurnerHomeSettings,
    private val schedule: BurnerSchedule,
    // asks; false where nothing can be asked now
    private val check: (localPart: String, answer: (BurnerRead<BurnerAddressCheck>) -> Unit) -> Boolean,
    private val create: (
        localPart: String,
        // null where the person did not ask for the approval to make it
        pending: ((BurnerPendingApproval) -> Unit)?,
        answer: (SidecarAnswer) -> Unit,
    ) -> Boolean,
    // an answer came that may have made the address: the book is to be read
    private val onAnswered: (made: Boolean) -> Unit,
    private val onChanged: () -> Unit,
) {
    var form = BurnerAddressForm()
        private set

    // the person typed, so nothing is filled in for them any more
    var edited = false
        private set

    // counts each name: an answer for an earlier one is dropped
    private var names = 0L
    private var timer: BurnerTimer? = null

    // counts each try, and each reset: a try's answer is dropped after a reset
    private var tries = 0L
    private var pending: BurnerPendingApproval? = null

    /** The person typed. */
    fun edit(text: String) {
        // the name on its way is the form's until its answer
        if (form.creating) {
            return
        }
        val next = burnerNameText(text, settings)
        if (next != form.text && !withdraw()) return
        edited = true
        setText(next)
    }

    /** Fills a name in for the person, unless they typed or it is filled already. */
    fun suggest(text: String) {
        if (edited || form.text.isNotEmpty() || text.isEmpty()) {
            return
        }
        setText(text)
    }

    /** "@<net>.<root>" once it is known. */
    fun setSuffix(suffix: String) {
        if (suffix.isNotEmpty() && suffix != form.suffix) {
            form = form.copy(suffix = suffix)
            onChanged()
        }
    }

    /** Asks about the name again: the controller opened, or the last check failed. */
    fun checkAgain() {
        if (form.text.isNotEmpty() && form.check != BurnerCheck.Available && !form.creating) {
            startCheck(0)
        }
    }

    /**
     * Create, and Try again while it waits for an approval. The approval
     * makes the address only with [finishOnApproval], the person's own choice.
     */
    fun create(finishOnApproval: Boolean = false) {
        if (!form.canCreate) {
            return
        }
        val name = form.text
        tries += 1
        val asked = tries
        form = form.copy(creating = true, result = null)
        val waiting: (BurnerPendingApproval) -> Unit = { wait ->
            if (asked != tries) {
                wait.withdraw()
            } else if (pending == null) {
                pending = wait
                form = form.copy(creating = false, result = BurnerCreateResult.AwaitingApproval)
                onChanged()
            }
        }
        val started = create(name, waiting.takeIf { finishOnApproval }) { answer ->
            if (asked == tries) {
                tries += 1
                pending = null
                onAnswer(name, answer)
            }
        }
        if (!started) {
            form = form.copy(creating = false)
        }
        onChanged()
    }

    /** The book was read after a create that worked: the form starts over. */
    fun settle() {
        if (made) {
            reset()
        }
    }

    // A claim has won the race when withdrawal fails. Its result still belongs to this name.
    private fun withdraw(): Boolean {
        val wait = pending ?: return true
        if (!wait.withdraw()) return false
        tries += 1
        pending = null
        return true
    }

    /** A pending name can be reset only before the core claims it. */
    fun reset() {
        if (withdraw()) start(BurnerAddressForm(suffix = form.suffix))
    }

    /** A change of owner drops the name and its handle even if it is already committed. */
    fun forget() {
        pending?.withdraw()
        pending = null
        start(BurnerAddressForm())
    }

    // the address was made and the book does not list it yet
    private var made = false

    private fun start(empty: BurnerAddressForm) {
        timer?.cancel()
        timer = null
        names += 1
        tries += 1
        made = false
        edited = false
        form = empty
        onChanged()
    }

    private fun setText(text: String) {
        if (text == form.text) {
            return
        }
        names += 1
        form = form.copy(text = text, check = BurnerCheck.None, result = null)
        startCheck(settings.checkDelayMillis)
        onChanged()
    }

    private fun startCheck(delayMillis: Long) {
        timer?.cancel()
        timer = null
        if (form.text.isEmpty()) {
            return
        }
        names += 1
        val asked = names
        form = form.copy(check = BurnerCheck.Checking)
        if (delayMillis <= 0) {
            ask(asked)
        } else {
            timer = schedule(delayMillis) {
                if (asked == names) {
                    timer = null
                    ask(asked)
                }
            }
        }
        onChanged()
    }

    private fun ask(asked: Long) {
        val started = check(form.text) { answer ->
            if (asked == names) {
                onCheck(answer)
            }
        }
        if (!started && asked == names) {
            // nothing to ask now: the next open asks
            form = form.copy(check = BurnerCheck.None)
            onChanged()
        }
    }

    private fun onCheck(answer: BurnerRead<BurnerAddressCheck>) {
        form = when (answer) {
            is BurnerRead.Ok -> form.copy(
                suffix = burnerSuffixOf(answer.value.address).ifEmpty { form.suffix },
                check = burnerCheckOf(answer.value),
            )
            is BurnerRead.Failed -> form.copy(check = BurnerCheck.Failed(answer.failure.message))
        }
        onChanged()
    }

    private fun onAnswer(name: String, answer: SidecarAnswer) {
        when (answer) {
            is SidecarAnswer.Done -> {
                // the form stays as it is until the book lists the address
                made = true
                form = form.copy(creating = true, result = null)
            }
            is SidecarAnswer.ApprovalPending, is SidecarAnswer.CosignsPending ->
                form = form.copy(creating = false, result = BurnerCreateResult.Waiting)
            is SidecarAnswer.Refused -> {
                val taken = answer.code == BurnerFailure.CODE_TAKEN
                form = form.copy(
                    creating = false,
                    result = burnerCreateRefusal(answer),
                    check = if (taken) BurnerCheck.Refused(R.string.burner_check_taken) else form.check,
                )
            }
        }
        onChanged()
        onAnswered(answer is SidecarAnswer.Done)
    }
}

/** The line for what the sdk says of a name. */
internal fun burnerCheckOf(check: BurnerAddressCheck): BurnerCheck = when {
    check.available -> BurnerCheck.Available
    check.reason == BurnerAddressCheck.REASON_TAKEN -> BurnerCheck.Refused(R.string.burner_check_taken)
    check.reason == BurnerAddressCheck.REASON_RESERVED -> BurnerCheck.Refused(R.string.burner_check_reserved)
    check.reason == BurnerAddressCheck.REASON_INVALID -> BurnerCheck.Refused(R.string.burner_check_invalid)
    // a reason the app does not know is still a no
    else -> BurnerCheck.Refused(R.string.burner_check_not_available)
}

/** The words for a refusal of CreateAddress. */
internal fun burnerCreateRefusal(answer: SidecarAnswer.Refused): BurnerCreateResult = when (answer.code) {
    SidecarAnswers.CODE_MALFORMED_ANSWER -> BurnerCreateResult.Unreadable
    // the check's own line says it
    BurnerFailure.CODE_TAKEN -> BurnerCreateResult.Refused(R.string.burner_create_refused, "")
    BurnerFailure.CODE_INVALID -> BurnerCreateResult.Refused(R.string.burner_check_invalid, "")
    BurnerFailure.CODE_NO_MAILBOX -> BurnerCreateResult.Refused(R.string.burner_create_no_mailbox, "")
    BurnerFailure.CODE_UNAVAILABLE -> BurnerCreateResult.Refused(R.string.burner_unavailable, answer.message)
    else -> BurnerCreateResult.Refused(R.string.burner_create_refused, answer.message)
}

/** "@<net>.<root>" of an address, "" for text that is none. */
internal fun burnerSuffixOf(address: String): String {
    val at = address.lastIndexOf('@')
    return if (at <= 0 || at == address.length - 1) "" else address.substring(at)
}

/** What the person typed as a name may be written: no capitals and no spaces. The sdk judges the rest. */
internal fun burnerNameText(text: String, settings: BurnerHomeSettings): String =
    text.filterNot { it.isWhitespace() }.lowercase(Locale.ROOT).take(settings.localPartMaxCharCount)

/**
 * A name to fill in from the person's profile name, "" where it gives none:
 * accents dropped, other characters as dots. Only a suggestion, which the sdk
 * checks like any typed name.
 */
internal fun burnerSuggestedName(profileName: String, settings: BurnerHomeSettings): String {
    val name = profileName.trim().substringBefore('@')
    val plain = Normalizer.normalize(name, Normalizer.Form.NFKD)
        .replace(combiningMarks, "")
        .replace(apostrophes, "")
        .lowercase(Locale.ROOT)
    return plain
        .replace(otherCharacters, ".")
        .replace(repeatedDots, ".")
        .trim('.', '_', '-')
        .take(settings.localPartMaxCharCount)
        .trimEnd('.', '_', '-')
}

private val combiningMarks = Regex("\\p{M}+")
private val apostrophes = Regex("['’]")
private val otherCharacters = Regex("[^a-z0-9._-]+")
private val repeatedDots = Regex("\\.{2,}")
