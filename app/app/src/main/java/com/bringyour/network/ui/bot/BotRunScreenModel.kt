package com.bringyour.network.ui.bot

import com.bringyour.network.ui.bot.amplifiers.NewAgentChoices

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarStateWords
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.bot.plan.BotWorkPlanOwner
import com.bringyour.network.ui.bot.intent.QuestionRow
import com.bringyour.network.ui.bot.intent.RunQuestions
import com.bringyour.network.ui.bot.review.DeliveryRequest

/** What the run screen's body is. */
internal sealed interface BotRunBody {
    // the sidecar does not run: why, in the host's words
    data class Host(val words: SidecarStateWords) : BotRunBody

    // this device's Harness is opening
    data object Opening : BotRunBody

    // it could not open: the sdk's message
    data class Failed(val message: String) : BotRunBody

    data object Open : BotRunBody
}

/** The model pill: the model a message goes to. */
internal data class BotModelPill(val name: String, val assurance: BotAssurance)

/** The session pill: the session's name and how much of the model's window its context holds. */
internal data class BotSessionPill(
    val name: String,
    val percent: Int?,
    val warn: Boolean,
    val strength: String = "",
    val harnessSettings: Map<String, String> = emptyMap(),
)

/** A sheet over the run. */
internal sealed interface BotRunSheet {
    // T11: compact this session, with a focus
    data class Compact(
        val agentId: String,
        // 0 where the sdk gave none
        val contextTokens: Long,
        val contextWindow: Long,
        val focus: String,
        // for as long as the summary's model works
        val compacting: Boolean = false,
        // the person stopped it, so its end is no error to tell
        val stopped: Boolean = false,
        val error: String? = null,
    ) : BotRunSheet

    // /model: the models the person may choose
    data class Models(
        val choices: List<BotModelEntry>,
        // the session's model, or the next session's
        val current: String,
        val quote: BotModelSwitch? = null,
        val agent: String? = null,
        val choosing: Boolean = false,
        val error: String? = null,
    ) : BotRunSheet

    // a run asks the person to read a disclosure: its whole text, at the version asked
    data class Disclosure(
        val requestId: String,
        val disclosure: BotDisclosure,
        val acknowledging: Boolean = false,
        val error: String? = null,
    ) : BotRunSheet
}

/** T25 over the run: the session's plan, opened from the bar or from a plan card. */
internal class BotRunPlan(
    // the plan's own observation of the session's Work
    val owner: BotWorkPlanOwner,
    // the goal a card showed, null for the bar's current plan
    val target: BotWorkPlanRef?,
    val pages: BotWorkPages? = null,
)

/** What failed. */
internal enum class BotFailure { SEND, NEW_AGENT, MODEL, DECIDE, ANSWER }

/** A line above the composer. */
internal sealed interface BotRunNotice {
    // a call failed: the sdk's message
    data class Failed(val kind: BotFailure, val message: String) : BotRunNotice

    data class UnknownCommand(val command: String) : BotRunNotice

    data class UnknownModel(val name: String) : BotRunNotice

    // /compact with no session
    data object NoSession : BotRunNotice

    // /model with no session: the next one starts on it
    data class NextModel(val name: String) : BotRunNotice
}

/** The run screen (T1) as the person sees it. */
internal data class BotRunUi(
    val body: BotRunBody = BotRunBody.Opening,
    // the Harness is open: the composer sends
    val ready: Boolean = false,
    // null while unknown
    val model: BotModelPill? = null,
    val agents: BotAgentCount? = null,
    val balanceNanoUsd: Long? = null,
    // null with no session
    val session: BotSessionPill? = null,
    val terminal: BotTerminal = BotTerminal(),
    // a send of the person's is under way
    val sending: Boolean = false,
    val sheet: BotRunSheet? = null,
    val notice: BotRunNotice? = null,
    // the approvals this device may decide, by id, as GetPending lists them, and those the person answered on it
    // whose answer has not gone out yet
    val decidable: Map<String, BotPendingApproval> = mapOf(),
    val deciding: Set<String> = setOf(),
    // the dialogs whose answer is on its way
    val answering: Set<String> = setOf(),
    // the disclosures, by id
    val disclosures: Map<String, BotDisclosure> = mapOf(),
    // T25 over the run, null while the run shows
    val plan: BotRunPlan? = null,
    // the agent and run whose plan T25 can open: the session's Work as the bar reads it
    val planOpens: BotWorkPair? = null,
    // the session's agent, which the sessions (T9) mark current, null with no session
    val sessionAgent: String? = null,
    val choices: NewAgentChoices = NewAgentChoices(),
    val canonicalModel: String = "",
    val attachedHold: BotAttachedHold? = null,
    val deadline: BotDeadlineCard? = null,
    val deadlinePending: Boolean = false,
    val deadlineError: String? = null,
    val modelTask: String = "",
    val questions: List<QuestionRow> = emptyList(),
    val questionOwner: RunQuestions? = null,
)

