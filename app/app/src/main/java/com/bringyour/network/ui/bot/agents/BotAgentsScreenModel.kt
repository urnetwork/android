package com.bringyour.network.ui.bot.agents

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.review.DeliveryRequest

/** One part of T5 or T8, read on its own. */
internal sealed interface BotAgentsPart<out T> {
    data object Loading : BotAgentsPart<Nothing>

    data object Failed : BotAgentsPart<Nothing>

    data class Ready<T>(val value: T) : BotAgentsPart<T>
}

/** What the person did that did not take. */
internal sealed interface BotAgentsNotice {
    // the message reached none of the agents it was for, or not these; an empty list is every agent
    data class NotSent(val names: List<String>, val sentToSome: Boolean) : BotAgentsNotice

    data object DecideFailed : BotAgentsNotice
}

/** T5 as the person sees it. */
internal data class BotAgentsUi(
    // the sidecar does not run: the host's state, whose words show
    val host: SidecarHostState? = null,
    val roster: BotAgentsPart<BotAgentsRoster> = BotAgentsPart.Loading,
    // the agents across the top; with showAll, the offline and retired ones too (Q-UI-12)
    val strip: List<BotAgent> = listOf(),
    val activeCount: Int = 0,
    val showAll: Boolean = false,
    // the retired agents could not be read for showAll
    val retiredFailed: Boolean = false,
    val feed: List<BotAgentsFeedItem> = listOf(),
    // the person's threads: read, or not
    val inbox: BotAgentsPart<Unit> = BotAgentsPart.Loading,
    // the live updates did not start: what changes shows at the next read
    val liveFailed: Boolean = false,
    // the requests that wait for the person were not all read yet: the feed may lack some
    val approvalsUnread: Boolean = false,
    // the approvals a decision is on its way for
    val deciding: Set<String> = setOf(),
    val notice: BotAgentsNotice? = null,
    // the feed's element the person opened a card from, to take focus back to
    val returnFocus: String? = null,
)

/** T6: what the person writes, to whom, and the picker while an @word is typed. */
internal data class BotAgentsComposer(
    val draft: String = "",
    val cursor: Int = 0,
    val recipients: BotAgentsRecipients = BotAgentsRecipients.All,
    // the picker's rows while the cursor is in an @word, null otherwise
    val picker: List<BotMentionChoice>? = null,
    // more bytes than one message holds
    val tooLong: Boolean = false,
    val sending: Boolean = false,
) {
    val canSend: Boolean
        get() = draft.isNotBlank() && !tooLong && !sending && recipients !is BotAgentsRecipients.Unknown
}

/** T8 as the person sees it. */
internal sealed interface BotAgentCardUi {
    data object None : BotAgentCardUi

    data class Loading(val name: String) : BotAgentCardUi

    data class Failed(val name: String) : BotAgentCardUi

    // the member has no such agent now
    data class Gone(val name: String) : BotAgentCardUi

    data class Ready(
        val graph: BotAgentGraph,
        // null in Ready: this device's Harness is not open to read them
        val runs: BotAgentsPart<List<BotAgentRun>?>,
        // the person's me, so a launch by them reads as theirs
        val me: String,
    ) : BotAgentCardUi
}

/**
 * T5, T6 and T8's state machine (DESIGN-UI T5, T6, T8), main-thread
 * confined. Every answer comes through [post], and one for an earlier
 * binding is dropped. While a page shows, the agents' changes are heard: a
 * new message joins its thread, a change of the cards reads List again,
 * whose new statuses and summaries join the feed beside what it held, and a
 * change of the approvals reads them again. The chat goes to every agent
 * unless the person names some, then to each one named, a thread each
 * (Q-UI-14). Opening an agent reads its card and runs.
 */
