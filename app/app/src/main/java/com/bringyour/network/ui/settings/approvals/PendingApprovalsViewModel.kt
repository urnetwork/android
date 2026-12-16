package com.bringyour.network.ui.settings.approvals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostEvent
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class PendingApprovalsViewModel @Inject constructor(
    private val host: SidecarHost, private val access: SidecarSdkAccess, private val gate: SidecarAppGate,
) : ViewModel() {
    internal val model = PendingApprovalsModel(viewModelScope, Dispatchers.IO)
    private var visible = false
    private var opening: Job? = null
    private var admitted: SdkPendingApprovals? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, gate.open, access.teamSignInChanges, access.memberEnrollmentChanges) {
                _, _, _, _, _ -> Unit
            }.collect { bind() }
        }
    }

    internal fun show() { visible = true; bind() }
    internal fun refresh() { if (admitted?.current() == true) model.reload() else bind() }

    internal fun hide() {
        visible = false
        retire()
        model.clear(ApprovalsPage.Loading)
    }

    private fun retire() {
        admitted?.close()
        admitted = null
        opening?.cancel()
        opening = null
    }

    private fun bind() {
        if (!visible || admitted?.current() == true) return
        retire()
        val state = if (gate.open.value) host.state.value else SidecarHostState.Off
        if (!sidecarSurfaceRuns(state)) {
            model.clear(ApprovalsPage.Host(state))
            return
        }
        val sidecar = access.sidecar.value
        if (sidecar == null) {
            model.clear(ApprovalsPage.Unavailable)
            return
        }
        val signIn = access.teamSignIn(sidecar)
        if (signIn == null) {
            model.clear(ApprovalsPage.Host(SidecarHostState.NotSignedIn))
            return
        }
        model.clear(ApprovalsPage.Loading)
        opening = viewModelScope.launch {
            try {
                val source = withContext(Dispatchers.IO) {
                    val api = signIn.api() ?: return@withContext null
                    val network = access.teamNetworkId(sidecar) ?: return@withContext null
                    val enrollment = access.memberEnrollment(sidecar) ?: return@withContext null
                    SdkPendingApprovals(sidecar, api, network, enrollment) {
                        gate.open.value && sidecarSurfaceRuns(host.state.value) &&
                            access.sidecar.value === sidecar && signIn.current
                    }
                }
                if (source == null || !source.current()) {
                    model.clear(ApprovalsPage.Unavailable)
                    return@launch
                }
                admitted = source
                withContext(Dispatchers.IO) {
                    val subscription = source.observeSignOut {
                        viewModelScope.launch {
                            if (admitted === source) {
                                retire()
                                model.clear(ApprovalsPage.Host(SidecarHostState.NotSignedIn))
                            }
                        }
                    }
                    try {
                        withContext(Dispatchers.Main.immediate) {
                            if (admitted === source) {
                                if (source.current()) {
                                    model.attach(source)
                                    host.events.collect { event ->
                                        if (pendingApprovalEvent(event.kind)) model.reload()
                                    }
                                } else model.clear(ApprovalsPage.Unavailable)
                            }
                        }
                    } finally {
                        withContext(NonCancellable) { runCatching { subscription.close() } }
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) {
                ensureActive()
                retire()
                model.clear(ApprovalsPage.Unavailable)
            }
        }
    }

    override fun onCleared() = hide()
}


// A host event only wakes the foreground reader. Its fields never supply a pending row.
internal fun pendingApprovalEvent(kind: String): Boolean = when (kind) {
    SidecarHostEvent.KIND_STATE, SidecarHostEvent.KIND_APPROVAL_PENDING, "admission_alarm",
    "recovery_rebind", "recovery_window", "recovery_unseen", "admissions_near_cap",
    "access_request", "access_decided" -> true
    else -> false
}