/**
 * T1's state machine, over this device's Harness and the reads around it.
 * Main-thread confined; [BotRunViewModel] binds it to the host, the open
 * Sidecar and the app's lifecycle.
 *
 * A controller is open while the sidecar runs, and its Harness with it: the
 * Sidecar closes at a background, and the Harness's agents end with it, so a
 * session held when it closes shows as ended, its terminal kept until the
 * person starts another (AN-91). Another person's sidecar, a sign-out or a
 * removal drops everything held.
 *
 * The person's first message starts an agent on the chosen model, the
 * default where none was chosen; a message while the agent works steers it,
 * and Queue sends it once the work is done. An approval shows Approve and
 * Deny only where GetPending offers this device the decision, with the text
 * that decision signs; a disclosure the run asks for shows its whole text at
 * the version asked, and is acknowledged as exactly that text.
 *
 * Under the session pill, the session's Work (Harness.Work of its agent and
 * run) shows as a bar with its busy dot while the Sidecar's sign-in and
 * member enrollment hold; the plan's changes show in the run as cards, and
 * the bar and each card open the plan (T25).
 */
internal class BotRunScreenModel<S : Any>(
    private val openController: (sidecar: S, listener: BotRunListener) -> BotRunController,
    private val decode: (String) -> BotEvent?,
    private val post: (() -> Unit) -> Unit,
    private val settings: BotRunSettings,
    private val openFile: (String, String) -> Unit = { _, _ -> },
    private val firstPass: () -> Unit = {},
) {
    private val deliveredNotices = mutableSetOf<BotWorkPair>()
    var ui by mutableStateOf(BotRunUi())
        private set

    /** What the person is writing. */
    var draft by mutableStateOf("")
        private set

    private var host: SidecarHostState = SidecarHostState.Off
    private var sidecar: S? = null
    private var foreground = false
    private var closed = false

    private var controller: BotRunController? = null
    private var openSidecar: S? = null
    // counts up at each open and close: an answer of an earlier one is dropped
    private var generation = 0L
    // whose sessions are held: the sidecar's id
    private var owner = ""

    private var harness: Harness = Harness.Closed
    private val reading = mutableSetOf<Read>()
    private val readAgain = mutableSetOf<Read>()

    private var models: BotModels? = null
    private var pendingLocal: BotAttachedHold? = null
    private var modelsCurrent = false
    private var agentCount: BotAgentCount? = null
    private var balance: BotBalance? = null
    private var harnessAgents: List<BotHarnessAgent> = listOf()
    private var pending: Map<String, BotPendingApproval> = mapOf()
    private var disclosures: Map<String, BotDisclosure> = mapOf()

    // the session's agent, null before the first message of one
    private var session: String? = null
    // the model /model chose for the next session, "" for the default
    private var nextModel = ""
    private var options = NewAgentChoices()
    private var pickerTask = "chat"

    /** A model named with /model still takes precedence. The SDK resolves all implicit choices. */
    fun resumePicker(task: String) {
        pickerTask = com.bringyour.network.ui.bot.models.ModelTask.entries.firstOrNull { it.id == task }?.id ?: "chat"
        if (controller != null) read(Read.MODELS)
        render()
    }
    // each agent's terminal, the oldest first
    private val terminals = LinkedHashMap<String, BotTerminal>()
    // what shows with no session: empty, or the session that ended
    private var idleTerminal = BotTerminal()

    private var sending = false
    private var deadlineCard: BotDeadlineCard? = null
    private var questions: RunQuestions? = null
    private var deadlineRequest = 0L
    private var deadlinePending = false
    private var deadlineError: String? = null
    private var sheet: BotRunSheet? = null
    private var notice: BotRunNotice? = null
    private var deciding = setOf<String>()
    private var answering = setOf<String>()

    // the session's Work: the bar under the session pill, bound to its agent and run
    private val workPresenter = BotWorkPresenter(post)
    private var workPair: BotWorkPair? = null
    private var workSource: BotRunWorkSource? = null
    // which ask of the Work an answer is for, and whether the last one answered none
    private var workAsk = 0L
    private var workUnread = false
    private var plan: OpenPlan? = null

    /** The bar under the session pill. */
    val work: BotWorkUi get() = workPresenter.state

    /** Where the sidecar host stands. */
    fun setHost(next: SidecarHostState) {
        host = next
        reconcile()
    }

    /** The open Sidecar, or null while none is. */
    fun setSidecar(next: S?) {
        if (sidecar !== next) deliveredNotices.clear()
        sidecar = next
        reconcile()
    }

    /** Whether the app is in the foreground: the Harness's agents answer only then. */
    fun setForeground(next: Boolean) {
        if (closed || foreground == next) {
            return
        }
        foreground = next
        if (harness == Harness.Open) {
            controller?.setForeground(next)
        }
        if (next) {
            read(Read.BALANCE)
            read(Read.MEMBER_AGENTS)
            questions?.refresh()
        }
    }

    /** Try again: opens the Harness again where it failed, and reads what could not be read. */
    fun retry() {
        if (harness is Harness.Failed) {
            openHarness()
        }
        Read.entries.forEach(::read)
        render()
    }

    fun editDraft(text: String) {
        if (sending) {
            return
        }
        draft = text.take(settings.promptMaxCharCount)
        if (notice != null && notice !is BotRunNotice.NextModel) {
            notice = null
            render()
        }
    }

    /** Keep choices local until this person starts a new session. */
    fun nextSession(next: NewAgentChoices) {
        if (session != null || closed || sending || controller == null || harness != Harness.Open) return
        options = next
        render()
    }

    /** Send a slash command, a first message or a message to steer the active agent. */
    fun send() = deliver(queue = false)

    /** Queue: delivered once the agent's work is done (FollowUp). */
    fun queue() = deliver(queue = true)

    /** Stop: ends the agent's turn, or the summary that compacting its session makes. */
    fun abort() {
        val compact = (sheet as? BotRunSheet.Compact)?.takeIf { it.compacting }
        val agent = compact?.agentId ?: session ?: return
        val terminal = terminalOf(agent)
        if (compact == null && !terminal.running && !terminal.compacting) {
            return
        }
        controller?.abort(agent)
        if (compact != null) {
            sheet = compact.copy(stopped = true)
            render()
        }
    }

    fun dismissNotice() {
        notice = null
        render()
    }

    /** A slash command from the row above the composer. */
    fun command(slash: BotSlash) {
        when (slash) {
            is BotSlash.Open -> openFile(slash.words, session.orEmpty())
            BotSlash.New -> {
                forgetDeadline()
                session = null
                idleTerminal = BotTerminal()
                notice = null
            }
            is BotSlash.Compact -> {
                val agent = session
                val row = harnessAgents.firstOrNull { it.agent == agent }
                if (agent == null || harness != Harness.Open) {
                    notice = BotRunNotice.NoSession
                } else {
                    sheet = BotRunSheet.Compact(
                        agentId = agent,
                        contextTokens = row?.contextTokens ?: 0,
                        contextWindow = row?.contextWindow ?: 0,
                        focus = slash.focus,
                    )
                    read(Read.AGENTS)
                }
            }
            is BotSlash.Model ->
                if (slash.name.isEmpty()) {
                    sheet = BotRunSheet.Models(choices = models?.choices.orEmpty(), current = currentModel())
                    read(Read.MODELS)
                } else {
                    chooseModel(slash.name)
                }
            is BotSlash.Unknown -> notice = BotRunNotice.UnknownCommand(slash.command)
        }
        render()
    }

    /**
     * The sessions (T9) chose [agentId], an agent of this device's Harness: a
     * session open here, or the one a Switch (T10) just continued here. It
     * becomes the session, its terminal what this screen heard of it.
     */
    fun select(agentId: String) {
        if (closed || controller == null || harness != Harness.Open || agentId.isEmpty()) {
            return
        }
        if (session != agentId) {
            forgetDeadline()
            session = agentId
            nextModel = ""
            options = NewAgentChoices()
            terminals.getOrPut(agentId) { BotTerminal() }
            boundTerminals()
            idleTerminal = BotTerminal()
            sheet = null
            notice = null
        }
        read(Read.AGENTS)
        refreshDeadline()
        render()
    }

    fun editCompactFocus(text: String) {
        val shown = sheet as? BotRunSheet.Compact ?: return
        if (!shown.compacting) {
            sheet = shown.copy(focus = text.take(settings.promptMaxCharCount), error = null)
            render()
        }
    }

    /** Compact, on the T11 sheet. */
    fun compact() {
        val shown = sheet as? BotRunSheet.Compact ?: return
        val opened = controller ?: return
        if (shown.compacting) {
            return
        }
        sheet = shown.copy(compacting = true, stopped = false, error = null)
        render()
        val asked = generation
        opened.compact(shown.agentId, shown.focus.trim()) { answer ->
            post {
                if (asked == generation) {
                    val now = sheet as? BotRunSheet.Compact
                    sheet = when (answer) {
                        is BotRead.Ok -> if (now?.agentId == shown.agentId) null else now
                        is BotRead.Failed -> now?.let { it.copy(compacting = false, error = if (it.stopped) null else answer.message) }
                    }
                    read(Read.AGENTS)
                    render()
                }
            }
        }
    }

    /** Re-read this device's model files and effective policy before honoring an explicit local choice. */
    fun chooseLocal(shown: BotAttachedHold) {
        if (ui.attachedHold !== shown || shown.local == null || !ui.ready || ui.sending ||
            controller == null || Read.MODELS in reading || pendingLocal != null
        ) return
        pendingLocal = shown
        read(Read.MODELS)
    }

    /** A model chosen on the /model sheet, or named after /model. */
    fun chooseModel(name: String) {
        val known = models
        val entry = known?.entry(name)
        if (name.isAttachedModel() || entry?.attached == true || (known != null && entry == null)) {
            notice = BotRunNotice.UnknownModel(name)
            render()
            return
        }
        val model = entry?.name ?: name
        val agent = session
        val opened = controller
        if (agent == null || opened == null || harness != Harness.Open) {
            nextModel = model
            sheet = null
            notice = BotRunNotice.NextModel(model)
            render()
            return
        }
        val shown = sheet as? BotRunSheet.Models
        if (shown?.choosing == true) {
            return
        }
        val asked = generation
        val current = currentModel()
        val quote = shown?.quote
        if (current != model && (quote?.to != model || quote.from != current || shown?.agent != agent)) {
            val asking = BotRunSheet.Models(choices = known?.choices.orEmpty(), current = current, agent = agent, choosing = true)
            sheet = asking
            render()
            opened.modelSwitchCost(agent, model) { reply ->
                post {
                    val now = sheet as? BotRunSheet.Models
                    if (asked == generation && session == agent && now?.agent == agent && now.choosing && currentModel() == current) {
                        sheet = when (reply) {
                            is BotRead.Ok -> now.copy(choosing = false, quote = reply.value, current = reply.value.from)
                            is BotRead.Failed -> now.copy(choosing = false, error = reply.message)
                        }
                        render()
                    }
                }
            }
            return
        }
        sheet = shown?.copy(choosing = true, error = null)
        render()
        opened.setModel(agent, model) { answer ->
            post {
                if (asked == generation) {
                    when (answer) {
                        is BotRead.Ok -> {
                            if (sheet is BotRunSheet.Models) {
                                sheet = null
                            }
                            read(Read.AGENTS)
                        }
                        is BotRead.Failed -> {
                            val now = sheet as? BotRunSheet.Models
                            if (now != null) {
                                sheet = now.copy(choosing = false, error = answer.message)
                            } else {
                                notice = BotRunNotice.Failed(BotFailure.MODEL, answer.message)
                            }
                        }
                    }
                    render()
                }
            }
        }
    }

    fun dismissSheet() {
        val shown = sheet
        if ((shown as? BotRunSheet.Disclosure)?.acknowledging == true) {
            return
        }
        sheet = null
        render()
    }

    /** Approve or Deny, on an approval this device may decide. */
    fun decide(approvalId: String, approve: Boolean, review: DeliveryRequest? = null) {
        val opened = controller ?: return
        val item = pending[approvalId] ?: return
        if (review !== item.review) return
        val decision = if (approve) DECISION_APPROVE else DECISION_DENY
        if (approvalId in deciding || decision !in item.decisions || approve && item.files?.allShown == false) {
            return
        }
        deciding = deciding + approvalId
        render()
        val asked = generation
        val complete: (SidecarAnswer) -> Unit = { answer ->
            post {
                if (asked == generation) {
                    deciding = deciding - approvalId
                    when (answer) {
                        is SidecarAnswer.Refused -> notice = BotRunNotice.Failed(BotFailure.DECIDE, answer.message)
                        else -> Unit
                    }
                    read(Read.APPROVALS)
                    render()
                }
            }
        }
        if (review != null) review.decide(decision, complete) else opened.decide(approvalId, decision, complete)
    }

    /** The person's answer to a dialog the run asked: a choice, yes or no, text, or Cancel. */
    fun answer(requestId: String, answer: BotUiAnswer) {
        val opened = controller ?: return
        if (requestId in answering || openRequest(requestId) == null) {
            return
        }
        answering = answering + requestId
        if ((sheet as? BotRunSheet.Disclosure)?.requestId == requestId) {
            sheet = null
        }
        render()
        val asked = generation
        opened.respondUi(requestId, answer) { done ->
            post {
                if (asked == generation) {
                    // the ui_response event closes the dialog; a refusal leaves it open
                    if (done is BotRead.Failed) {
                        answering = answering - requestId
                        notice = BotRunNotice.Failed(BotFailure.ANSWER, done.message)
                        render()
                    }
                }
            }
        }
    }

    /** Read it: the whole text of the disclosure a run asks for, at the version it asks. */
    fun openDisclosure(requestId: String) {
        val request = openRequest(requestId) ?: return
        val disclosure = disclosureFor(request)
        if (disclosure == null) {
            read(Read.DISCLOSURES)
            return
        }
        sheet = BotRunSheet.Disclosure(requestId, disclosure)
        render()
    }

    /** I understand, on the disclosure's sheet: acknowledges exactly the text it shows. */
    fun acknowledge() {
        val shown = sheet as? BotRunSheet.Disclosure ?: return
        val opened = controller ?: return
        if (shown.acknowledging) {
            return
        }
        sheet = shown.copy(acknowledging = true, error = null)
        render()
        val asked = generation
        opened.ackDisclosureShown(shown.disclosure) { answer ->
            post {
                if (asked == generation) {
                    val now = sheet as? BotRunSheet.Disclosure
                    if (now != null && now.requestId == shown.requestId) {
                        sheet = when (answer) {
                            is SidecarAnswer.Done -> null
                            is SidecarAnswer.Refused -> now.copy(acknowledging = false, error = answer.message)
                            else -> now.copy(acknowledging = false)
                        }
                    }
                    read(Read.DISCLOSURES)
                    render()
                }
            }
        }
    }

    /** T25 for the session's plan: from the bar (null), or from a plan card, which names its goal. */
    fun openPlan(target: BotWorkPlanRef?) {
        val source = workSource ?: return
        if (target != null && target.pair != source.pair) {
            return
        }
        closePlanQuietly()
        var observation: AutoCloseable? = null
        val owner = BotWorkPlanOwner.bind(source.pair) { onState, onWithdraw ->
            observation = runCatching { source.subscribeStates(onState, onWithdraw) }.getOrNull()
        }
        val opened = observation ?: return
        plan = OpenPlan(BotRunPlan(owner, target, source.pages), opened)
        render()
    }

    /** Back from T25: the run where it was. */
    fun closePlan() {
        closePlanQuietly()
        render()
    }

    /** The screen is gone. */
    fun close() {
        if (closed) {
            return
        }
        closeController()
        releaseWork()
        closed = true
    }

    private fun deliver(queue: Boolean) {
        val text = draft.trim()
        val opened = controller
        if (text.isEmpty() || sending || opened == null || harness != Harness.Open) {
            return
        }
        val slash = botSlash(text)
        if (slash != null) {
            if (slash !is BotSlash.Unknown) {
                draft = ""
            }
            command(slash)
            return
        }
        // A harness session needs its own task review. Never fall through to an ordinary model or a queued turn.
        if (attachedHold(currentModel()) != null) return
        val agent = session
        notice = null
        sending = true
        render()
        val asked = generation
        if (agent == null) {
            opened.newAgent(nextModel, pickerTask, options) { answer ->
                post {
                    if (asked == generation) {
                        when (answer) {
                            is BotRead.Ok -> {
                                session = answer.value
                                nextModel = ""
                                options = NewAgentChoices()
                                terminals.getOrPut(answer.value) { BotTerminal() }
                                boundTerminals()
                                idleTerminal = BotTerminal()
                                read(Read.AGENTS)
                                sendTo(opened, answer.value, text, Send.PROMPT)
                            }
                            is BotRead.Failed -> failSend(BotFailure.NEW_AGENT, answer.message)
                        }
                    }
                }
            }
            return
        }
        val mode = when {
            !terminalOf(agent).running -> Send.PROMPT
            queue -> Send.FOLLOW_UP
            else -> Send.STEER
        }
        sendTo(opened, agent, text, mode)
    }

    private fun sendTo(opened: BotRunController, agent: String, text: String, mode: Send) {
        val asked = generation
        val answer: (BotRead<Unit>) -> Unit = { read ->
            post {
                if (asked == generation) {
                    when (read) {
                        is BotRead.Ok -> {
                            sending = false
                            draft = ""
                            render()
                        }
                        is BotRead.Failed -> failSend(BotFailure.SEND, read.message)
                    }
                }
            }
        }
        when (mode) {
            Send.PROMPT -> opened.prompt(agent, text, answer)
            Send.STEER -> opened.steer(agent, text, answer)
            Send.FOLLOW_UP -> opened.followUp(agent, text, answer)
        }
    }

    private fun failSend(kind: BotFailure, message: String) {
        sending = false
        notice = BotRunNotice.Failed(kind, message)
        render()
    }

    private fun reconcile() {
        if (closed) {
            return
        }
        val wanted = if (sidecarSurfaceRuns(host)) sidecar else null
        if (wanted !== openSidecar) {
            closeController()
            if (wanted != null) {
                open(wanted)
            }
        }
        if (sidecarSurfaceForgets(host)) {
            forget("")
        }
        render()
    }

    private fun open(next: S) {
        generation += 1
        val opened = generation
        val listener = object : BotRunListener {
            // decoded on the sdk's thread, folded on the main one
            override fun onEvent(json: String) {
                val event = decode(json) ?: return
                post { if (opened == generation) onEvent(event) }
            }

            override fun onModelsChanged() = post { if (opened == generation) read(Read.MODELS) }

            override fun onAgentsChanged() = post { if (opened == generation) read(Read.MEMBER_AGENTS) }

            override fun onApprovalsChanged() = post { if (opened == generation) read(Read.APPROVALS) }

            override fun onDisclosuresChanged() = post { if (opened == generation) read(Read.DISCLOSURES) }
        }
        val nextController = openController(next, listener)
        controller = nextController
        openSidecar = next
        if (nextController.owner != owner) {
            forget(nextController.owner)
        }
        openHarness()
        Read.entries.filter { it != Read.AGENTS }.forEach(::read)
    }

    private fun openHarness() {
        val opened = controller ?: return
        harness = Harness.Opening
        val asked = generation
        opened.openHarness(foreground) { answer ->
            post {
                if (asked == generation) {
                    harness = when (answer) {
                        is BotRead.Ok -> Harness.Open
                        is BotRead.Failed -> Harness.Failed(answer.message)
                    }
                    if (answer is BotRead.Ok) {
                        // the foreground may have changed while it opened
                        opened.setForeground(foreground)
                        read(Read.AGENTS)
                    }
                    render()
                }
            }
        }
    }

    private fun closeController() {
        pendingLocal = null
        modelsCurrent = false
        val opened = controller ?: return
        forgetDeadline()
        controller = null
        openSidecar = null
        generation += 1
        harness = Harness.Closed
        reading.clear()
        readAgain.clear()
        // the Harness closes with its Sidecar, and its agents end with it
        val held = session
        if (held != null) {
            idleTerminal = terminalOf(held).ended(settings)
        }
        session = null
        terminals.clear()
        harnessAgents = listOf()
        pending = mapOf()
        sending = false
        deciding = setOf()
        answering = setOf()
        // what a sheet waits on went with the controller
        sheet = null
        releaseWork()
        opened.close()
    }

    // another person's sidecar, or none: nothing of the last one stays
    private fun forget(nextOwner: String) {
        owner = nextOwner
        forgetDeadline()
        pickerTask = "chat"
        session = null
        nextModel = ""
        options = NewAgentChoices()
        terminals.clear()
        idleTerminal = BotTerminal()
        models = null
        agentCount = null
        balance = null
        harnessAgents = listOf()
        pending = mapOf()
        disclosures = mapOf()
        draft = ""
        sheet = null
        notice = null
        releaseWork()
    }

    private fun forgetDeadline() {
        deadlineRequest++
        deadlineCard = null
        deadlinePending = false
        deadlineError = null
    }

    private fun refreshDeadline() {
        val opened = controller ?: return
        val agent = session ?: return
        val displayed = workPair ?: return
        if (displayed.agent != agent || closed || deadlinePending || harness != Harness.Open) return
        val request = ++deadlineRequest
        val epoch = generation
        opened.runCard(agent) { answer ->
            post {
                if (epoch == generation && request == deadlineRequest && agent == session && controller === opened) {
                    val card = (answer as? BotRead.Ok)?.value
                    deadlineCard = card?.takeIf { it.pair == displayed && displayed == workPair }
                    render()
                }
            }
        }
    }

    /** A double tap, a late callback or a different session cannot repeat a change. */
    fun deadline(action: BotDeadlineAction) {
        val opened = controller ?: return
        val current = deadlineCard ?: return
        if (closed || deadlinePending || harness != Harness.Open || session != action.pair.agent ||
            workPair != action.pair || current.pair != action.pair || current.revision != action.revision) return
        if (action.choice == BotDeadlineAction.Choice.MOVE) {
            val move = action.move ?: return
            if (move.workRevision != current.workRevision) return
            val permitted = if (move.restore) {
                current.move(move.step) == action
            } else {
                current.movable.indices.any { current.move(move.step, it) == action }
            }
            if (!permitted) return
        }
        deadlinePending = true
        deadlineError = null
        val epoch = generation
        val request = ++deadlineRequest
        render()
        opened.changeDeadline(action) { result ->
            post {
                if (epoch == generation && request == deadlineRequest && controller === opened && session == action.pair.agent) {
                    deadlinePending = false
                    deadlineCard = null
                    deadlineError = (result as? BotRead.Failed)?.message
                    refreshDeadline()
                    render()
                }
            }
        }
    }

    /** An event is a hint only. Confirm permission and the exact delivery on this account. */
    private fun confirmFirstPass(event: BotEvent.CardChanged) {
        val opened = controller ?: return
        val pair = BotWorkPair(event.agent, event.firstPassRun)
        if (!pair.valid() || closed || harness != Harness.Open || pair in deliveredNotices) return
        val epoch = generation
        opened.runCard(pair.agent) { answer ->
            post {
                if (!closed && generation == epoch && controller === opened && harness == Harness.Open &&
                    (answer as? BotRead.Ok)?.value?.canNotify(pair) == true && deliveredNotices.add(pair)) {
                    firstPass()
                }
            }
        }
    }

    private fun onEvent(event: BotEvent) {
        if (event is BotEvent.Questions) {
            if (event.agent == session) {
                questions?.update(event.signal)
                if (event.signal.pair != workPair) read(Read.AGENTS)
                render()
            }
            return
        }
        if (event is BotEvent.CardChanged && event.firstPassRun.isNotEmpty()) confirmFirstPass(event)
        val agent = event.agent.ifEmpty { session ?: return }
        if (agent == session && (event is BotEvent.CardChanged || event is BotEvent.AgentStart ||
                event is BotEvent.WorkUpdate || event is BotEvent.Settled)) {
            refreshDeadline()
        }
        val next = terminalOf(agent).apply(event, settings)
        terminals[agent] = if (event is BotEvent.Problems && event.result != null) {
            val pair = workSource?.pair?.takeIf {
                it.valid() && it.agent == event.agent && it.agent == session && it == workPair
            }
            next.copy(resultOwner = pair)
        } else next
        boundTerminals()
        when (event) {
            is BotEvent.ApprovalPending -> read(Read.APPROVALS)
            is BotEvent.Settled -> {
                read(Read.AGENTS)
                read(Read.BALANCE)
                read(Read.APPROVALS)
            }
            is BotEvent.CompactionEnd -> read(Read.AGENTS)
            is BotEvent.MessageEnd -> if (event.role == BotTerminal.ROLE_ASSISTANT) read(Read.AGENTS)
            is BotEvent.UiRequest ->
                if (event.request.method == BotUiRequest.DISCLOSURE && disclosureFor(event.request) == null) {
                    read(Read.DISCLOSURES)
                }
            is BotEvent.UiResponse -> {
                answering = answering - event.id
                if ((sheet as? BotRunSheet.Disclosure)?.requestId == event.id) {
                    sheet = null
                }
            }
            else -> Unit
        }
        render()
    }

    // the terminals held stay within their bound, the session's always among them
    private fun boundTerminals() {
        while (settings.terminalSessionMaxCount < terminals.size) {
            val oldest = terminals.keys.firstOrNull { it != session } ?: return
            terminals.remove(oldest)
        }
    }

    private fun terminalOf(agent: String): BotTerminal = terminals[agent] ?: BotTerminal()

    private fun openRequest(requestId: String): BotUiRequest? {
        val agent = session ?: return null
        return terminalOf(agent).openRequests.firstOrNull { it.request.id == requestId }?.request
    }

    private fun disclosureFor(request: BotUiRequest): BotDisclosure? =
        disclosures[request.disclosureId]?.takeIf { it.version == request.disclosureVersion }

    private fun currentModel(): String {
        val agent = session
        return harnessAgents.firstOrNull { it.agent == agent }?.model?.takeIf { agent != null }
            ?: nextModel.ifEmpty {
                models?.picks?.get(pickerTask)?.let { if (it.isAttachedModel()) it else it.substringBefore('+') }
                    ?: models?.defaultModel.orEmpty()
            }
    }

    private fun attachedHold(modelName: String): BotAttachedHold? {
        val current = models
        val entry = current?.entry(modelName)
        if (!modelName.isAttachedModel() && entry?.attached != true) return null
        val reason = when {
            current == null || !modelsCurrent || current.unreadable -> AttachedHold.REFUSED
            current.teamFloor || entry?.refusedBy == "floor" -> AttachedHold.TEAM
            current.teeOnly || entry?.refusedBy == "tee_only" -> AttachedHold.TEE_ONLY
            entry == null || entry.unavailable.isNotEmpty() -> AttachedHold.REFUSED
            else -> AttachedHold.REVIEW
        }
        return BotAttachedHold(modelName, session, reason, current?.takeIf { modelsCurrent }?.localOffer())
    }

    // one read of each kind at a time; a change while one is under way reads again after it
    private fun read(kind: Read) {
        val opened = controller ?: return
        if (kind == Read.AGENTS && harness != Harness.Open) {
            return
        }
        if (kind in reading) {
            readAgain += kind
            return
        }
        reading += kind
        val asked = generation
        val done: (() -> Unit) -> Unit = { apply ->
            post {
                if (asked == generation) {
                    reading -= kind
                    apply()
                    render()
                    if (readAgain.remove(kind)) {
                        read(kind)
                    }
                }
            }
        }
        when (kind) {
            Read.AGENTS -> opened.harnessAgents { answer ->
                done {
                    if (answer is BotRead.Ok) {
                        harnessAgents = answer.value
                        bindWork(again = true)
                    }
                }
            }
            Read.MODELS -> opened.models { answer ->
                done {
                    val reviewed = pendingLocal
                    pendingLocal = null
                    modelsCurrent = answer is BotRead.Ok && Read.MODELS !in readAgain
                    if (answer is BotRead.Ok) {
                        models = answer.value
                        (sheet as? BotRunSheet.Models)?.let { shown ->
                            sheet = shown.copy(choices = answer.value.choices)
                        }
                        if (modelsCurrent && reviewed?.local != null && reviewed == attachedHold(currentModel()) && !sending) {
                            chooseModel(reviewed.local)
                        }
                    }
                }
            }
            Read.MEMBER_AGENTS -> opened.memberAgents { answer ->
                done {
                    agentCount = when (answer) {
                        is BotRead.Ok -> answer.value
                        is BotRead.Failed -> null
                    }
                }
            }
            Read.BALANCE -> opened.balance { answer ->
                done { if (answer is BotRead.Ok) balance = answer.value }
            }
            Read.APPROVALS -> opened.pendingApprovals { answer ->
                done { if (answer is BotRead.Ok) pending = answer.value.associateBy { it.approvalId } }
            }
            Read.DISCLOSURES -> opened.disclosures { answer ->
                done { if (answer is BotRead.Ok) disclosures = answer.value.associateBy { it.id } }
            }
        }
    }

    // the session's Work follows its agent and the run Agents() names for it. A Work that could not be read (the
    // sign-in or the enrollment not verified yet) is asked [again] at the next read of the agents
    private fun bindWork(again: Boolean = false) {
        val agent = session
        val pair = harnessAgents.firstOrNull { it.agent == agent }?.takeIf { agent != null }
            ?.let { BotWorkPair(it.agent, it.run) }
            ?.takeIf { it.valid() && controller != null && harness == Harness.Open }
        if (pair == workPair && !(again && workUnread)) {
            return
        }
        val changed = workPair != pair
        if (changed) forgetDeadline()
        releaseWork()
        workPair = pair
        if (changed) refreshDeadline()
        val opened = controller ?: return
        pair ?: return
        val asked = generation
        val ask = workAsk
        opened.work(pair) { source ->
            post {
                if (asked == generation && ask == workAsk) {
                    if (source != null && source.pair == pair) {
                        workSource = source
                        workPresenter.bind(source)
                        questions = source.questions?.let { RunQuestions(pair, it, post, ::render) }
                        questions?.refresh()
                        // the bar and the cards open the plan from now on
                        render()
                    } else {
                        workUnread = true
                    }
                }
            }
        }
    }

    private fun releaseWork() {
        questions?.close()
        questions = null
        // an answer to an earlier ask is dropped
        workAsk += 1
        workPair = null
        workSource = null
        workUnread = false
        workPresenter.close()
        closePlanQuietly()
    }

    private fun closePlanQuietly() {
        val open = plan ?: return
        plan = null
        runCatching { open.observation.close() }
    }

    private fun render() {
        if (closed) {
            return
        }
        bindWork()
        val shows = sidecarSurfaceShows(host)
        val body = when {
            !shows -> BotRunBody.Host(sidecarStateWords(host))
            controller == null -> if (idleTerminal.entries.isEmpty()) {
                BotRunBody.Host(sidecarStateWords(host))
            } else {
                BotRunBody.Open
            }
            else -> when (val state = harness) {
                Harness.Closed, Harness.Opening -> BotRunBody.Opening
                is Harness.Failed -> BotRunBody.Failed(state.message)
                Harness.Open -> BotRunBody.Open
            }
        }
        val agent = session
        val row = harnessAgents.firstOrNull { it.agent == agent }?.takeIf { agent != null }
        val modelName = currentModel()
        val entry = models?.entry(modelName)
        val percent = row?.let { botContextPercent(it.contextTokens, it.contextWindow) }
        // the approvals this device may decide: GetPending's, as the run asks them
        val terminal = if (agent == null) idleTerminal else terminalOf(agent)
        val asked = terminal.pendingApprovals.map { it.approvalId }.toSet()
        ui = BotRunUi(
            body = body,
            ready = controller != null && harness == Harness.Open,
            model = modelName.takeIf { it.isNotEmpty() }?.let {
                BotModelPill(botModelShortName(it, entry), botAssurance(entry?.label.orEmpty()))
            },
            agents = agentCount,
            balanceNanoUsd = balance?.balanceNanoUsd,
            session = row?.let {
                BotSessionPill(
                    name = it.name,
                    percent = percent,
                    warn = percent != null && settings.contextWarnPercent <= percent,
                    strength = it.strength,
                    harnessSettings = it.harnessSettings,
                )
            },
            terminal = terminal.takeIf { it.resultOwner == null || it.resultOwner == workSource?.pair }
                ?: terminal.copy(result = null, resultOwner = null),
            sending = sending,
            sheet = sheet,
            notice = notice,
            decidable = pending.filterKeys { it in asked }.filterValues {
                DECISION_APPROVE in it.decisions || DECISION_DENY in it.decisions || it.answerUnsent
            },
            deciding = deciding,
            answering = answering,
            disclosures = disclosures,
            plan = plan?.view,
            planOpens = workSource?.pair,
            sessionAgent = agent,
            choices = options,
            canonicalModel = modelName,
            attachedHold = attachedHold(modelName),
            deadline = deadlineCard?.takeIf { it.pair.agent == agent && it.pair == workPair },
            deadlinePending = deadlinePending,
            deadlineError = deadlineError?.takeIf { agent != null },
            modelTask = if (row == null) pickerTask else row.task.ifEmpty { "chat" },
            questions = questions?.visible().orEmpty(),
            questionOwner = questions,
        )
    }

    private sealed interface Harness {
        data object Closed : Harness
        data object Opening : Harness
        data object Open : Harness
        data class Failed(val message: String) : Harness
    }

    private enum class Read { AGENTS, MODELS, MEMBER_AGENTS, BALANCE, APPROVALS, DISCLOSURES }

    private class OpenPlan(val view: BotRunPlan, val observation: AutoCloseable)

    private enum class Send { PROMPT, STEER, FOLLOW_UP }

    companion object {
        // GetPending's decisions (the sdk's Decide)
        const val DECISION_APPROVE = "approve"
        const val DECISION_DENY = "deny"
    }
}
