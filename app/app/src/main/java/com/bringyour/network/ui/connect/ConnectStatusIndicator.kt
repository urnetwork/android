package com.bringyour.network.ui.connect

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.AnimatedEllipsis
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.models.ConnectDisplayState
import com.bringyour.network.ui.shared.models.ConnectDotTone
import com.bringyour.network.ui.shared.models.ConnectStatus
import com.bringyour.network.ui.shared.viewmodels.Plan
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.StatusBlue
import com.bringyour.network.ui.theme.StatusGreen
import com.bringyour.network.ui.theme.StatusYellow
import com.bringyour.network.ui.theme.StatusRed
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.sdk.ContractStatus
import androidx.compose.ui.graphics.ColorFilter

/**
 * Whether the status line tells of the providers, and not one of this app's
 * own notices: the provider details open from it, and the sdk's Optimize line
 * under it (OptimizeLineHost) belongs to it.
 */
internal fun connectStatusTellsOfProviders(
    displayState: ConnectDisplayState,
    contractStatus: ContractStatus?,
    currentPlan: Plan,
    displayReconnectTunnel: Boolean,
    processing: Boolean,
    dataLimitReached: Boolean,
    postQuantumUnavailable: Boolean,
): Boolean {
    val providerStatus = displayState == ConnectDisplayState.CONNECTED ||
            displayState == ConnectDisplayState.CONNECTING ||
            displayState == ConnectDisplayState.FINDING_PROVIDERS ||
            displayState == ConnectDisplayState.DEGRADED
    return providerStatus &&
            !postQuantumUnavailable &&
            !displayReconnectTunnel &&
            !processing &&
            !dataLimitReached &&
            !(contractStatus?.insufficientBalance == true && currentPlan != Plan.Supporter)
}

