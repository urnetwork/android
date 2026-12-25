package com.bringyour.network.ui.bot.agents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.bot.review.ApprovalFiles
import com.bringyour.network.ui.bot.review.ApprovalFilesShown
import com.bringyour.network.ui.bot.review.DELIVERY_REVIEW
import com.bringyour.network.ui.bot.review.DeliveryRequest
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarAgentsListener
import com.bringyour.sdk.SidecarApprovalListener
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** What T5 and T6 let the person do. */
internal interface BotAgentsActions {
    fun retry()
    fun setShowAll(on: Boolean)
    fun editDraft(text: String, cursor: Int)
    fun choose(choice: BotMentionChoice)
    fun send()
    fun decide(approvalId: String, approve: Boolean)
    fun decideDelivery(approvalId: String, review: DeliveryRequest, approve: Boolean) = Unit
    fun dismissNotice()
    fun returnFocusTaken()
}

/**
 * T5, T6 and T8 (DESIGN-UI T5, T6, T8): binds [BotAgentsScreenModel] to the
 * sidecar host and the open Sidecar under its current sign-in. One model
 * serves the Bot tab's agents pages, the feed beside the run on a wide
 * window, the feed on its own and an agent's card, so the card the person
 * opened and what they were writing stay theirs from page to page and go
 * with the sign-in. Every call runs on a worker thread; a read is taken only
 * while the sign-in is current and the member enrollment verifies, checked
 * before the call and again after it, and an act only where it verifies
 * first.
 */
@HiltViewModel
class BotAgentsViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val harnesses: BotHarnessHolder,
) : ViewModel() {
    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "bot-agents") }

    internal val settings = BotAgentsSettings.default()

    internal val model = BotAgentsScreenModel(
        post = { block -> viewModelScope.launch { block() } },
        clock = System::currentTimeMillis,
        settings = settings,
    )

    internal val actions: BotAgentsActions = object : BotAgentsActions {
        override fun retry() = model.retry()
        override fun setShowAll(on: Boolean) = model.setShowAll(on)
        override fun editDraft(text: String, cursor: Int) = model.editDraft(text, cursor)
        override fun choose(choice: BotMentionChoice) = model.choose(choice)
        override fun send() = model.send()
        override fun decide(approvalId: String, approve: Boolean) = model.decide(approvalId, approve)
        override fun decideDelivery(approvalId: String, review: DeliveryRequest, approve: Boolean) =
            model.decide(approvalId, approve, review)
        override fun dismissNotice() = model.dismissNotice()
        override fun returnFocusTaken() = model.returnFocusTaken()
    }

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { bind() }
        }
    }

    internal fun show(page: String) = model.show(page)

    internal fun hide(page: String) = model.hide(page)

    internal fun openAgent(name: String) = model.openAgent(name)

    internal fun closeAgent(name: String) = model.closeAgent(name)

    internal fun returnTo(key: String) = model.returnTo(key)

    internal fun retryAgent() = model.retryAgent()

    internal fun messageAgent(name: String) = model.messageAgent(name)

    private fun bind() {
        val state = host.state.value
        val sidecar = access.sidecar.value
        val signIn = sidecar?.let { access.teamSignIn(it) }?.takeIf { it.current }
        val target = when {
            !sidecarSurfaceRuns(state) -> state
            sidecar == null -> SidecarHostState.Starting
            signIn == null -> SidecarHostState.NotSignedIn
            else -> state
        }
        if (sidecar == null || signIn == null) {
            model.setTarget(target, null, null)
            return
        }
        model.setTarget(target, Binding(sidecar, signIn)) { listener ->
            SdkBotAgentsController(sidecar, worker, listener, harnesses) {
                access.sidecar.value === sidecar && signIn.current && sidecarSurfaceRuns(host.state.value) &&
                    access.memberEnrollment(sidecar)?.verifiedForRead() == true &&
                    access.sidecar.value === sidecar && signIn.current
            }
        }
    }

    override fun onCleared() {
        model.close()
        worker.shutdown()
        super.onCleared()
    }

    /** A Sidecar under one sign-in, the same only for the same two objects. */
    private class Binding(val sidecar: Sidecar, val signIn: Any) {
        override fun equals(other: Any?): Boolean = other is Binding && other.sidecar === sidecar && other.signIn === signIn

        override fun hashCode(): Int = System.identityHashCode(sidecar) * 31 + System.identityHashCode(signIn)
    }
}

