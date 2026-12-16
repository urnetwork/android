package com.bringyour.network.ui.account.plans

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Account › Plans (A6). The sdk offers no Plans() yet (AN-136, PLAN-M12-16),
 * so the screen's controller is [ComingPlansController]: A6 draws its coming
 * state, and no act reaches the sdk or leaves the phone. When Plans() lands,
 * an adapter over it, bound to the signed-in member and the host's Sidecar
 * as ConnectedAppsViewModel binds Connected apps, takes its place here.
 */
@HiltViewModel
class PlansViewModel @Inject constructor(
    host: SidecarHost,
) : ViewModel() {
    internal val model = PlansScreenModel(post = { block -> viewModelScope.launch { block() } })

    // drawn in place of the plans while the sidecar's calls cannot run
    val hostState: StateFlow<SidecarHostState> = host.state

    private val controller: PlansController = ComingPlansController()

    init {
        model.setTarget(controller)
    }

    internal fun setVisible(visible: Boolean) = model.setVisible(visible)

    override fun onCleared() {
        model.close()
        controller.close()
    }
}
