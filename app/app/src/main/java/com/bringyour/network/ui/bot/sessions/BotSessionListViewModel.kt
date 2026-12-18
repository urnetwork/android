package com.bringyour.network.ui.bot.sessions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.bot.BotHarnessAgent
import com.bringyour.network.ui.bot.BotModels
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.network.ui.bot.agents.BotHarnessHolder
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarHarness
import com.bringyour.sdk.SidecarHarnessListener
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** What T9, T10 and T2 let the person do. */
internal interface BotSessionListActions {
    fun retry()
    fun choose(row: BotSessionRow)
    fun toggleModels()
    fun chooseModel(name: String)
    fun dismissSwitch()
    fun switch()
    fun leaveJoin() = Unit
    fun sendJoin(text: String) = Unit
}

/**
 * The Bot's sessions (T9), Switch (T10) and harnesses (T2), and the session
 * of a run an agent's card (T8) opens: binds
 * [BotSessionListScreenModel] to the sidecar host and the open Sidecar under
 * its current sign-in. Every call runs on a worker thread through the
 * Harness the run screen (T1) opened (BotHarnessHolder); a read is taken only
 * while the sign-in is current and the member enrollment verifies, checked
 * before the call and again after it, and Switch only where it verifies
 * first, as the agents' screens (T5, T8) check theirs.
 *
 * The sessions are this member's history as this device's Sidecar reads it.
 * The native match of the vault's member to the app's sign-in, which a
 * member-bound read would prove inside the sdk (as Calendar's will, AN-88),
 * is not the sdk's yet: AN-110.
 */
@HiltViewModel
class BotSessionListViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val harnesses: BotHarnessHolder,
) : ViewModel() {
    private val joinWorker = Executors.newSingleThreadExecutor { Thread(it, "bot-session-join") }
    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "bot-sessions") }

    internal val settings = BotSessionListSettings.default()
    internal val searchOwner = BotSessionSearchOwner(host, access, harnesses)

    internal val remoteKey = BotHarnessKeyModel(
        open = searchOwner::remoteKey,
        worker = { joinWorker.executeOrDrop(it) },
        post = { block -> viewModelScope.launch { block() } },
    )

    internal val model = BotSessionListScreenModel(post = { block -> viewModelScope.launch { block() } })

    internal val actions: BotSessionListActions = object : BotSessionListActions {
        override fun retry() = model.retry()
        override fun choose(row: BotSessionRow) = model.choose(row)
        override fun toggleModels() = model.toggleModels()
        override fun chooseModel(name: String) = model.chooseModel(name)
        override fun dismissSwitch() = model.dismissSwitch()
        override fun switch() = model.switch()
        override fun leaveJoin() = model.leaveJoin()
        override fun sendJoin(text: String) = model.sendJoin(text)
    }

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { bind() }
        }
    }

    internal fun show(page: String) {
        bind()
        model.show(page)
    }

    internal fun hide(page: String) {
        if (page == BotSessionListScreenModel.PAGE_HARNESSES) remoteKey.clear()
        model.hide(page)
    }

    internal fun setCurrent(agentId: String?) = model.setCurrent(agentId)

    internal fun selectedTaken() = model.selectedTaken()

    /** An agent's card (T8) opened [runId], a run of the agent [label]: its session in T1, through T10 where it must. */
    internal fun openRun(runId: String, label: String) = model.openRun(runId, label)

    private fun bind() {
        val old = searchOwner.state.value?.scope
        searchOwner.refresh()
        if (old !== searchOwner.state.value?.scope) {
            remoteKey.clear()
            model.leaveJoin()
        }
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
        model.setTarget(target, Binding(sidecar, signIn, searchOwner.state.value?.scope)) {
            SdkBotSessionListController(sidecar, worker, harnesses, joinWorker, searchOwner) {
                access.sidecar.value === sidecar && signIn.current && sidecarSurfaceRuns(host.state.value) &&
                    access.memberEnrollment(sidecar)?.verifiedForRead() == true &&
                    access.sidecar.value === sidecar && signIn.current
            }
        }
    }

    override fun onCleared() {
        remoteKey.clear()
        searchOwner.clear()
        model.close()
        joinWorker.shutdown()
        worker.shutdown()
        super.onCleared()
    }

    /** A Sidecar under one sign-in, the same only for the same two objects. */
    private class Binding(val sidecar: Sidecar, val signIn: Any, val scope: BotSessionsScope?) {
        override fun equals(other: Any?): Boolean = other is Binding && other.sidecar === sidecar && other.signIn === signIn && other.scope === scope

        override fun hashCode(): Int = System.identityHashCode(sidecar) * 31 + System.identityHashCode(signIn)
    }
}

