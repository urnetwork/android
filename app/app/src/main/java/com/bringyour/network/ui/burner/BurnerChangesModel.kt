package com.bringyour.network.ui.burner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState

/** What the changes ask of one open Sidecar: Inbox().Flag (the sdk's sidecar_mail_inbox.go). */
internal interface BurnerChangesController : BurnerSource {
    fun flag(id: String, flags: BurnerFlags, answer: (SidecarAnswer) -> Unit)
}

/** What a person can change of a message. */
internal enum class BurnerChangeKind(
    val flags: BurnerFlags,
    // it moves the message: a notice says so and offers to undo it
    val moves: Boolean,
) {
    // opening a message marks it read
    SEEN(BurnerFlags(seen = true), moves = false),
    UNSEEN(BurnerFlags(seen = false), moves = false),
    FLAG(BurnerFlags(flagged = true), moves = false),
    UNFLAG(BurnerFlags(flagged = false), moves = false),
    ARCHIVE(BurnerFlags(archive = true), moves = true),
    TO_INBOX(BurnerFlags(archive = false), moves = true),
    TRASH(BurnerFlags(trash = true), moves = true),
    PUT_BACK(BurnerFlags(trash = false), moves = true),
    SPAM(BurnerFlags(verdict = BurnerVerdict.SPAM), moves = true),
    NOT_SPAM(BurnerFlags(verdict = BurnerVerdict.NOT_SPAM), moves = true),
}

/** One change on its way. */
internal data class BurnerChange(
    // counts the changes, so two alike are two
    val number: Long,
    // the message
    val id: String,
    val kind: BurnerChangeKind,
    val flags: BurnerFlags,
    // it takes an earlier change back
    val undoes: Boolean,
)

/** What a change came to, where the person is to be told. */
internal sealed interface BurnerNotice {
    val number: Long

    // it happened
    data class Done(
        override val number: Long,
        val id: String,
        val kind: BurnerChangeKind,
        // what takes it back
        val undo: BurnerFlags,
        // the filter could not be taught the verdict, which stands
        val notLearned: Boolean,
    ) : BurnerNotice

    // it did not happen: the sdk's message
    data class Failed(override val number: Long, val undoes: Boolean, val message: String) : BurnerNotice

    // another device has to approve it
    data class Waiting(override val number: Long) : BurnerNotice
}

/** The changes, as the screens see them. */
internal data class BurnerChangesUi(
    val notice: BurnerNotice? = null,
    // the changes on their way, in the order they were made
    val underway: List<BurnerChange> = listOf(),
)

/** A screen that holds messages. Called on the main thread. */
internal interface BurnerChangesWatcher {
    // a change began, or one ended: what is on its way changed
    fun onUnderway()

    // a change ended. Where it happened, what the screen holds of the message
    // is out of date; where it did not, nothing changed
    fun onEnded(change: BurnerChange, happened: Boolean)
}

/**
 * What the person changes of their messages: read, flagged, archived, in the
 * trash, spam or not. One for the app, since a change outlives the screen it
 * was made on: archiving a message closes it. Main-thread confined;
 * BurnerChanges binds it to the host and the open Sidecar.
 *
 * Each change is asked of the sdk once, in the order the person made them. A
 * message that moved is told with a notice and an undo, a change that did not
 * happen with the sdk's words. Marking a message read as it opens says
 * nothing either way.
 *
 * Another person's sidecar or a sign-out drops everything here. A background
 * keeps it, and a change under way still says what became of it.
 */
