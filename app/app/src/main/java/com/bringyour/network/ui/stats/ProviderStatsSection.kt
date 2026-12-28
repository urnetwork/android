package com.bringyour.network.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.ProvideModeRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.models.ProvideControlMode
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.MutedCoral
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.utils.formatByteCountCompact

/**
 * Provider statistics: local and blocked traffic relayed for remote
 * clients, how often the network offered this device to clients, and the data
 * SN25 counted in its newest settled epoch. Tap to open the provider contract
 * details.
 */
@Composable
fun ProviderStatsSection(
    navController: NavController,
    throughputViewModel: ThroughputViewModel = hiltViewModel(),
    providerStatusViewModel: ProviderStatusViewModel = hiltViewModel(),
) {

    // the provider status polls under the same gate as the provider plots,
    // and only while this screen is visible
    LaunchedEffect(throughputViewModel.providerStatsEnabled) {
        providerStatusViewModel.setProvidingEnabled(throughputViewModel.providerStatsEnabled)
    }
    LifecycleStartEffect(providerStatusViewModel) {
        providerStatusViewModel.setVisible(true)
        onStopOrDispose {
            providerStatusViewModel.setVisible(false)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = throughputViewModel.providerStatsEnabled) {
                navController.navigate(Route.ContractStats(provider = true))
            }
    ) {

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(id = R.string.provider_statistics),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
            if (throughputViewModel.providerStatsEnabled) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextFaint,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(KitSpace.s))

        // the current provide mode, rendered like the settings picker; tapping
        // the row opens settings to change it. The child tap wins over the
        // section's tap.
        ProvideModeRow(
            mode = throughputViewModel.provideControlMode,
            dotColor = throughputViewModel.provideIndicatorColor,
            ringColor = throughputViewModel.provideIndicatorRingColor,
            onClick = { navController.navigate(Route.Settings) }
        )

        // why an enabled provider may get no traffic: this device's own state
        // first, then the server's reason. "Change" opens the same settings
        // as the provide mode row; it never changes the mode itself
        if (throughputViewModel.provideControlMode != ProvideControlMode.NEVER) {
            val providerStatus = providerStatusViewModel.status
            providerStatusLine(
                idleReason = throughputViewModel.providerIdleReason,
                serverReason = providerStatus.reason,
                serverReasonText = providerStatus.reasonText,
            )?.let { line ->
                ProviderStatusLineRow(
                    line = line,
                    onChange = { navController.navigate(Route.Settings) }
                )
            }
        }

        // the newest settled SN25 epoch: this device's data, then the
        // network's unpaid data. Nothing before the server has read an epoch
        ProviderProvided(status = providerStatusViewModel.status)

        Spacer(modifier = Modifier.height(KitSpace.s))

        if (throughputViewModel.providerStatsEnabled) {

            key(throughputViewModel.chartKey) {
                TransferChart(
                    points = throughputViewModel.providerPoints,
                    route = ThroughputRoute.LOCAL,
                    title = stringResource(id = R.string.local),
                    windowSeconds = throughputViewModel.windowSeconds,
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.m))

            /**
             * The relayed traffic of the window by the transport this
             * device used to carry it, under the provider plot. Tap to
             * open the provider transport settings. The child tap wins over
             * the section's tap.
             */
            key(throughputViewModel.chartKey) {
                TransportDistributionBar(
                    distribution = throughputViewModel.providerTransportDistribution,
                    onClick = {
                        navController.navigate(Route.TransportSettings(provider = true))
                    }
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.m))

            key(throughputViewModel.chartKey) {
                TransferChart(
                    points = throughputViewModel.providerPoints,
                    route = ThroughputRoute.BLOCK,
                    title = stringResource(id = R.string.blocked),
                    windowSeconds = throughputViewModel.windowSeconds,
                    byteColor = Red,
                    packetColor = MutedCoral,
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.m))

            ProviderDemandChart(
                status = providerStatusViewModel.status,
                onRetry = providerStatusViewModel::refresh,
            )

        } else {

            Text(
                stringResource(id = R.string.providing_disabled),
                style = MaterialTheme.typography.bodyMedium,
                color = TextFaint,
                modifier = Modifier.padding(bottom = KitSpace.s)
            )

        }

    }
}

/**
 * The data SN25 counted in its newest settled epoch: this device's, with a
 * line when it went unpaid for want of a payout wallet, and the network's
 * unpaid data provided, which is data, never money owed. Each shows only once
 * the server has read an epoch for it.
 */
@Composable
private fun ProviderProvided(status: ProviderStatusUi) {
    if (0L < status.providedEpoch) {
        Text(
            stringResource(
                id = R.string.provided_in_epoch,
                status.providedEpoch,
                formatByteCountCompact(status.providedByteCount)
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.padding(top = KitSpace.xs)
        )
        if (status.providedUnpaid) {
            Text(
                stringResource(id = R.string.provided_not_paid_no_wallet),
                style = MaterialTheme.typography.bodySmall,
                color = Amber
            )
        }
    }

    if (0L < status.unpaidEpoch) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = KitSpace.s, bottom = KitSpace.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(id = R.string.unpaid_data_provided),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(KitSpace.m))

            Text(
                formatByteCountCompact(status.unpaidByteCount),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        }
        Text(
            stringResource(id = R.string.unpaid_data_provided_help, status.unpaidEpoch),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
    }
}