/**
 * [BotSessionListController] over the Harness T1 opened on [sidecar]: none
 * is opened here, since NewHarness makes the Harness it opens the Sidecar's
 * foreground one. An exception of the sdk's is a failure with its words;
 * nothing of a session is logged.
 */
private class SdkBotSessionListController(
    private val sidecar: Sidecar,
    private val worker: ExecutorService,
    private val harnesses: BotHarnessHolder,
    private val joinWorker: ExecutorService,
    private val owner: BotSessionSearchOwner,
    private val verified: () -> Boolean,
) : BotSessionListController {
    @Volatile
    private var closed = false

    override val device: String = runCatching { sidecar.sidecarId?.idStr }.getOrNull().orEmpty()

    override fun runs(answer: (BotRead<List<BotSessionRun>?>) -> Unit) = read(answer) {
        harnesses.harnessOf(sidecar)?.let { BotSessionListJson.runs(it.runs(BotSessionListJson.RUNS_ALL)) }
    }

    override fun agents(answer: (BotRead<List<BotHarnessAgent>?>) -> Unit) = read(answer) {
        harnesses.harnessOf(sidecar)?.let { BotRunJson.harnessAgents(it.agents()) }
    }

    override fun models(answer: (BotRead<BotModels>) -> Unit) = read(answer) {
        val models = sidecar.models()
        BotRunJson.models(models.settings(), models.catalog())
    }

    override fun continuePlan(spec: BotSessionSpec, answer: (BotRead<BotSessionPlan?>) -> Unit) = read(answer) {
        harnesses.harnessOf(sidecar)?.let { BotSessionListJson.plan(it.continuePlan(BotSessionListJson.spec(spec))) }
    }

    // the person's Switch: verified before it is sent, and its answer given whatever follows, since it can't be taken back
    override fun continueRun(spec: BotSessionSpec, answer: (BotRead<BotSessionContinued?>) -> Unit) {
        worker.executeOrDrop {
            val result: BotRead<BotSessionContinued?> = try {
                val harness = harnesses.harnessOf(sidecar)
                when {
                    closed || !verified() -> BotRead.Failed("")
                    harness == null -> BotRead.Ok(null)
                    else -> {
                        val runId = harness.continue_(BotSessionListJson.spec(spec)).orEmpty()
                        val agents = runCatching { BotRunJson.harnessAgents(harness.agents()) }.getOrDefault(listOf())
                        BotRead.Ok(BotSessionContinued(runId, BotSessionListJson.agentOf(agents, runId)))
                    }
                }
            } catch (e: Throwable) {
                BotRead.Failed(e.message.orEmpty())
            }
            runCatching { answer(result) }
        }
    }

    override fun join(run: String, holder: String): BotSessionLink? {
        val scope = owner.state.value?.scope ?: return null
        val harness = harnesses.harnessOf(sidecar) ?: return null
        if (scope.harness !== harness || scope.foregroundSidecar !== sidecar || !owner.isCurrent(scope)) return null
        return SdkBotSessionLink(joinWorker, harness, run, holder, { !closed && owner.isCurrent(scope) }, verified)
    }

    override fun close() {
        closed = true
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
                BotRead.Failed(e.message.orEmpty())
            }
            runCatching { answer(result) }
        }
    }
}

/** A T9 search borrows T1's foreground harness. The app binding is
 * checked on both sides of the SDK's separate signed membership check.
 */
