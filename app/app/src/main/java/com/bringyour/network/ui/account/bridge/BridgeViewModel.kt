package com.bringyour.network.ui.account.bridge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitHolder
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.SidecarBridgeSignInViewController
import com.bringyour.sdk.SidecarPublishNameViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Where a person is in the Bridge. Endpoints are one device's or everyone's, as the controller has them. */
internal enum class BridgePlace { Devices, Endpoints, Entry, SignIn, Files, Names }

/**
 * The Bridge (BR1 to BR5): its sdk controllers and where the person is. What
 * is listed, what may be done with it and every change are the controllers'
 * (sdk, sidecar_bridge_view_controller.go).
 */
@HiltViewModel
internal class BridgeViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    val hostState = host.state

    val bridge = sidecarPage(
        host, access, { sidecar, api -> sidecar.openBridgeViewController(api) }, ::bridgeController, isLoading = { it.read.isLoading },
    )

    /** Whether the network's devices connect straight to each other: one switch under them, by a controller of its own. */
    val directLinks = sidecarPage(
        host, access, { sidecar, api -> sidecar.openDirectLinksViewController(api) }, ::directLinksController, isLoading = { it.read.isLoading },
    )

    fun setDirectLinks(on: Boolean) {
        directLinks.controller?.setOn(on)
    }

    /** The sign-in of the public name that is open (BR5), closed as its place is left. */
    var signIn: SidecarPage<*, SidecarBridgeSignInViewController, BridgeSignInUi>? by mutableStateOf(null)
        private set

    /** The public names of one computer's ports, for as long as their place is open: they are read over a link to it. */
    var names: SidecarPage<*, SidecarPublishNameViewController, PublishNamesUi>? by mutableStateOf(null)
        private set

    /** The port that the person came to publish, null for none. */
    var namesPort: Long? = null
        private set

    /** The places under the one shown, which is the last. */
    var places by mutableStateOf(listOf(BridgePlace.Devices))
        private set

    // the New enclave forms already opened, by the controller that asked for them: a return to the page opens none again
    private var formsOpened: Pair<KitHolder<*, *>?, Long> = null to 0

    /** Whether [count] asks for the form of a new enclave (T3) that this page hasn't opened yet. */
    fun takesForm(count: Long): Boolean {
        val holder = bridge.holder
        val opened = if (formsOpened.first === holder) formsOpened.second else 0
        if (holder == null || count <= opened) return false
        formsOpened = holder to count
        return true
    }

    // the controller that holds what the places after the first show
    private var placesHolder: KitHolder<*, *>? = null

    /** Goes back to the devices where the controller that opened after a background doesn't hold what was open. */
    fun bridgeOpened() {
        // the file links have a controller of their own
        if (places.last() == BridgePlace.Files) return
        if (1 < places.size && bridge.holder != null && bridge.holder !== placesHolder) leaveTo(1)
    }

    fun openDevice(deviceId: String) {
        openEndpoints { bridge.controller?.openDevice(deviceId) }
        devicePage.open(deviceId)
    }

    fun openEveryone() = openEndpoints { bridge.controller?.openEndpoints("") }

    private val devicePage = BridgeDevicePage()

    /** Goes back to the devices once the one whose page is open is gone, as an enclave that was deleted. */
    fun endpointsRead(open: Boolean, deviceKey: String) {
        if (devicePage.isGone(open, deviceKey)) leaveTo(1)
    }

    /** The links to files of this device. */
    fun openFiles() {
        leaveTo(1)
        places = listOf(BridgePlace.Devices, BridgePlace.Files)
    }

    private fun openEndpoints(open: () -> Unit) {
        leaveTo(1)
        open()
        placesHolder = bridge.holder
        places = listOf(BridgePlace.Devices, BridgePlace.Endpoints)
    }

    fun openEntry(key: String) {
        bridge.controller?.openEntry(key)
        places = places.takeWhile { it != BridgePlace.Entry } + BridgePlace.Entry
    }

    fun openSignIn(entry: BridgeEntryUi) {
        signIn?.close()
        signIn = sidecarPage(
            viewModelScope,
            host,
            access,
            { sidecar, api -> sidecar.openBridgeSignInViewController(api, entry.name, entry.port) },
            ::bridgeSignInController,
            isLoading = { it.read.isLoading },
        )
        places = places.takeWhile { it != BridgePlace.SignIn } + BridgePlace.SignIn
    }

    /** The public names of the ports of [deviceId], and to publish [port]. */
    fun openNames(deviceId: String, port: Long?) {
        names?.close()
        namesPort = port
        names = sidecarPage(
            viewModelScope,
            host,
            access,
            { sidecar, api -> sidecar.openPublishNameViewController(api, deviceId) },
            ::publishNamesController,
            isLoading = { it.read.isLoading },
        )
        places = places.takeWhile { it != BridgePlace.Names } + BridgePlace.Names
    }

    /** Whether there was a place to go back to. */
    fun back(): Boolean {
        if (places.size == 1) return false
        leaveTo(places.size - 1)
        return true
    }

    private fun leaveTo(count: Int) {
        places.drop(count).asReversed().forEach { place ->
            when (place) {
                BridgePlace.SignIn -> {
                    signIn?.close()
                    signIn = null
                }
                BridgePlace.Names -> {
                    names?.close()
                    names = null
                }
                BridgePlace.Entry -> bridge.controller?.closeEntry()
                BridgePlace.Endpoints -> {
                    devicePage.close()
                    bridge.controller?.closeEndpoints()
                }
                BridgePlace.Devices, BridgePlace.Files -> Unit
            }
        }
        places = places.take(count)
    }

    override fun onCleared() {
        signIn?.close()
        names?.close()
    }
}

/**
 * The device whose page the person opened. The controller closes the page by itself once the device is gone; before it
 * has shown the device, that nothing is open says nothing of it.
 */
internal class BridgeDevicePage {
    private var key = ""
    private var shown = false

    fun open(deviceKey: String) {
        key = deviceKey
        shown = false
    }

    fun close() = open("")

    /** What the controller answers next: whether its page is [open], and of which device. */
    fun isGone(open: Boolean, deviceKey: String): Boolean {
        if (key.isEmpty()) return false
        // from then on it may go by another key: a device that is found to be an enclave goes by the enclave's
        if (open && deviceKey == key) shown = true
        return shown && !open
    }
}