internal class BurnerChangesModel<S : Any>(
    openController: (sidecar: S) -> BurnerChangesController,
    post: (() -> Unit) -> Unit,
    schedule: BurnerSchedule,
    settings: BurnerSessionSettings,
) {
    var ui by mutableStateOf(BurnerChangesUi())
        private set

    private val session: BurnerSession<S, BurnerChangesController> = BurnerSession(
        openController = { sidecar, _ -> openController(sidecar) },
        post = post,
        schedule = schedule,
        settings = settings,
        screen = object : BurnerSessionScreen {
            // it reads nothing
            override fun refresh() = Unit

            override fun pause() = Unit

            override fun forget() = this@BurnerChangesModel.forget()

            override fun render() = Unit
        },
    )

    private val watchers = mutableListOf<BurnerChangesWatcher>()
    private var number = 0L

    fun setHost(next: SidecarHostState) = session.setHost(next)

    fun setSidecar(next: S?) = session.setSidecar(next)

    /** Tells [watcher] of every change until [unwatch]. */
    fun watch(watcher: BurnerChangesWatcher) {
        watchers.add(watcher)
    }

    fun unwatch(watcher: BurnerChangesWatcher) {
        watchers.remove(watcher)
    }

    /** The person changes [mail]. */
    fun make(kind: BurnerChangeKind, mail: BurnerMail) {
        // the same change once more is the one on its way
        if (ui.underway.any { it.id == mail.id && it.flags == kind.flags }) {
            return
        }
        val undo = burnerUndo(kind, mail)
        start(nextChange(mail.id, kind, kind.flags, undoes = false), undo)
    }

    /** Undo, on the notice that shows. */
    fun undo() {
        val done = ui.notice as? BurnerNotice.Done ?: return
        ui = ui.copy(notice = null)
        start(nextChange(done.id, done.kind, done.undo, undoes = true), undo = null)
    }

    /** The notice was seen. Another that came meanwhile stays. */
    fun dismiss(seen: BurnerNotice) {
        if (ui.notice?.number == seen.number) {
            ui = ui.copy(notice = null)
        }
    }

    private fun nextChange(id: String, kind: BurnerChangeKind, flags: BurnerFlags, undoes: Boolean): BurnerChange {
        number += 1
        return BurnerChange(number, id, kind, flags, undoes)
    }

    private fun start(change: BurnerChange, undo: BurnerFlags?) {
        ui = ui.copy(underway = ui.underway + change)
        told { it.onUnderway() }
        val asked = session.act<SidecarAnswer>(
            { opened, answer -> opened.flag(change.id, change.flags, answer) },
            { answer -> end(change, undo, answer) },
        )
        if (!asked) {
            end(change, undo, SidecarAnswer.Refused(code = BurnerFailure.CODE_UNAVAILABLE, message = ""))
        }
    }

    private fun end(change: BurnerChange, undo: BurnerFlags?, answer: SidecarAnswer) {
        // a sign-out between dropped it
        if (ui.underway.none { it.number == change.number }) {
            return
        }
        val happened = answer is SidecarAnswer.Done
        ui = ui.copy(
            underway = ui.underway.filter { it.number != change.number },
            notice = when (answer) {
                is SidecarAnswer.Done -> if (change.kind.moves && undo != null) {
                    BurnerNotice.Done(
                        number = change.number,
                        id = change.id,
                        kind = change.kind,
                        undo = undo,
                        notLearned = change.flags.verdict != null && 0 < BurnerMailJson.teachFailed(answer.value),
                    )
                } else {
                    ui.notice
                }
                is SidecarAnswer.Refused -> if (change.kind == BurnerChangeKind.SEEN) {
                    // nobody asked for it, and the list still shows it unread
                    ui.notice
                } else {
                    BurnerNotice.Failed(change.number, change.undoes, answer.message)
                }
                is SidecarAnswer.ApprovalPending, is SidecarAnswer.CosignsPending -> BurnerNotice.Waiting(change.number)
            },
        )
        told { it.onEnded(change, happened) }
    }

    private fun forget() {
        val held = ui.underway.isNotEmpty()
        ui = BurnerChangesUi()
        if (held) {
            told { it.onUnderway() }
        }
    }

    private fun told(tell: (BurnerChangesWatcher) -> Unit) = watchers.toList().forEach(tell)
}

/** What takes a change of [mail] back: what it had before. */
internal fun burnerUndo(kind: BurnerChangeKind, mail: BurnerMail): BurnerFlags = BurnerFlags(
    seen = kind.flags.seen?.let { mail.seen },
    flagged = kind.flags.flagged?.let { mail.flagged },
    trash = kind.flags.trash?.let { mail.trash },
    archive = kind.flags.archive?.let { mail.archived },
    verdict = kind.flags.verdict?.let { mail.verdict },
)