internal class BotAgentsScreenModel(
    private val post: (() -> Unit) -> Unit,
    private val clock: () -> Long,
    private val settings: BotAgentsSettings,
) {
    var ui by mutableStateOf(BotAgentsUi())
        private set

    var composer by mutableStateOf(BotAgentsComposer())
        private set

    var card by mutableStateOf<BotAgentCardUi>(BotAgentCardUi.None)
        private set

    private var key: Any? = null
    private var controller: BotAgentsController? = null
    // the controller's calls run: the sidecar runs under this binding
    private var running = false
    private var generation = 0L
    private val pages = mutableSetOf<String>()
    private val reading = mutableSetOf<Read>()
    private val readAgain = mutableSetOf<Read>()

    private var roster: BotAgentsRoster? = null
    private var retired: List<BotAgent> = listOf()
    private val heard = LinkedHashMap<String, BotAgentsFeedItem>()
    private val threads = LinkedHashMap<String, BotAgentsThread>()
    private var approvals: List<BotAgentsApproval> = listOf()
    private val approvalSeen = mutableMapOf<String, Long>()

    private var cardName: String? = null
    private var cardGeneration = 0L

    private enum class Read { ROSTER, RETIRED, INBOX, APPROVALS, CARD, RUNS }

    private val visible: Boolean get() = pages.isNotEmpty()

    /**
     * The binding: [next] names it (the Sidecar under its sign-in), and
     * [open] opens its controller with the listener this model gives it. A
     * new binding forgets everything the last one showed.
     */
    fun setTarget(host: SidecarHostState, next: Any?, open: ((BotAgentsListener) -> BotAgentsController)?) {
        if (next != key) {
            controller?.close()
            generation += 1
            key = next
            // a new binding reads everything again once it runs
            running = false
            forget()
            val opened = generation
            controller = if (next != null && open != null) open(listenerOf(opened)) else null
            if (visible) controller?.listen(true)
        }
        val was = running
        running = sidecarSurfaceRuns(host) && controller != null
        if (!running) {
            // what the screen holds shows over a background, under the host's words; otherwise it goes
            if (sidecarSurfaceForgets(host) || !sidecarSurfaceShows(host)) forget()
            ui = ui.copy(host = host)
            return
        }
        ui = ui.copy(host = null)
        if (visible && !was) readAll()
    }

    /** A page that shows the agents: the feed, the pane beside the run, or a card. */
    fun show(page: String) {
        val was = visible
        pages += page
        if (!was) {
            controller?.listen(true)
            readAll()
        }
    }

    fun hide(page: String) {
        if (!pages.remove(page) || visible) return
        controller?.listen(false)
    }

    fun retry() {
        if (ui.roster is BotAgentsPart.Failed) read(Read.ROSTER)
        if (ui.inbox is BotAgentsPart.Failed) read(Read.INBOX)
        if (ui.retiredFailed) read(Read.RETIRED)
        if (ui.liveFailed) {
            ui = ui.copy(liveFailed = false)
            controller?.listen(true)
        }
    }

    /** Q-UI-12: the offline and retired agents shown too, or not. */
    fun setShowAll(on: Boolean) {
        if (ui.showAll == on) return
        ui = ui.copy(showAll = on, retiredFailed = false)
        if (on) read(Read.RETIRED) else retired = listOf()
        roster?.let { hear(it) }
        render()
    }

    fun dismissNotice() {
        ui = ui.copy(notice = null)
    }

    /** The composer's text and cursor: who it goes to, and the picker where an @word is typed. */
    fun editDraft(text: String, cursor: Int) {
        val agents = roster?.agents.orEmpty()
        val query = botMentionQuery(text, cursor)
        composer = composer.copy(
            draft = text,
            cursor = cursor.coerceIn(0, text.length),
            recipients = botAgentsRecipients(text, agents.map { it.name }.toSet()),
            picker = query?.let { botMentionChoices(agents, it.prefix, settings) },
            tooLong = settings.bodyMaxByteCount < text.trim().toByteArray(Charsets.UTF_8).size,
        )
    }

    /** A row of the picker: its mention in place of the @word being typed. */
    fun choose(choice: BotMentionChoice) {
        val query = botMentionQuery(composer.draft, composer.cursor) ?: return
        val name = when (choice) {
            is BotMentionChoice.Agent -> choice.agent.name
            BotMentionChoice.Everyone -> MENTION_ALL
        }
        val (text, cursor) = botMentionApply(composer.draft, query, name)
        editDraft(text, cursor)
    }

    /** T8's Message: the composer addressed to the agent. */
    fun messageAgent(name: String) {
        val mention = "@$name "
        if (!composer.draft.startsWith(mention)) {
            val rest = composer.draft.trimStart()
            editDraft(mention + rest, mention.length + rest.length)
        }
    }

    /** Sends the draft: to every agent with no mention, else to each agent named, one message each (Q-UI-14). */
    fun send() {
        val opened = controller ?: return
        val state = composer
        if (!state.canSend || !running) return
        val body = state.draft.trim()
        val asked = generation
        composer = composer.copy(sending = true, picker = null)
        ui = ui.copy(notice = null)
        when (val recipients = state.recipients) {
            BotAgentsRecipients.All -> opened.broadcast(body) { answer ->
                post {
                    if (asked != generation) return@post
                    sent(state.draft, answer is BotRead.Ok, listOf(), sentToSome = false)
                }
            }
            is BotAgentsRecipients.Named -> {
                val failed = mutableListOf<String>()
                var waiting = recipients.names.size
                for (name in recipients.names) {
                    opened.send(name, body) { answer ->
                        post {
                            if (asked != generation) return@post
                            if (answer is BotRead.Failed) failed += name
                            waiting -= 1
                            if (waiting == 0) {
                                val notSent = recipients.names.filter { it in failed }
                                sent(state.draft, notSent.isEmpty(), notSent, sentToSome = notSent.size < recipients.names.size)
                            }
                        }
                    }
                }
            }
            is BotAgentsRecipients.Unknown -> composer = composer.copy(sending = false)
        }
    }

    /** Approve or Deny, on a request this device may decide. */
    fun decide(approvalId: String, approve: Boolean, review: DeliveryRequest? = null) {
        val opened = controller?.takeIf { running } ?: return
        val item = approvals.firstOrNull { it.approvalId == approvalId } ?: return
        if (review !== item.review) return
        val decision = if (approve) DECISION_APPROVE else DECISION_DENY
        if (approvalId in ui.deciding || decision !in item.decisions) return
        if (approve && item.files?.allShown == false) return
        val asked = generation
        ui = ui.copy(deciding = ui.deciding + approvalId, notice = null)
        val complete: (BotRead<Unit>) -> Unit = { answer ->
            post {
                if (asked != generation) return@post
                ui = ui.copy(
                    deciding = ui.deciding - approvalId,
                    notice = if (answer is BotRead.Failed) BotAgentsNotice.DecideFailed else ui.notice,
                )
                read(Read.APPROVALS)
            }
        }
        if (review != null) {
            review.decide(decision) { answer ->
                complete(if (answer is SidecarAnswer.Done) BotRead.Ok(Unit) else BotRead.Failed(""))
            }
        } else {
            opened.decide(approvalId, decision, complete)
        }
    }

    /**
     * Shows an agent's card (T8): Graph with it, and its runs. The card shown
     * already is read again rather than emptied.
     */
    fun openAgent(name: String) {
        if (name == cardName && card !is BotAgentCardUi.None) {
            read(Read.CARD)
            read(Read.RUNS)
            return
        }
        cardName = name
        cardGeneration += 1
        pendingRuns = null
        card = BotAgentCardUi.Loading(name)
        reading.remove(Read.CARD)
        reading.remove(Read.RUNS)
        readAgain.remove(Read.CARD)
        readAgain.remove(Read.RUNS)
        read(Read.CARD)
        read(Read.RUNS)
    }

    /** The card of [name] no longer shows. */
    fun closeAgent(name: String) {
        if (cardName != name) return
        cardName = null
        cardGeneration += 1
        pendingRuns = null
        card = BotAgentCardUi.None
    }

    /** The feed's element ([key]) the person opened a card from, which takes focus when the feed shows again. */
    fun returnTo(key: String) {
        ui = ui.copy(returnFocus = key)
    }

    fun retryAgent() {
        val name = cardName ?: return
        when (val shown = card) {
            is BotAgentCardUi.Failed -> {
                cardName = null
                openAgent(name)
            }
            is BotAgentCardUi.Ready -> if (shown.runs is BotAgentsPart.Failed) read(Read.RUNS)
            else -> Unit
        }
    }

    /** The feed took focus back to the agent whose card closed, or found it gone. */
    fun returnFocusTaken() {
        ui = ui.copy(returnFocus = null)
    }

    fun close() {
        controller?.close()
        controller = null
        running = false
        key = null
        generation += 1
        reading.clear()
        readAgain.clear()
    }

    private fun forget() {
        reading.clear()
        readAgain.clear()
        roster = null
        retired = listOf()
        heard.clear()
        threads.clear()
        approvals = listOf()
        approvalSeen.clear()
        ui = BotAgentsUi(host = ui.host, showAll = ui.showAll)
        composer = BotAgentsComposer()
        // a card that shows is read again under what comes next, its name answered for that member alone
        cardGeneration += 1
        pendingRuns = null
        card = cardName?.let { BotAgentCardUi.Loading(it) } ?: BotAgentCardUi.None
    }

    private fun listenerOf(opened: Long) = object : BotAgentsListener {
        override fun onThreadMessage(message: BotAgentsMessage) = post {
            if (opened != generation) return@post
            threads[message.thread] = botAgentsWith(threads[message.thread], message)
            render()
        }

        override fun onAgentsChanged() = post {
            if (opened != generation || !visible) return@post
            read(Read.ROSTER)
            if (ui.showAll) read(Read.RETIRED)
            if (cardName != null) read(Read.CARD)
            // a sender's card may be read again, which alone verifies what came from it meanwhile
            if (threads.values.any { thread -> thread.messages.any { it.senderUnread } }) read(Read.INBOX)
        }

        override fun onApprovalsChanged() = post {
            if (opened == generation && visible) read(Read.APPROVALS)
        }

        override fun onLiveFailed() = post {
            if (opened == generation) ui = ui.copy(liveFailed = true)
        }
    }

    private fun sent(draft: String, done: Boolean, notSent: List<String>, sentToSome: Boolean) {
        // the words stay only where they reached no one, so a second Send repeats no message
        val keep = !done && !sentToSome && composer.draft == draft
        composer = composer.copy(sending = false)
        if (!keep && composer.draft == draft) editDraft("", 0)
        if (!done) ui = ui.copy(notice = BotAgentsNotice.NotSent(notSent, sentToSome))
        read(Read.INBOX)
    }

    private fun readAll() {
        read(Read.ROSTER)
        read(Read.INBOX)
        read(Read.APPROVALS)
        if (ui.showAll) read(Read.RETIRED)
        if (cardName != null) {
            read(Read.CARD)
            read(Read.RUNS)
        }
    }

    private fun read(kind: Read) {
        val opened = controller ?: return
        if (!running || !visible) return
        if (!reading.add(kind)) {
            // a change during the read: read once more after it
            readAgain.add(kind)
            return
        }
        val asked = generation
        val askedCard = cardGeneration
        fun <T> deliver(answer: BotRead<T>, apply: (BotRead<T>) -> Unit) {
            post {
                if (asked != generation) return@post
                reading.remove(kind)
                if ((kind == Read.CARD || kind == Read.RUNS) && askedCard != cardGeneration) return@post
                apply(answer)
                if (readAgain.remove(kind)) read(kind)
            }
        }
        when (kind) {
            Read.ROSTER -> opened.roster { answer ->
                deliver(answer) {
                    when (it) {
                        is BotRead.Ok -> {
                            roster = it.value
                            hear(it.value)
                            ui = ui.copy(roster = BotAgentsPart.Ready(it.value))
                            (card as? BotAgentCardUi.Ready)?.let { shown -> card = shown.copy(me = it.value.me) }
                            // who the draft goes to may have changed with the agents
                            editDraft(composer.draft, composer.cursor)
                        }
                        is BotRead.Failed -> if (roster == null) ui = ui.copy(roster = BotAgentsPart.Failed)
                    }
                    render()
                }
            }
            Read.RETIRED -> opened.retired { answer ->
                deliver(answer) {
                    if (!ui.showAll) return@deliver
                    when (it) {
                        is BotRead.Ok -> {
                            retired = it.value
                            ui = ui.copy(retiredFailed = false)
                        }
                        is BotRead.Failed -> ui = ui.copy(retiredFailed = true)
                    }
                    render()
                }
            }
            Read.INBOX -> opened.inbox { answer ->
                deliver(answer) {
                    when (it) {
                        is BotRead.Ok -> {
                            for (thread in it.value) {
                                // what was heard live and the inbox's read of the same thread, each message once
                                threads[thread.thread] = thread.messages.fold(threads[thread.thread]?.let { held ->
                                    held.copy(closed = held.closed || thread.closed)
                                } ?: thread.copy(messages = listOf())) { held, message -> botAgentsWith(held, message) }
                            }
                            ui = ui.copy(inbox = BotAgentsPart.Ready(Unit))
                        }
                        is BotRead.Failed -> if (ui.inbox !is BotAgentsPart.Ready) ui = ui.copy(inbox = BotAgentsPart.Failed)
                    }
                    render()
                }
            }
            Read.APPROVALS -> opened.approvals { answer ->
                deliver(answer) {
                    if (it is BotRead.Ok) {
                        val items = it.value.items
                        approvals = items
                        val now = clock()
                        items.forEach { approval -> approvalSeen.putIfAbsent(approval.approvalId, now) }
                        approvalSeen.keys.retainAll(items.map { approval -> approval.approvalId }.toSet())
                        ui = ui.copy(
                            deciding = ui.deciding.filter { id -> items.any { a -> a.approvalId == id } }.toSet(),
                            approvalsUnread = it.value.unread,
                        )
                    }
                    render()
                }
            }
            Read.CARD -> {
                val name = cardName ?: run {
                    reading.remove(kind)
                    return
                }
                opened.graph(name) { answer ->
                    deliver(answer) {
                        val held = card
                        card = when (it) {
                            is BotRead.Ok -> it.value?.let { graph ->
                                BotAgentCardUi.Ready(
                                    graph = graph,
                                    runs = (held as? BotAgentCardUi.Ready)?.runs ?: pendingRuns ?: BotAgentsPart.Loading,
                                    me = roster?.me.orEmpty(),
                                )
                            } ?: BotAgentCardUi.Gone(name)
                            // a card already shown keeps showing; a first read that failed says so
                            is BotRead.Failed -> if (held is BotAgentCardUi.Ready) held else BotAgentCardUi.Failed(name)
                        }
                        pendingRuns = null
                    }
                }
            }
            Read.RUNS -> {
                val name = cardName ?: run {
                    reading.remove(kind)
                    return
                }
                opened.runs(name) { answer ->
                    deliver(answer) {
                        val runs: BotAgentsPart<List<BotAgentRun>?> = when (it) {
                            is BotRead.Ok -> BotAgentsPart.Ready(it.value?.take(settings.runsShown.coerceAtLeast(0)))
                            is BotRead.Failed -> BotAgentsPart.Failed
                        }
                        val held = card
                        if (held is BotAgentCardUi.Ready) card = held.copy(runs = runs) else pendingRuns = runs
                    }
                }
            }
        }
    }

    // the runs answered before the card: shown with it
    private var pendingRuns: BotAgentsPart<List<BotAgentRun>?>? = null

    /** What a read of List says happened: each agent's status, summary and launch, kept beside what was heard. */
    private fun hear(read: BotAgentsRoster) {
        for (agent in read.agents) {
            for (item in botAgentsHeard(agent, ui.showAll, read.me)) heard.putIfAbsent(item.key, item)
        }
        // each agent's newest status changes and summaries; a launch is one item
        val byAgent = heard.values.filter { it is BotAgentsFeedItem.Status || it is BotAgentsFeedItem.Summary }
            .groupBy { (it as? BotAgentsFeedItem.Status)?.agent ?: (it as BotAgentsFeedItem.Summary).agent }
        for ((_, items) in byAgent) {
            items.sortedByDescending { it.atMillis }.drop(settings.heardMaxCount.coerceAtLeast(0)).forEach { heard.remove(it.key) }
        }
    }

    private fun render() {
        val held = roster
        val agents = held?.agents.orEmpty()
        val heardShown = heard.values.filter {
            ui.showAll || it !is BotAgentsFeedItem.Status || it.state != BotAgentState.OFFLINE
        }
        val approvalItems = approvals.map {
            BotAgentsFeedItem.Approval(
                key = "approval:${it.approvalId}",
                atMillis = it.raisedMillis ?: approvalSeen[it.approvalId] ?: clock(),
                approval = it,
            )
        }
        ui = ui.copy(
            strip = botAgentsStrip(agents, retired, ui.showAll),
            activeCount = agents.count(::botAgentActive),
            feed = botAgentsFeed(heardShown, threads.values, approvalItems, settings),
        )
    }

    private companion object {
        const val DECISION_APPROVE = "approve"
        const val DECISION_DENY = "deny"

        // T6's @all
        const val MENTION_ALL = "all"
    }
}
