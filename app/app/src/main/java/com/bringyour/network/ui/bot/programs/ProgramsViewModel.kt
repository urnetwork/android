package com.bringyour.network.ui.bot.programs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarProgramStatusListener
import com.bringyour.sdk.SidecarProgramsListener
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** What T13 lets the person do. */
internal interface ProgramsActions {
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
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "bot-programs") }

    internal val model = ProgramsScreenModel(
        post = { block -> viewModelScope.launch { block() } },
        clock = System::currentTimeMillis,
    )

    internal val actions: ProgramsActions = object : ProgramsActions {
        override fun retry() = model.retry()
    }

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { bind() }
        }
    }

    internal fun show() = model.show()

    internal fun hide() = model.hide()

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
            SdkProgramsController(sidecar, worker, listener) {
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
 * [ProgramsController] over the sdk's Programs(): List with each row's
 * status, AddListener for the list's changes and Subscribe("") for every
 * program's status object. An exception of the sdk's is a failure; a
 * listener never throws back across the binding, and hears nothing once this
 * controller closes or stops listening, or once the sign-in or the member's
 * enrollment no longer holds.
 */
private class SdkProgramsController(
    private val sidecar: Sidecar,
    private val worker: ExecutorService,
    private val listener: ProgramsListener,
    private val verified: () -> Boolean,
) : ProgramsController {
    // the live updates while the page shows, added and closed on the worker under the lock
    private val lock = Any()
    private var subs: MutableList<Sub>? = null

    @Volatile
    private var closed = false

    @Volatile
    private var listening = false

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