/**
 * [BotAgentsController] over the sdk's Agents(), the pending approvals and
 * the Harness T1 opened. An exception of the sdk's is a failure; a listener
 * never throws back across the binding, and hears nothing once this
 * controller closes or stops listening.
 */
private class SdkBotAgentsController(
    private val sidecar: Sidecar,
    private val worker: ExecutorService,
    private val listener: BotAgentsListener,
    private val harnesses: BotHarnessHolder,
    private val verified: () -> Boolean,
) : BotAgentsController {
    // the listeners while a page shows, added and closed on the worker under the lock
    private val lock = Any()
    private var subs: SidecarSubs? = null

    private val filesShown = ApprovalFilesShown()

    @Volatile
    private var closed = false

    @Volatile
    private var listening = false

    override fun roster(answer: (BotRead<BotAgentsRoster>) -> Unit) = read(answer) {
        BotAgentsJson.roster(sidecar.agents().list(), System.currentTimeMillis())
    }

    override fun retired(answer: (BotRead<List<BotAgent>>) -> Unit) = read(answer) {
        BotAgentsJson.retired(sidecar.agents().graph(BotAgentsJson.retiredRequest()), System.currentTimeMillis())
    }

    override fun inbox(answer: (BotRead<List<BotAgentsThread>>) -> Unit) = read(answer) {
        BotAgentsJson.inbox(sidecar.agents().inbox(BotAgentsJson.inboxRequest()))
    }

    override fun approvals(answer: (BotRead<BotAgentsApprovals>) -> Unit) = read(answer) {
        val approvals = sidecar.approvals
        val list = approvals.pending ?: throw IllegalStateException()
        // of the read just made; one that lacked requests is made again by the sdk, which then tells the listener
        val unread = approvals.pendingUnread
        val items = (0L until list.len()).mapNotNull { i ->
            val item = list.get(i) ?: return@mapNotNull null
            val id = item.approvalId?.idStr ?: return@mapNotNull null
            // an agent's request this device may decide; the device approvals are Account's
            if (item.kind != KIND_REQUEST || !item.refused.isNullOrEmpty()) return@mapNotNull null
            val review = if (item.action == DELIVERY_REVIEW) {
                DeliveryRequest.read(item, approvals, worker) { !closed && verified() } ?: return@mapNotNull null
            } else null
            val offered = item.decisions
            val decisions = (if (offered == null) listOf() else (0L until offered.len()).mapNotNull { offered.get(it) })
                .filter { it == DECISION_APPROVE || it == DECISION_DENY }
                .toSet()
            if (decisions.isEmpty() && !item.answerUnsent) return@mapNotNull null
            BotAgentsApproval(
                approvalId = id,
                review = review,
                action = botAgentsLine(item.action.orEmpty()),
                text = botSanitize(item.text.orEmpty()),
                raisedMillis = item.raisedMillis.takeIf { 0 < it },
                decisions = decisions,
                answerUnsent = item.answerUnsent,
                files = ApprovalFiles.of(item, approvals, worker, filesShown) { !closed && verified() },
            )
        }
        BotAgentsApprovals(items, unread)
    }

    override fun graph(name: String, answer: (BotRead<BotAgentGraph?>) -> Unit) = read(answer) {
        BotAgentsJson.graph(sidecar.agents().graph(BotAgentsJson.graphRequest(name)), name, System.currentTimeMillis())
    }

    override fun runs(name: String, answer: (BotRead<List<BotAgentRun>?>) -> Unit) = read(answer) {
        harnesses.harnessOf(sidecar)?.let { harness ->
            val agents = runCatching { BotRunJson.harnessAgents(harness.agents()) }.getOrDefault(listOf())
            val strengths = agents.associate { it.run to it.strength }
            val settings = agents.associate { it.run to it.harnessSettings }
            BotAgentsJson.runs(harness.runs(BotAgentsJson.runsRequest(name)), name, strengths, settings)
        }
    }

    override fun send(to: String, body: String, answer: (BotRead<Unit>) -> Unit) =
        act(answer) { sidecar.agents().send(BotAgentsJson.sendRequest(to, body)) }

    override fun broadcast(body: String, answer: (BotRead<Unit>) -> Unit) =
        act(answer) { sidecar.agents().broadcast(BotAgentsJson.broadcastRequest(body)) }

    override fun decide(approvalId: String, decision: String, answer: (BotRead<Unit>) -> Unit) {
        worker.executeOrDrop {
            if (closed || !verified()) {
                runCatching { answer(BotRead.Failed("")) }
                return@executeOrDrop
            }
            val asked = runCatching {
                sidecar.approvals.decide(Sdk.parseId(approvalId), decision) { result, error ->
                    val done = sidecarAnswerOf(result, error) is SidecarAnswer.Done
                    runCatching { answer(if (done) BotRead.Ok(Unit) else BotRead.Failed("")) }
                }
            }
            if (asked.isFailure) runCatching { answer(BotRead.Failed("")) }
        }
    }

    override fun listen(on: Boolean) {
        listening = on
        worker.executeOrDrop {
            synchronized(lock) {
                if (!listening || closed) {
                    subs?.close()
                    subs = null
                    return@executeOrDrop
                }
                if (subs != null) return@executeOrDrop
                val agents = runCatching {
                    sidecar.agents().addListener(object : SidecarAgentsListener {
                        override fun onThreadMessage(messageJson: String?) {
                            if (closed || !listening) return
                            runCatching { BotAgentsJson.threadMessage(messageJson.orEmpty())?.let(listener::onThreadMessage) }
                        }

                        override fun onNotification(notificationJson: String?) = Unit

                        override fun onAgentsChanged() {
                            if (!closed && listening) runCatching { listener.onAgentsChanged() }
                        }
                    })
                }.getOrNull()
                if (agents == null) {
                    runCatching { listener.onLiveFailed() }
                    return@executeOrDrop
                }
                val held = SidecarSubs()
                held.add { agents }
                held.add {
                    sidecar.approvals.addPendingListener(
                        SidecarApprovalListener { if (!closed && listening) runCatching { listener.onApprovalsChanged() } },
                    )
                }
                subs = held
            }
        }
    }

    override fun close() {
        closed = true
        worker.executeOrDrop {
            synchronized(lock) {
                subs?.close()
                subs = null
            }
        }
    }

    // a read: verified before the call and again after it
    private fun <T> read(answer: (BotRead<T>) -> Unit, call: () -> T) {
        worker.executeOrDrop {
            val result = try {
                if (closed || !verified()) {
                    BotRead.Failed("")
                } else {
                    val value = call()
                    if (closed || !verified()) BotRead.Failed("") else BotRead.Ok(value)
                }
            } catch (e: Throwable) {
                BotRead.Failed("")
            }
            runCatching { answer(result) }
        }
    }

    // an act of the person's: verified before it is sent
    private fun act(answer: (BotRead<Unit>) -> Unit, call: () -> Unit) {
        worker.executeOrDrop {
            val result = try {
                if (closed || !verified()) {
                    BotRead.Failed("")
                } else {
                    call()
                    BotRead.Ok(Unit)
                }
            } catch (e: Throwable) {
                BotRead.Failed("")
            }
            runCatching { answer(result) }
        }
    }

    private companion object {
        // §16.8's requests: an agent's action that waits for the person
        const val KIND_REQUEST = "request"
        const val DECISION_APPROVE = "approve"
        const val DECISION_DENY = "deny"
    }
}
