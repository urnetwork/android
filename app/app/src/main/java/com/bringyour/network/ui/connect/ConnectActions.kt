package com.bringyour.network.ui.connect

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.stats.NetworkPeersListOff
import com.bringyour.network.ShownPlan
import com.bringyour.network.ui.components.ShownPlanName
import com.bringyour.network.ui.components.PlanAccountNameLine
import com.bringyour.sdk.Sdk
import com.bringyour.network.ui.navigateToUpgrade
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.outOfBalanceKindText
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.UsageBar
import com.bringyour.network.ui.components.dataInfoShowsFreeRefresh
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.device_clock.DeviceClockNotice
import com.bringyour.network.ui.components.rememberFreeRefreshCountdown
import com.bringyour.network.ui.navigateToUpgradeForBalanceBlock
import com.bringyour.network.ui.shared.models.ConnectStatus
import com.bringyour.network.ui.shared.viewmodels.Plan
import com.bringyour.network.ui.stats.BlockActionsViewModel
import com.bringyour.network.ui.stats.BlockerViewModel
import com.bringyour.network.ui.stats.ConnectStatsSections
import com.bringyour.network.ui.stats.IpFamilyPoint
import com.bringyour.network.ui.stats.DnsSettingsViewModel
import com.bringyour.network.ui.stats.ThroughputViewModel
import com.bringyour.network.ui.stats.dnsPresetName
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.RedIcon
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.SheetCardBackground
import com.bringyour.network.ui.upgrade.PLAN_CHECKOUT_RIDES_TUNNEL
import com.bringyour.network.ui.upgrade.ProOutOfDataActions
import kotlin.math.roundToInt

