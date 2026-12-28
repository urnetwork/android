package com.bringyour.network.ui.bot.git

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** What Git and sign-ins lets the person do. Each is the person's own act; none is an agent's. */
internal interface GitActions {
    fun refresh() = Unit

    /** Saves the name for commits, and with [makesAddress] makes the suggested address in Burner. */
    fun setPerson(name: String, email: String, makesAddress: Boolean) = Unit

    /** Makes a key here, in the place of [replacesKey] or, for "", as a further one. */
    fun makeKey(replacesKey: String, name: String) = Unit

    /** Takes a key the person has. Both arrays are cleared before this returns. */
    fun bringKey(replacesKey: String, name: String, privateKey: ByteArray, passphrase: ByteArray) {
        privateKey.fill(0)
        passphrase.fill(0)
    }

    fun removeKey(key: String) = Unit
    fun addHost(host: String) = Unit
    fun addRepository(address: String) = Unit
    fun setRepositoryKey(name: String, key: String) = Unit

    /** Lets agents on the person's cloud computers use it too, or not any more. */
    fun setRepositoryCloudComputers(name: String, allowed: Boolean) = Unit
    fun removeHost(name: String) = Unit
    fun removeRepository(name: String) = Unit
    fun allowOwnConnection(hostName: String) = Unit
    fun confirmHost(fingerprint: String) = Unit
    fun chooseKey(key: String) = Unit
    fun cancelAsk() = Unit
    fun dismissNotice() = Unit
}

/** Git and sign-ins: the sdk's controller, for the person signed in. */
@HiltViewModel
class GitViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {

    // why the page has no controller, where it has none
    internal val host: StateFlow<SidecarHostState> = host.state

    internal val page = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: GitUi -> ui.read.isLoading },
        adapt = ::SdkGitController,
        open = { sidecar, api -> sidecar.openGitViewController(api) },
    )

    internal val actions: GitActions = object : GitActions {
        private val controller get() = page.controller

        override fun refresh() = controller?.refresh() ?: Unit
        override fun setPerson(name: String, email: String, makesAddress: Boolean) =
            controller?.setPerson(name, email, makesAddress) ?: Unit

        override fun makeKey(replacesKey: String, name: String) = controller?.makeKey(replacesKey, name) ?: Unit
        override fun bringKey(replacesKey: String, name: String, privateKey: ByteArray, passphrase: ByteArray) {
            try {
                controller?.bringKey(replacesKey, name, privateKey, passphrase)
            } finally {
                // the binding may have handed the sdk a copy
                privateKey.fill(0)
                passphrase.fill(0)
            }
        }

        override fun removeKey(key: String) = controller?.removeKey(key) ?: Unit
        override fun addHost(host: String) = controller?.addHost(host) ?: Unit
        // with no key named, the sdk takes the one there is and asks where there are several
        override fun addRepository(address: String) = controller?.addRepository(address, "") ?: Unit
        override fun setRepositoryKey(name: String, key: String) = controller?.setRepositoryKey(name, key) ?: Unit
        override fun setRepositoryCloudComputers(name: String, allowed: Boolean) = controller?.setRepositoryCloudComputers(name, allowed) ?: Unit
        override fun removeHost(name: String) = controller?.removeHost(name) ?: Unit
        override fun removeRepository(name: String) = controller?.removeRepository(name) ?: Unit
        override fun allowOwnConnection(hostName: String) = controller?.allowOwnConnection(hostName) ?: Unit
        override fun confirmHost(fingerprint: String) = controller?.confirmHost(fingerprint) ?: Unit
        override fun chooseKey(key: String) = controller?.chooseKey(key) ?: Unit
        override fun cancelAsk() = controller?.cancelAsk() ?: Unit
        override fun dismissNotice() = controller?.dismissNotice() ?: Unit
    }
}
