package com.bringyour.network.ui.account.bridge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState

internal data class BridgeNetwork(val name: String, val block: String)

internal data class BridgeOverview(val network: BridgeNetwork?, val devices: List<BridgeDevice>)

internal sealed interface BridgeState {
    data class Host(val state: SidecarHostState, val retryable: Boolean = false) : BridgeState
    data object Loading : BridgeState
    data object Failed : BridgeState
    data class Loaded(val overview: BridgeOverview, val reloadFailed: Boolean = false) : BridgeState
}

internal fun interface BridgeScope {
    fun current(): Boolean
}

/** Applies a worker result only to the visible owner that started the read. */
internal class BridgeScreenModel(initialHost: SidecarHostState, private val inactive: () -> BridgeState.Host) {
    var state: BridgeState by mutableStateOf(BridgeState.Host(initialHost))
        private set
    var scrollVersion by mutableStateOf(0L)
        private set

    private var source: BridgeScope? = null
    var place by mutableStateOf<BridgePlace>(BridgePlace.Devices)
        private set

    fun navigate(next: BridgePlace) {
        val live = source ?: return
        if (!accepts(live)) return
        val overview = (state as? BridgeState.Loaded)?.overview ?: return
        if (next is BridgePlace.Device && overview.devices.none { it.sidecar == next.id }) return
        if (next is BridgePlace.Blocked && (next.from != place || !displays(next.target) || overview.blocked(next.target) == null)) return
        place = next
    }

    fun back(): Boolean {
        if (place == BridgePlace.Devices) return false
        place = (place as? BridgePlace.Blocked)?.from ?: BridgePlace.Devices
        return true
    }

    fun offersSignIn(source: BridgeScope, target: BridgeTarget): Boolean {
        if (!accepts(source) || !displays(target)) return false
        val loaded = state as? BridgeState.Loaded ?: return false
        return !loaded.reloadFailed && loaded.overview.signInTarget(target)
    }

    fun endpoint(source: BridgeScope, target: BridgeTarget, action: BridgeEndpointAction): String? {
        if (!accepts(source)) return null
        if (!displays(target)) return null
        val loaded = state as? BridgeState.Loaded ?: return null
        if (loaded.reloadFailed) return null
        return loaded.overview.endpoint(target, action)
    }

    private fun displays(target: BridgeTarget): Boolean = when (val visible = place) {
        is BridgePlace.Device -> visible.id == target.deviceId
        is BridgePlace.Endpoints -> (!visible.blockedOnly || target.entry.badge == "blocked") &&
            (visible.kind == null || target.entry.kind == visible.kind)
        BridgePlace.Devices, is BridgePlace.Blocked -> false
    }

    fun begin(source: BridgeScope) {
        this.source = source
        state = BridgeState.Loading
    }

    fun hide(host: BridgeState.Host, ownerChanged: Boolean = false) {
        source = null
        state = host
        place = BridgePlace.Devices
        if (ownerChanged) scrollVersion += 1
    }

    /** A null answer is a failed reload. Keep any usable snapshot from the same owner. */
    fun publish(source: BridgeScope, overview: BridgeOverview?): Boolean {
        if (!accepts(source)) return false
        val previous = state as? BridgeState.Loaded
        state = when {
            overview != null -> BridgeState.Loaded(overview)
            previous != null -> previous.copy(reloadFailed = true)
            else -> BridgeState.Failed
        }
        val device = place as? BridgePlace.Device
        if (overview != null && device != null && overview.devices.none { it.sidecar == device.id }) place = BridgePlace.Devices
        val blocked = place as? BridgePlace.Blocked
        if (overview != null && blocked != null && overview.blocked(blocked.target) == null) place = BridgePlace.Devices
        return true
    }

    fun unavailable(source: BridgeScope) {
        if (this.source === source) hide(inactive())
    }

    private fun accepts(source: BridgeScope): Boolean {
        if (this.source !== source) return false
        if (source.current()) return true
        unavailable(source)
        return false
    }
}
