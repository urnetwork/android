package com.bringyour.network.ui.settings.disclosures

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class DisclosuresViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val disclosures = sidecarPage(
        host, access, { sidecar, api -> sidecar.openDisclosuresViewController(api) }, ::disclosuresController, isLoading = { it.read.isLoading },
    )
}
