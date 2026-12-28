package com.bringyour.network.ui.bot.run

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.bot.agents.BotApproval
import com.bringyour.network.ui.bot.agents.BotApprovalsUi
import com.bringyour.network.ui.bot.agents.SdkBotApprovalsController
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenUi
import com.bringyour.network.ui.bot.leftopen.SdkBotLeftOpenController
import com.bringyour.network.ui.bot.programs.PlanUi
import com.bringyour.network.ui.bot.programs.planController
import com.bringyour.network.ui.bot.review.DeliveriesActions
import com.bringyour.network.ui.bot.review.DeliveriesUi
import com.bringyour.network.ui.bot.review.deliveriesController
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarAgentApprovalsViewController
import com.bringyour.sdk.SidecarBotRunViewController
import com.bringyour.sdk.SidecarDeliveriesViewController
import com.bringyour.sdk.SidecarLeftOpenViewController
import com.bringyour.sdk.SidecarPlanViewController
import com.bringyour.sdk.SidecarRunDeadlineViewController
import com.bringyour.sdk.SidecarRunQuestionsViewController
import com.bringyour.sdk.SidecarRunRequestsViewController
import com.bringyour.sdk.SidecarSessionThreadViewController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The sdk's controllers of T1, for the person signed in: the run around its
 * transcript, the transcript of the session shown, its deadline, what it
 * asked and what it waits for. The run's controller says which session shows,
 * and the others follow it: each new session has a transcript of its own.
 *
 * Main thread, and on [scope]'s, which is the view model's.
 */
internal class BotRunPages(
    private val scope: CoroutineScope,
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    // the folder this phone's harness works in, made before it opens
    workspace: () -> String,
) : AutoCloseable {
    val run: SidecarPage<*, SidecarBotRunViewController, BotRunUi> = sidecarPage(
        scope, host, access,
        open = { sidecar, api -> sidecar.openBotRunViewController(api, workspace(), true) },
        adapt = ::SdkBotRunController,
    )
    val deadline: SidecarPage<*, SidecarRunDeadlineViewController, BotRunDeadlineUi> = sidecarPage(
        scope, host, access, open = { sidecar, api -> sidecar.openRunDeadlineViewController(api) }, adapt = ::SdkBotRunDeadlineController,
    )
    val questions: SidecarPage<*, SidecarRunQuestionsViewController, BotRunQuestionsUi> = sidecarPage(
        scope, host, access, open = { sidecar, api -> sidecar.openRunQuestionsViewController(api) }, adapt = ::SdkBotRunQuestionsController,
    )
    val requests: SidecarPage<*, SidecarRunRequestsViewController, BotRunRequestsUi> = sidecarPage(
        scope, host, access, open = { sidecar, api -> sidecar.openRunRequestsViewController(api) }, adapt = ::SdkBotRunRequestsController,
    )

    /** What this run's agent asks the person to approve. */
    val approvals: SidecarPage<*, SidecarAgentApprovalsViewController, BotApprovalsUi> = sidecarPage(
        scope, host, access, open = { sidecar, api -> sidecar.openAgentApprovalsViewController(api) }, adapt = ::SdkBotApprovalsController,
    )

    /** What runs would send although their review failed (T71), of which T1 shows this run's. */
    val deliveries: SidecarPage<*, SidecarDeliveriesViewController, DeliveriesUi> = sidecarPage(
        scope, host, access, open = { sidecar, api -> sidecar.openDeliveriesViewController(api) }, adapt = ::deliveriesController,
    )

    /** What the Bot left open, of which T1 shows the count. */
    val leftOpen: SidecarPage<*, SidecarLeftOpenViewController, BotLeftOpenUi> = sidecarPage(
        scope, host, access, open = { sidecar, api -> sidecar.openLeftOpenViewController(api) }, adapt = ::SdkBotLeftOpenController,
    )

    /** The transcript of the session shown, null while there is no session. */
    var thread: SidecarPage<*, SidecarSessionThreadViewController, BotThreadUi>? by mutableStateOf(null)
        private set

    /** The plan of the session's run, whose progress shows over it (T26), null while it has no run. */
    var plan: SidecarPage<*, SidecarPlanViewController, PlanUi>? by mutableStateOf(null)
        private set

    /** The agent whose session shows, "" for none. */
    val agentId: String get() = run.snapshot?.session?.agentId.orEmpty()

    init {
        scope.launch { snapshotFlow { agentId }.distinctUntilChanged().collect(::showThread) }
        scope.launch { snapshotFlow { agentId to run.snapshot?.session?.runId.orEmpty() }.distinctUntilChanged().collect { (agent, runId) -> showPlan(agent, runId) } }
        scope.launch {
            // a controller opened anew, as after a background, is told again
            snapshotFlow {
                agentId to listOf(deadline.holder, questions.holder, requests.holder, approvals.holder)
            }.distinctUntilChanged().collect { (agent) ->
                deadline.controller?.setAgent(agent)
                questions.controller?.setAgent(agent)
                requests.controller?.setAgent(agent)
                // no session is every agent to it, whose requests are the agents' feed's to show
                if (agent.isNotEmpty()) approvals.controller?.setAgent(agent)
            }
        }
    }

    private fun showThread(agentId: String) {
        thread?.close()
        thread = if (agentId.isEmpty()) null else {
            sidecarPage(
                scope, host, access,
                open = { sidecar, api -> sidecar.openSessionThreadViewController(api, agentId, "") },
                adapt = ::SdkBotThreadController,
                isLoading = { it.read.isLoading },
            )
        }
    }

    private fun showPlan(agentId: String, runId: String) {
        plan?.close()
        plan = if (agentId.isEmpty() || runId.isEmpty()) null else {
            sidecarPage(scope, host, access, open = { sidecar, api -> sidecar.openRunPlanViewController(api, agentId, runId) }, adapt = ::planController)
        }
    }

    override fun close() {
        thread?.close()
        plan?.close()
        listOf(run, deadline, questions, requests, approvals, deliveries, leftOpen).forEach { it.close() }
    }
}

