package com.bringyour.network.ui.settings.automaticapprovals

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class AutoApprovalsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val approvals = sidecarPage(
        host, access, { sidecar, api -> sidecar.openAutoApprovalsViewController(api) }, ::autoApprovalsController, isLoading = { it.read.isLoading },
    )
}
