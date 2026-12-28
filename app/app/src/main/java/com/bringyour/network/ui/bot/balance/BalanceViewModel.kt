package com.bringyour.network.ui.bot.balance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.BuildConfig
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.apiPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarComputeViewController
import com.bringyour.sdk.SidecarComputeViewListener
import com.bringyour.sdk.SidecarComputeViewSnapshot
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What T7 lets a person do: each is the controller's own action. */
internal interface BalanceActions {
    fun refresh()
    fun setWindow(window: String)
    fun setActivityShown(shown: Boolean)
    fun loadOlder()
    fun loadNewer()
    fun setAtNewest(atNewest: Boolean)
    fun setCreditsShown(shown: Boolean)
    fun loadOlderCredits()
    fun loadNewerCredits()
    fun setCreditsAtNewest(atNewest: Boolean)
    fun openRefund(key: String)
    fun sendRefund(revision: String)
    fun closeRefund()
    fun redeem(code: String)
    fun clearNotices()
    fun acceptTerms(version: String)
    fun setReserve(reserve: ReserveUi, on: Boolean)
}

/** T7's page. A Sidecar that closed leaves its last figures on it, for the same person. */
@HiltViewModel
internal class BalanceViewModel @Inject constructor(
    access: SidecarSdkAccess,
    private val gate: SidecarAppGate,
    sidecarHost: SidecarHost,
    devices: DeviceManager,
) : ViewModel(), BalanceActions {

    val host = sidecarHost.state

    // which of its lists the page shows, for the controller that takes over after a background
    @Volatile private var activityShown = false
    @Volatile private var creditsShown = false

    private val onSidecar = sidecarPage(
        sidecarHost,
        access,
        open = { sidecar, api -> begin(sidecar.openComputeViewController(api)) },
        adapt = ::BalanceController,
        isLoading = { it.read.body == KitBody.Skeleton },
    )

    // the balance is the account's: it is read and paid where this phone runs no Sidecar as well
    private val withoutSidecar = host.map { !sidecarSurfaceShows(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, !sidecarSurfaceShows(host.value))
    private val onAccount = apiPage(
        devices,
        open = { api -> begin(api.openSidecarComputeViewController()) },
        adapt = ::BalanceController,
        wanted = withoutSidecar,
    )

    /** The page over this phone's Sidecar, and without one over the account's sign-in. */
    val page get() = if (onAccount.controller != null) onAccount else onSidecar

    /** Whether what the page shows is the account's alone, which the host's state then says nothing about. */
    val isAccountOnly get() = onAccount.controller != null

    // off the main thread
    private fun begin(controller: SidecarComputeViewController): SidecarComputeViewController {
        controller.setBuild(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION, gate.testChannel)
        controller.setActivityShown(activityShown)
        controller.setCreditsShown(creditsShown)
        return controller
    }

    override fun refresh() = act { refresh() }
    override fun setWindow(window: String) = act { setWindow(window) }
    override fun setActivityShown(shown: Boolean) {
        activityShown = shown
        act { setActivityShown(shown) }
    }
    override fun loadOlder() = act { loadOlder() }
    override fun loadNewer() = act { loadNewer() }
    override fun setAtNewest(atNewest: Boolean) = act { setAtNewest(atNewest) }
    override fun setCreditsShown(shown: Boolean) {
        creditsShown = shown
        act { setCreditsShown(shown) }
    }
    override fun loadOlderCredits() = act { loadOlderCredits() }
    override fun loadNewerCredits() = act { loadNewerCredits() }
    override fun setCreditsAtNewest(atNewest: Boolean) = act { setCreditsAtNewest(atNewest) }
    override fun openRefund(key: String) = act { openRefund(key) }
    override fun sendRefund(revision: String) = act { sendRefund(revision) }
    override fun closeRefund() = act { closeRefund() }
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