/** What the page calls, on whichever controller is open: null over a background, when nothing can be done. */
internal class BotRunCalls(private val pages: BotRunPages) : BotRunActions, BotRunDeadlineActions, BotRunQuestionActions, BotRunRequestActions, DeliveriesActions {
    /** The card whose deadline is being changed to another time. */
    var changing: BotRunCard? by mutableStateOf(null)

    /** The notice that is open whole, by its request. */
    var disclosing: String by mutableStateOf("")

    private val run get() = pages.run.controller
    private val thread get() = pages.thread?.controller
    private val due get() = pages.deadline.controller
    private val questions get() = pages.questions.controller
    private val requests get() = pages.requests.controller

    override fun retry() {
        run?.retry()
        requests?.retry()
    }

    override fun send() = run?.send() ?: Unit
    override fun queue() = run?.queue() ?: Unit
    override fun stopTurn() = run?.stopTurn() ?: Unit
    override fun goOn(words: String) = run?.goOn(words) ?: Unit
    override fun dismissNotice() = run?.dismissNotice() ?: Unit
    override fun stopJob(jobId: String) = run?.stopJob(jobId) ?: Unit
    override fun takeBack(messageId: String) = run?.takeBack(messageId) ?: Unit
    override fun command(id: String) = run?.runCommand(id) ?: Unit
    override fun chooseLocalModel(name: String) = run?.chooseLocalModel(name) ?: Unit
    override fun loadOlder() = thread?.loadOlder() ?: Unit
    override fun loadNewer() = thread?.loadNewer() ?: Unit
    override fun goToNewest() = thread?.goToNewest() ?: Unit
    override fun setAtNewest(atNewest: Boolean) = thread?.setAtNewest(atNewest) ?: Unit

