package com.bringyour.network.ui.bot.tiers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.SidecarModelTiersSnapshot
import com.bringyour.sdk.SidecarModelTiersViewController
import com.bringyour.sdk.SidecarModelTiersViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject

/** What the tiers' page lets a person do: each is the controller's own action. */
internal interface TiersActions {
    fun refresh() = Unit
    fun setTier(tierId: String, on: Boolean) = Unit

    /** Continue: the permission, for the text that was shown. */
    fun accept(textVersion: Long) = Unit
    fun openCompany(key: String) = Unit
    fun closeCompany() = Unit
    fun clearError() = Unit
}

/** The page's controller, open only while the page is: over an act it comes and goes within its screen. */
@HiltViewModel
internal class TiersViewModel @Inject constructor(private val access: SidecarSdkAccess, private val sidecarHost: SidecarHost) : ViewModel(), TiersActions {
    val host = sidecarHost.state
    private var page: SidecarPage<*, SidecarModelTiersViewController, TiersUi>? = null

    fun open(): SidecarPage<*, SidecarModelTiersViewController, TiersUi> = page ?: sidecarPage(
        viewModelScope,
        sidecarHost,
        access,
        open = { sidecar, api -> sidecar.openModelTiersViewController(api, Locale.getDefault().toLanguageTag()) },
        adapt = ::TiersController,
        isLoading = { it.read.isLoading },
    ).also { page = it }

    fun close() {
        page?.close()
        page = null
    }

    override fun onCleared() = close()

    override fun refresh() = act { refresh() }
    override fun setTier(tierId: String, on: Boolean) = act { setTier(tierId, on) }
    override fun accept(textVersion: Long) = act { accept(textVersion) }
    override fun openCompany(key: String) = act { openCompany(key) }
    override fun closeCompany() = act { closeCompany() }
    override fun clearError() = act { clearError() }

    private fun act(action: SidecarModelTiersViewController.() -> Unit) {
        page?.controller?.action()
    }
}

private class TiersController(private val controller: SidecarModelTiersViewController) : KitController<SidecarModelTiersSnapshot, TiersUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarModelTiersViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarModelTiersSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarModelTiersSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarModelTiersSnapshot, previous: TiersUi?): TiersUi = tiersUi(snapshot)
    override fun close() = controller.close()
}
