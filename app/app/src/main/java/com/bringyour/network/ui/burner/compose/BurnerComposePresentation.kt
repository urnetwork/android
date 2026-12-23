package com.bringyour.network.ui.burner.compose

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarStateWords
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.burner.BurnerBanner
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerMessage
import com.bringyour.network.ui.burner.burnerNotMine

/*
 * Writing a message, and what became of it, as data: what the screens show
 * for the host's state, what the person wrote and what the sdk answered.
 * Plain functions, so the JVM tests cover every state; BurnerComposeScreenModel
 * and BurnerSendsModel hold the facts and the screens draw the result. What
 * the sdk did not say is left out, never shown as sent or as failed.
 */

/** What the screen was opened for. */
internal sealed interface BurnerComposePlace {
    // a new message, from an inbox's address or "" for none
    data class New(val from: String) : BurnerComposePlace

    // an answer to a message, by its id
    data class Reply(val messageId: String) : BurnerComposePlace

    // a message sent on, by its id
    data class Forward(val messageId: String) : BurnerComposePlace

    // a message the Outbox holds, by its id there
    data class Kept(val sendId: String) : BurnerComposePlace
}

/** What the screen knows. */
internal data class BurnerComposeFacts(
    val host: SidecarHostState,
    // a controller is open, so the message can be checked and sent
    val open: Boolean,
    // the sidecar says whose it is. A message of nobody's is neither sent nor kept
    val owned: Boolean,
    // the sdk has no mail yet, and the screen still waits for it
    val waitsForMail: Boolean,
    val place: BurnerComposePlace,
    val kind: BurnerComposeKind,
    val book: BurnerBook?,
    val bookFailure: BurnerFailure?,
    // the message being answered or sent on, null before it was read
    val message: BurnerMessage?,
    val messageFailure: BurnerFailure?,
    // the form was filled in, so the person can write
    val started: Boolean,
    val form: BurnerComposeForm,
    // the person wrote something
    val written: Boolean,
    // more text came than one message holds, and was not taken
    val textFull: Boolean,
    val check: BurnerCheckState,
    // the message as the Outbox holds it, null for one it does not
    val send: BurnerSend?,
)

/** What the sdk says of the message being written. */
internal data class BurnerCheckState(
    // what it last answered, for the domains the message still goes to; null
    // before the first answer
    val domains: List<BurnerDomainCheck>? = null,
    // why the last check failed, null where it did not
    val failure: BurnerFailure? = null,
    val checking: Boolean = false,
)

/** What fills the screen. */
internal sealed interface BurnerComposeBody {
    // Burner cannot run where the host stands: the host's words for a person
    data class Host(val words: SidecarStateWords) : BurnerComposeBody

    data object Loading : BurnerComposeBody

    // this device's mail did not start; the sdk gives no reason
    data object NotReady : BurnerComposeBody

    // what the screen needs could not be read; the sdk's message
    data class Failed(val message: String) : BurnerComposeBody

    // the message being answered, or the one the Outbox held, is not here any more
    data object Gone : BurnerComposeBody

    // the person has no address to write from
    data object NoAddress : BurnerComposeBody

    // an answer from a category's address, which the sdk does not send yet (AN-71)
    data object Coming : BurnerComposeBody

    data class Form(val view: BurnerComposeView) : BurnerComposeBody

    data class Sent(val view: BurnerSentView) : BurnerComposeBody
}

/** The form. Never logged. */
internal data class BurnerComposeView(
    val form: BurnerComposeForm,
    // the addresses it can go out from
    val froms: List<String>,
    // it is being sent, or waits for an approval of these very words
    val locked: Boolean,
    // what was entered and is no address
    val badAddresses: List<String>,
    val tooMany: Boolean,
    // the most addresses one message names
    val recipientMaxCount: Int,
    val textFull: Boolean,
    // what the sdk says of it, in the order the domains were entered
    val lines: List<BurnerCheckLine>,
    // why it could not be checked, null where it could
    val checkFailure: BurnerCheckFailure?,
    // what the last try came to, null before the first
    val result: BurnerSendResult?,
    // an earlier try may have sent it
    val maybeSent: Boolean,
    val sending: Boolean,
    val canSend: Boolean,
    val canDiscard: Boolean,
    // the files of the message sent on do not go along
    val leavesFiles: Boolean,
) {
    override fun toString(): String = "BurnerComposeView"
}

