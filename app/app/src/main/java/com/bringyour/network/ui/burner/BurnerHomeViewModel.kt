package com.bringyour.network.ui.burner

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.compose.outboxController
import com.bringyour.network.ui.burner.deletions.removedDeletionsController
import com.bringyour.network.ui.burner.records.recordsNeedController
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Burner's home (B1, B2, B9), and what waits beside it in the Outbox and in the mail records. */
@HiltViewModel
internal class BurnerHomeViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val home = sidecarPage(
        host, access, { sidecar, api -> sidecar.openBurnerHomeViewController(api) }, ::burnerHomeController,
        isLoading = { it.read.isLoading },
    )
    val outbox = sidecarPage(host, access, { sidecar, api -> sidecar.openMailOutboxViewController(api) }, ::outboxController)
    val deletions = sidecarPage(host, access, { sidecar, api -> sidecar.openRemovedDeletionsViewController(api) }, ::removedDeletionsController)
    val records = sidecarPage(host, access, { sidecar, api -> sidecar.openMailRecordsViewController(api) }, ::recordsNeedController)
}