@Composable
fun ConnectStatusIndicator(
    networkName: String?,
    guestMode: Boolean,
    // the controller's status, for the post-quantum notice's own rule
    status: ConnectStatus,
    // what the line says of the connection: the sdk's display state (owner,
    // 2026-12-08: "Extras for all apps"), drawn here with this app's words
    displayState: ConnectDisplayState,
    windowCurrentSize: Int,
    displayReconnectTunnel: Boolean,
    contractStatus: ContractStatus?,
    currentPlan: Plan,
    // the sdk's processing notice (Sdk.connectStatusNoticeFor): a purchase is
    // being confirmed, and every app's line says so
    processing: Boolean,
    // the sdk's tone for the dot (Sdk.connectDotToneFor)
    dotTone: ConnectDotTone,
    // when set, the provider status label opens the provider locations detail:
    // "Connected to N providers" and "Connecting to providers" alike (the detail
    // shows whatever providers are known so far while connecting)
    onShowProviderLocations: (() -> Unit)? = null,
    // a paying account refused at a data limit (DataLimitGate)
    dataLimitReached: Boolean = false,
    // the selected location's name while the sdk says it has no post-quantum
    // exits right now: the line says so in place of connecting, with no
    // ellipsis, since nothing connects until the user picks another location
    // or turns post-quantum off (PostQuantumUnavailableNotice)
    postQuantumUnavailableLocationName: String? = null,
    // the sdk's TunnelStartBackoff.failing (MainApplication.tunnelKeepsStopping):
    // the tunnel stopped as it started several times in a row, and the app
    // starts it again less often; the lost-tunnel line says so, and the
    // Reconnect beside it starts it now
    tunnelKeepsStopping: Boolean = false,
) {

    val postQuantumUnavailable = postQuantumUnavailableLocationName?.takeIf {
        postQuantumUnavailableShows(status)
    }

    val text = when {
        processing -> stringResource(id = R.string.processing_subscription_balance)
        dataLimitReached -> stringResource(id = R.string.data_limit_reached)
        // parity P17: the out-of-data title, never "Insufficient balance"
        contractStatus?.insufficientBalance == true && currentPlan != Plan.Supporter -> stringResource(id = R.string.out_of_data_free_title)
        displayReconnectTunnel -> stringResource(
            id = if (tunnelKeepsStopping) R.string.vpn_tunnel_keeps_stopping else R.string.reconnect_tunnel_status_indicator,
        )
        postQuantumUnavailable != null -> stringResource(id = R.string.post_quantum_no_exits, postQuantumUnavailable)
        // the sdk holds connected for a few seconds after the window drops
        // below its minimum, when no provider may be active for the count
        displayState == ConnectDisplayState.CONNECTED && windowCurrentSize == 0 ->
            stringResource(id = R.string.connected)
        displayState == ConnectDisplayState.CONNECTED -> pluralStringResource(
            id = R.plurals.connected_provider_count,
            count = windowCurrentSize,
            windowCurrentSize,
        )
        // providers are active and the window is short of its minimum
        displayState == ConnectDisplayState.FINDING_PROVIDERS ->
            stringResource(id = R.string.conn_finding_providers)
        // it was connected, and the sdk's hold has run out; the sdk reconnects by itself
        displayState == ConnectDisplayState.DEGRADED -> stringResource(id = R.string.conn_degraded)
        displayState == ConnectDisplayState.CONNECTING ->
            stringResource(id = R.string.connecting_status_indicator)
        // no provider could be reached; the drawer offers Retry
        displayState == ConnectDisplayState.FAILED -> stringResource(id = R.string.conn_failed)
        displayState == ConnectDisplayState.DISCONNECTED -> when {
            guestMode -> stringResource(id = R.string.ready_to_connect)
            networkName != null -> stringResource(id = R.string.network_name_ready_to_connect, networkName)
            else -> stringResource(id = R.string.ready_to_connect)
        }
        else -> ""
    }

    // this app's dot for each of the sdk's tones
    val toneIndicatorId = when (dotTone) {
        ConnectDotTone.CONNECTED -> R.drawable.circle_indicator_green
        ConnectDotTone.CONNECTING -> R.drawable.circle_indicator_yellow
        ConnectDotTone.FAILURE -> R.drawable.circle_indicator_red
        ConnectDotTone.IDLE -> R.drawable.circle_indicator_blue
    }
    val indicatorId = when {
        // the processing line, in its tone, over everything
        processing -> toneIndicatorId
        displayReconnectTunnel || dataLimitReached || (contractStatus?.insufficientBalance == true && currentPlan != Plan.Supporter) -> R.drawable.circle_indicator_yellow
        postQuantumUnavailable != null -> R.drawable.circle_indicator_red
        else -> toneIndicatorId
    }

    // the device tests read the connected and disconnected states from this.
    // While the sdk's no post-quantum exits notice shows, the dot is not read
    // as connecting or a failed connect: the line beside it names the state
    val indicatorDescription = if (postQuantumUnavailable != null && !displayReconnectTunnel) {
        null
    } else {
        stringResource(
            id = if (displayReconnectTunnel) R.string.reconnect else when (displayState) {
                ConnectDisplayState.CONNECTED -> R.string.connected
                ConnectDisplayState.CONNECTING -> R.string.connecting_status_indicator
                ConnectDisplayState.FINDING_PROVIDERS -> R.string.conn_finding_providers
                ConnectDisplayState.DEGRADED -> R.string.conn_degraded
                ConnectDisplayState.FAILED -> R.string.conn_failed
                ConnectDisplayState.DISCONNECTED -> R.string.disconnected
            }
        )
    }

    // the provider status is the affordance: tapping it opens the per-provider
    // locations detail, while connecting, finding providers or degraded as
    // well as once connected. Any other status text is not interactive.
    val showProviderLocations = onShowProviderLocations?.takeIf {
        connectStatusTellsOfProviders(
            displayState = displayState,
            contractStatus = contractStatus,
            currentPlan = currentPlan,
            displayReconnectTunnel = displayReconnectTunnel,
            processing = processing,
            dataLimitReached = dataLimitReached,
            postQuantumUnavailable = postQuantumUnavailable != null,
        )
    }

    AnimatedVisibility(
        visible = text.isNotEmpty(),
        enter = fadeIn(),
        exit = fadeOut()
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("acceptance.connect.status")
                .then(
                    if (showProviderLocations != null) {
                        Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { showProviderLocations() }
                    } else {
                        Modifier
                    }
                ),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {

            Image(
                painter = painterResource(id = indicatorId),
                contentDescription = indicatorDescription,
                // the theme's color for the state: the drawable's own in the
                // dark theme, a deeper one on the light theme's page
                colorFilter = ColorFilter.tint(
                    when (indicatorId) {
                        R.drawable.circle_indicator_yellow -> StatusYellow
                        R.drawable.circle_indicator_red -> StatusRed
                        R.drawable.circle_indicator_green -> StatusGreen
                        else -> StatusBlue
                    }
                ),
            )

            Spacer(modifier = Modifier.width(KitSpace.s))

            Text(text)

            if (displayState == ConnectDisplayState.CONNECTING && postQuantumUnavailable == null) {
                AnimatedEllipsis()
            }

            // the caret says the provider count opens the provider details
            if (showProviderLocations != null) {
                Spacer(modifier = Modifier.width(KitSpace.xs))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextFaint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Preview
@Composable
fun ConnectStatusIndicatorDisconnected() {
    URNetworkTheme {
        ConnectStatusIndicator(
            status = ConnectStatus.DISCONNECTED,
            displayState = ConnectDisplayState.DISCONNECTED,
            windowCurrentSize = 0,
            networkName = "my_network",
            guestMode = false,
            displayReconnectTunnel = false,
            contractStatus = null,
            currentPlan = Plan.Basic,
            processing = false,
            dotTone = ConnectDotTone.IDLE
        )
    }
}

@Preview
@Composable
fun ConnectStatusIndicatorConnecting() {
    URNetworkTheme {
        ConnectStatusIndicator(
            status = ConnectStatus.CONNECTING,
            displayState = ConnectDisplayState.CONNECTING,
            windowCurrentSize = 12,
            networkName = "my_network",
            guestMode = false,
            displayReconnectTunnel = false,
            contractStatus = null,
            currentPlan = Plan.Basic,
            processing = false,
            dotTone = ConnectDotTone.CONNECTING
        )
    }
}

@Preview
@Composable
fun ConnectStatusIndicatorConnected() {
    URNetworkTheme {
        ConnectStatusIndicator(
            status = ConnectStatus.CONNECTED,
            displayState = ConnectDisplayState.CONNECTED,
            windowCurrentSize = 32,
            networkName = "my_network",
            guestMode = false,
            displayReconnectTunnel = false,
            contractStatus = null,
            currentPlan = Plan.Basic,
            processing = false,
            dotTone = ConnectDotTone.CONNECTED
        )
    }
}

@Preview
@Composable
fun ConnectStatusIndicatorConnectFailed() {
    URNetworkTheme {
        ConnectStatusIndicator(
            status = ConnectStatus.CONNECT_FAILED,
            displayState = ConnectDisplayState.FAILED,
            windowCurrentSize = 0,
            networkName = "my_network",
            guestMode = false,
            displayReconnectTunnel = false,
            contractStatus = null,
            currentPlan = Plan.Basic,
            processing = false,
            dotTone = ConnectDotTone.FAILURE
        )
    }
}

@Preview
@Composable
fun ConnectStatusIndicatorGuestMode() {
    URNetworkTheme {
        ConnectStatusIndicator(
            status = ConnectStatus.DISCONNECTED,
            displayState = ConnectDisplayState.DISCONNECTED,
            windowCurrentSize = 32,
            networkName = "guest1244567",
            guestMode = true,
            displayReconnectTunnel = false,
            contractStatus = null,
            currentPlan = Plan.Basic,
            processing = false,
            dotTone = ConnectDotTone.IDLE
        )
    }
}

@Preview
@Composable
fun ConnectStatusIndicatorReconnectTunnel() {
    URNetworkTheme {
        ConnectStatusIndicator(
            status = ConnectStatus.CONNECTED,
            displayState = ConnectDisplayState.CONNECTED,
            windowCurrentSize = 32,
            networkName = "guest1244567",
            guestMode = false,
            displayReconnectTunnel = true,
            contractStatus = null,
            currentPlan = Plan.Basic,
            processing = false,
            dotTone = ConnectDotTone.CONNECTED
        )
    }
}

@Preview
@Composable
fun ConnectStatusIndicatorPollingSubscriptionBalance() {
    URNetworkTheme {
        ConnectStatusIndicator(
            status = ConnectStatus.CONNECTED,
            displayState = ConnectDisplayState.CONNECTED,
            windowCurrentSize = 32,
            networkName = "guest1244567",
            guestMode = false,
            displayReconnectTunnel = true,
            contractStatus = null,
            currentPlan = Plan.Basic,
            processing = true,
            dotTone = ConnectDotTone.CONNECTING
        )
    }
}
