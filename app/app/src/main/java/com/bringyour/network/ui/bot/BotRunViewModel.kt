package com.bringyour.network.ui.bot

import com.bringyour.network.ui.bot.amplifiers.NewAgentChoices

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import kotlinx.serialization.decodeFromString
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.bot.agents.BotHarnessHolder
import com.bringyour.network.ui.bot.files.BotFileHost
import com.bringyour.network.ui.bot.files.BotFileScreenModel
import com.bringyour.network.ui.bot.files.BotFileSdk
import com.bringyour.network.ui.bot.limit.ComingPlanLimitController
import com.bringyour.network.ui.bot.limit.PlanLimitController
import com.bringyour.network.ui.bot.limit.PlanLimitScreenModel
import com.bringyour.network.ui.bot.review.ApprovalFiles
import com.bringyour.network.ui.bot.review.ApprovalFilesShown
import com.bringyour.network.ui.bot.review.DELIVERY_REVIEW
import com.bringyour.network.ui.bot.review.DeliveryRequest
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarAgentsListener
import com.bringyour.sdk.SidecarApprovalListener
import com.bringyour.sdk.SidecarDisclosuresListener
import com.bringyour.sdk.SidecarHarness
import com.bringyour.sdk.SidecarHarnessListener
import com.bringyour.sdk.SidecarModelsListener
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The Bot's run screen (T1): binds [BotRunScreenModel] to the sidecar host,
 * the open Sidecar and the app's lifecycle, which the Harness hears at each
 * change (SetForeground).
 *
 * The sdk's calls block (they read the sealed store, and a prompt waits for
 * the run to take it), so each runs on a worker thread and its answer is
 * posted to the main thread. What the person writes and what the run shows
 * live here, in memory, and are never saved or logged.
 */