@Composable
internal fun ConnectActions(
    navController: NavController,
    selectedLocation: SelectedLocationUi?,
    peerCount: Int,
    peerListOff: Boolean,
    providerDiscoverable: Boolean,
    deviceName: String,
    selectedPeerName: String?,
    // the selected location's current provider count (selectedProviderCount)
    selectedProviderCount: Int,
    presentSelectProvider: (Boolean) -> Unit,
    // the selected location as a favorite, null when it cannot be one, and
    // its star's add or remove (OpenProviderListButton)
    selectedFavorite: Boolean? = null,
    toggleSelectedFavorite: () -> Unit = {},
    getLocationColor: (String) -> Color,
    minHeight: Dp,
    currentPlan: Plan,
    // the plan card's sdk plan: Loading or Unreachable until the server
    // answers, never Free (support inbox 4074); retryPlan reads it again
    shownPlan: ShownPlan = if (currentPlan == Plan.Supporter) ShownPlan.Pro else ShownPlan.Free,
    retryPlan: () -> Unit = {},
    // the account the plan card's plan is on (PlanAccountNameLine); empty shows none
    planAccountName: String = "",
    connect: () -> Unit,
    disconnect: () -> Unit,
    reconnectTunnel: () -> Unit,
    connectStatus: ConnectStatus,
    isPollingSubscriptionBalance: Boolean,
    displayReconnectTunnel: Boolean,
    // the strict Private DNS provider host to warn about, or null for no notice
    // (see privateDnsStrictNoticeHost). Shown only while connected in strict mode.
    privateDnsStrictHost: String?,
    insufficientBalance: Boolean,
    // whether a tunnel is running, for what the alert says about the traffic, and
    // a paying account refused at a data limit (DataLimitGate)
    tunnelStarted: Boolean,
    dataLimitReached: Boolean,
    // reserved (Pending) or used up, from the last account balance, and the
    // reserved amount it names
    outOfBalanceKind: OutOfBalanceKind,
    reservedBytes: Long,
    // a connect insufficient balance blocked, waiting to be retried by itself;
    // cancelBalanceRecovery is the refused start's Cancel
    balanceRecovery: BalanceRecoveryState,
    cancelBalanceRecovery: () -> Unit,
    // opens the "About your data" sheet, from Why? under the out-of-balance
    // notice; the connect screen keeps the sheet, so a fold keeps it open
    showDataInfo: () -> Unit,
    usedBytes: Long,
    availableBytes: Long,
    pendingBytes: Long,
    meanReliabilityWeight: Double,
    totalReferrals: Long,
    dailyByteCount: Long,
    fixedIpSize: Boolean,
    toggleFixedIpSize: () -> Unit,
    selectedWindowType: WindowType,
    setSelectedWindowType: (WindowType) -> Unit,
    allowDirect: Boolean,
    toggleAllowDirect: () -> Unit,
    postQuantumEncryption: Boolean,
    togglePostQuantumEncryption: () -> Unit,
    throughputViewModel: ThroughputViewModel,
    blockActionsViewModel: BlockActionsViewModel,
    dnsSettingsViewModel: DnsSettingsViewModel,
    blockerViewModel: BlockerViewModel,
    // the window's providers with their state and IP version, for the
    // family status row under the transport bar
    ipFamilyPoints: List<IpFamilyPoint>,
    // opens the referral flow from the usage bar referral row
    onReferralClick: () -> Unit,
    // the selected location's name while the sdk says it has no post-quantum
    // exits right now, and its Turn off post-quantum
    // (PostQuantumUnavailableNotice)
    postQuantumUnavailableLocationName: String? = null,
    turnOffPostQuantum: () -> Unit = {},
    // false in the statistics pane beside the connect pane (the pane
    // arrangements, AdaptiveLayout.kt): the connect pane shows the connect
    // buttons and their notices, and the drawer is always open, so there is
    // no fold to mark
    showActions: Boolean = true,
    // follows the location row, where the location dialog of the pane
    // arrangements opens
    locationRowModifier: Modifier = Modifier,
    // Reports the local integer Y offset of the fold marker placed right after
    // the connect button, measured from the top of ConnectActions — the top of
    // the sheet content. The sheet scaffold sizes the collapsed peek to this
    // point without feeding the sheet's root position back into its own layout.
    onFoldMarkerPositioned: (Int) -> Unit = {},
    // spacing between the connect button and the peers line, supplied by the
    // sheet scaffold so it always exceeds the collapsed peek's overhang past
    // the fold marker (the peers line must stay below the fold)
    belowFoldGap: Dp = 24.dp,
    // the lines under the plan card's plan (PaymentPastDueNotice)
    planNotices: @Composable () -> Unit = {},
    // reads the account balance again: a data code redeemed from the data
    // limit notice (ProOutOfDataActions) lifts the refusal
    refreshBalance: () -> Unit = {},
    // the Pro-ending banner's Renew for a card or App Store window (DataPlanAlertNotices)
    openManageSubscription: (() -> Unit)? = null,
) {

    // The card's content padding. The fold marker below measures its
    // position in the card's content area, which excludes this padding, so the
    // card's top padding is added back to anchor the reported fold offset at
    // the top of the sheet content. The card is the first child of
    // ConnectActions with nothing above it, so no other height contributes.
    val cardPadding = 16.dp
    val cardPaddingPx = with(LocalDensity.current) { cardPadding.roundToPx() }

    Column(
        modifier = Modifier
            .defaultMinSize(minHeight = minHeight)
            .fillMaxWidth()
    ) {


        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    SheetCardBackground,
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(
                    start = cardPadding,
                    top = cardPadding,
                    end = cardPadding,
                    // the last option switch's 48 dp touch target fills the rest
                    bottom = 2.dp,
                )
        ) {

            // The above-the-fold block — the location row and the connect/
            // disconnect button. A zero-height fold marker is placed right after
            // it (below) so the collapsed drawer peek can be sized to show
            // exactly this and nothing below it (iOS parity). Everything after
            // the marker (the peers line, the connection-type selector, the
            // toggles) stays inside the same card but falls below the fold when
            // collapsed.
            val actionButtons = connectActionButtons(
                insufficientBalance = insufficientBalance,
                currentPlan = currentPlan,
                isPollingSubscriptionBalance = isPollingSubscriptionBalance,
                connectStatus = connectStatus,
                displayReconnectTunnel = displayReconnectTunnel,
            )

            Column(
                modifier = Modifier.fillMaxWidth()
            ) {

                OpenProviderListButton(
                    selectedLocation = selectedLocation,
                    selectedPeerName = selectedPeerName,
                    providerCount = selectedProviderCount,
                    getLocationColor = getLocationColor,
                    onClick = { presentSelectProvider(true) },
                    modifier = locationRowModifier,
                    favorite = selectedFavorite,
                    toggleFavorite = toggleSelectedFavorite,
                )

                if (showActions) {
                    Spacer(modifier = Modifier.height(8.dp))

                    ConnectActionButtonRow(
                        actionButtons = actionButtons,
                        navController = navController,
                        connect = connect,
                        disconnect = disconnect,
                        reconnectTunnel = reconnectTunnel,
                    )
                }
            }

            if (showActions) {
                // in-app alert, above the fold so it shows in the collapsed peek
                ConnectActionNotices(
                    actionButtons = actionButtons,
                    tunnelStarted = tunnelStarted,
                    dataLimitReached = dataLimitReached,
                    outOfBalanceKind = outOfBalanceKind,
                    reservedBytes = reservedBytes,
                    balanceRecovery = balanceRecovery,
                    cancelBalanceRecovery = cancelBalanceRecovery,
                    privateDnsStrictHost = privateDnsStrictHost,
                    privateDnsPresetName = dnsSettingsViewModel.selectedPresetName?.let { dnsPresetName(it) },
                    showDataInfo = showDataInfo,
                    refreshBalance = refreshBalance,
                    disconnect = disconnect,
                )

                // the selected location has no post-quantum exits right now:
                // another location or post-quantum off, above the fold with the
                // other alerts
                PostQuantumUnavailableNotice(
                    locationName = postQuantumUnavailableLocationName,
                    connectStatus = connectStatus,
                    pickAnotherLocation = { presentSelectProvider(true) },
                    turnOffPostQuantum = turnOffPostQuantum,
                )

                // connected, the window status says the device clock is wrong:
                // how far, and to set the date and time automatically (sdk
                // device_clock.go); a tap opens the system date and time settings
                DeviceClockNotice(connected = connectStatus == ConnectStatus.CONNECTED)

                // the network's client limit holds the device off: what to
                // do, above the fold with the other alerts
                ClientLimitNotice(navController = navController)
                // the network's proxies use Pro features it does not have,
                // under the client limit's when both show
                ProFeaturesNotice(navController = navController)
                // the account's sign-in ended while this device stays signed
                // in: no sign-out, no disconnect, only this until it is closed
                AccountSignInNotice()
                // little of today's free data left, or a year of Pro that
                // will not renew ending soon (DataPlanAlerts)
                DataPlanAlertNotices(navController = navController, openManageSubscription = openManageSubscription)

                // the fold marker: a zero-height anchor at the bottom of the
                // location + connect block. positionInParent is relative to the
                // card's content area (inside its padding), so the card's top
                // padding is added to yield the fold's offset from the top of the
                // sheet content. Still local geometry only: translating the sheet
                // cannot retrigger layout.
                Spacer(
                    modifier = Modifier.onGloballyPositioned {
                        onFoldMarkerPositioned(cardPaddingPx + it.positionInParent().y.roundToInt())
                    }
                )

                // Everything from here down falls below the collapsed fold: the
                // scaffold-supplied gap clears the peek's overhang past the fold
                // marker, so the peers line lands off-screen when collapsed and
                // only appears once the drawer is opened (iOS parity).
                Spacer(modifier = Modifier.height(belowFoldGap))
            } else {
                Spacer(modifier = Modifier.height(16.dp))
            }

            /**
             * Network peers status line: a small dot (brand green when peers are online,
             * amber at zero) + "{n} peers", always shown. Tapping opens the location
             * chooser, which lists these peers at its top. Mirrors the iOS drawer.
             */
            NetworkPeersStatusLine(
                peerCount = peerCount,
                listOff = peerListOff,
                onManageDevices = { navController.navigate(Route.ManageDevices) },
                onClick = { presentSelectProvider(true) }
            )

            Spacer(modifier = Modifier.height(6.dp))

            DeviceDiscoverableLine(
                providerDiscoverable = providerDiscoverable,
                deviceName = deviceName,
            )

            Spacer(modifier = Modifier.height(16.dp))

            ConnectOptions(
                fixedIpSize = fixedIpSize,
                toggleFixedIpSize = toggleFixedIpSize,
                selectedWindowType = selectedWindowType,
                setSelectedWindowType = setSelectedWindowType,
                allowDirect = allowDirect,
                toggleAllowDirect = toggleAllowDirect,
                postQuantumEncryption = postQuantumEncryption,
                togglePostQuantumEncryption = togglePostQuantumEncryption,
                advanced = {
                    AdvancedSettingsRow(
                        navController = navController,
                        isPro = currentPlan == Plan.Supporter,
                    )
                },
            )

        }

        Spacer(modifier = Modifier.height(16.dp))

        /**
         * Statistics and dns sections
         */
        ConnectStatsSections(
            navController = navController,
            throughputViewModel = throughputViewModel,
            blockActionsViewModel = blockActionsViewModel,
            dnsSettingsViewModel = dnsSettingsViewModel,
            blockerViewModel = blockerViewModel,
            ipFamilyPoints = ipFamilyPoints,
        )

        Spacer(modifier = Modifier.height(16.dp))

        ConnectPlanCard(
            navController = navController,
            currentPlan = currentPlan,
            shownPlan = shownPlan,
            retryPlan = retryPlan,
            planAccountName = planAccountName,
            isPollingSubscriptionBalance = isPollingSubscriptionBalance,
            usedBytes = usedBytes,
            availableBytes = availableBytes,
            pendingBytes = pendingBytes,
            meanReliabilityWeight = meanReliabilityWeight,
            totalReferrals = totalReferrals,
            dailyByteCount = dailyByteCount,
            onReferralClick = onReferralClick,
            planNotices = planNotices,
        )
    }
}

