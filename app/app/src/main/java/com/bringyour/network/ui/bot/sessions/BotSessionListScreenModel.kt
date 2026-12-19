package com.bringyour.network.ui.bot.sessions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.bot.BotHarnessAgent
import com.bringyour.network.ui.bot.BotModels
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.botSanitize

/** One read as a page shows it. */
internal sealed interface BotSessionPart<out T> {
    data object Loading : BotSessionPart<Nothing>

    // no Harness is open on this device: the run screen (T1) opens it
    data object NoHarness : BotSessionPart<Nothing>

    data object Failed : BotSessionPart<Nothing>

    data class Ready<T>(val value: T) : BotSessionPart<T>
}

/** T10 over T9 or T8: one session's Switch, ContinuePlan's answer shown before Continue is asked. */
internal data class BotSwitchUi(
    // the row it was opened from, or the agent whose card named the run
    val label: String,
    // where it last ran: the row's, then the plan's writer once the plan answers
    val here: Boolean,
    // what the plan shown is for, and what Switch sends
    val spec: BotSessionSpec,
    // ContinuePlan's answer for [spec], null while it is read
    val plan: BotSessionPlan? = null,
    // the plan couldn't be read: the sdk's words, "" for none
    val refusal: String? = null,
    // the person opened the list of models this device may use
    val choosing: Boolean = false,
    // Continue was asked and has not answered
    val switching: Boolean = false,
    // Continue failed: the sdk's words, "" for none
    val failed: String? = null,
    // opened from an agent's card (T8) for one of its runs: which session holds the run is read before anything else
    val resolving: Boolean = false,
) {
    // the model the old run used: the plan's own where no other was chosen
    val oldModel: String
        get() = plan?.let { if (spec.model.isEmpty()) it.model else it.previousModel.ifEmpty { it.model } }.orEmpty()

    // a model this device may use is set: the old one where the catalog names it, else the person's choice
    val modelSet: Boolean get() = plan != null && (plan.previousModelHere || spec.model.isNotEmpty())

    // refused by the plan: the run is live, or whether it is couldn't be read
    val refused: Boolean get() = plan != null && (plan.live || plan.liveUnknown)

    val canSwitch: Boolean
        get() = !switching && plan != null && plan.runId == spec.runId && !refused && modelSet

    override fun toString(): String = "BotSwitchUi"
}

internal data class BotSessionListUi(
    // the sidecar doesn't run: the host's words in place of everything, null while it runs
    val host: SidecarHostState? = null,
    // T9's sessions
    val sessions: BotSessionPart<List<BotSessionRow>> = BotSessionPart.Loading,
    // T2's row for this device
    val harness: BotSessionPart<BotHarnessSummary> = BotSessionPart.Loading,
    val switch: BotSwitchUi? = null,
    val joined: BotSessionJoinUi? = null,
    // the models T10 offers, null until read
    val models: BotModels? = null,
    // an agent of this device's Harness the person chose: T1 takes it as its session, then the page closes
    val selected: String? = null,
) {
    override fun toString(): String = "BotSessionListUi"
}

/**
 * The Bot's sessions (T9), Switch (T10) and this device's harness (T2), and
 * the session of a run an agent's card (T8) opens: main-thread confined, over
 * [BotSessionListController]s that BotSessionListViewModel opens per Sidecar
 * and sign-in. A page's reads are taken when it shows, when the person asks
 * again and when the person opens a run from a card, never polled: Runs with
 * no query runs the storage view, which syncs the history and checks its
 * caps (§24.10). An answer to a binding that has gone is dropped, and a new
 * binding forgets everything the last one showed.
 */
