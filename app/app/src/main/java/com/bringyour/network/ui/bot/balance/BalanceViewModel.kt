package com.bringyour.network.ui.bot.balance

import androidx.lifecycle.ViewModel
import com.bringyour.network.BuildConfig
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarComputeViewController
import com.bringyour.sdk.SidecarComputeViewListener
import com.bringyour.sdk.SidecarComputeViewSnapshot
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What T7 lets a person do: each is the controller's own action. */
internal interface BalanceActions {
    fun refresh()
    fun setWindow(window: String)
    fun setActivityShown(shown: Boolean)
    fun loadOlder()
    fun loadNewer()
    fun setAtNewest(atNewest: Boolean)
    fun redeem(code: String)
    fun clearNotices()
    fun acceptTerms(version: String)
    fun setReserve(reserve: ReserveUi, on: Boolean)
}

/** T7's page. A Sidecar that closed leaves its last figures on it, for the same person. */
@HiltViewModel
internal class BalanceViewModel @Inject constructor(access: SidecarSdkAccess, gate: SidecarAppGate, sidecarHost: SidecarHost) :
    ViewModel(), BalanceActions {

    val host = sidecarHost.state
    val page = sidecarPage(
        sidecarHost,
        access,
        open = { sidecar, api ->
            sidecar.openComputeViewController(api).also { it.setBuild(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION, gate.testChannel) }
        },
        adapt = ::BalanceController,
        isLoading = { it.read.body == KitBody.Skeleton },
    )

    override fun refresh() = act { refresh() }
    override fun setWindow(window: String) = act { setWindow(window) }
    override fun setActivityShown(shown: Boolean) = act { setActivityShown(shown) }
    override fun loadOlder() = act { loadOlder() }
    override fun loadNewer() = act { loadNewer() }
    override fun setAtNewest(atNewest: Boolean) = act { setAtNewest(atNewest) }
    override fun redeem(code: String) = act { redeem(code) }
    override fun clearNotices() = act { clearNotices() }
    override fun acceptTerms(version: String) = act { acceptTerms(version) }
    override fun setReserve(reserve: ReserveUi, on: Boolean) = act { setReserve(reserve.enclaveId, reserve.revision, on) }

    private inline fun act(action: SidecarComputeViewController.() -> Unit) {
        page.controller?.action()
    }
}

private class BalanceController(private val controller: SidecarComputeViewController) : KitController<SidecarComputeViewSnapshot, BalanceUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarComputeViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarComputeViewSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarComputeViewSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarComputeViewSnapshot, previous: BalanceUi?): BalanceUi = balanceUi(snapshot, previous)
    override fun close() = controller.close()
}