@HiltViewModel
class BotRunViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deviceManager: DeviceManager,
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val harnesses: BotHarnessHolder,
) : ViewModel() {

    internal val settings = BotRunSettings.default()
    internal val threads = BotThreadModel()

    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "bot-run") }

    // File operations and draft state belong to the bound SDK device.
    internal val fileHost = BotFileHost(context)
    internal val files = BotFileScreenModel()
    private val removeFileDeviceListener = deviceManager.addDeviceChangeListener {
        viewModelScope.launch { bindFiles() }
    }
    private var fileAccess by mutableStateOf<BotFileSdk?>(null)

    /** Only a running enrollment on this exact app sign-in may retain an editor. */
    private fun bindFiles() {
        if (fileAccess?.current() == true) return
        files.bind(null)
        fileAccess = null
        val device = deviceManager.device ?: return
        val sidecar = access.sidecar.value ?: return
        val signIn = access.teamSignIn(sidecar) ?: return
        val enrollment = access.memberEnrollment(sidecar) ?: return
        val bound = runCatching { BotFileSdk(
            device, sidecar, fileHost,
            observation = {
                deviceManager.device === device && access.sidecar.value === sidecar && signIn.current && enrollment.observationCurrent &&
                    sidecarSurfaceRuns(host.state.value)
            },
            member = enrollment::verifiedForRead,
        ) }.getOrNull() ?: return
        if (bound.current()) {
            fileAccess = bound
            files.bind(bound)
        } else bound.close()
    }

    /** The thread page re-read the selected row. The editor also checks its own current
     * native device, active session and exact card before exposing this one draft. */
    internal fun openThreadDraft(id: String) {
        val bound = fileAccess ?: return
        val row = threads.ui.review?.rows?.singleOrNull {
            it.id == id && it.kind == "work" && it.open && it.what == "editor draft" && !it.unverified
        } ?: return
        val path = row.paths.singleOrNull()?.takeIf { it.isNotBlank() && it == it.trim() } ?: return
        val agent = if (path.startsWith("ur://")) "" else ui.sessionAgent?.takeIf { it.isNotBlank() } ?: return
        val current = {
            bound === fileAccess && bound.current() && threads.ui.showing &&
                (agent.isEmpty() || agent == ui.sessionAgent) &&
                threads.ui.review?.rows?.singleOrNull { it.id == id } == row
        }
        viewModelScope.launch {
            if (current() && bound.previewDraft(path, agent, row.device, id) && current()) {
                files.openDraft(path, agent, id, current)
            }
        }
    }

    internal fun openFile(path: String, agent: String) {
        files.show(path, agent, exact = true)
    }

    private val model = BotRunScreenModel<Sidecar>(
        openFile = { words, agent -> files.show(words, agent) },
        openController = { sidecar, listener ->
            SdkBotRunController(
                sidecar = sidecar,
                worker = worker,
                workspace = File(context.cacheDir, WORKSPACE_DIRECTORY),
                languageTag = { context.resources.configuration.locales[0].toLanguageTag() },
                listener = listener,
                host = host,
                access = access,
                scope = viewModelScope,
                harnesses = harnesses,
            )
        },
        firstPass = { showBotFirstPass(context) },
        decode = BotEvents::decode,
        post = { block -> viewModelScope.launch { block() } },
        settings = settings,
    )

    // T23's cards: a plan's limit that stopped a run, read while the run shows
    internal val limits = PlanLimitScreenModel(post = { block -> viewModelScope.launch { block() } })

    // the open Sidecar's limits, closed with it
    private var boundLimits: PlanLimitController? = null

    internal fun resumePicker(task: String) = model.resumePicker(task)

    internal val ui: BotRunUi get() = model.ui
    val draft: String get() = model.draft
    internal val work: BotWorkUi get() = model.work

    internal val actions: BotRunActions = object : BotRunActions {
        override fun retry() = model.retry()
        override fun editDraft(text: String) = model.editDraft(text)
        override fun nextSession(options: NewAgentChoices) = model.nextSession(options)
        override fun send() = model.send()
        override fun queue() = model.queue()
        override fun abort() = model.abort()
        override fun deadline(action: BotDeadlineAction) = model.deadline(action)
        override fun command(slash: BotSlash) = model.command(slash)
        override val fileCards: BotFileSdk? get() = fileAccess

        override fun file(path: String, agent: String) {
            if (ui.sessionAgent.orEmpty() == agent) openFile(path, agent)
        }
        override fun dismissNotice() = model.dismissNotice()
        override fun editCompactFocus(text: String) = model.editCompactFocus(text)
        override fun compact() = model.compact()
        override fun chooseModel(name: String) = model.chooseModel(name)
        override fun chooseLocal(shown: BotAttachedHold) = model.chooseLocal(shown)
        override fun dismissSheet() = model.dismissSheet()
        override fun decide(approvalId: String, approve: Boolean) = model.decide(approvalId, approve)
        override fun decideDelivery(approvalId: String, review: DeliveryRequest, approve: Boolean) =
            model.decide(approvalId, approve, review)
        override fun answer(requestId: String, answer: BotUiAnswer) = model.answer(requestId, answer)
        override fun openDisclosure(requestId: String) = model.openDisclosure(requestId)
        override fun acknowledge() = model.acknowledge()
        override fun openPlan(target: BotWorkPlanRef?) = model.openPlan(target)
        override fun closePlan() = model.closePlan()
    }

    /** The sessions (T9) chose [agentId], an agent of this device's Harness, as the session. */
    internal fun selectSession(agentId: String) = model.select(agentId)

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect {
                    val owner = access.sidecar.value
                    val signIn = owner?.let { access.teamSignIn(it) }
                    if (owner == null || signIn == null || !signIn.current || !sidecarSurfaceRuns(host.state.value)) {
                        threads.bind(null)
                    } else {
                        threads.bind(SdkBotThreadSource(owner, access, {
                            signIn.current && sidecarSurfaceRuns(host.state.value)
                        }, worker, viewModelScope))
                    }
                }
        }
        viewModelScope.launch { host.state.collect { model.setHost(it) } }
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { bindFiles() }
        }
        viewModelScope.launch {
            access.sidecar.collect {
                model.setSidecar(it)
                bindLimits(it)
            }
        }
        viewModelScope.launch {
            ProcessLifecycleOwner.get().lifecycle.currentStateFlow.collect {
                model.setForeground(it.isAtLeast(Lifecycle.State.STARTED))
            }
        }
    }

    // the limits follow the open Sidecar: the sdk reports no plan's limit yet (AN-133), so the run draws no card
    private fun bindLimits(sidecar: Sidecar?) {
        boundLimits?.close()
        boundLimits = sidecar?.let { ComingPlanLimitController() }
        limits.setTarget(boundLimits)
    }

    override fun onCleared() {
        files.bind(null)
        removeFileDeviceListener()
        threads.bind(null)
        model.close()
        limits.close()
        boundLimits?.close()
        // what is under way ends with its answer dropped
        worker.shutdown()
        super.onCleared()
    }

    private companion object {
        // the Harness's workspaces, under the app's cache
        const val WORKSPACE_DIRECTORY = "harness"
    }
}

