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

    fun begin(source: BridgeScope) {
        this.source = source
        state = BridgeState.Loading
    }

    fun hide(host: BridgeState.Host, ownerChanged: Boolean = false) {
        source = null
        state = host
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
