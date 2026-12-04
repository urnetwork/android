package com.bringyour.network.ui.burner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState

/** A message, as the person sees it. */
internal data class BurnerMessageUi(
    // a controller is open: changes can run
    val open: Boolean = false,
    val body: BurnerMessageBody = BurnerMessageBody.Loading,
    val banner: BurnerBanner? = null,
    val neighbors: BurnerNeighbors = BurnerNeighbors(newer = null, older = null),
) {
    override fun toString(): String = "BurnerMessageUi"
}

/**
 * The state machine of one message's screen (B12) over the sdk's Inbox().
 * Main-thread confined; [BurnerMessageViewModel] binds it to the host, the
 * open Sidecar, the screen and the person's changes.
 *
 * [BurnerSession] holds the sdk's mail for it. The message is read at each
 * appearance and as the sdk says the inbox changed. Reading marks nothing, so
 * the screen marks it read once, as it first shows: a message the person then
 * marks as unread stays so.
 */
internal class BurnerMessageScreenModel<S : Any>(
    openController: (sidecar: S, listener: BurnerMailListener) -> BurnerMailController,
    post: (() -> Unit) -> Unit,
    schedule: BurnerSchedule,
    private val settings: BurnerMailSettings,
    private val changes: BurnerChangesModel<*>,
) {
    var ui by mutableStateOf(BurnerMessageUi())
        private set

    private val session: BurnerSession<S, BurnerMailController> = BurnerSession(
        openController = { sidecar, turn ->
            openController(
                sidecar,
                object : BurnerMailListener {
                    override fun onBookChanged() = Unit

                    override fun onInboxChanged() = turn { readMessage() }
                },
            )
        },
        post = post,
        schedule = schedule,
        settings = settings.home.session,
        screen = object : BurnerSessionScreen {
            override fun refresh() = readMessage()

            override fun pause() = Unit

            override fun forget() = this@BurnerMessageScreenModel.forget()

            override fun render() = this@BurnerMessageScreenModel.render()
        },
    )

    private val watcher = object : BurnerChangesWatcher {
        override fun onUnderway() = render()

        override fun onEnded(change: BurnerChange, happened: Boolean) {
            val held = message
            if (held != null && change.id == id) {
                if (happened) {
                    message = held.copy(mail = burnerApplied(held.mail, change.flags))
                }
                readMessage()
            }
            render()
        }
    }

    private var id = ""
    private var message: BurnerMessage? = null
    private var failure: BurnerFailure? = null
    private var neighbors: (id: String) -> BurnerNeighbors = { BurnerNeighbors(newer = null, older = null) }

    // it was marked read as it showed, so it is not again
    private var marked = false

    private val reads = session.reads<BurnerMessage>({ opened, answer -> opened.read(id, answer) }, ::onRead)

    init {
        changes.watch(watcher)
    }

    fun setHost(next: SidecarHostState) = session.setHost(next)

    fun setSidecar(next: S?) = session.setSidecar(next)

    /** Whether the message shows. Hidden it reads nothing; each appearance reads again. */
    fun setVisible(next: Boolean) = session.setVisible(next)

    /** Which message it is. Another message is another screen, so the first stays. */
    fun setMessage(next: String) {
        if (id.isNotEmpty() || next.isEmpty()) {
            return
        }
        id = next
        readMessage()
        render()
    }

    /** What stands beside a message in the list it was opened from. */
    fun setNeighbors(of: (id: String) -> BurnerNeighbors) {
        neighbors = of
        render()
    }

    /** Try again: reads the message again, and waits for the sdk's mail again. */
    fun retry() = session.retry()

    /** The person does something with the message. True where its screen is done. */
    fun act(act: BurnerMessageAct): Boolean {
        val held = message ?: return false
        val kind = burnerChangeKind(act) ?: return false
        changes.make(kind, shown(held).mail)
        return burnerActLeaves(act)
    }

    /** The screen is gone: closes the controller, after which nothing updates. */
    fun close() {
        changes.unwatch(watcher)
        session.close()
        // nothing of the person stays in what the screen last drew
        ui = BurnerMessageUi()
    }

    private fun readMessage() {
        if (id.isNotEmpty()) {
            reads.read()
        }
    }

    private fun forget() {
        message = null
        failure = null
        marked = false
    }

    private fun onRead(answer: BurnerRead<BurnerMessage>) {
        when (answer) {
            is BurnerRead.Ok -> {
                session.mailFound()
                message = answer.value
                failure = null
                // a message that hid before it came was not seen
                if (!marked && session.visible) {
                    marked = true
                    if (!answer.value.mail.seen) {
                        changes.make(BurnerChangeKind.SEEN, answer.value.mail)
                    }
                }
            }
            is BurnerRead.Failed -> {
                // the message read last stays, with the line that it is stale
                failure = answer.failure
                session.waitForMail(answer.failure)
            }
        }
    }

    // the message with the changes on their way as if they were done
    private fun shown(held: BurnerMessage): BurnerMessage = held.copy(
        mail = changes.ui.underway.filter { it.id == held.mail.id }
            .fold(held.mail) { mail, change -> burnerApplied(mail, change.flags) },
    )

    private fun facts() = BurnerMessageFacts(
        host = session.host,
        open = session.controller != null,
        waitsForMail = session.waitsForMail(failure),
        message = message?.let { shown(it) },
        failure = failure,
        neighbors = neighbors(id),
    )

    private fun render() {
        if (session.closed) {
            return
        }
        val facts = facts()
        val body = burnerMessageBody(facts, settings)
        ui = BurnerMessageUi(
            open = facts.open,
            body = body,
            banner = burnerMessageBanner(facts, body),
            neighbors = facts.neighbors,
        )
    }
}
