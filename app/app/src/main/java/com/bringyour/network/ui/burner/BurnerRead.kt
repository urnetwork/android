package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.checkedSidecarReply
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The mail's answers as JSON, for what still reads them so: the autofill
 * service, the passkey sheet and the calendar links. Burner's own screens read
 * the sdk's controllers.
 */

/** A read's value, or why there is none. */
internal sealed interface BurnerRead<out T> {
    data class Ok<T>(val value: T) : BurnerRead<T>

    data class Failed(val failure: BurnerFailure) : BurnerRead<Nothing>
}

/** Why the sdk gave no value: its code where it gave one, and its words for a person as it wrote them. */
internal data class BurnerFailure(val code: String, val message: String) {
    companion object {
        // the app's own: this Sidecar has no mail yet (GetMail is nil)
        const val CODE_NO_MAIL = "no_mail"
    }
}

/** One one-time code. Never logged, and never kept past the screen. */
internal data class BurnerCode(
    val code: String,
    // the login's own code, which the sdk makes again as each one ends
    val fromLogin: Boolean,
    // the login, "" for a message's code
    val entryId: String,
    val address: String,
    // when it was made or received, and when it ends; 0 for unknown
    val timeMillis: Long,
    val expiresMillis: Long,
) {
    // kept out of a crash report's text
    override fun toString(): String = "BurnerCode"
}

/** Runs a block later. [cancel] drops one that has not run. */
internal fun interface BurnerTimer {
    fun cancel()
}

internal typealias BurnerSchedule = (delayMillis: Long, block: () -> Unit) -> BurnerTimer

/** A block run later in [scope], dropped with it. */
internal fun burnerSchedule(scope: CoroutineScope): BurnerSchedule = { delayMillis, block ->
    val job = scope.launch {
        delay(delayMillis)
        block()
    }
    BurnerTimer { job.cancel() }
}

/** The sdk's mail answers as JSON text. Text that is not the answer it should be is a failed read, never an empty one. */
internal object BurnerJson {
    // a refusal is {"ok": false, "code", "message"}, told apart before the rest is read
    internal fun <T> answer(json: String, decode: () -> T): BurnerRead<T> = try {
        when (val answer = SidecarAnswers.ofJson(checkedSidecarReply(json))) {
            is SidecarAnswer.Done -> BurnerRead.Ok(decode())
            is SidecarAnswer.Refused -> BurnerRead.Failed(BurnerFailure(answer.code, answer.message))
            // a read that waits on people is none the sdk documents
            else -> malformed
        }
    } catch (_: Exception) {
        // the decoder's own words can quote the text it read, which holds the
        // person's addresses and codes: none of it is kept
        malformed
    }

    private val malformed = BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, ""))
}

/**
 * A sender's text on one line, without the marks that turn the text after
 * them around: a name that reads backwards could pass for another.
 */
internal fun burnerLine(text: String): String =
    text.filterNot { it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
        .map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()
