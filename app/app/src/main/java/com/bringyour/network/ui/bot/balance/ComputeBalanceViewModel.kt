package com.bringyour.network.ui.bot.balance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class ComputeBalanceViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    internal val model = ComputeBalanceModel(host.state.value)

    private var visible = false
    private var read: Job? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { refresh() }
        }
    }

    internal fun setVisible(next: Boolean) {
        if (next == visible) return
        visible = next
        refresh()
    }

    internal fun retry() {
        if (visible && model.state == ComputeBalanceState.Failed) refresh()
    }

    private fun refresh() {
        read?.cancel()
        val currentHost = host.state.value
        if (!visible || !sidecarSurfaceRuns(currentHost)) {
            model.showHost(currentHost)
            return
        }
        val sidecar = access.sidecar.value
        if (sidecar == null) {
            model.showHost(SidecarHostState.Starting)
            return
        }
        val signIn = access.teamSignIn(sidecar)?.takeIf { it.current }
        if (signIn == null) {
            model.showHost(SidecarHostState.NotSignedIn)
            return
        }
        val request = model.beginRead()
        fun sameTarget() =
            access.sidecar.value === sidecar && signIn.current && sidecarSurfaceRuns(host.state.value)

        read = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                if (!isActive || !sameTarget()) return@withContext null
                val enrollment = access.memberEnrollment(sidecar) ?: return@withContext null
                val amounts = loadComputeBalance(
                    verified = { isActive && sameTarget() && enrollment.verifiedForRead() && sameTarget() },
                    read = {
                        // a network that keeps its own log reads with the person's sign-in (DESIGN-COMPUTE 14.3)
                        sidecar.compute().apply { setApi(signIn.api()) }.balance()
                    },
                )
                ComputeBalanceRead(enrollment, amounts)
            }
            if (visible && sameTarget()) {
                val amounts = result?.takeIf { it.enrollment.current }?.amounts
                if (sameTarget()) model.finishRead(request, amounts)
            }
        }
    }
}

private data class ComputeBalanceRead(val enrollment: SidecarMemberEnrollment, val amounts: ComputeBalanceAmounts?)