/**
 * Connect, Disconnect, or what replaces them: Upgrade when out of balance,
 * Retry beside Disconnect after a failed connect, and Reconnect for a lost
 * tunnel. The drawer shows it under the location row; the pane arrangements
 * show it at the foot of the connect pane.
 */
@Composable
internal fun ConnectActionButtonRow(
    actionButtons: ConnectActionButtons,
    navController: NavController,
    connect: () -> Unit,
    disconnect: () -> Unit,
    reconnectTunnel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(48.dp)
    ) {

        val disconnectButton: @Composable (Modifier) -> Unit = { buttonModifier ->
            URButton(
                onClick = disconnect,
                style = ButtonStyle.OUTLINE,
                modifier = buttonModifier.testTag("acceptance.disconnect")
            ) { buttonTextStyle ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {

                    Text(
                        stringResource(id = R.string.disconnect),
                        style = buttonTextStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                }
            }
        }

        if (actionButtons.upgrade) {
            // out of balance: upgrade replaces connect, but a requested
            // connection always keeps its way out
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                URButton(
                    onClick = {
                        navController.navigateToUpgradeForBalanceBlock()
                    },
                    style = ButtonStyle.OUTLINE,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("acceptance.insufficient_balance_upgrade")
                ) { buttonTextStyle ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        // parity P17: names its action, never "Insufficient balance".
                        // Only a plan that is not Pro gets this button
                        // (insufficientBalanceGate); Pro at its limit keeps
                        // Connect/Disconnect, and its D3 actions name themselves
                        // in the data limit notice (ProOutOfDataActions)
                        Text(
                            stringResource(id = R.string.get_pro),
                            style = buttonTextStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }

                if (actionButtons.disconnect) {
                    disconnectButton(Modifier.weight(1f))
                }
            }
        } else {

            if (actionButtons.connect) {
                URButton(
                    onClick = connect,
                    modifier = Modifier.testTag("acceptance.connect")
                ) { buttonTextStyle ->
                    Text(
                        stringResource(id = R.string.connect),
                        style = buttonTextStyle,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            if (actionButtons.retry) {
                // the connect failed: retry connects to the selected
                // location again, and disconnect stays the way out
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    URButton(
                        onClick = connect,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("acceptance.connect_retry")
                    ) { buttonTextStyle ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                stringResource(id = R.string.retry),
                                style = buttonTextStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }

                    disconnectButton(Modifier.weight(1f))
                }
            } else if (actionButtons.disconnect) {
                disconnectButton(Modifier)
            }

            if (actionButtons.reconnect) {
                URButton(
                    onClick = {
    //                    application?.startVpnService()
                        reconnectTunnel()
                    },
                    style = ButtonStyle.OUTLINE
                ) { buttonTextStyle ->
                    Text(
                        stringResource(id = R.string.reconnect),
                        style = buttonTextStyle,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

/**
 * The notices that go with the connect buttons: when the free data
 * refreshes (with Why?), why the balance ran out, a held or retried connect,
 * and the strict Private DNS warning.
 */
@Composable
internal fun ConnectActionNotices(
    actionButtons: ConnectActionButtons,
    tunnelStarted: Boolean,
    dataLimitReached: Boolean,
    outOfBalanceKind: OutOfBalanceKind,
    reservedBytes: Long,
    balanceRecovery: BalanceRecoveryState,
    cancelBalanceRecovery: () -> Unit,
    privateDnsStrictHost: String?,
    // the selected DNS preset's name, which strict Private DNS overrides, or
    // null when no preset is selected (DnsSettingsViewModel)
    privateDnsPresetName: String?,
    showDataInfo: () -> Unit,
    // reads the account balance again once a data code is redeemed
    refreshBalance: () -> Unit = {},
    // the user's Disconnect: Buy data disconnects first while a connection is
    // requested, so the page can load (ProOutOfDataActions)
    disconnect: () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth()) {

        val outOfBalanceNotice = outOfBalanceNotice(
            actionButtons,
            outOfBalanceKind,
            balanceRecovery,
            tunnelStarted = tunnelStarted,
            checkoutRidesTunnel = PLAN_CHECKOUT_RIDES_TUNNEL,
        )

        if (outOfBalanceNotice.refresh) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.insufficient_balance_refreshes_in, rememberFreeRefreshCountdown()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    stringResource(id = R.string.data_info_why),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Pink,
                    modifier = Modifier
                        .clickable(role = Role.Button) { showDataInfo() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("acceptance.insufficient_balance_why")
                )
            }
        }

        // reserved data comes back as connections close (no time promised);
        // used up waits for the refresh or an upgrade
        val outOfBalanceKindText = outOfBalanceKindText(outOfBalanceNotice.kind, reservedBytes)
        if (outOfBalanceKindText != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                outOfBalanceKindText,
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .testTag("acceptance.insufficient_balance_kind")
            )
        }

        refusedTrafficTextId(dataLimit = false, traffic = outOfBalanceNotice.traffic)?.let { line ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(id = line),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .testTag("acceptance.insufficient_balance_notice")
            )
        }

        // this flavor's checkout goes through the tunnel, so paying has to wait for
        // the Disconnect above, which nothing presses for the user. A kill switch
        // that is on keeps the VPN service up after it (vpnServiceRequired), so the
        // line names that too
        if (outOfBalanceNotice.disconnectFirst) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(id = R.string.insufficient_balance_disconnect_first_kill_switch),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .testTag("acceptance.insufficient_balance_disconnect_first")
            )
        }

        // a paying account refused at a data limit: a data pack or a data
        // code (ProOutOfDataActions, owner D3), and the Disconnect beside
        // this stays the way out
        if (dataLimitReached) {
            refusedTrafficTextId(
                dataLimit = true,
                traffic = refusedTraffic(
                    connectRequested = actionButtons.disconnect || actionButtons.reconnect,
                    tunnelStarted = tunnelStarted,
                ),
            )?.let { line ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(id = line),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .testTag("acceptance.data_limit_notice")
                )
            }
            ProOutOfDataActions(
                refreshBalance = refreshBalance,
                // running or connecting: the Disconnect shows whenever a connection is requested
                connectionRequested = actionButtons.disconnect,
                disconnect = disconnect,
            )
        }

        if (outOfBalanceNotice.willReconnect) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.insufficient_balance_will_reconnect),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .testTag("acceptance.insufficient_balance_will_reconnect")
                )
                if (outOfBalanceNotice.cancel) {
                    Text(
                        stringResource(id = R.string.cancel),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Pink,
                        modifier = Modifier
                            .clickable(role = Role.Button) { cancelBalanceRecovery() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("acceptance.insufficient_balance_cancel_reconnect")
                    )
                }
            }
        }

        // Strict Private DNS breaks name resolution while connected: Android
        // sends DoT straight to the user's provider instead of through the
        // tunnel. Android has no public Private DNS settings intent, so the
        // button opens the wireless settings screen.
        if (privateDnsStrictHost != null) {
            val context = LocalContext.current
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(id = R.string.private_dns_strict_notice, privateDnsStrictHost),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .testTag("acceptance.private_dns_strict_notice")
            )
            // the DNS preset the user picked does not apply either (connect
            // ADBLOCK3RD F2)
            if (privateDnsPresetName != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    stringResource(id = R.string.dns_private_dns_overrides_preset, privateDnsPresetName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                )
            }
            TextButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            ) {
                Text(
                    stringResource(id = R.string.private_dns_open_settings),
                    color = Pink
                )
            }
        }
    }
}

