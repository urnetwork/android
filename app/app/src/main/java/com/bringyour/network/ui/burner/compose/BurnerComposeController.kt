package com.bringyour.network.ui.burner.compose

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerMessage
import com.bringyour.network.ui.burner.BurnerPendingApproval
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSource

/**
 * What writing a message asks of one open Sidecar: its Mail's Book() for the
 * addresses to write from, its Inbox() for the message being answered, and
 * CheckSend (the sdk's sidecar_mail_book.go, sidecar_mail_inbox.go and
 * sidecar_mail_send.go). Every call returns at once and answers once, on any
 * thread. Nothing here sends.
 *
 * Nothing here names a `com.bringyour.sdk` type, so a JVM test drives the
 * screen over a fake.
 */
internal interface BurnerComposeController : BurnerSource {
    // the person's addresses and groups
    fun book(answer: (BurnerRead<BurnerBook>) -> Unit)

    // the message being answered or sent on
    fun read(id: String, answer: (BurnerRead<BurnerMessage>) -> Unit)

    // what sending it would meet at each domain outside the network. It
    // sends nothing, and refuses what Send would refuse
    fun check(draft: BurnerDraft, answer: (BurnerRead<List<BurnerDomainCheck>>) -> Unit)
}

/**
 * What the messages on their way ask of one open Sidecar: its Mail's Send and
 * GetSendResult (the sdk's sidecar_mail.go and sidecar_mail_send.go).
 */
internal interface BurnerSendsController : BurnerSource {
    // sends it: the person's act. Done carries the id its outcomes are read
    // by. Where a person has to approve it first, nothing was sent, and the
    // very same draft asked again after the approval goes out
    fun send(draft: BurnerDraft, answer: (SidecarAnswer) -> Unit)

    // Legacy hosts answer once with their usual second-press result.
    fun send(draft: BurnerDraft, pending: (BurnerPendingApproval) -> Unit, answer: (SidecarAnswer) -> Unit) =
        send(draft, answer)

    // what became of a send, at each domain outside the network
    fun result(sendId: String, answer: (BurnerRead<List<BurnerDomainOutcome>>) -> Unit)
}

/** A message as the sdk's SidecarDraft takes it. Never logged: kept out of a crash report's text too. */
internal data class BurnerDraft(
    val from: String,
    val to: List<String>,
    val cc: List<String>,
    val bcc: List<String>,
    val subject: String,
    val text: String,
) {
    val recipients: List<String> get() = to + cc + bcc

    override fun toString(): String = "BurnerDraft"
}

/** How a domain's mail server takes mail. */
internal enum class BurnerSendMode(val word: String) {
    BDAT("bdat"),

    // an older kind, which takes a message only up to a size
    DATA("data"),
    UNKNOWN("unknown"),
}

/** What the check says of a domain. */
internal enum class BurnerPrediction(val word: String) {
    OK("ok"),
    TOO_LARGE("too_large"),

    // it depends on the domain's mail server, which is not known yet
    UNKNOWN("unknown"),
}

/** CheckSend, at one domain. */
internal data class BurnerDomainCheck(
    val domain: String,
    val mode: BurnerSendMode,
    // the message's size as it would go
    val byteCount: Long,
    // the largest an older mail server there takes from this person's
    // devices, 0 where none has said
    val capByteCount: Long,
    val prediction: BurnerPrediction,
    // how long sending takes, 0 where that is not known
    val delayMillis: Long,
) {
    override fun toString(): String = "BurnerDomainCheck"
}

/** What a plan's daily limit on mail counts (DESIGN.md §20.4's keys). */
internal enum class BurnerSendLimitKind(val key: String) {
    SENDS("smtp_connections_per_day"),
    RECIPIENTS("smtp_recipients_per_day"),
    BYTES("smtp_bytes_per_day"),
}

/** A daily limit the network has used up, and how much it allows. */
internal data class BurnerSendLimit(val kind: BurnerSendLimitKind, val count: Long)

/** A limit as the sdk names it: none for no limit, or one the app does not know. */
internal fun burnerSendLimit(key: String?, count: Long): BurnerSendLimit? =
    BurnerSendLimitKind.entries.firstOrNull { it.key == key && 0 < count }?.let { BurnerSendLimit(it, count) }

/** What became of a message at one domain. */
internal enum class BurnerOutcomeKind(val word: String) {
    // the domain's mail server took it
    SENT("sent"),

    // it waits for one of the person's computers
    QUEUED("queued"),

    // it is tried again later
    DEFERRED("deferred"),
    TOO_LARGE("too_large"),
    REFUSED("refused"),

    // the domain's mail server could not be authenticated
    TLS_REFUSED("tls_refused"),
    FAILED("failed"),

    // a word the app does not know: neither delivery nor failure
    UNKNOWN("unknown"),
}

/** GetSendResult, at one domain. */
internal data class BurnerDomainOutcome(
    val domain: String,
    val kind: BurnerOutcomeKind,
    // too_large: the message's size and the most the domain takes
    val byteCount: Long,
    val capByteCount: Long,
    // deferred: when it is tried again
    val retryAtMillis: Long,
    // refused: the mail server's code, 0 where it gave none
    val replyCode: Int,
    // sent: it went where an active URnetwork edge could read it (I-11)
    val readable: Boolean,
    // deferred: the daily limit of the network's plan that holds it until the next day
    val limit: BurnerSendLimit? = null,
) {
    override fun toString(): String = "BurnerDomainOutcome"
}

/** A mode as the sdk names it. A word the app does not know is unknown. */
internal fun burnerSendMode(word: String?): BurnerSendMode =
    BurnerSendMode.entries.firstOrNull { it.word == word } ?: BurnerSendMode.UNKNOWN

/** A prediction as the sdk names it. A word the app does not know promises nothing. */
internal fun burnerPrediction(word: String?): BurnerPrediction =
    BurnerPrediction.entries.firstOrNull { it.word == word } ?: BurnerPrediction.UNKNOWN

/** An outcome as the sdk names it. A word the app does not know is neither sent nor failed. */
internal fun burnerOutcomeKind(word: String?): BurnerOutcomeKind =
    BurnerOutcomeKind.entries.firstOrNull { it.word == word } ?: BurnerOutcomeKind.UNKNOWN
