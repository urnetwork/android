package com.bringyour.network.ui.burner.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHostEvent
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerPendingApproval
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSchedule
import com.bringyour.network.ui.burner.BurnerSession
import com.bringyour.network.ui.burner.BurnerSessionScreen

/** One message the person wrote here. Never logged. */
internal data class BurnerSend(
    val id: String,
    val kind: BurnerComposeKind,
    val form: BurnerComposeForm,
    val stage: BurnerSendStage,
    // the domains outside the network, as the sdk last checked this very
    // message; null where it did not
    val outside: Set<String>? = null,
    // an earlier try may have sent it: the person is told to look before they
    // send it again
    val maybeSent: Boolean = false,
) {
    override fun toString(): String = "BurnerSend"
}

/** Where a message stands. */
internal sealed interface BurnerSendStage {
    // written, and not sent
    data object Draft : BurnerSendStage

    data object Sending : BurnerSendStage

    // a person has to approve it on another device: nothing was sent
    data object Waiting : BurnerSendStage

    // The SDK holds the exact message until the person decides or withdraws.
    data object AwaitingApproval : BurnerSendStage

    // it did not go, or the sdk cannot say whether it did; the sdk's message
    data class Refused(val message: String) : BurnerSendStage

    // it went out of this screen: what became of it at each domain
    data class Sent(val sendId: String, val outcomes: BurnerOutcomes) : BurnerSendStage
}

/** What became of a message that went out. */
internal sealed interface BurnerOutcomes {
    data object Loading : BurnerOutcomes

    data class Read(val domains: List<BurnerDomainOutcome>) : BurnerOutcomes

    // it left nothing to follow: all of it stayed inside the network
    data object Inside : BurnerOutcomes

    // it could not be read; the sdk's message
    data class Failed(val message: String) : BurnerOutcomes
}

/** The messages, as the screens see them: the newest first. */
internal data class BurnerSendsUi(val sends: List<BurnerSend> = listOf())

/** A screen that shows one of the messages. Called on the main thread. */
internal fun interface BurnerSendsWatcher {
    fun onSends()
}

/**
 * What the person wrote and sent: drafts, messages on their way, those that
 * wait for a person's approval, those that did not go, and what became of the
 * rest. One for the app, since a message outlives the screen it was written
 * on. Main-thread confined; BurnerSends binds it to the host, its events and
 * the open Sidecar.
 *
 * Each send is asked once. An explicit local wait completes on approval,
 * and must be withdrawn before editing. Older hosts ask for another press.
 * A message whose outcome is unknown keeps its warning.
 *
 * What became of a message is read as it is sent, as the sdk's mail_send
 * event names it, and as the Sidecar opens again, since a background hears no
 * event.
 *
 * All of it is held in memory alone: the sdk keeps no drafts (AN-74).
 * Another person's sidecar or a sign-out drops everything here. A background
 * keeps it, and a send under way still says what became of it.
 */
