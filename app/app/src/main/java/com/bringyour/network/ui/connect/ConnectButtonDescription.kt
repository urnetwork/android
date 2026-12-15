package com.bringyour.network.ui.connect

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ConnectStatus

/**
 * The connect button's name for screen readers in each state, as a string
 * resource, or null while its visible "Tap to connect" names it. Otherwise
 * the button draws only icons, a globe or the provider grid, so without a
 * name it read as an unlabeled button, once connected for one.
 *
 * The order follows what the button shows: the balance states replace
 * everything, the sdk's no post-quantum exits notice and a failed connect
 * replace the grid, and the reconnect warning sits over the grid while
 * connecting or connected.
 *
 * `postQuantumUnavailable` is the notice as the connect screen shows it
 * (postQuantumUnavailableShows): the button is named for the notice's line,
 * R.string.post_quantum_no_exits, which takes the location's name, not for
 * connecting or a failed connect.
 */
@StringRes
fun connectButtonDescriptionId(
    status: ConnectStatus,
    insufficientBalance: Boolean,
    isPollingSubscriptionBalance: Boolean,
    displayReconnectTunnel: Boolean,
    dataLimitReached: Boolean = false,
    postQuantumUnavailable: Boolean = false,
): Int? = when {
    insufficientBalance && isPollingSubscriptionBalance -> R.string.processing_subscription_balance
    dataLimitReached -> R.string.data_limit_reached
    // parity P17: the out-of-data title, never "Insufficient balance"
    insufficientBalance -> R.string.out_of_data_free_title
    postQuantumUnavailable -> R.string.post_quantum_no_exits
    status == ConnectStatus.CONNECT_FAILED -> R.string.conn_failed
    displayReconnectTunnel -> R.string.reconnect_tunnel_status_indicator
    status == ConnectStatus.CONNECTING || status == ConnectStatus.DESTINATION_SET -> R.string.connecting_status_indicator
    status == ConnectStatus.CONNECTED -> R.string.connected
    else -> null
}