/**
 * Second line under the peers count: whether this device is itself
 * discoverable/connectable as a peer (providing to same-network peers).
 */
@Composable
internal fun DeviceDiscoverableLine(
    providerDiscoverable: Boolean,
    deviceName: String,
) {
    Text(
        when {
            providerDiscoverable && deviceName.isNotEmpty() ->
                stringResource(id = R.string.device_discoverable_as, deviceName)
            providerDiscoverable ->
                stringResource(id = R.string.device_discoverable)
            else ->
                stringResource(id = R.string.device_not_discoverable)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
    )
}

/**
 * The connection options: the window type, Fixed IP, strong anonymization
 * and post quantum encryption, then [advanced]: the Advanced row
 * (AdvancedSettingsRow) under them.
 */
@Composable
internal fun ConnectOptions(
    fixedIpSize: Boolean,
    toggleFixedIpSize: () -> Unit,
    selectedWindowType: WindowType,
    setSelectedWindowType: (WindowType) -> Unit,
    allowDirect: Boolean,
    toggleAllowDirect: () -> Unit,
    postQuantumEncryption: Boolean,
    togglePostQuantumEncryption: () -> Unit,
    advanced: @Composable () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth()) {

        /**
         * Window Type Segmented Button
         */
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth()
        ) {
            WindowType.entries.forEachIndexed { index, windowType ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = WindowType.entries.size
                    ),
                    onClick = {
                        setSelectedWindowType(windowType)
                    },
                    selected = selectedWindowType == windowType,
                    label = {
                        WindowTypeButtonText(windowType)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    // the switch's touch target adds 6 dp of its own
                    .padding(end = 6.dp)
            ) {
                Text(
                    stringResource(id = R.string.fixed_ip),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                // a Fixed IP window keeps its one exit for the session
                // (connect stickyExit): no hourly rotation, no spare
                Text(
                    stringResource(id = R.string.fixed_ip_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }

            /**
             * Fixed IP Switch
             */

            // on in every mode Fixed IP applies in, as the sdk says (Auto, Web
            // and Streaming; owner 2026-12-08: "Allow it in Auto")
            URSwitch(
                checked = fixedIpSize,
                toggle = {
                    toggleFixedIpSize()
                },
                enabled = Sdk.canUseFixedIp(selectedWindowType.sdkWindowType)
            )
        }

        // the next switch's 48 dp touch target fills the rest
        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(id = R.string.strong_anonymization),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )

            /**
             * Allow direct
             * When "Strong Anonymization" is true, "allowDirect" is false and vice versa
             */

            URSwitch(
                checked = !allowDirect,
                toggle = {
                    toggleAllowDirect()
                },
            )
        }

        // no spacer: the two switches' 48 dp touch targets space these rows

        Row(
            modifier = Modifier
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(id = R.string.post_quantum_encryption),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )

            /**
             * Post quantum encryption
             * Opportunistic e2e: providers without support fall back to
             * plaintext at this layer
             */

            URSwitch(
                checked = postQuantumEncryption,
                toggle = {
                    togglePostQuantumEncryption()
                },
            )
        }

        advanced()
    }
}