internal class BurnerSendsModel<S : Any>(
    openController: (sidecar: S) -> BurnerSendsController,
    post: (() -> Unit) -> Unit,
    schedule: BurnerSchedule,
    private val newId: () -> String,
    private val settings: BurnerComposeSettings,
) {
    var ui by mutableStateOf(BurnerSendsUi())
        private set

    // the address last written from while the app is open, "" for none
    var lastFrom = ""
        private set

    private val session: BurnerSession<S, BurnerSendsController> = BurnerSession(
        openController = { sidecar, _ -> openController(sidecar) },
        post = post,
        schedule = schedule,
        settings = settings.mail.home.session,
        screen = object : BurnerSessionScreen {
            override fun refresh() = this@BurnerSendsModel.refresh()

            override fun pause() {
                // what is being read answers an earlier controller
                reading.clear()
                readAgain.clear()
            }

            override fun forget() = this@BurnerSendsModel.forget()

            override fun render() = Unit
        },
    )

    private val watchers = mutableListOf<BurnerSendsWatcher>()

    // Each press owns its own terminal reply, even when a later edit reuses the draft's id.
    private class Attempt(var waiting: BurnerPendingApproval? = null)

    private val attempts = mutableMapOf<String, Attempt>()

    // the messages whose outcomes are being read, and those to read once more after
    private val reading = mutableSetOf<String>()
    private val readAgain = mutableSetOf<String>()

    fun setHost(next: SidecarHostState) = session.setHost(next)

    fun setSidecar(next: S?) = session.setSidecar(next)

    /** One of the sdk's events: mail_send says that what became of a message changed. */
    fun onEvent(event: SidecarHostEvent) {
        if (event.kind != KIND_MAIL_SEND) {
            return
        }
        val sendId = event.fields[SidecarHostEvent.FIELD_SEND_ID] ?: return
        ui.sends.filter { (it.stage as? BurnerSendStage.Sent)?.sendId.equals(sendId, ignoreCase = true) }
            .forEach { readOutcomes(it.id) }
    }

    /** Tells [watcher] of every change until [unwatch]. */
    fun watch(watcher: BurnerSendsWatcher) {
        watchers.add(watcher)
    }

    fun unwatch(watcher: BurnerSendsWatcher) {
        watchers.remove(watcher)
    }

    fun find(id: String): BurnerSend? = ui.sends.firstOrNull { it.id == id }

    /**
     * Sends [draft], what [form] comes to, for the person [owner]. [id] is
     * the message it is, "" for a new one. Answers its id, "" where the
     * person is another by now. Where a person has to approve it, they press
     * Send again after; the approval sends it only with [finishOnApproval],
     * their own choice for this very message (QD-2011).
     */
    fun send(
        owner: String,
        id: String,
        kind: BurnerComposeKind,
        form: BurnerComposeForm,
        draft: BurnerDraft,
        outside: Set<String>?,
        finishOnApproval: Boolean = false,
    ): String {
        if (!holds(owner)) {
            return ""
        }
        val held = find(id)
        if (held != null && (held.id in attempts || held.stage == BurnerSendStage.Sending || held.stage is BurnerSendStage.Sent)) {
            return held.id
        }
        val send = BurnerSend(
            id = held?.id ?: newId(),
            kind = kind,
            form = form,
            stage = BurnerSendStage.Sending,
            // the very same message was checked before
            outside = outside ?: held?.outside?.takeIf { held.form == form },
            maybeSent = held?.maybeSent == true,
        )
        lastFrom = draft.from
        val attempt = Attempt()
        attempts[send.id] = attempt
        put(send)
        val asked = session.mailAction(
            { opened, pending, answer ->
                if (finishOnApproval) opened.send(draft, pending, answer) else opened.send(draft, answer)
            },
            { pending ->
                if (attempts[send.id] !== attempt) {
                    pending.withdraw()
                } else if (attempt.waiting == null) {
                    attempt.waiting = pending
                    put(send.copy(stage = BurnerSendStage.AwaitingApproval))
                }
            },
            { answer -> end(send.id, attempt, answer) },
        )
        if (!asked) {
            end(send.id, attempt, SidecarAnswer.Refused(code = BurnerFailure.CODE_NO_MAIL, message = ""))
        }
        return send.id
    }

    /**
     * Keeps what the person wrote and did not send. [id] is the message it
     * is, "" for a new one. One that is on its way, or waits for an approval
     * of the very words it has, stays as it is.
     */
    fun keep(owner: String, id: String, kind: BurnerComposeKind, form: BurnerComposeForm) {
        if (!holds(owner)) {
            return
        }
        val held = find(id)
        when (held?.stage) {
            null -> put(BurnerSend(newId(), kind, form, BurnerSendStage.Draft))
            BurnerSendStage.Draft, is BurnerSendStage.Refused -> if (held.form != form) {
                put(held.copy(form = form, stage = BurnerSendStage.Draft, outside = null))
            }
            BurnerSendStage.Sending, BurnerSendStage.Waiting, BurnerSendStage.AwaitingApproval, is BurnerSendStage.Sent -> Unit
        }
    }

    /** The person changes a message that waits for an approval: what they asked for is another message's now. */
    fun edit(id: String) {
        val held = find(id) ?: return
        if (held.stage == BurnerSendStage.AwaitingApproval && !withdraw(id)) return
        if (held.stage == BurnerSendStage.Waiting || held.stage == BurnerSendStage.AwaitingApproval) {
            put(held.copy(stage = BurnerSendStage.Draft, outside = null))
        }
    }

    // A claimed use must finish before the person can replace its message.
    private fun withdraw(id: String): Boolean {
        if (attempts[id]?.waiting?.withdraw() != true) return false
        attempts.remove(id)
        return true
    }

    /** The person throws a message away, or is done with one that went. One on its way is not taken back. */
    fun discard(id: String) {
        val held = find(id) ?: return
        if (held.stage == BurnerSendStage.AwaitingApproval && !withdraw(id)) return
        if (held.stage != BurnerSendStage.Sending) {
            change(ui.sends.filter { it.id != id })
        }
    }

    /** Reads what became of a message again. */
    fun refreshOutcomes(id: String) = readOutcomes(id)

    private fun holds(owner: String): Boolean = owner.isNotEmpty() && owner == session.owner

    private fun put(send: BurnerSend) {
        val index = ui.sends.indexOfFirst { it.id == send.id }
        val next = if (index < 0) {
            listOf(send) + ui.sends
        } else {
            ui.sends.toMutableList().also { it[index] = send }
        }
        // what went is kept for a while; what did not go is the person's
        val sent = next.filter { it.stage is BurnerSendStage.Sent }
        val old = sent.drop(settings.sentMaxCount).mapTo(mutableSetOf()) { it.id }
        change(next.filter { it.id !in old })
    }

    private fun change(next: List<BurnerSend>) {
        if (next == ui.sends) {
            return
        }
        ui = BurnerSendsUi(next)
        watchers.toList().forEach { it.onSends() }
    }

    private fun end(id: String, attempt: Attempt, answer: SidecarAnswer) {
        if (attempts[id] !== attempt) return
        attempts.remove(id)
        val held = find(id) ?: return
        when (answer) {
            is SidecarAnswer.Done -> {
                put(held.copy(stage = BurnerSendStage.Sent(answer.value, BurnerOutcomes.Loading)))
                readOutcomes(id)
            }
            is SidecarAnswer.ApprovalPending, is SidecarAnswer.CosignsPending ->
                put(held.copy(stage = BurnerSendStage.Waiting))
            is SidecarAnswer.Refused -> put(
                held.copy(
                    // a message the app could not read is none of the sdk's
                    stage = BurnerSendStage.Refused(
                        if (answer.code == SidecarAnswers.CODE_MALFORMED_ANSWER) "" else answer.message,
                    ),
                    maybeSent = held.maybeSent || burnerMayHaveSent(answer),
                ),
            )
        }
    }

    // each message that went and may still change
    private fun refresh() {
        ui.sends.filter { burnerOutcomesOpen(it) }.forEach { readOutcomes(it.id) }
    }

    private fun readOutcomes(id: String) {
        val sendId = (find(id)?.stage as? BurnerSendStage.Sent)?.sendId ?: return
        if (id in reading) {
            readAgain.add(id)
            return
        }
        reading.add(id)
        val asked = session.call<BurnerRead<List<BurnerDomainOutcome>>>(
            { opened, answer -> opened.result(sendId, answer) },
            { answer ->
                reading.remove(id)
                onOutcomes(id, answer)
                if (readAgain.remove(id)) {
                    readOutcomes(id)
                }
            },
        )
        if (!asked) {
            // the next open reads it
            reading.remove(id)
        }
    }

    private fun onOutcomes(id: String, answer: BurnerRead<List<BurnerDomainOutcome>>) {
        val held = find(id) ?: return
        val stage = held.stage as? BurnerSendStage.Sent ?: return
        put(held.copy(stage = stage.copy(outcomes = burnerOutcomes(answer, stage.outcomes, held.outside))))
    }

    private fun forget() {
        val pending = attempts.values.mapNotNull { it.waiting }
        attempts.clear()
        pending.forEach { it.withdraw() }
        reading.clear()
        readAgain.clear()
        lastFrom = ""
        change(listOf())
    }

    companion object {
        // the core's event that says what became of a send changed
        const val KIND_MAIL_SEND = "mail_send"
    }
}