/** What the run screen lets the person do. */
internal interface BotRunActions {
    fun retry()
    fun editDraft(text: String)
    fun nextSession(options: NewAgentChoices) = Unit
    fun send()
    fun queue()
    fun abort()
    fun deadline(action: BotDeadlineAction) = Unit
    fun command(slash: BotSlash)
    val fileCards: BotFileSdk? get() = null
    fun file(path: String, agent: String) = Unit
    fun dismissNotice()
    fun editCompactFocus(text: String)
    fun compact()
    fun chooseModel(name: String)
    fun chooseLocal(shown: BotAttachedHold) = Unit
    fun dismissSheet()
    fun decide(approvalId: String, approve: Boolean)
    fun decideDelivery(approvalId: String, review: DeliveryRequest, approve: Boolean) = Unit
    fun answer(requestId: String, answer: BotUiAnswer)
    fun openDisclosure(requestId: String)
    fun acknowledge()

    // T25 for the session's plan: from the bar (null), or from a plan card, at the goal it shows
    fun openPlan(target: BotWorkPlanRef?)
    fun closePlan()
}

/**
 * [BotRunController] over the sdk's Sidecar and the Harness it opens, its
 * calls on [worker]. An exception of the sdk's is the call's refusal, with
 * its message as the sdk wrote it; a listener never throws back across the
 * binding, which would end the process. Nothing of a prompt, an answer or an
 * error is logged.
 */
