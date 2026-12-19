package com.bringyour.network.ui.bot.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.agents.BotHarnessHolder
import com.bringyour.network.ui.bot.exits.ComingModelExitsController
import com.bringyour.network.ui.bot.exits.ModelExitsController
import com.bringyour.network.ui.bot.exits.ModelExitsScreenModel
import com.bringyour.network.ui.bot.review.DeliveryReviewModel
import com.bringyour.network.ui.bot.review.DeliveryReviewTarget
import com.bringyour.network.ui.bot.review.SdkDeliveryController
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarModels
import com.bringyour.sdk.SidecarModelsListener
import com.bringyour.sdk.SidecarModelsPullListener
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * T4 (DESIGN-UI T4): binds [ModelsScreenModel] to the sidecar host and the
 * open Sidecar under its current sign-in. Every call of Models()' runs on a
 * worker thread; a read is taken only while the Sidecar's sign-in is current
 * and its member enrollment verifies, checked before the call and again
 * after it, and an act only where it verifies first.
 */
@HiltViewModel
class ModelsViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val harnesses: BotHarnessHolder,
) : ViewModel() {
    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "models") }

    internal val model = ModelsScreenModel(post = { block -> viewModelScope.launch { block() } }, settings = ModelsScreenSettings.default())

    internal val delivery = DeliveryReviewModel(DeliveryReviewTarget()) { block -> viewModelScope.launch { block() } }

    private var agentReview: DeliveryReviewModel? = null
    private var deliverySource: SdkDeliveryController? = null

    internal fun reviewer(name: String) = DeliveryReviewModel(DeliveryReviewTarget(agent = name)) { block ->
        viewModelScope.launch { block() }
    }

    internal fun showAgentReview(active: DeliveryReviewModel?) {
        agentReview?.visible(false)
        agentReview?.bind(null)
        agentReview = active
        model.setVisible(active != null)
        active?.bind(deliverySource)
        active?.visible(true)
    }

    private fun bindReview(source: SdkDeliveryController?) {
        deliverySource = source
        delivery.bind(source)
        agentReview?.bind(source)
    }

    // T24's sheet: the ways stay coming until the sdk lists them (AN-132), the saved way shows from the models key
    internal val exits = ModelExitsScreenModel(post = { block -> viewModelScope.launch { block() } })

    private var bound: SdkModelsController? = null
    private var boundExits: ModelExitsController? = null
    // the models' binding the sheet's controller belongs to
    private var boundModels: SdkModelsController? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { bind() }
        }
    }

    internal fun setVisible(next: Boolean) {
        model.setVisible(next)
        delivery.visible(next)
    }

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
        if (sidecar == null || signIn == null || !sidecarSurfaceRuns(state)) {
            if (bound != null && (sidecar == null || signIn == null || bound?.sidecar !== sidecar)) {
                bound?.close()
                bound = null
            }
            model.setTarget(target, bound)
            bindReview(null)
            bindExits(null)
            return
        }
        val held = bound
        if (held == null || held.sidecar !== sidecar || held.signIn !== signIn) {
            held?.close()
            bound = SdkModelsController(sidecar, signIn, worker, model.listener, harnesses) {
                access.sidecar.value === sidecar && signIn.current && sidecarSurfaceRuns(host.state.value) &&
                    access.memberEnrollment(sidecar)?.verifiedForRead() == true &&
                    access.sidecar.value === sidecar && signIn.current
            }
        }
        model.setTarget(target, bound)
        bindReview(bound?.delivery)
        bindExits(bound)
    }

    // the sheet follows the models' binding: a new sign-in or Sidecar closes it
    private fun bindExits(models: SdkModelsController?) {
        if (models == null) {
            boundExits?.close()
            boundExits = null
        } else if (boundExits == null || boundModels !== models) {
            boundExits?.close()
            boundExits = ComingModelExitsController()
        }
        boundModels = models
        exits.setTarget(boundExits)
    }

    override fun onCleared() {
        bindReview(null)
        model.close()
        exits.close()
        boundExits?.close()
        bound?.close()
        worker.shutdown()
        super.onCleared()
    }
}