/** §18.5's line for one domain, while the person writes. */
internal sealed interface BurnerCheckLine {
    val domain: String

    data class TooLarge(override val domain: String, val size: BurnerSize, val cap: BurnerSize) : BurnerCheckLine

    // it depends on what kind of mail server the domain has
    data class MaybeTooLarge(override val domain: String, val size: BurnerSize, val cap: BurnerSize) : BurnerCheckLine

    data class Slow(override val domain: String, val delay: BurnerDelay) : BurnerCheckLine
}

/** Why a message could not be checked. */
internal data class BurnerCheckFailure(
    // Send would refuse it alike
    val refused: Boolean,
    // the sdk's message
    val message: String,
)

/** What the last try to send came to. */
internal sealed interface BurnerSendResult {
    data object Waiting : BurnerSendResult

    data object AwaitingApproval : BurnerSendResult

    // the sdk's message
    data class Refused(val message: String) : BurnerSendResult
}

/** What became of a message that went out. Never logged. */
internal data class BurnerSentView(
    val state: BurnerOutboxState,
    val from: String,
    val recipients: List<String>,
    val subject: String,
    val outcomes: BurnerSentOutcomes,
) {
    override fun toString(): String = "BurnerSentView"
}

internal sealed interface BurnerSentOutcomes {
    data object Loading : BurnerSentOutcomes

    // it could not be read; the sdk's message
    data class Failed(val message: String) : BurnerSentOutcomes

    data class Rows(
        val domains: List<BurnerOutcomeRow>,
        // those inside the network, null for none
        val inside: BurnerInsideRow?,
    ) : BurnerSentOutcomes
}

/** What became of a message at one domain outside the network. */
internal data class BurnerOutcomeRow(
    val domain: String,
    val recipients: List<String>,
    val line: BurnerOutcomeLine,
    // it went where an active URnetwork edge could read it
    val readable: Boolean,
) {
    override fun toString(): String = "BurnerOutcomeRow"
}

/** §18.5's line for an outcome. */
internal sealed interface BurnerOutcomeLine {
    data object Sent : BurnerOutcomeLine

    data object Queued : BurnerOutcomeLine

    // the plan's daily limit that holds it, where one does
    data class Deferred(val retryAtMillis: Long, val limit: BurnerSendLimit? = null) : BurnerOutcomeLine

    data class TooLarge(val domain: String, val size: BurnerSize, val cap: BurnerSize) : BurnerOutcomeLine

    // the size or the most the domain takes is not known
    data class TooLargePlain(val domain: String) : BurnerOutcomeLine

    // the mail server's code, 0 where it gave none
    data class Refused(val domain: String, val code: Int) : BurnerOutcomeLine

    data class TlsRefused(val domain: String) : BurnerOutcomeLine

    data class Failed(val domain: String) : BurnerOutcomeLine

    data object Unknown : BurnerOutcomeLine
}

/** The people of the network a message went to. */
internal data class BurnerInsideRow(
    val recipients: List<String>,
    // the sdk took it for at least one of all its recipients. With one person
    // there is nobody else it can have been
    val delivered: Boolean,
) {
    override fun toString(): String = "BurnerInsideRow"
}