// the refusals that come before anything is kept or sent: the app asked
// nothing, or the message or the mailbox is not one the core could send
private val BURNER_NOTHING_SENT = setOf(
    BurnerFailure.CODE_NO_MAIL,
    BurnerFailure.CODE_INVALID,
    BurnerFailure.CODE_NO_MAILBOX,
    BurnerFailure.CODE_NOT_CONSENTED,
)

/**
 * Whether a refused message may have gone all the same. The sdk has one code
 * for many refusals, among them one whose send may have happened, and a call
 * that ended early says the same as one that never began (AN-72). Only what
 * surely sent nothing reads as not sent.
 */
internal fun burnerMayHaveSent(answer: SidecarAnswer.Refused): Boolean = answer.code !in BURNER_NOTHING_SENT

/** What became of a message, once the sdk answered. A failed read keeps what was read before it. */
internal fun burnerOutcomes(
    answer: BurnerRead<List<BurnerDomainOutcome>>,
    held: BurnerOutcomes,
    outside: Set<String>?,
): BurnerOutcomes = when (answer) {
    is BurnerRead.Ok -> if (answer.value.isEmpty()) BurnerOutcomes.Inside else BurnerOutcomes.Read(answer.value)
    is BurnerRead.Failed -> when {
        // the sdk knows no such send: none of it left the network, unless the
        // check named a domain outside it
        answer.failure.code == BurnerFailure.CODE_INVALID && outside.isNullOrEmpty() -> BurnerOutcomes.Inside
        held is BurnerOutcomes.Read || held == BurnerOutcomes.Inside -> held
        else -> BurnerOutcomes.Failed(answer.failure.message)
    }
}

/** Whether what became of a message can still change. */
internal fun burnerOutcomesOpen(send: BurnerSend): Boolean {
    val outcomes = (send.stage as? BurnerSendStage.Sent)?.outcomes ?: return false
    return when (outcomes) {
        BurnerOutcomes.Loading, is BurnerOutcomes.Failed -> true
        BurnerOutcomes.Inside -> false
        is BurnerOutcomes.Read -> outcomes.domains.any {
            when (it.kind) {
                BurnerOutcomeKind.QUEUED, BurnerOutcomeKind.DEFERRED, BurnerOutcomeKind.UNKNOWN -> true
                BurnerOutcomeKind.SENT,
                BurnerOutcomeKind.TOO_LARGE,
                BurnerOutcomeKind.REFUSED,
                BurnerOutcomeKind.TLS_REFUSED,
                BurnerOutcomeKind.FAILED -> false
            }
        }
    }
}