/**
 * [ModelsController] over the sdk's Models(). An exception of the sdk's is a
 * failure; a listener never throws back across the binding. A pull's status
 * reaches the screen only while this controller is open.
 */
private class SdkModelsController(
    val sidecar: Sidecar,
    val signIn: Any,
    private val worker: ExecutorService,
    listener: ModelsListener,
    harnesses: BotHarnessHolder,
    private val verified: () -> Boolean,
) : ModelsController, ModelPickerController {
    private val subs = SidecarSubs()

    @Volatile
    private var closed = false

    val delivery = SdkDeliveryController(worker) {
        if (!closed && verified()) harnesses.harnessOf(sidecar) else null
    }

    init {
        worker.executeOrDrop {
            subs.add {
                sidecar.models().addListener(
                    SidecarModelsListener { if (!closed) runCatching { listener.onModelsChanged() } },
                )
            }
        }
    }

    override fun picker(answer: (BotRead<Map<ModelTask, PickerListing>>) -> Unit) = read(answer) { models ->
        ModelTask.entries.associateWith { task ->
            PickerListing.read(models.picker(task.id, true), task)
        }
    }

    override fun setPick(task: ModelTask, id: String, acknowledged: Boolean, answer: (BotRead<Unit>) -> Unit) =
        act(answer) { it.setPick(task.id, id, acknowledged) }

    override fun setProgramPick(
        program: ModelPickerProgram,
        task: ModelTask,
        id: String,
        acknowledged: Boolean,
        answer: (BotRead<Unit>) -> Unit,
    ) = act(answer) {
        sidecar.programs().setPick(program.programId, program.version, task.id, id, acknowledged)
    }

    override fun resetPicks(reviewed: Map<String, String>, answer: (BotRead<Unit>) -> Unit) = act(answer) {
        val choices = kotlinx.serialization.json.buildJsonObject {
            reviewed.forEach { (task, id) -> put(task, kotlinx.serialization.json.JsonPrimitive(id)) }
        }
        it.resetPicks(choices.toString(), true)
    }

    override fun catalog(answer: (BotRead<ModelsCatalog>) -> Unit) = read(answer) { ModelsJson.catalog(it.catalog()) }

    override fun settings(answer: (BotRead<ModelsSettings>) -> Unit) = read(answer) { ModelsJson.settings(it.settings()) }

    override fun pulls(answer: (BotRead<List<ModelPull>>) -> Unit) = read(answer) { ModelsJson.pulls(it.pulls()) }

    override fun pull(name: String, onStatus: (ModelPull) -> Unit, answer: (BotRead<Unit>) -> Unit) = act(answer) { models ->
        models.pull(
            name,
            SidecarModelsPullListener { json ->
                if (!closed) runCatching { ModelsJson.pull(json.orEmpty())?.let(onStatus) }
            },
        )
    }

    override fun remove(name: String, answer: (BotRead<Unit>) -> Unit) = act(answer) { it.remove(name) }

    override fun setSettings(change: ModelsChange, answer: (BotRead<Unit>) -> Unit) =
        act(answer) { it.setSettings(ModelsJson.change(change)) }

    override fun close() {
        closed = true
        worker.executeOrDrop { subs.close() }
    }

    // a read: verified before the call and again after it
    private fun <T> read(answer: (BotRead<T>) -> Unit, call: (SidecarModels) -> T) {
        worker.executeOrDrop {
            val result = try {
                if (closed || !verified()) {
                    BotRead.Failed("")
                } else {
                    val value = call(sidecar.models())
                    if (closed || !verified()) BotRead.Failed("") else BotRead.Ok(value)
                }
            } catch (e: Throwable) {
                BotRead.Failed("")
            }
            runCatching { answer(result) }
        }
    }

    // an act of the person's: verified before it is sent
    private fun act(answer: (BotRead<Unit>) -> Unit, call: (SidecarModels) -> Unit) {
        worker.executeOrDrop {
            val result = try {
                if (closed || !verified()) {
                    BotRead.Failed("")
                } else {
                    call(sidecar.models())
                    BotRead.Ok(Unit)
                }
            } catch (e: Throwable) {
                BotRead.Failed("")
            }
            runCatching { answer(result) }
        }
    }
}
