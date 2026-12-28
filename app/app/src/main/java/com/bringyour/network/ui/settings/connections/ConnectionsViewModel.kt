package com.bringyour.network.ui.settings.connections

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class ConnectionsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val connections = sidecarPage(
        host, access, { sidecar, api -> sidecar.openConnectionsViewController(api) }, ::connectionsController, isLoading = { it.read.isLoading },
    )
}
