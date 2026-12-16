package com.bringyour.network.ui.settings.approvals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
                val enrollment = withContext(Dispatchers.IO) { access.memberEnrollment(sidecar) }
                if (enrollment == null) {
                    model.clear(ApprovalsPage.Unavailable)
                    return@launch
                }
                val source = SdkPendingApprovals(sidecar, enrollment) {
                    gate.open.value && sidecarSurfaceRuns(host.state.value) && access.sidecar.value === sidecar && signIn.current
                }
                if (source.current()) {
                    admitted = source
                    model.attach(source)
                } else model.clear(ApprovalsPage.Unavailable)
            } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) {
                model.clear(ApprovalsPage.Unavailable)
            }
        }
    }

    override fun onCleared() = hide()
}
