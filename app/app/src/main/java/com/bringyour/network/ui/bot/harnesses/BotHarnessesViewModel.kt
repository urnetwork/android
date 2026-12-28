package com.bringyour.network.ui.bot.harnesses

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** What T2 lets the person do. */
internal interface BotHarnessesActions {
    fun retry() = Unit
    fun loadOlder() = Unit
    fun loadNewer() = Unit
    fun setAtNewest(atNewest: Boolean) = Unit

    // limits the rows to a SidecarHarnessFilter* status, "" for every one, and to the words
    fun search(filter: String, text: String) = Unit
    fun reviewKey() = Unit
    fun decideKey(review: Long, agreed: Boolean) = Unit
}

/** The Bot's harnesses (T2): the sdk's controller, for the person signed in. */
@HiltViewModel
class BotHarnessesViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {

    // why the page has no controller, where it has none
    internal val host: StateFlow<SidecarHostState> = host.state

    internal val sidecar = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: BotHarnessesUi -> ui.here == null && ui.shown.body == KitBody.Skeleton },
        adapt = ::SdkBotHarnessesController,
        open = { sidecar, api -> sidecar.openHarnessesViewController(api) },
    )

    internal val actions: BotHarnessesActions = object : BotHarnessesActions {
        private val controller get() = sidecar.controller

        override fun retry() = controller?.retry() ?: Unit
        override fun loadOlder() = controller?.loadOlder() ?: Unit
        override fun loadNewer() = controller?.loadNewer() ?: Unit
        override fun setAtNewest(atNewest: Boolean) = controller?.setAtNewest(atNewest) ?: Unit
        override fun search(filter: String, text: String) = controller?.search(filter, text) ?: Unit
        override fun reviewKey() = controller?.reviewKey() ?: Unit
        override fun decideKey(review: Long, agreed: Boolean) = controller?.decideKey(review, agreed) ?: Unit
    }
}