internal class BotSessionListScreenModel(
    // runs a block on the main thread
    private val post: (() -> Unit) -> Unit,
) {
    var ui by mutableStateOf(BotSessionListUi())
        private set

    private val joining = BotSessionJoinModel(post) { ui = ui.copy(joined = it) }
    private var key: Any? = null
    private var controller: BotSessionListController? = null
    private var host: SidecarHostState = SidecarHostState.Off
    private var running = false
    private var generation = 0L
    private val pages = mutableSetOf<String>()
    private val reading = mutableSetOf<Read>()
    private val readAgain = mutableSetOf<Read>()

    private var runs: BotSessionPart<List<BotSessionRun>> = BotSessionPart.Loading
    private var agents: BotSessionPart<List<BotHarnessAgent>> = BotSessionPart.Loading
    private var currentAgent: String? = null

    // which ask of a plan an answer is for
    private var planAsk = 0L

    // each kind's reads, counted as they are asked, and the count of the newest one answered
    private val readsAsked = mutableMapOf<Read, Long>()
    private val readsAnswered = mutableMapOf<Read, Long>()

    // a run an agent's card (T8) opened, waiting for Runs and Agents() asked after it to say which session holds it
    private var opening: Opening? = null

    /**
     * The host's state and the binding it reads under: [next] identifies a
     * Sidecar under one sign-in, null where none is open or signed in, and
     * [open] opens its controller.
     */
    fun setTarget(host: SidecarHostState, next: Any?, open: (() -> BotSessionListController)?) {
        this.host = host
        if (next != key) {
            controller?.close()
            key = next
            running = false
            forget()
            controller = if (next != null && open != null) open() else null
        }
        val was = running
        running = sidecarSurfaceRuns(host) && controller != null
        if (!running) joining.leave()
        if (!running && (sidecarSurfaceForgets(host) || !sidecarSurfaceShows(host))) {
            // what the screen holds shows over a background, under the host's words; otherwise it goes
            forget()
        }
        if (running && !was) {
            readAll()
            // a run opened before the sidecar paused is placed by what is read now
            opening?.let { readFor(it.runId) }
        }
        render()
    }

    /** T1's current session: the agent its terminal shows, null for none. */
    fun setCurrent(agentId: String?) {
        if (currentAgent == agentId) return
        currentAgent = agentId
        // the current session's context and state are Agents()'s
        if (pages.isNotEmpty()) read(Read.AGENTS)
        render()
    }

    /** A page shows: [PAGE_LIST] (T9) reads the sessions and the agents, [PAGE_HARNESSES] (T2) the agents. */
    fun show(page: String) {
        if (!pages.add(page)) return
        readAll()
        render()
    }

    fun hide(page: String) {
        pages.remove(page)
        if (page == PAGE_LIST) joining.leave()
    }

    fun retry() {
        if (runs is BotSessionPart.Failed) runs = BotSessionPart.Loading
        if (agents is BotSessionPart.Failed) agents = BotSessionPart.Loading
        readAll()
        render()
    }

    /** The person chose a session's action: [BotSessionAction.OPEN] selects it, [BotSessionAction.SWITCH] opens T10. */
    fun choose(row: BotSessionRow) {
        if (!running || ui.joined != null || ui.switch != null) return
        val current = (ui.sessions as? BotSessionPart.Ready)?.value?.singleOrNull { it.runId == row.runId }
        if (current != row || PAGE_LIST !in pages) return
        when (row.action) {
            BotSessionAction.UNAVAILABLE -> Unit
            BotSessionAction.JOIN -> {
                val holder = row.holder ?: return
                val source = controller ?: return
                joining.open(holder, row.label.ifEmpty { row.runId }, source.join(row.runId, holder))
            }
            BotSessionAction.OPEN -> row.agentId?.let { ui = ui.copy(selected = it) }
            BotSessionAction.SWITCH -> openSwitch(row)
            BotSessionAction.COMPACT, BotSessionAction.WORKING -> Unit
        }
    }

    /**
     * An agent's card (T8) opened [runId], one of the runs of the agent
     * [label]: the run's session, the run itself or the newest run that
     * continues it, becomes T1's where an agent of this device's Harness holds
     * it, and T10 opens for it otherwise, ContinuePlan's answer shown first as
     * from T9. Which session holds the run, and which agent holds that, is
     * read anew: Runs and Agents() asked after this call answer it, the sheet
     * saying it reads them until then.
     */
    fun openRun(runId: String, label: String) {
        if (!running || runId.isEmpty() || ui.joined != null || ui.switch?.switching == true) return
        planAsk += 1
        ui = ui.copy(switch = BotSwitchUi(label = label, here = false, spec = BotSessionSpec(runId), resolving = true))
        readFor(runId)
    }

    fun leaveJoin() = joining.leave()
    fun sendJoin(text: String) = joining.send(text)

    /** T1 took the selected agent. */
    fun selectedTaken() {
        ui = ui.copy(selected = null)
    }

    /** The list of models this device may use, opened or closed under the model. */
    fun toggleModels() {
        val sheet = ui.switch ?: return
        if (!running || sheet.refusal != null || sheet.switching || sheet.resolving) return
        ui = ui.copy(switch = sheet.copy(choosing = !sheet.choosing))
        if (!sheet.choosing) read(Read.MODELS)
    }

    /** The person chose the model the session goes on with: the plan is read again for it. */
    fun chooseModel(name: String) {
        val sheet = ui.switch ?: return
        if (!running || sheet.refusal != null || sheet.switching || sheet.resolving || name.isEmpty()) return
        val spec = sheet.spec.copy(model = name)
        ui = ui.copy(switch = sheet.copy(spec = spec, plan = null, refusal = null, choosing = false, failed = null))
        plan(spec)
    }

    fun dismissSwitch() {
        val sheet = ui.switch ?: return
        // a Continue under way can't be taken back: the sheet stays until it answers
        if (sheet.switching) return
        planAsk += 1
        opening = null
        ui = ui.copy(switch = null)
    }

    /** Switch: Continue, once, with the spec the plan shown was read for. */
    fun switch() {
        val sheet = ui.switch ?: return
        val opened = controller ?: return
        if (!sheet.canSwitch || !running) return
        ui = ui.copy(switch = sheet.copy(switching = true, failed = null, choosing = false))
        val asked = generation
        val spec = sheet.spec
        opened.continueRun(spec) { answer ->
            post {
                if (asked != generation) return@post
                val now = ui.switch?.takeIf { it.spec == spec }
                when {
                    answer is BotRead.Ok && answer.value != null -> {
                        // the new run is this device's now: T1 takes its agent, and the list shows it at its next read
                        ui = ui.copy(switch = null, selected = answer.value.agentId ?: ui.selected)
                        readAll()
                    }
                    answer is BotRead.Failed -> if (now != null) {
                        ui = ui.copy(switch = now.copy(switching = false, failed = botSanitize(answer.message)))
                    }
                    else -> {
                        // the Harness closed under it
                        runs = BotSessionPart.NoHarness
                        ui = ui.copy(switch = null)
                    }
                }
                render()
            }
        }
    }

    fun close() {
        joining.leave()
        controller?.close()
        controller = null
        key = null
        running = false
        generation += 1
        reading.clear()
        readAgain.clear()
        opening = null
    }

    private fun openSwitch(row: BotSessionRow) {
        if (!running) return
        opening = null
        val spec = BotSessionSpec(row.runId)
        ui = ui.copy(switch = BotSwitchUi(label = row.label, here = row.here, spec = spec))
        read(Read.MODELS)
        plan(spec)
    }

    /**
     * The opened run's session, once Runs and Agents() asked after the card
     * opened it have answered: T1 takes the agent of this device's Harness
     * that holds the session; else T10 opens for the session's newest run,
     * only with a verified free claim on that entry. Where Agents()
     * couldn't be read or no Harness is open, or the history couldn't be read
     * for a run no agent here holds, the sheet says it can't be switched
     * into: nothing is guessed from an older read.
     */
    private fun resolveOpening() {
        val waiting = opening ?: return
        // nothing is opened while the sidecar doesn't run: the reads are asked again when it does
        if (!running) return
        val runsDone = (readsAnswered[Read.RUNS] ?: 0) > waiting.runsAfter
        val agentsDone = (readsAnswered[Read.AGENTS] ?: 0) > waiting.agentsAfter
        if (!runsDone || !agentsDone) return
        opening = null
        val sheet = ui.switch?.takeIf { it.resolving && it.spec.runId == waiting.runId } ?: return
        val held = (agents as? BotSessionPart.Ready)?.value
        val listed = (runs as? BotSessionPart.Ready)?.value
        if (held == null) {
            ui = ui.copy(switch = sheet.copy(resolving = false, refusal = ""))
            return
        }
        // with no history, an agent here that runs the very run is still found
        val rows = botSessionRows(listed.orEmpty(), held, currentAgent, controller?.device.orEmpty())
        val row = botSessionRowFor(rows, listed.orEmpty(), waiting.runId)
        val agentId = row?.agentId
        when {
            row?.action == BotSessionAction.UNAVAILABLE || row?.action == BotSessionAction.JOIN ->
                ui = ui.copy(switch = sheet.copy(resolving = false, refusal = ""))
            agentId != null -> ui = ui.copy(switch = null, selected = agentId)
            row?.action == BotSessionAction.SWITCH && listed != null -> openSwitch(row)
            // A missing row provides no claim evidence, even after a successful history read.
            else -> ui = ui.copy(switch = sheet.copy(resolving = false, refusal = ""))
        }
    }

    // [runId] waits for Runs and Agents() asked from now on: only they say where it is
    private fun readFor(runId: String) {
        opening = Opening(runId, runsAfter = readsAsked[Read.RUNS] ?: 0, agentsAfter = readsAsked[Read.AGENTS] ?: 0)
        read(Read.RUNS)
        read(Read.AGENTS)
    }

    // where the session last ran: the plan's writer where it and this device's id are known, else what was shown
    private fun hereOf(plan: BotSessionPlan, shown: Boolean): Boolean {
        val device = controller?.device.orEmpty()
        return if (plan.writer.isEmpty() || device.isEmpty()) shown else plan.writer == device
    }

    private fun plan(spec: BotSessionSpec) {
        val opened = controller ?: return
        planAsk += 1
        val ask = planAsk
        val asked = generation
        opened.continuePlan(spec) { answer ->
            post {
                if (asked != generation || ask != planAsk) return@post
                val sheet = ui.switch?.takeIf { it.spec == spec } ?: return@post
                ui = ui.copy(
                    switch = when (answer) {
                        is BotRead.Ok -> answer.value?.let { sheet.copy(plan = it, refusal = null, here = hereOf(it, sheet.here)) }
                            ?: sheet.copy(refusal = "")
                        is BotRead.Failed -> sheet.copy(refusal = botSanitize(answer.message))
                    },
                )
            }
        }
    }

    private fun readAll() {
        if (PAGE_LIST in pages) read(Read.RUNS)
        if (pages.isNotEmpty()) read(Read.AGENTS)
    }

    // one read of each kind at a time; an ask while one is under way reads again after it
    private fun read(kind: Read) {
        val opened = controller ?: return
        if (!running) return
        if (kind in reading) {
            readAgain += kind
            return
        }
        reading += kind
        val asked = generation
        val number = (readsAsked[kind] ?: 0) + 1
        readsAsked[kind] = number
        val done: (() -> Unit) -> Unit = { apply ->
            post {
                if (asked == generation) {
                    reading -= kind
                    readsAnswered[kind] = number
                    apply()
                    render()
                    resolveOpening()
                    if (readAgain.remove(kind)) read(kind)
                }
            }
        }
        when (kind) {
            Read.RUNS -> opened.runs { answer -> done { runs = partOf(answer) } }
            Read.AGENTS -> opened.agents { answer -> done { agents = partOf(answer) } }
            Read.MODELS -> opened.models { answer ->
                done { if (answer is BotRead.Ok) ui = ui.copy(models = answer.value) }
            }
        }
    }

    private fun <T> partOf(answer: BotRead<T?>): BotSessionPart<T> = when (answer) {
        is BotRead.Ok -> answer.value?.let { BotSessionPart.Ready(it) } ?: BotSessionPart.NoHarness
        is BotRead.Failed -> BotSessionPart.Failed
    }

    // an answer under way when the screen forgets is dropped with what it held
    private fun forget() {
        joining.leave()
        generation += 1
        reading.clear()
        readAgain.clear()
        runs = BotSessionPart.Loading
        agents = BotSessionPart.Loading
        planAsk += 1
        opening = null
        ui = BotSessionListUi()
    }

    private fun render() {
        if (!running && runs !is BotSessionPart.Ready) {
            ui = ui.copy(host = host)
            return
        }
        val listed = runs
        val held = agents
        val sessions: BotSessionPart<List<BotSessionRow>> = when {
            listed is BotSessionPart.NoHarness || held is BotSessionPart.NoHarness -> BotSessionPart.NoHarness
            listed is BotSessionPart.Ready -> BotSessionPart.Ready(
                botSessionRows(
                    runs = listed.value,
                    agents = (held as? BotSessionPart.Ready)?.value.orEmpty(),
                    currentAgent = currentAgent,
                    device = controller?.device.orEmpty(),
                ),
            )
            listed is BotSessionPart.Failed -> BotSessionPart.Failed
            else -> BotSessionPart.Loading
        }
        val harness: BotSessionPart<BotHarnessSummary> = when (held) {
            is BotSessionPart.Ready -> BotSessionPart.Ready(botHarnessSummary(held.value))
            BotSessionPart.NoHarness -> BotSessionPart.Ready(botHarnessSummary(null))
            BotSessionPart.Failed -> BotSessionPart.Failed
            BotSessionPart.Loading -> BotSessionPart.Loading
        }
        ui = ui.copy(host = if (running) null else host, sessions = sessions, harness = harness)
    }

    private enum class Read { RUNS, AGENTS, MODELS }

    // a run a card opened, and the reads of each kind asked before it, whose answers can't say where it is now
    private class Opening(val runId: String, val runsAfter: Long, val agentsAfter: Long) {
        override fun toString(): String = "Opening"
    }

    companion object {
        const val PAGE_LIST = "list"
        const val PAGE_HARNESSES = "harnesses"
    }
}
