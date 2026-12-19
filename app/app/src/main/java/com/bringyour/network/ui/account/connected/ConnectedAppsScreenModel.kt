package com.bringyour.network.ui.account.connected

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState

internal fun interface ConnectedAppsScope {
    fun current(): Boolean
}

/** Main-thread publication of worker results, tied to the scope that admitted the read. */
internal class ConnectedAppsScreenModel(
    initialHost: SidecarHostState,
    private val unavailable: () -> ConnectedAppsState.Host,
) {
    var state: ConnectedAppsState by mutableStateOf(ConnectedAppsState.Host(initialHost))
        private set
    var scrollVersion by mutableStateOf(0L)
        private set

    private var source: ConnectedAppsScope? = null
    val changes = ConnectedAppsChanges({ state }, { source?.current() == true })

    fun replace(source: ConnectedAppsScope?, state: ConnectedAppsState) {
        changes.reset()
        this.source = source
        this.state = state
    }

    fun resetScroll() {
        scrollVersion += 1
    }

    fun publish(source: ConnectedAppsScope, read: ConnectedAppsState): Boolean {
        if (this.source !== source) return false
        if (!runCatching { source.current() }.getOrDefault(false)) {
            resetScroll()
            replace(null, unavailable())
            return false
        }
        state = read
        changes.observe()
        return when (read) {
            is ConnectedAppsState.Host, ConnectedAppsState.WrongNetwork -> false
            else -> true
        }
    }

    fun release(source: ConnectedAppsScope) {
        if (this.source === source) {
            this.source = null
            changes.reset()
        }
    }
}
