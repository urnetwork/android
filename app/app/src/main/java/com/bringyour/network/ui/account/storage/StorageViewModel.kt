package com.bringyour.network.ui.account.storage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Account › Storage (ST3, ST4) over the sdk's Storage(): while the host's
 * Sidecar runs, a [SdkStorageController] over it is the screen's target, and
 * each open and close of the Sidecar (a background, a sign-out, another
 * network, the gate) takes a fresh one, so no answer outlives the Sidecar it
 * came from. With none, the screen shows the host's own words.
 */
@HiltViewModel
class StorageViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
) : ViewModel() {
    internal val model = StorageScreenModel(post = { block -> viewModelScope.launch { block() } })

    // drawn in place of the storage while the sidecar's calls cannot run
    val hostState: StateFlow<SidecarHostState> = host.state

    private val worker = Executors.newSingleThreadExecutor()
    private var controller: SdkStorageController? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar) { state, sidecar -> sidecar.takeIf { sidecarSurfaceRuns(state) } }
                .distinctUntilChanged { old, new -> old === new }
                .collect { sidecar ->
                    val previous = controller
                    val next = sidecar?.let { SdkStorageController(it, worker) }
                    controller = next
                    model.setTarget(next)
                    previous?.close()
                }
        }
    }

    internal fun setVisible(visible: Boolean) = model.setVisible(visible)

    override fun onCleared() {
        model.close()
        controller?.close()
        controller = null
        worker.shutdown()
    }
}
