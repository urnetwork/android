package com.bringyour.network.ui.account.cloud

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarBytesCallback
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * CL1 (DESIGN-UI CL1) over the sdk's CloudSetup().Clouds: while the page
 * shows, each Sidecar the host runs takes a fresh visit through
 * [SdkCloudListingAdmission], bound to the network and member that Sidecar
 * was opened and enrolled for, which retires it on any change of host,
 * sign-in or enrollment. The member is read off the main thread first; the
 * admission checks it again on its worker before the read and after it.
 */
@HiltViewModel
class CloudSetupViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    private val admission = SdkCloudListingAdmission(viewModelScope, host, access)

    // drawn in place of the listing while the sidecar's calls cannot run
    val hostState: StateFlow<SidecarHostState> = host.state

    internal val ui: CloudSetupUi get() = admission.ui

    // the shown entry and its visit's number; read by the admission's worker, written on main
    @Volatile private var entry: CloudEntry? = null
    @Volatile private var visit = 0L
    private var opening: Job? = null

    // the Sidecar the last visit was opened on, so the host's own repeats open nothing twice
    private var bound: Sidecar? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar) { state, sidecar -> sidecar.takeIf { sidecarSurfaceRuns(state) } }
                .distinctUntilChanged { old, new -> old === new }
                .collect { sidecar -> if (sidecar != null && sidecar !== bound) entry?.let(::open) }
        }
    }

    /** The page shows from [shown], or hides with null. */
    internal fun setVisible(shown: CloudEntry?) {
        if (shown == null) {
            close()
        } else {
            open(shown)
        }
    }

    internal fun compare(row: CloudRow, request: RegionChoice, answer: (List<CloudRegionPrice>?) -> Unit) =
        admission.compare(row, request, answer)

    internal fun retry() {
        entry?.let(::open)
    }

    private fun close() {
        entry = null
        bound = null
        visit += 1
        opening?.cancel()
        opening = null
        admission.hide()
    }

    private fun open(shown: CloudEntry) {
        close()
        entry = shown
        val mine = visit
        val sidecar = access.sidecar.value ?: return
        if (!sidecarSurfaceRuns(host.state.value)) return
        bound = sidecar
        val network = access.teamNetworkId(sidecar) ?: return
        opening = viewModelScope.launch {
            val member = withContext(Dispatchers.IO) {
                runCatching { access.memberEnrollment(sidecar)?.expectedMemberId }.getOrNull()
            } ?: return@launch
            if (visit != mine || access.sidecar.value !== sidecar) return@launch
            admission.show(
                entry = shown,
                networkId = network,
                memberId = member,
                destinationCurrent = { visit == mine && entry == shown },
                read = ::readClouds,
            )
        }
    }

    override fun onCleared() {
        close()
        super.onCleared()
    }
}

// The listing's one native call. A Sidecar without CloudSetup() (js alone) answers nothing usable.
private fun readClouds(sidecar: Sidecar, callback: SidecarBytesCallback) {
    val setup = sidecar.cloudSetup() ?: throw IllegalStateException("no CloudSetup")
    setup.clouds(callback)
}