/**
 * The plan card at the end of the drawer: the plan, Get Pro, the lines under
 * the plan ([planNotices]: the payment failed notice), and the usage bar.
 */
@Composable
internal fun ConnectPlanCard(
    navController: NavController,
    currentPlan: Plan,
    // the sdk's plan (support inbox 4074): Loading or Unreachable until the
    // server answers, never Free; retryPlan reads the balance again
    shownPlan: ShownPlan = if (currentPlan == Plan.Supporter) ShownPlan.Pro else ShownPlan.Free,
    retryPlan: () -> Unit = {},
    // the account the plan is on, under it (PlanAccountNameLine); empty shows none
    planAccountName: String = "",
    isPollingSubscriptionBalance: Boolean,
    usedBytes: Long,
    availableBytes: Long,
    pendingBytes: Long,
    meanReliabilityWeight: Double,
    totalReferrals: Long,
    dailyByteCount: Long,
    onReferralClick: () -> Unit,
    // the lines under the plan (PaymentPastDueNotice)
    planNotices: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                SheetCardBackground,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(16.dp)
    ) {


        // member area
        Column {
            Text(
                stringResource(id = R.string.plan),
                style = TextStyle(
                    color = TextMuted
                )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {

                if (isPollingSubscriptionBalance) {

                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {

                        CircularProgressIndicator(
                            modifier = Modifier
                                .width(24.dp)
                                .height(24.dp),
                            color = TextMuted,
                            trackColor = FaintMark,
                            strokeWidth = 2.dp
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(stringResource(id = R.string.checking_payment),
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextMuted
                        )

                    }

                } else {

                    // before the server answers, a spinner or the read's retry,
                    // never Free
                    ShownPlanName(shownPlan = shownPlan, retryPlan = retryPlan)
                }

                if (shownPlan.sellsPro) {

                    TextButton(onClick = {
                        // the same upgrade flow Account's "Change" opens; this used to
                        // launch the onboarding funnel instead of the plan picker
                        navController.navigateToUpgrade(Sdk.PaywallEntryPointGetPro)
                    }) {
                        Text(
                            stringResource(id = R.string.get_pro),
                            style = TextStyle(
                                color = Pink
                            )
                        )
                    }

                }
            }

            // which account the plan is on (support inbox 6546)
            PlanAccountNameLine(name = planAccountName)

            planNotices()
        }

        Spacer(modifier = Modifier.height(12.dp))

        UsageBar(
            usedBytes = usedBytes,
            pendingBytes = pendingBytes,
            availableBytes = availableBytes,
            meanReliabilityWeight = meanReliabilityWeight,
            totalReferrals = totalReferrals,
            dailyByteCount = dailyByteCount,
            onReferralClick = onReferralClick,
            // the free plan's refresh, once the server said Free
            showFreeRefresh = shownPlan == ShownPlan.Free && dataInfoShowsFreeRefresh(currentPlan),
            // the plan above shows its own Try again for a failed read
            retryFigures = retryPlan.takeIf { shownPlan != ShownPlan.Unreachable },
        )

    }
}

/**
 * Shortens [label] to "abcd…1234" when it is the client id [clientId]
 * (the first four and last four characters). Other labels are returned as is.
 */
internal fun shortClientIdLabel(label: String, clientId: String?): String {
    if (clientId.isNullOrEmpty() || !label.trim().equals(clientId, ignoreCase = true)) {
        return label
    }
    val id = label.trim()
    return if (id.length <= 12) id else "${id.take(4)}…${id.takeLast(4)}"
}

@Composable
fun OpenProviderListButton(
    selectedLocation: SelectedLocationUi?,
    selectedPeerName: String?,
    providerCount: Int,
    getLocationColor: (String) -> Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // the location as a favorite: the star's state, or null to show no star
    // (a location that cannot be one); the star adds or removes it
    favorite: Boolean? = null,
    toggleFavorite: () -> Unit = {},
) {

    val text = when {
        // a selected network peer: show its live device name (the same label as the peer list)
        selectedPeerName != null -> selectedPeerName
        selectedLocation == null || selectedLocation.bestAvailable ->
            stringResource(id = R.string.best_available_provider)
        // the location list's name for it: a country in the app's language
        else -> selectedLocation.displayName()
    }.let { label ->
        // a client id label (a direct client connection, or a peer without a device name)
        // is shortened to "abcd…1234" so it does not crowd the Change button
        shortClientIdLabel(label, selectedLocation?.clientId)
    }

    val iconTint = if (selectedLocation == null || selectedLocation.bestAvailable) {
        RedIcon
    } else {

        val key =
            if (selectedLocation.countryCode.isNullOrEmpty()) selectedLocation.id
            else selectedLocation.countryCode

        getLocationColor(key)
    }

    Row(
        modifier = modifier
            .padding(vertical = 4.dp)
            .fillMaxWidth()
            .focusRing(shape = RoundedCornerShape(8.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable {
                onClick()
            },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {

        Row(
            // take only the remaining width so the Change button is never squeezed
            modifier = Modifier.weight(1f, fill = false),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Icon(
                painter = painterResource(id = R.drawable.main_nav_globe),
                contentDescription = stringResource(id = R.string.select_location_provider_content_description),
                tint = iconTint,
                modifier = Modifier.size(36.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column() {

                Text(
                    text,
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (selectedLocation != null) {

                    if (providerCount > 0) {
                        Text(
                            pluralStringResource(
                                id = R.plurals.provider_count,
                                count = providerCount,
                                providerCount,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    }

                    // todo - show warning if unstable

                }

            }
            Spacer(modifier = Modifier.width(4.dp))

        }

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            // a favorite is a place, a collection or an exit to come back
            // to: favoriting the exit a connection stays on keeps it
            if (favorite != null) {
                IconButton(onClick = toggleFavorite) {
                    Icon(
                        if (favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = stringResource(
                            id = if (favorite) R.string.remove_from_favorites else R.string.add_to_favorites
                        ),
                        tint = if (favorite) Pink else TextMuted,
                    )
                }
            }

            // the row's own click does the same, so the keyboard stops on the
            // row once rather than twice
            TextButton(
                onClick = onClick,
                modifier = Modifier.focusProperties { canFocus = false },
            ) {
                Text(
                    stringResource(id = R.string.change),
                    color = Pink
                )
            }
        }
    }
}

@Composable
fun NetworkPeersStatusLine(
    peerCount: Int,
    onClick: () -> Unit,
    // the network has more devices than the live list carries: never "0 peers" then
    listOff: Boolean,
    onManageDevices: () -> Unit,
    // centered under the connect status in the stacked arrangement
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
) {
    if (listOff) {
        NetworkPeersListOff(onManageDevices, horizontalArrangement = horizontalArrangement)
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick),
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically,
    ) {

        // status dot: brand green when peers are online, amber when none
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(
                    color = if (peerCount > 0) Green else Amber,
                    shape = CircleShape
                )
        )

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            pluralStringResource(
                id = R.plurals.network_peer_count,
                count = peerCount,
                peerCount,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )
    }
}

@Composable
fun WindowTypeButtonText(windowType: WindowType) {
    val displayName = stringResource(
        when (windowType) {
            WindowType.AUTO -> R.string.window_type_auto
            WindowType.QUALITY -> R.string.window_type_quality
            WindowType.SPEED -> R.string.window_type_speed
        }
    )

    Text(displayName)
}