private class SdkBotRunController(
    private val sidecar: Sidecar,
    private val worker: ExecutorService,
    private val workspace: File,
    private val languageTag: () -> String,
    private val listener: BotRunListener,
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val scope: CoroutineScope,
    private val harnesses: BotHarnessHolder,
) : BotRunController {
    private val subs = SidecarSubs()

    // set once, on the worker, by openHarness
    @Volatile
    private var harness: SidecarHarness? = null

    // closed: the Work read through it shows no more
    @Volatile
    private var closed = false

    override val owner: String = runCatching { sidecar.sidecarId?.idStr }.getOrNull().orEmpty()

    init {
        worker.executeOrDrop {
            subs.add { sidecar.models().addListener(SidecarModelsListener { runCatching { listener.onModelsChanged() } }) }
            subs.add {
                sidecar.agents().addListener(object : SidecarAgentsListener {
                    override fun onThreadMessage(messageJson: String?) = Unit
                    override fun onNotification(notificationJson: String?) = Unit
                    override fun onAgentsChanged() {
                        runCatching { listener.onAgentsChanged() }
                    }
                })
            }
            subs.add {
                sidecar.approvals.addPendingListener(
                    SidecarApprovalListener { runCatching { listener.onApprovalsChanged() } },
                )
            }
            subs.add {
                sidecar.addDisclosuresListener(SidecarDisclosuresListener { runCatching { listener.onDisclosuresChanged() } })
            }
        }
    }

    override fun openHarness(foreground: Boolean, answer: (BotRead<Unit>) -> Unit) = read(answer) {
        if (harness == null) {
            workspace.mkdirs()
            val opened = sidecar.newHarness(BotRunJson.harnessSettings(workspace.absolutePath, foreground))
            subs.add {
                opened.addListener(SidecarHarnessListener { json -> runCatching { listener.onEvent(json.orEmpty()) } })
            }
            harness = opened
            // T8 reads an agent's runs through it, never opening a Harness of its own
            harnesses.publish(sidecar, opened) { closed }
        }
        BotRead.Ok(Unit)
    }

    override fun setForeground(foreground: Boolean) {
        worker.executeOrDrop { runCatching { harness?.setForeground(foreground) } }
    }

    override fun harnessAgents(answer: (BotRead<List<BotHarnessAgent>>) -> Unit) = read(answer) {
        BotRead.Ok(BotRunJson.harnessAgents(opened().agents()))
    }

    override fun newAgent(model: String, task: String, answer: (BotRead<String>) -> Unit) = read(answer) {
        BotRead.Ok(opened().newAgent(BotRunJson.agentSpec(model, task)))
    }

    override fun newAgent(model: String, task: String, options: NewAgentChoices, answer: (BotRead<String>) -> Unit) =
        read(answer) { BotRead.Ok(opened().newAgent(BotRunJson.agentSpec(model, task, options))) }

    override fun prompt(agentId: String, text: String, answer: (BotRead<Unit>) -> Unit) =
        act(answer) { opened().prompt(agentId, text) }

    override fun steer(agentId: String, text: String, answer: (BotRead<Unit>) -> Unit) =
        act(answer) { opened().steer(agentId, text) }

    override fun followUp(agentId: String, text: String, answer: (BotRead<Unit>) -> Unit) =
        act(answer) { opened().followUp(agentId, text) }

    override fun runCard(agentId: String, answer: (BotRead<BotDeadlineCard>) -> Unit) = read(answer) {
        BotRead.Ok(BotDeadlineJson.decode(agentId, opened().runCard(agentId)))
    }

    override fun changeDeadline(action: BotDeadlineAction, answer: (BotRead<Unit>) -> Unit) = act(answer) {
        val pair = action.pair
        when (action.choice) {
            BotDeadlineAction.Choice.MOVE -> {
                val move = requireNotNull(action.move)
                opened().movePlanStep(pair.agent, pair.run, action.revision, move.workRevision, move.step, move.before, move.restore)
            }
            BotDeadlineAction.Choice.REVIEW -> opened().reviewFirstPass(pair.agent, pair.run, action.revision)
            else -> opened().changeDeadline(pair.agent, pair.run, action.json())
        }
    }

    override fun abort(agentId: String) {
        worker.executeOrDrop { runCatching { harness?.abort(agentId) } }
    }

    override fun modelSwitchCost(agentId: String, model: String, answer: (BotRead<BotModelSwitch>) -> Unit) = read(answer) {
        val estimate = SidecarJson.decodeFromString<BotModelSwitch>(opened().modelSwitchCost(agentId, model))
        check(estimate.to == model && estimate.cached in 0..100 && estimate.tokens >= 0 && estimate.write >= 0 && estimate.read >= 0)
        BotRead.Ok(estimate)
    }

    override fun setModel(agentId: String, model: String, answer: (BotRead<Unit>) -> Unit) =
        act(answer) { opened().setModel(agentId, model) }

    override fun compact(agentId: String, focus: String, answer: (BotRead<Unit>) -> Unit) =
        act(answer) { opened().compact(agentId, focus) }

    override fun respondUi(requestId: String, answer: BotUiAnswer, done: (BotRead<Unit>) -> Unit) =
        act(done) { opened().respondUi(requestId, BotRunJson.uiAnswer(answer)) }

    override fun models(answer: (BotRead<BotModels>) -> Unit) = read(answer) {
        val models = sidecar.models()
        BotRead.Ok(BotRunJson.models(models.settings(), models.catalog()))
    }

    override fun memberAgents(answer: (BotRead<BotAgentCount>) -> Unit) = read(answer) {
        BotRead.Ok(BotRunJson.agentCount(sidecar.agents().list()))
    }

    override fun balance(answer: (BotRead<BotBalance>) -> Unit) = read(answer) {
        BotRunJson.balance(sidecar.compute().balance())?.let { BotRead.Ok(it) } ?: BotRead.Failed("")
    }

    private val filesShown = ApprovalFilesShown()

    override fun pendingApprovals(answer: (BotRead<List<BotPendingApproval>>) -> Unit) = read(answer) {
        val approvals = sidecar.approvals
        val list = approvals.pending
        BotRead.Ok(
            (0L until list.len()).mapNotNull { i ->
                val item = list.get(i) ?: return@mapNotNull null
                val id = item.approvalId?.idStr ?: return@mapNotNull null
                val review = if (item.action == DELIVERY_REVIEW) {
                    val signed = access.teamSignIn(sidecar)?.takeIf { it.current } ?: return@mapNotNull null
                    val enrollment = access.memberEnrollment(sidecar) ?: return@mapNotNull null
                    DeliveryRequest.read(item, approvals, worker) {
                        !closed && access.sidecar.value === sidecar && signed.current && enrollment.observationCurrent &&
                            enrollment.verifiedForRead() && access.sidecar.value === sidecar && signed.current
                    } ?: return@mapNotNull null
                } else null
                val decisions = item.decisions
                BotPendingApproval(
                    approvalId = id,
                    review = review,
                    kind = item.kind.orEmpty(),
                    text = botSanitize(item.text.orEmpty()),
                    decisions = if (decisions == null) setOf() else (0L until decisions.len()).map { decisions.get(it) }.toSet(),
                    answerUnsent = item.answerUnsent,
                    files = ApprovalFiles.of(item, approvals, worker, filesShown) { !closed && access.sidecar.value === sidecar },
                )
            },
        )
    }

    override fun decide(approvalId: String, decision: String, answer: (SidecarAnswer) -> Unit) {
        worker.executeOrDrop {
            val asked = runCatching {
                sidecar.approvals.decide(Sdk.parseId(approvalId), decision) { result, error ->
                    runCatching { answer(sidecarAnswerOf(result, error)) }
                }
            }
            asked.onFailure { answer(SidecarAnswers.ofError(it.message)) }
        }
    }

    override fun disclosures(answer: (BotRead<List<BotDisclosure>>) -> Unit) = read(answer) {
        sidecar.setDisclosureLocale(languageTag())
        BotRead.Ok(BotRunJson.disclosures(sidecar.disclosures()))
    }

    override fun ackDisclosureShown(disclosure: BotDisclosure, answer: (SidecarAnswer) -> Unit) {
        worker.executeOrDrop {
            answer(
                try {
                    sidecar.ackDisclosureShown(disclosure.id, disclosure.version, disclosure.revision, disclosure.locale)
                    SidecarAnswer.Done("")
                } catch (e: Throwable) {
                    SidecarAnswers.ofError(e.message)
                },
            )
        }
    }

    override fun work(pair: BotWorkPair, answer: (BotRunWorkSource?) -> Unit) {
        val opened = harness
        if (opened == null || closed) {
            answer(null)
            return
        }
        scope.launch {
            val source = runCatching {
                BotLocalWorkSource.open(sidecar, opened, pair, host, access, scope) { !closed && harness === opened }
            }.getOrNull()
            answer(source)
        }
    }

    // the Harness's agents end with the Sidecar
    override fun close() {
        closed = true
        // after closed: a Harness opened from here on is never published, so none outlives this controller in T8
        harness?.let(harnesses::forget)
        worker.executeOrDrop { subs.close() }
    }

    private fun opened(): SidecarHarness = harness ?: throw IllegalStateException()

    private fun <T> read(answer: (BotRead<T>) -> Unit, call: () -> BotRead<T>) {
        worker.executeOrDrop {
            answer(
                try {
                    call()
                } catch (e: Throwable) {
                    BotRead.Failed(e.message.orEmpty())
                },
            )
        }
    }

    private fun act(answer: (BotRead<Unit>) -> Unit, call: () -> Unit) = read(answer) {
        call()
        BotRead.Ok(Unit)
    }
}
