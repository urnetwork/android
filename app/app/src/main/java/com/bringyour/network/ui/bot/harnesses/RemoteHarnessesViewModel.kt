package com.bringyour.network.ui.bot.harnesses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarRemoteHarnessesListener
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * T2's remote harnesses over the sdk's RemoteHarnesses().ListForMember, for
 * the member this device's verified enrollment names: one controller per open
 * Sidecar and enrollment, its reads on one worker, each checked against the
 * enrollment and the sign-in before and after the native call.
 */
@HiltViewModel
class RemoteHarnessesViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    internal val model = RemoteHarnessesScreenModel(post = { block -> viewModelScope.launch { block() } })
    private var controller: SdkRemoteHarnessesController? = null
    private var visible = false
    private var observer: Sub? = null
    private var observed: SdkRemoteHarnessesController? = null
    private val reads = Channel<() -> Unit>(Channel.CONFLATED)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (read in reads) read()
        }
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collectLatest { syncSource() }
        }
    }

    override fun onCleared() {
        hide()
        reads.close()
    }

    internal fun show() {
        visible = true
        observeCurrent()
        model.show()
    }

    internal fun hide() {
        visible = false
        observeCurrent()
        model.hide()
    }

    /** A change invalidates the older view. The normal read path proves membership again. */
    private fun observeCurrent() {
        val source = controller?.takeIf { visible && it.runnable }
        if (observed === source) return
        observed = source
        runCatching { observer?.close() }
        observer = if (source == null) null else runCatching { source.observe() }.getOrNull()
    }

    private suspend fun syncSource() {
        val sidecar = access.sidecar.value
        val currentHost = host.state.value
        val retained = controller?.takeIf { it.sidecar === sidecar && it.current }
        if (retained != null || sidecar == null || !sidecarSurfaceRuns(currentHost)) {
            controller = retained
            observeCurrent()
            model.setSource(currentHost, retained)
            return
        }
        val unavailable = if (access.teamSignIn(sidecar)?.current == true) {
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE)
        } else {
            SidecarHostState.NotSignedIn
        }
        controller = null
        observeCurrent()
        model.setSource(unavailable, null)
        val enrollment = withContext(Dispatchers.IO) { access.memberEnrollment(sidecar) }
        if (access.sidecar.value !== sidecar || host.state.value != currentHost || enrollment?.current != true) return
        val source = SdkRemoteHarnessesController(sidecar, enrollment)
        controller = source
        observeCurrent()
        model.setSource(currentHost, source)
    }

    private inner class SdkRemoteHarnessesController(
        val sidecar: Sidecar,
        private val enrollment: SidecarMemberEnrollment,
    ) : RemoteHarnessesController {
        override val current: Boolean get() = access.sidecar.value === sidecar && enrollment.current

        override val runnable: Boolean get() = current && sidecarSurfaceRuns(host.state.value)

        fun observe(): Sub? = sidecar.remoteHarnesses().addListenerForMember(
            enrollment.expectedMemberId,
            SidecarRemoteHarnessesListener {
                viewModelScope.launch {
                    if (observed === this@SdkRemoteHarnessesController) model.changed(this@SdkRemoteHarnessesController)
                }
            },
        )

        override fun read(request: RemoteHarnessesRequest, answer: (RemoteHarnessesRead) -> Unit) {
            reads.trySend(runRead@{
                if (!request.active) return@runRead
                if (!runnable || !enrollment.verifiedForRead()) {
                    answer(RemoteHarnessesRead.Refused)
                    return@runRead
                }
                val result = try {
                    decodeRemoteHarnesses(sidecar.remoteHarnesses().listForMember(enrollment.expectedMemberId))
                } catch (_: Exception) {
                    RemoteHarnessesRead.Failed
                }
                if (request.active) {
                    answer(if (runnable && enrollment.verifiedForRead()) result else RemoteHarnessesRead.Refused)
                }
            })
        }
    }
}
