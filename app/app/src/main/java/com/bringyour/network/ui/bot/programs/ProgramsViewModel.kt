package com.bringyour.network.ui.bot.programs

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.review.DeliveryController
import com.bringyour.network.ui.bot.review.DeliveryQuote
import com.bringyour.network.ui.bot.review.DeliveryReviewTarget
import com.bringyour.network.ui.bot.review.SdkDeliveryController
import com.bringyour.network.ui.bot.agents.BotHarnessHolder
import com.bringyour.network.ui.bot.review.DeliveryChoice
import com.bringyour.network.ui.bot.review.DeliveryReviewDraftRow
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarProgramStatusListener
import com.bringyour.sdk.SidecarProgramsListener
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What T13 lets the person do. */
internal interface ProgramsActions {
    val programs: ProgramActions
    fun retry()
}

/**
 * T13 (DESIGN-UI T13): binds [ProgramsScreenModel] to the sidecar host and
 * the open Sidecar under its current sign-in. Every call runs on a worker
 * thread; a read is taken only while the sign-in is current and the member
 * enrollment verifies, checked before the call and again after it, and a
 * status or list heard live is passed on only while they still hold, so the
 * page never shows another member's programs.
 */
@HiltViewModel
class ProgramsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val host: SidecarHost,
    private val harnesses: BotHarnessHolder,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "bot-programs") }

    internal val model = ProgramsScreenModel(
        post = { block -> viewModelScope.launch { block() } },
        clock = System::currentTimeMillis,
    )

    internal val actions: ProgramsActions = object : ProgramsActions {
        override val programs = model.programs
        override fun retry() = model.retry()
    }

    init {
        viewModelScope.launch {
            val observations = access.memberEnrollmentChanges.map { Any() }
            combine(host.state, access.sidecar, access.teamSignInChanges, observations) { _, _, _, observation -> observation }
                .collect { bind(it) }
        }
    }

    internal fun show() = model.show()

    internal fun hide() = model.hide()

    private fun bind(observation: Any) {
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
        model.setTarget(target, Binding(sidecar, signIn, observation)) { listener ->
            // The credential read crosses the native boundary. Pin one observed enrollment
            // on the first worker call. Never let a new observation revive this controller.
            val saved = AtomicReference<SidecarMemberEnrollment?>()
            SdkProgramsController(context, sidecar, harnesses, worker, listener, access) {
                if (saved.get() == null) saved.compareAndSet(null, access.memberEnrollment(sidecar))
                val enrollment = saved.get()
                access.sidecar.value === sidecar && signIn.current && sidecarSurfaceRuns(host.state.value) &&
                    enrollment?.verifiedForRead() == true && enrollment.observationCurrent &&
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
    private class Binding(val sidecar: Sidecar, val signIn: Any, val observation: Any) {
        override fun equals(other: Any?): Boolean = other is Binding && other.sidecar === sidecar && other.signIn === signIn &&
            other.observation === observation

        override fun hashCode(): Int = System.identityHashCode(sidecar) * 31 + System.identityHashCode(signIn)
    }
}

/**
 * [ProgramsController] over the sdk's Programs(): List with each row's
 * status, AddListener for the list's changes and Subscribe("") for every
 * program's status object. An exception of the sdk's is a failure; a
 * listener never throws back across the binding, and hears nothing once this
 * controller closes or stops listening, or once the sign-in or the member's
 * enrollment no longer holds.
 */
private class SdkProgramsController(
    private val context: Context,
    private val sidecar: Sidecar,
    private val harnesses: BotHarnessHolder,
    private val worker: ExecutorService,
    private val listener: ProgramsListener,
    private val access: SidecarSdkAccess,
    private val verified: () -> Boolean,
) : ProgramsController, ProgramCommands, TemplateController, TemplateReviewerHost, SkillController, ProgramDeliveryHost {
    // the live updates while the page shows, added and closed on the worker under the lock
    private val lock = Any()
    private var subs: MutableList<Sub>? = null

    @Volatile
    private var closed = false

    @Volatile
    private var listening = false

    private fun current(): Boolean = !closed && verified()

    override fun openSkillSession() = openSdkSkillSession(
        sidecar, access, { if (current()) harnesses.harnessOf(sidecar) else null },
        { context.resources.configuration.locales[0].toLanguageTag() }, ::current,
    )

    override fun onSkillWorker(block: () -> Unit) = worker.executeOrDrop(block)

    override fun openTemplateSession() = TemplateSession(SdkTemplateGateway(sidecar), ::current)

    override fun onTemplateWorker(block: () -> Unit) = worker.executeOrDrop(block)

    /** Reuse only the verified holder. Never open a Harness from composition. */
    @Composable
    override fun Reviewer(
        draftKey: String,
        currentKey: String?,
        available: List<String>,
        confirmed: (model: String, quote: String) -> Unit,
    ) {
        val choice = currentKey?.let {
            if (it == "none") DeliveryChoice("auto", false) else DeliveryChoice(it, true)
        }
        DeliveryReviewDraftRow(
            draftKey = draftKey,
            current = choice,
            available = available,
            worker = worker,
            currentHarness = { if (current()) harnesses.harnessOf(sidecar) else null },
            onConfirmed = { view ->
                if (view.template && current()) confirmed(view.choice.key, view.quote)
            },
        )
    }

    override val refinement by lazy { ProgramRefineController(sidecar, ::current) }

    override fun delivery(page: ProgramDetail): DeliveryController {
        val id = page.row.programId
        val source = SdkDeliveryController(worker) { if (current()) harnesses.harnessOf(sidecar) else null }
        val reviewer = requireNotNull(page.deliveryReviewer)
        return object : DeliveryController {
            private fun ready(target: DeliveryReviewTarget, proceed: () -> Unit, failed: () -> Unit) {
                worker.executeOrDrop {
                    val matches = runCatching {
                        require(target.program == id && target.agent.isEmpty() && this@SdkProgramsController.current())
                        val refreshed = ProgramDetail.read(id, sidecar.programs().show(id))
                        refreshed.deliveryReviewer == reviewer && this@SdkProgramsController.current()
                    }.getOrDefault(false)
                    if (matches) proceed() else failed()
                }
            }

            override fun current(target: DeliveryReviewTarget, answer: (BotRead<DeliveryChoice?>) -> Unit) {
                ready(target, {
                    val model = if (reviewer.choice == "named") requireNotNull(reviewer.model) else "auto"
                    answer(BotRead.Ok(DeliveryChoice(model, reviewer.choice != "none")))
                }, { answer(BotRead.Failed("")) })
            }

            override fun preview(target: DeliveryReviewTarget, model: String, answer: (BotRead<DeliveryQuote>) -> Unit) {
                ready(target, { source.preview(target, model, answer) }, { answer(BotRead.Failed("")) })
            }

            override fun save(target: DeliveryReviewTarget, review: DeliveryQuote, answer: (BotRead<Unit>) -> Unit) {
                ready(target, { source.save(target, review, answer) }, { answer(BotRead.Failed("")) })
            }
        }
    }

    override fun request(request: ProgramRequest, answer: (BotRead<ProgramAnswer>) -> Unit) {
        worker.executeOrDrop {
            val result = try {
                check(current())
                val value = ProgramRequests(context, sidecar, harnesses, ::current).execute(request)
                check(current())
                BotRead.Ok(value)
            } catch (_: Exception) {
                BotRead.Failed("")
            }
            if (!closed) runCatching { answer(result) }
        }
    }

    override fun list(answer: (BotRead<ProgramsList>) -> Unit) {
        worker.executeOrDrop {
            val result = try {
                if (closed || !verified()) {
                    BotRead.Failed("")
                } else {
                    val listJson = sidecar.programs().list(ProgramsJson.LIST_WITH_STATUS)
                    if (closed || !verified()) BotRead.Failed("") else BotRead.Ok(ProgramsJson.list(listJson, withStatus = true))
                }
            } catch (e: Throwable) {
                BotRead.Failed("")
            }
            runCatching { answer(result) }
        }
    }

    override fun listen(on: Boolean) {
        listening = on
        worker.executeOrDrop {
            synchronized(lock) {
                if (!listening || closed) {
                    subs?.forEach { runCatching { it.close() } }
                    subs = null
                    return@executeOrDrop
                }
                if (subs != null) return@executeOrDrop
                val held = mutableListOf<Sub>()
                val started = runCatching {
                    if (!verified()) throw IllegalStateException()
                    val programs = sidecar.programs()
                    held += programs.addListener(object : SidecarProgramsListener {
                        override fun onChange(changeJson: String?) {
                            if (!live()) return
                            runCatching { ProgramsJson.list(changeJson.orEmpty(), withStatus = false) }
                                .getOrNull()?.let { list -> if (live()) runCatching { listener.onList(list) } }
                        }
                    }) ?: throw IllegalStateException()
                    held += programs.subscribe(ProgramsJson.EVERY_PROGRAM, object : SidecarProgramStatusListener {
                        override fun onStatus(statusJson: String?) {
                            if (!live()) return
                            runCatching { ProgramsJson.status(statusJson.orEmpty()) }
                                .getOrNull()?.let { status -> if (live()) runCatching { listener.onStatus(status) } }
                        }
                    }) ?: throw IllegalStateException()
                }
                if (started.isFailure) {
                    held.forEach { runCatching { it.close() } }
                    runCatching { listener.onLiveFailed() }
                    return@executeOrDrop
                }
                subs = held
            }
        }
    }

    override fun close() {
        closed = true
        worker.executeOrDrop {
            synchronized(lock) {
                subs?.forEach { runCatching { it.close() } }
                subs = null
            }
        }
    }

    // a live update is passed on only while the page listens under the binding it was opened for
    private fun live(): Boolean = !closed && listening && verified()
}
