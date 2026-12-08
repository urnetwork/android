package com.bringyour.network.ui.connect

import com.bringyour.network.ui.shared.models.ConnectDisplayState
import com.bringyour.network.ui.shared.models.ConnectStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the connect screen shows: connecting while a start waits on its
 * balance, any surface's (the app's one StartConnect); else the newest
 * queued command's own first status, until the queue has run it
 * (ConnectCommands); else the status the sdk reports. So a tap shows its
 * state at once, a report from before it cannot flip the view back, and the
 * screen shows the tile's or a shortcut's wait as its own. The status line
 * draws the sdk's display state the same way: a wait or a queued connect
 * reads connecting, a queued disconnect disconnected, as the sdk's own first
 * state for them does. Main thread only.
 */
internal class ConnectStatusDisplay {
    private val status = MutableStateFlow(ConnectStatus.DISCONNECTED)

    /** What the connect screen shows. */
    val displayStatus: StateFlow<ConnectStatus> = status

    private val display = MutableStateFlow(ConnectDisplayState.DISCONNECTED)

    /** What the status line says of the connection: the sdk's display state, held as above. */
    val displayState: StateFlow<ConnectDisplayState> = display

    private var reportedStatus = ConnectStatus.DISCONNECTED
    private var sdkDisplayState = ConnectDisplayState.DISCONNECTED
    // the newest queued command's own first status, until the queue has run it
    private var pendingStatus: ConnectStatus? = null
    private var startWaiting = false

    /** The sdk's status. */
    fun reported(status: ConnectStatus) {
        reportedStatus = status
        publish()
    }

    /** The sdk's display state (ConnectViewController.getSnapshot()). */
    fun reportedDisplayState(state: ConnectDisplayState) {
        sdkDisplayState = state
        publish()
    }

    /**
     * The status of the newest connect command still queued: the sdk
     * controller's own first status for it (DESTINATION_SET for a connect,
     * DISCONNECTED for a disconnect), or null once the queue has run them all.
     */
    fun commandPending(status: ConnectStatus?) {
        pendingStatus = status
        publish()
    }

    /** Whether a start waits on its balance, on any surface. */
    fun startWaiting(waiting: Boolean) {
        startWaiting = waiting
        publish()
    }

    private fun publish() {
        val next = if (startWaiting) ConnectStatus.DESTINATION_SET else pendingStatus ?: reportedStatus
        if (status.value != next) {
            status.value = next
        }
        val nextDisplay = when {
            startWaiting -> ConnectDisplayState.CONNECTING
            pendingStatus == ConnectStatus.DISCONNECTED -> ConnectDisplayState.DISCONNECTED
            pendingStatus != null -> ConnectDisplayState.CONNECTING
            else -> sdkDisplayState
        }
        if (display.value != nextDisplay) {
            display.value = nextDisplay
        }
    }
}
