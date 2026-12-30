package com.bringyour.network.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.MutedCoral
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.SheetCardBackground

/**
 * The connect statistics in two columns, for the stacked connect arrangement
 * at medium width (apple/DUO.md): remote and blocked traffic, local traffic
 * with the split rules, and the blocker with the dns summary. Each tile opens
 * what its full card in the drawer opens; the blocked plot, like the full
 * card's, opens nothing.
 */
@Composable
fun ConnectStatsTiles(
    navController: NavController,
    throughputViewModel: ThroughputViewModel,
    blockActionsViewModel: BlockActionsViewModel,
    dnsSettingsViewModel: DnsSettingsViewModel,
    blockerViewModel: BlockerViewModel,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TileSpacing),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(TileSpacing),
        ) {
            StatsTile(
                onClick = { navController.navigate(Route.ContractStats(provider = false)) },
                modifier = Modifier.weight(1f),
            ) {
                key(throughputViewModel.chartKey) {
                    TransferChart(
                        points = throughputViewModel.clientPoints,
                        route = ThroughputRoute.REMOTE,
                        title = stringResource(id = R.string.remote),
                        windowSeconds = throughputViewModel.windowSeconds,
                        height = TileChartHeight,
                    )
                }

                Spacer(modifier = Modifier.height(KitSpace.s))

                // the remote traffic by transport, as under the full card's plot;
                // its own tap opens the transport settings
                key(throughputViewModel.chartKey) {
                    TransportDistributionBar(
                        distribution = throughputViewModel.clientTransportDistribution,
                        onClick = {
                            navController.navigate(Route.TransportSettings(provider = false))
                        }
                    )
                }
            }

            StatsTile(
                onClick = null,
                modifier = Modifier.weight(1f),
            ) {
                key(throughputViewModel.chartKey) {
                    TransferChart(
                        points = throughputViewModel.clientPoints,
                        route = ThroughputRoute.BLOCK,
                        title = stringResource(id = R.string.blocked),
                        windowSeconds = throughputViewModel.windowSeconds,
                        byteColor = Red,
                        packetColor = MutedCoral,
                        height = TileChartHeight,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(TileSpacing),
        ) {
            StatsTile(
                onClick = { navController.navigate(Route.SplitRules) },
                modifier = Modifier.weight(1f),
            ) {
                key(throughputViewModel.chartKey) {
                    TransferChart(
                        points = throughputViewModel.clientPoints,
                        route = ThroughputRoute.LOCAL,
                        title = stringResource(id = R.string.local),
                        windowSeconds = throughputViewModel.windowSeconds,
                        height = TileChartHeight,
                    )
                }

                Spacer(modifier = Modifier.height(KitSpace.s))

                Text(
                    pluralStringResource(
                        id = R.plurals.split_rule_count,
                        count = blockActionsViewModel.splitRules.rules.size,
                        blockActionsViewModel.splitRules.rules.size,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
            }

            // two 48 dp rows to touch (Touch_Targets), the switch's and the
            // dns row's, whose own room above and below their text stands in
            // for the tile's vertical padding, so the text lines up with the
            // tiles beside it
            StatsTile(
                onClick = null,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = TilePadding),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // URnetwork's own blocker, not a dns provider under "Block
                    // ads and trackers" (BlockerTogglePanel)
                    Text(
                        stringResource(id = R.string.dns_builtin_blocker_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(modifier = Modifier.width(KitSpace.xs))

                    URSwitch(
                        checked = blockerViewModel.blockerEnabled,
                        toggle = {
                            blockerViewModel.setBlockerEnabled(!blockerViewModel.blockerEnabled)
                        }
                    )
                }

                // the custom dns card's summary, else its first row; the row
                // opens the dns settings, as the card does
                val summary = dnsSettingsViewModel.selection?.let {
                    dnsKeyText(it.summaryKey, dnsPresetName(it.name))
                }
                val dohEnabled = dnsSettingsViewModel.settings?.dohEnabled
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(KitShape.small)
                        .clickable { navController.navigate(Route.DnsSettings) }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        summary ?: stringResource(id = R.string.dns_over_https),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )

                    if (summary == null && dohEnabled != null) {
                        Text(
                            stringResource(id = if (dohEnabled) R.string.on else R.string.off),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (dohEnabled) Green else TextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsTile(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(TilePadding),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(KitShape.group)
            .background(SheetCardBackground)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

private val TilePadding = 12.dp

private val TileSpacing = 8.dp

/** The tiles' plots, shorter than the full cards' 128dp. */
private val TileChartHeight = 72.dp