internal class BotSessionSearchOwner(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val harnesses: BotHarnessHolder,
) : BotSessionsOwner {
    private val current = MutableStateFlow<BotSessionsOwnerState?>(null)
    override val state = current.asStateFlow()

    private class Borrow(
        val sidecar: Sidecar,
        val harness: SidecarHarness,
        val enrollment: SidecarMemberEnrollment,
        val scope: BotSessionsScope,
        val signedIn: () -> Boolean,
    )

    @Volatile private var borrow: Borrow? = null

    /** Bind only while the app can prove this exact sign-in and enrollment. */
    fun refresh() {
        if (borrow?.let { isCurrent(it.scope) } == true) return
        clear()
        val sidecar = access.sidecar.value ?: return
        val signIn = access.teamSignIn(sidecar) ?: return
        val network = access.teamNetworkId(sidecar) ?: return
        val enrollment = access.memberEnrollment(sidecar) ?: return
        val harness = harnesses.harnessOf(sidecar) ?: return
        val scope = BotSessionsScope(sidecar, network, enrollment.expectedMemberId, enrollment.generation, harness)
        borrow = Borrow(sidecar, harness, enrollment, scope) { signIn.current }
        if (isCurrent(scope)) current.value = BotSessionsOwnerState(scope) else clear()
    }

    fun clear() {
        borrow = null
        current.value = null
    }

    override fun isCurrent(scope: BotSessionsScope): Boolean {
        val active = borrow ?: return false
        return active.scope === scope && access.sidecar.value === active.sidecar &&
            active.signedIn() && active.enrollment.observationCurrent &&
            sidecarSurfaceRuns(host.state.value) && harnesses.harnessOf(active.sidecar) === active.harness &&
            borrow === active
    }

    /** T2 borrows exactly the owner's signed-in enrollment and already open Harness. */
    fun remoteKey(): BotHarnessKeySource? {
        val active = borrow ?: return null
        if (!isCurrent(active.scope)) return null
        return object : BotHarnessKeySource {
            override val network get() = active.scope.networkId
            override val device get() = active.sidecar.sidecarId?.idStr.orEmpty()
            override val current get() = isCurrent(active.scope)

            override fun preview(): String {
                check(current && active.enrollment.verifiedForRead() && current)
                val raw = active.harness.previewRemoteKey()
                check(current && active.enrollment.verifiedForRead() && current)
                return raw
            }

            override fun register(reference: String, confirmed: Boolean) {
                check(current && active.enrollment.verifiedForRead() && current)
                active.harness.registerRemoteKey(reference, confirmed)
                check(current && active.enrollment.verifiedForRead() && current)
            }
        }
    }

    override fun searchVerified(scope: BotSessionsScope, queryJson: String): BotSessionsReply {
        val active = borrow ?: return BotSessionsReply.Refused
        if (active.scope !== scope || !isCurrent(scope) || !active.enrollment.verifiedForRead()) {
            return BotSessionsReply.Refused
        }
        val reply = runCatching {
            active.harness.searchRunsForMember(scope.networkId, scope.memberId, queryJson)
        }.getOrNull() ?: return BotSessionsReply.Refused
        return if (active.enrollment.verifiedForRead() && isCurrent(scope)) BotSessionsReply.Json(reply)
        else BotSessionsReply.Refused
    }
}

/** A single worker orders release before opening another joined view. */
private class SdkBotSessionLink(
    private val worker: ExecutorService,
    private val harness: SidecarHarness,
    private val run: String,
    private val holder: String,
    private val active: () -> Boolean,
    private val verified: () -> Boolean,
) : BotSessionLink {
    @Volatile private var closed = false
    private var agent: String? = null
    private var subscription: Sub? = null

    override val current: Boolean get() = !closed && active()

    override fun begin(receive: (BotJoinEvent) -> Unit) {
        worker.executeOrDrop {
            val connected = runCatching {
                check(current && verified() && current)
                val id = harness.join(holder, run).orEmpty()
                agent = id
                check(BotSessionListJson.isRunId(id) && current && verified() && current)
                subscription = checkNotNull(harness.addListener(SidecarHarnessListener { raw ->
                    if (current) botJoinEvent(raw.orEmpty(), holder, id)?.let(receive)
                    else if (!closed) receive(BotJoinEvent.Ended)
                }))
                check(current)
                harness.watch(holder, """{"agents":["$id"]}""")
                check(current && verified() && current)
            }.isSuccess
            receive(if (connected) BotJoinEvent.Attached else BotJoinEvent.Ended)
        }
    }

    override fun prompt(text: String, sent: (Boolean) -> Unit) {
        worker.executeOrDrop {
            sent(runCatching {
                val id = checkNotNull(agent)
                check(current && verified() && current)
                harness.prompt(id, text)
                check(current && verified() && current)
            }.isSuccess)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        worker.executeOrDrop {
            runCatching { subscription?.close() }
            if (agent != null) runCatching { harness.unmanage(holder) }
            agent = null
            subscription = null
        }
    }
}