/** What fills the screen for [facts]. */
internal fun burnerComposeBody(facts: BurnerComposeFacts, settings: BurnerComposeSettings): BurnerComposeBody {
    val words = BurnerComposeBody.Host(sidecarStateWords(facts.host))
    if (!sidecarSurfaceShows(facts.host)) {
        return words
    }
    (facts.send?.stage as? BurnerSendStage.Sent)?.let { stage ->
        return BurnerComposeBody.Sent(burnerSentView(facts.send, stage))
    }
    if (facts.started) {
        return burnerForm(facts, settings)
    }
    // the form is not filled in yet: what it needs is still to come
    val failure = facts.messageFailure ?: facts.bookFailure
    return when {
        facts.messageFailure?.code == BurnerFailure.CODE_INVALID -> BurnerComposeBody.Gone
        !facts.open && facts.host != SidecarHostState.Online -> words
        !facts.open || facts.waitsForMail -> BurnerComposeBody.Loading
        // the message comes first: from a category there is nothing to write
        facts.message != null && burnerComingReply(facts) -> BurnerComposeBody.Coming
        facts.place is BurnerComposePlace.Kept && facts.send == null -> BurnerComposeBody.Gone
        failure == null -> BurnerComposeBody.Loading
        failure.code == BurnerFailure.CODE_NO_MAIL -> BurnerComposeBody.NotReady
        else -> BurnerComposeBody.Failed(failure.message)
    }
}

/**
 * Whether the answer would go out from a category's address. The core sends
 * one by a call of its own, so it carries none of this device's headers
 * (§15.9), and the sdk has no such call yet (AN-71). From any other address
 * it would tell the sender who the person is.
 */
internal fun burnerComingReply(facts: BurnerComposeFacts): Boolean =
    facts.kind == BurnerComposeKind.REPLY && facts.message?.mail?.burnerLabel.orEmpty().isNotEmpty()

// the form, or why there is nobody to write as
private fun burnerForm(facts: BurnerComposeFacts, settings: BurnerComposeSettings): BurnerComposeBody {
    val book = facts.book
    val froms = book?.let { burnerFroms(it) }.orEmpty()
    if (book != null && facts.form.from.isEmpty() && froms.isEmpty() && !facts.written) {
        val notMine = burnerNotMine(book) ?: return BurnerComposeBody.NoAddress
        return BurnerComposeBody.Failed(notMine.message)
    }
    return BurnerComposeBody.Form(burnerComposeView(facts, froms, settings))
}

internal fun burnerComposeView(
    facts: BurnerComposeFacts,
    froms: List<String>,
    settings: BurnerComposeSettings,
): BurnerComposeView {
    val form = facts.form
    val stage = facts.send?.stage
    val sending = stage == BurnerSendStage.Sending
    val completing = stage == BurnerSendStage.AwaitingApproval
    val locked = sending || completing || stage == BurnerSendStage.Waiting
    val recipients = form.recipients
    // what is still being typed is not called wrong yet
    val entered = (form.to.entered + form.cc.entered + form.bcc.entered).distinct()
    return BurnerComposeView(
        form = form,
        // an answer's own address stands with the person's
        froms = (listOf(form.from).filter { it.isNotEmpty() && it !in froms } + froms),
        locked = locked,
        badAddresses = entered.filter { !burnerIsAddress(it, settings) },
        tooMany = settings.recipientMaxCount < recipients.size,
        recipientMaxCount = settings.recipientMaxCount,
        textFull = facts.textFull,
        lines = if (locked) listOf() else burnerCheckLines(facts.check.domains.orEmpty(), recipients),
        checkFailure = facts.check.failure?.takeIf { !locked && !facts.waitsForMail }?.let { burnerCheckFailure(it) },
        result = when (stage) {
            BurnerSendStage.Waiting -> BurnerSendResult.Waiting
            BurnerSendStage.AwaitingApproval -> BurnerSendResult.AwaitingApproval
            is BurnerSendStage.Refused -> BurnerSendResult.Refused(stage.message)
            BurnerSendStage.Draft, BurnerSendStage.Sending, is BurnerSendStage.Sent, null -> null
        },
        maybeSent = facts.send?.maybeSent == true && !sending,
        sending = sending,
        canSend = facts.open && facts.owned && !sending && !completing && burnerDraft(form, settings) != null,
        canDiscard = !sending && !completing && (facts.written || facts.send != null),
        leavesFiles = facts.kind == BurnerComposeKind.FORWARD && facts.message?.attachments.orEmpty().isNotEmpty(),
    )
}

