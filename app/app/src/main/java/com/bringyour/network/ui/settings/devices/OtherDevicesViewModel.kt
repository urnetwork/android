package com.bringyour.network.ui.settings.devices

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.deletions.hiddenTextsController
import com.bringyour.network.ui.burner.deletions.removedDeletionsController
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class OtherDevicesViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val devices = sidecarPage(
        host, access, { sidecar, api -> sidecar.openOtherDevicesViewController(api) }, ::otherDevicesController, isLoading = { it.read.isLoading },
    )
    val deletions = sidecarPage(host, access, { sidecar, api -> sidecar.openRemovedDeletionsViewController(api) }, ::removedDeletionsController)
    val hidden = sidecarPage(host, access, { sidecar, api -> sidecar.openHiddenTextsViewController(api, "") }, ::hiddenTextsController)
    val waiting = sidecarPage(host, access, { sidecar, api -> sidecar.openWaitingDevicesViewController(api) }, ::waitingDevicesController)
}
