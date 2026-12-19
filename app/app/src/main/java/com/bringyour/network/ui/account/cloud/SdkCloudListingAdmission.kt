package com.bringyour.network.ui.account.cloud

import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarBytesCallback
import com.bringyour.sdk.SidecarCloudSpec
import java.util.concurrent.Executor
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * Owned by one visible route on main. The host owns the Sidecar. The route
 * must hide on departure or capability loss. Its current predicate must be
 * thread-safe and check destination and capability identity without native work.
 * Until the real member-bound listing is available the read must remain null.
 */
internal class SdkCloudListingAdmission(
    scope: CoroutineScope,
    host: SidecarHost,
    access: SidecarSdkAccess,
) {
    private val admission = CloudListingAdmission<Sidecar>(
        post = { task -> Dispatchers.Main.dispatch(EmptyCoroutineContext, Runnable { task() }) },
        worker = Executor { task -> Dispatchers.IO.dispatch(EmptyCoroutineContext, task) },
        state = { host.state.value },
        device = { access.sidecar.value },
        network = access::teamNetworkId,
        signIn = access::teamSignIn,
        enrollment = access::memberEnrollment,
        regions = { device, request, copied ->
            val setup = device.cloudSetup() ?: throw IllegalStateException("no CloudSetup")
            val spec = SidecarCloudSpec().apply {
                cloud = "aws"
                kind = when (request.kind) {
                    CloudKind.AGENTS_ENCLAVE -> "agents_enclave"
                    CloudKind.INDEXER_ENCLAVE -> "indexer_enclave"
                    CloudKind.INDEXER -> error("expected an enclave")
                }
                size = request.shape
                diskByteCount = request.diskGiB * 1_073_741_824L
            }
            setup.regions(spec, sdkCloudListingCallback(copied))
        },
        changes = CloudListingChanges(
            scope = scope,
            main = Dispatchers.Main,
            state = { host.state },
            device = { access.sidecar },
            signIns = { access.teamSignInChanges },
            enrollments = { access.memberEnrollmentChanges },
        ),
    )

    val ui: CloudSetupUi get() = admission.ui

    fun compare(row: CloudRow, request: RegionChoice, answer: (List<CloudRegionPrice>?) -> Unit) =
        admission.compare(row, request, answer)

    fun next(row: CloudRow): CloudNext? = admission.next(row)

    fun hide() = admission.hide()

    fun show(
        entry: CloudEntry,
        networkId: String,
        memberId: String,
        destinationCurrent: () -> Boolean,
        read: ((Sidecar, SidecarBytesCallback) -> Unit)?,
    ) {
        val listing: ((Sidecar, (String?) -> Unit) -> Unit)? = read?.let { operation ->
            { sidecar, copied -> operation(sidecar, sdkCloudListingCallback(copied)) }
        }
        admission.show(entry, networkId, memberId, destinationCurrent, listing)
    }
}
