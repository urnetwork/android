package com.bringyour.network.ui.bot.kept

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** What Unsaved work lets the person do. Nothing else deletes a folder or pushes from one. */
internal interface KeptActions {
    fun refresh() = Unit

    /** Deletes a folder with everything in it, after the question that says what that is. */
    fun deleteFolder(key: String) = Unit

    /** Asks the host what a push would change. It sends nothing. */
    fun reviewPush(key: String, directory: String) = Unit
    fun sendPush(digest: String) = Unit
    fun closePush() = Unit
    fun dismissNotice() = Unit
}

@HiltViewModel
class KeptViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {

    internal val host: StateFlow<SidecarHostState> = host.state

    internal val page = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: KeptUi -> ui.read.isLoading },
        adapt = ::SdkKeptController,
        open = { sidecar, api -> sidecar.openKeptViewController(api) },
    )

    internal val actions: KeptActions = object : KeptActions {
        private val controller get() = page.controller

        override fun refresh() = controller?.refresh() ?: Unit
        override fun deleteFolder(key: String) = controller?.deleteFolder(key) ?: Unit
        override fun reviewPush(key: String, directory: String) = controller?.reviewPush(key, directory) ?: Unit
        override fun sendPush(digest: String) = controller?.sendPush(digest) ?: Unit
        override fun closePush() = controller?.closePush() ?: Unit
        override fun dismissNotice() = controller?.dismissNotice() ?: Unit
    }
}
