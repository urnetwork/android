package com.bringyour.network.ui.settings.automaticapprovals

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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface AutomaticApprovalsState {
    data object Loading : AutomaticApprovalsState
    data class Host(val value: SidecarHostState) : AutomaticApprovalsState
    data object Unavailable : AutomaticApprovalsState
    data class Ready(val settings: AutomaticApprovalSettings) : AutomaticApprovalsState
}

@HiltViewModel
class AutomaticApprovalsViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val gate: SidecarAppGate,
) : ViewModel() {
    private val display = MutableStateFlow<AutomaticApprovalsState>(AutomaticApprovalsState.Loading)
    internal val state = display.asStateFlow()
    private var visible = false
    private var reading: Job? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, gate.open, access.teamSignInChanges, access.memberEnrollmentChanges) {
                _, _, _, _, _ -> Unit
            }.collect { refresh() }
        }
    }

    internal fun show() {
        visible = true
        refresh()
    }

    internal fun hide() {
        visible = false
        reading?.cancel()
        display.value = AutomaticApprovalsState.Loading
    }

    internal fun refresh() {
        if (!visible) return
        reading?.cancel()
        val status = if (gate.open.value) host.state.value else SidecarHostState.Off
        if (!sidecarSurfaceRuns(status)) {
            display.value = AutomaticApprovalsState.Host(status)
            return
        }
        val sidecar = access.sidecar.value
        if (sidecar == null) {
            display.value = AutomaticApprovalsState.Unavailable
            return
        }
        val signIn = access.teamSignIn(sidecar)
        if (signIn == null) {
            display.value = AutomaticApprovalsState.Host(SidecarHostState.NotSignedIn)
            return
        }
        fun ownerCurrent() = gate.open.value && sidecarSurfaceRuns(host.state.value) &&
            access.sidecar.value === sidecar && signIn.current

        display.value = AutomaticApprovalsState.Loading
        reading = viewModelScope.launch {
            display.value = try {
                val snapshot = withContext(Dispatchers.IO) {
                    val request = currentCoroutineContext()
                    val enrollment = access.memberEnrollment(sidecar) ?: return@withContext null
                    val settings = readAutomaticApprovalSettings(
                        verified = {
                            request.isActive && ownerCurrent() && enrollment.observationCurrent &&
                                enrollment.verifiedForRead() && enrollment.observationCurrent && ownerCurrent() && request.isActive
                        },
                        read = { sidecar.autoApprovals().settings() },
                    ) ?: return@withContext null
                    settings to enrollment
                }
                if (snapshot != null && ownerCurrent() && snapshot.second.observationCurrent) {
                    AutomaticApprovalsState.Ready(snapshot.first)
                } else AutomaticApprovalsState.Unavailable
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AutomaticApprovalsState.Unavailable
            }
        }
    }
}