/** The line above the form while something keeps the message from going. */
internal fun burnerComposeBanner(facts: BurnerComposeFacts, body: BurnerComposeBody): BurnerBanner? = when {
    body !is BurnerComposeBody.Form && body !is BurnerComposeBody.Sent -> null
    facts.host != SidecarHostState.Online -> BurnerBanner.Host(sidecarStateWords(facts.host))
    // there is no address to choose from until the book is read
    body is BurnerComposeBody.Form && facts.book == null && facts.bookFailure != null && !facts.waitsForMail ->
        BurnerBanner.Stale(facts.bookFailure.message)
    else -> null
}

/**
 * §18.5's lines for the domains [recipients] name: a message an older mail
 * server takes no part of, one it may not take, and one that takes a while.
 * None for anything else, or where a number its line needs is missing.
 */
internal fun burnerCheckLines(domains: List<BurnerDomainCheck>, recipients: List<String>): List<BurnerCheckLine> {
    val named = recipients.mapTo(mutableSetOf()) { burnerAddressDomain(it) }
    return domains.filter { it.domain.lowercase() in named }.mapNotNull { check ->
        val over = 0 < check.capByteCount && check.capByteCount < check.byteCount
        val size = burnerSize(check.byteCount, roundUp = true)
        val cap = burnerSize(check.capByteCount, roundUp = false)
        when (check.prediction) {
            BurnerPrediction.TOO_LARGE -> BurnerCheckLine.TooLarge(check.domain, size, cap).takeIf { over }
            BurnerPrediction.UNKNOWN -> BurnerCheckLine.MaybeTooLarge(check.domain, size, cap).takeIf { over }
            BurnerPrediction.OK ->
                if (check.mode == BurnerSendMode.DATA && 0 < check.delayMillis) {
                    BurnerCheckLine.Slow(check.domain, burnerDelay(check.delayMillis))
                } else {
                    null
                }
        }
    }
}

/** Why a check failed, in our words for what the person can do about it. */
internal fun burnerCheckFailure(failure: BurnerFailure): BurnerCheckFailure = BurnerCheckFailure(
    refused = when (failure.code) {
        // the core refuses the message itself, as Send would
        BurnerFailure.CODE_INVALID, CODE_REFUSED, BurnerFailure.CODE_NO_MAILBOX, BurnerFailure.CODE_NOT_CONSENTED -> true
        else -> false
    },
    message = failure.message,
)

// the sdk's code for a call the core refused
private const val CODE_REFUSED = "MAIL_REFUSED"

/** What became of a message that went out. */
internal fun burnerSentView(send: BurnerSend, stage: BurnerSendStage.Sent): BurnerSentView {
    val recipients = send.form.recipients
    return BurnerSentView(
        state = burnerOutboxState(send),
        from = send.form.from,
        recipients = recipients,
        subject = send.form.subject,
        outcomes = when (val outcomes = stage.outcomes) {
            BurnerOutcomes.Loading -> BurnerSentOutcomes.Loading
            is BurnerOutcomes.Failed -> BurnerSentOutcomes.Failed(outcomes.message)
            BurnerOutcomes.Inside -> BurnerSentOutcomes.Rows(
                domains = listOf(),
                inside = burnerInsideRow(recipients, alone = true),
            )
            is BurnerOutcomes.Read -> {
                val outside = outcomes.domains.mapTo(mutableSetOf()) { it.domain.lowercase() }
                BurnerSentOutcomes.Rows(
                    domains = outcomes.domains.map { burnerOutcomeRow(it, recipients) },
                    inside = burnerInsideRow(recipients.filter { burnerAddressDomain(it) !in outside }, alone = false),
                )
            }
        },
    )
}

private fun burnerInsideRow(recipients: List<String>, alone: Boolean): BurnerInsideRow? =
    if (recipients.isEmpty()) null else BurnerInsideRow(recipients, delivered = alone && recipients.size == 1)

