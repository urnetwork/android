package com.bringyour.network.ui.settings.toconfirm

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** The page of the settings to confirm, and each row that leads there. */
@HiltViewModel
internal class SettingsToConfirmViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val settings = sidecarPage(
        host, access, { sidecar, api -> sidecar.openSettingsToConfirmViewController(api) }, ::settingsToConfirmController, isLoading = { it.read.isLoading },
    )
}