    override fun extend(card: BotRunCard, minutes: Long) = due?.extend(card.runId, card.revision, minutes) ?: Unit
    override fun change(card: BotRunCard) {
        changing = card
    }
    override fun setDue(card: BotRunCard, dueMillis: Long) = due?.setDue(card.runId, card.revision, dueMillis) ?: Unit
    override fun removeDue(card: BotRunCard) = due?.removeDue(card.runId, card.revision) ?: Unit
    override fun stop(card: BotRunCard) = due?.stopRun(card.runId, card.revision) ?: Unit
    override fun review(card: BotRunCard) = due?.review(card.runId, card.revision) ?: Unit
    override fun moveStep(card: BotRunCard, stepId: String, beforeStepId: String) = due?.moveStep(card.runId, card.revision, stepId, beforeStepId) ?: Unit
    override fun moveBack(card: BotRunCard, stepId: String) = due?.moveBack(card.runId, card.revision, stepId) ?: Unit

    override fun choose(key: String, part: Int, option: Int, chosen: Boolean) = questions?.choose(key, part.toLong(), option.toLong(), chosen) ?: Unit
    override fun setOther(key: String, part: Int, chosen: Boolean, text: String) = questions?.setOther(key, part.toLong(), chosen, text) ?: Unit
    override fun send(key: String) = questions?.send(key) ?: Unit
    override fun sendRecommended(key: String) = questions?.sendRecommended(key) ?: Unit

    override fun choose(key: String, option: String) = requests?.choose(key, option) ?: Unit
    override fun confirm(key: String, confirmed: Boolean) = requests?.confirm(key, confirmed) ?: Unit
    override fun setText(key: String, text: String) = requests?.setText(key, text) ?: Unit
    override fun sendText(key: String) = requests?.sendText(key) ?: Unit
    override fun cancel(key: String) = requests?.cancel(key) ?: Unit
    override fun openDisclosure(key: String) {
        disclosing = key
    }
    override fun acknowledge(key: String, disclosure: BotRunDisclosure) =
        requests?.acknowledge(key, disclosure.textVersion, disclosure.textRevision, disclosure.locale) ?: Unit
    override fun setAlwaysWait(plan: String, wait: Boolean) = requests?.setAlwaysWait(plan, wait) ?: Unit

    fun decide(approval: BotApproval, approve: Boolean) =
        pages.approvals.controller?.decide(approval.key, approval.version, if (approve) "approve" else "deny") ?: Unit

    override fun send(key: String, revision: Long) = pages.deliveries.controller?.send(key, revision) ?: Unit
    override fun refuse(key: String, revision: Long) = pages.deliveries.controller?.refuse(key, revision) ?: Unit

    fun readDisclosure(id: String) = requests?.readDisclosure(id) ?: Unit
    fun setDraft(text: String) = run?.setDraft(text) ?: Unit
    fun show(agentId: String) = run?.setAgent(agentId) ?: Unit
    fun chooseModel(name: String) = run?.chooseModel(name) ?: Unit
    fun confirmModel(version: Long) = run?.confirmModel(version) ?: Unit
    fun cancelModel() = run?.cancelModel() ?: Unit
    fun setTask(taskId: String) = run?.setTask(taskId) ?: Unit
    fun setFallback(model: String) = run?.setFallback(model) ?: Unit
    fun setSingleAttempt(singleAttempt: Boolean) = run?.setSingleAttempt(singleAttempt) ?: Unit
    fun openCompact() = run?.openCompact() ?: Unit
    fun closeCompact() = run?.closeCompact() ?: Unit
    fun compact(focus: String) = run?.compact(focus) ?: Unit

    /** Ends the summary that is being made. Its sheet closes first: the end that the person asked for is no failure to read on it. */
    fun stopCompact() {
        closeCompact()
        stopTurn()
    }

    fun newSession() = command(Sdk.SidecarBotCommandNew)
    fun screenOpened() = run?.screenOpened() ?: Unit
    fun firstPassTold(first: BotRunFirstPass) = run?.firstPassTold(first.agentId, first.runId) ?: Unit
    fun readOutput(rowKey: String, offset: Long) = thread?.readOutput(rowKey, offset) ?: Unit
    fun closeOutput() = thread?.closeOutput() ?: Unit
    fun stopAskingAway() = thread?.stopAskingAway() ?: Unit
}