internal fun burnerOutcomeRow(outcome: BurnerDomainOutcome, recipients: List<String>): BurnerOutcomeRow = BurnerOutcomeRow(
    domain = outcome.domain,
    recipients = recipients.filter { burnerAddressDomain(it) == outcome.domain.lowercase() },
    line = when (outcome.kind) {
        BurnerOutcomeKind.SENT -> BurnerOutcomeLine.Sent
        BurnerOutcomeKind.QUEUED -> BurnerOutcomeLine.Queued
        BurnerOutcomeKind.DEFERRED -> BurnerOutcomeLine.Deferred(outcome.retryAtMillis, outcome.limit)
        BurnerOutcomeKind.TOO_LARGE ->
            if (0 < outcome.capByteCount && outcome.capByteCount < outcome.byteCount) {
                BurnerOutcomeLine.TooLarge(
                    domain = outcome.domain,
                    size = burnerSize(outcome.byteCount, roundUp = true),
                    cap = burnerSize(outcome.capByteCount, roundUp = false),
                )
            } else {
                BurnerOutcomeLine.TooLargePlain(outcome.domain)
            }
        BurnerOutcomeKind.REFUSED -> BurnerOutcomeLine.Refused(outcome.domain, outcome.replyCode)
        BurnerOutcomeKind.TLS_REFUSED -> BurnerOutcomeLine.TlsRefused(outcome.domain)
        BurnerOutcomeKind.FAILED -> BurnerOutcomeLine.Failed(outcome.domain)
        BurnerOutcomeKind.UNKNOWN -> BurnerOutcomeLine.Unknown
    },
    readable = outcome.kind == BurnerOutcomeKind.SENT && outcome.readable,
)

/** Where a message in the Outbox stands, the one the person most needs to see first. */
internal enum class BurnerOutboxState {
    NOT_SENT,
    MAYBE_SENT,

    // it went, and at least one domain did not take it
    PROBLEM,
    WAITING,
    AWAITING_APPROVAL,
    DRAFT,
    SENDING,
    ON_WAY,
    SENT,
}

internal fun burnerOutboxState(send: BurnerSend): BurnerOutboxState = when (val stage = send.stage) {
    BurnerSendStage.Draft -> if (send.maybeSent) BurnerOutboxState.MAYBE_SENT else BurnerOutboxState.DRAFT
    BurnerSendStage.Sending -> BurnerOutboxState.SENDING
    BurnerSendStage.Waiting -> BurnerOutboxState.WAITING
    BurnerSendStage.AwaitingApproval -> BurnerOutboxState.AWAITING_APPROVAL
    is BurnerSendStage.Refused -> if (send.maybeSent) BurnerOutboxState.MAYBE_SENT else BurnerOutboxState.NOT_SENT
    is BurnerSendStage.Sent -> {
        val domains = (stage.outcomes as? BurnerOutcomes.Read)?.domains.orEmpty()
        when {
            domains.any { it.kind in BURNER_PROBLEMS } -> BurnerOutboxState.PROBLEM
            burnerOutcomesOpen(send) -> BurnerOutboxState.ON_WAY
            else -> BurnerOutboxState.SENT
        }
    }
}

private val BURNER_PROBLEMS = setOf(
    BurnerOutcomeKind.TOO_LARGE,
    BurnerOutcomeKind.REFUSED,
    BurnerOutcomeKind.TLS_REFUSED,
    BurnerOutcomeKind.FAILED,
)

/** One message in the Outbox. Never logged. */
internal data class BurnerOutboxRow(
    val id: String,
    val recipients: List<String>,
    val subject: String,
    val state: BurnerOutboxState,
) {
    override fun toString(): String = "BurnerOutboxRow"
}

internal fun burnerOutboxRows(ui: BurnerSendsUi): List<BurnerOutboxRow> = ui.sends.map { send ->
    BurnerOutboxRow(
        id = send.id,
        recipients = send.form.recipients,
        subject = send.form.subject,
        state = burnerOutboxState(send),
    )
}

/** The Outbox as the home names it: how many messages still need something, and the most pressing of it. */
internal data class BurnerOutboxLine(val count: Int, val state: BurnerOutboxState)

/** Null where nothing is left to do or to wait for. */
internal fun burnerOutboxLine(ui: BurnerSendsUi): BurnerOutboxLine? {
    val states = ui.sends.map { burnerOutboxState(it) }.filter { it != BurnerOutboxState.SENT }
    return states.minOrNull()?.let { BurnerOutboxLine(count = states.size, state = it) }
}
