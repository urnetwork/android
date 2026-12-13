package com.bringyour.network.ui.account.cloud

import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarBytesCallback
import java.util.concurrent.Executor
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Owned by one visible route on main. The host owns the Sidecar. The route
 * must hide on departure or capability loss. Its current predicate must be
 * thread-safe and check destination and capability identity without native work.
 * Until the real member-bound listing is available the read must remain null.
 */
internal class SdkCloudListingAdmission(
    private val scope: CoroutineScope,
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) {
    private val admission = CloudListingAdmission<Sidecar>(
        post = { task -> Dispatchers.Main.dispatch(EmptyCoroutineContext, Runnable { task() }) },
        worker = Executor { task -> Dispatchers.IO.dispatch(EmptyCoroutineContext, task) },
        state = { host.state.value },
        device = { access.sidecar.value },
        network = access::teamNetworkId,
        signIn = access::teamSignIn,
        enrollment = access::memberEnrollment,
    )
    private var observer: Job? = null

    val ui: CloudSetupUi get() = admission.ui

    fun next(row: CloudRow): CloudNext? = admission.next(row)

    fun hide() {
        val previous = observer
        observer = null
        admission.hide()
        previous?.cancel()
    }

    fun show(
        entry: CloudEntry,
        networkId: String,
        memberId: String,
        destinationCurrent: () -> Boolean,
        read: ((Sidecar, SidecarBytesCallback) -> Unit)?,
    ) {
        hide()
        if (read == null || networkId.isBlank() || memberId.isBlank() || !destinationCurrent()) return
        val watching = scope.launch(Dispatchers.Main, start = CoroutineStart.LAZY) {
            val mine = coroutineContext.job
            try {
                combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) {
                    _, _, _, _ -> Unit
                }.collect {
                    if (observer === mine) admission.observationChanged()
                }
            } finally {
                if (observer === mine) hide()
            }
        }
        observer = watching
        if (!watching.start()) {
            hide()
            return
        }
        admission.show(entry, networkId, memberId, { watching.isActive && destinationCurrent() }) { sidecar, copied ->
            read(sidecar, sdkCloudListingCallback(copied))
        }
    }
}
