package com.bringyour.network.ui.settings.connections

import androidx.annotation.MainThread
import com.bringyour.network.sidecar.SessionHandles
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface ConnectionServicesAdmission {
    data object SignedOut : ConnectionServicesAdmission
    data object MissingEnrollment : ConnectionServicesAdmission

    /** Main checks the app scope and in-memory notice. Enrollment verification and reading use the worker. */
    class Admitted(
        val signInCurrent: () -> Boolean,
        val enrollmentObserved: () -> Boolean,
        val hasAccountSignInNotice: () -> Boolean,
        val verifiedForRead: () -> Boolean,
        val readCatalogue: suspend (requestedTag: String) -> String,
    ) : ConnectionServicesAdmission
}

/** Binds the chooser to a live app sign-in and member enrollment. */
internal class ConnectionServicesRouteModel<Handle : Any>(
    scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
    private val host: StateFlow<SidecarHostState>,
    private val sidecars: SessionHandles<Handle>,
    private val gateOpen: StateFlow<Boolean>,
    signInChanges: Flow<Unit>,
    enrollmentChanges: Flow<Unit>,
    private val captureAdmission: (Handle) -> ConnectionServicesAdmission,
) {
    val screen = ConnectionServicesScreenModel(scope)

    private val chooser = MutableStateFlow<ChooserRequest?>(null)
    val chooserRequests = chooser.asStateFlow()
    private val admissionEpoch = MutableStateFlow(Any())

    init {
        for (changes in listOf(signInChanges, enrollmentChanges, host.drop(1), sidecars.drop(1), gateOpen.drop(1))) {
            // Advance the publication guard on the notification's thread before scheduling a new probe.
            scope.launch(Dispatchers.Unconfined) {
                changes.collect { admissionEpoch.value = Any() }
            }
        }
        scope.launch {
            combine(host, sidecars, gateOpen, chooser, admissionEpoch) { host, sidecar, gate, chooser, epoch ->
                Scope(host, sidecar, gate, chooser, epoch)
            }.collectLatest { updateSource(it) }
        }
    }

    @MainThread
    fun showChooser(requestedTag: String) {
        if (chooser.value?.requestedTag == requestedTag) return
        screen.setSource(if (gateOpen.value) host.value else SidecarHostState.Off, null)
        screen.show()
        chooser.value = ChooserRequest(requestedTag)
    }

    fun isCurrentChooser(request: ChooserRequest?, requestedTag: String): Boolean =
        request != null && chooser.value === request && request.requestedTag == requestedTag

    /** A new resource configuration can compose before it has started its own request. */
    @MainThread
    fun chooserState(request: ChooserRequest?, requestedTag: String): ConnectionServicesState {
        val state = screen.state
        if (isCurrentChooser(request, requestedTag)) return state
        if (chooser.value == null) return ConnectionServicesState.Hidden
        val visibleHost = if (gateOpen.value) host.value else SidecarHostState.Off
        return if (sidecarSurfaceRuns(visibleHost)) ConnectionServicesState.Loading else ConnectionServicesState.Host(visibleHost)
    }

    /** Retry belongs to the admission and language that presented the unavailable result. */
    @MainThread
    fun retryAction(request: ChooserRequest?, currentRequestedTag: () -> String): () -> Unit {
        val scope = Scope(host.value, sidecars.value, gateOpen.value, request, admissionEpoch.value)
        return {
            if (isCurrentChooser(request, currentRequestedTag()) && current(scope)) screen.retry()
        }
    }

    @MainThread
    fun hideChooser() {
        chooser.value = null
        screen.hide()
        screen.setSource(host.value, null)
    }

    private suspend fun updateSource(scope: Scope<Handle>) {
        if (!current(scope)) return
        screen.setSource(if (scope.gateOpen) scope.host else SidecarHostState.Off, null)
        val sidecar = scope.sidecar ?: return
        val requestedTag = scope.chooser?.requestedTag ?: return
        if (!scope.gateOpen || !sidecarSurfaceRuns(scope.host)) return

        val admission = withContext(worker) {
            ensureActive()
            if (current(scope)) admit(sidecar) else ConnectionServicesAdmission.MissingEnrollment
        }
        if (!current(scope)) return
        when (admission) {
            ConnectionServicesAdmission.SignedOut -> screen.setSource(SidecarHostState.NotSignedIn, null)
            ConnectionServicesAdmission.MissingEnrollment -> Unit
            is ConnectionServicesAdmission.Admitted ->
                screen.setSource(scope.host, source(scope, admission, requestedTag))
        }
    }

    private fun admit(sidecar: Handle): ConnectionServicesAdmission = try {
        val candidate = captureAdmission(sidecar)
        if (candidate is ConnectionServicesAdmission.Admitted && !candidate.verified()) {
            ConnectionServicesAdmission.MissingEnrollment
        } else {
            candidate
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        ConnectionServicesAdmission.MissingEnrollment
    }

    private fun source(
        scope: Scope<Handle>,
        admission: ConnectionServicesAdmission.Admitted,
        requestedTag: String,
    ): ConnectionServicesSource {
        val retired = AtomicBoolean(false)
        val isCurrent = {
            !retired.get() && current(scope) && admission.signInCurrent() && admission.enrollmentObserved()
        }
        val canPublish = {
            // The SDK can set the notice before the app's sign-in listener runs on Main.
            val admitted = runCatching { !admission.hasAccountSignInNotice() }.getOrDefault(false)
            if (!admitted) retired.set(true)
            admitted
        }
        return ConnectionServicesSource(isCurrent = isCurrent, canPublish = canPublish) {
            withContext(worker) {
                fun checkAdmission() {
                    ensureActive()
                    if (!isCurrent() || !admission.verified() || !isCurrent()) {
                        retired.set(true)
                        throw CancellationException()
                    }
                    ensureActive()
                }

                checkAdmission()
                try {
                    decodeConnectionServices(admission.readCatalogue(requestedTag))
                } finally {
                    checkAdmission()
                }
            }
        }
    }

    private fun current(scope: Scope<Handle>): Boolean =
        gateOpen.value == scope.gateOpen && chooser.value === scope.chooser && host.value == scope.host &&
            sidecars.value === scope.sidecar && admissionEpoch.value === scope.admissionEpoch

    private fun ConnectionServicesAdmission.Admitted.verified(): Boolean = try {
        enrollmentObserved() && verifiedForRead() && enrollmentObserved()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    internal class ChooserRequest(val requestedTag: String)

    private class Scope<Handle>(
        val host: SidecarHostState,
        val sidecar: Handle?,
        val gateOpen: Boolean,
        val chooser: ChooserRequest?,
        val admissionEpoch: Any,
    )
}
