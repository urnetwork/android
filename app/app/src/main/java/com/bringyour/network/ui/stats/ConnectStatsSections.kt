package com.bringyour.network.ui.stats

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.core.graphics.drawable.toBitmap
import androidx.navigation.NavController
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.MutedCoral
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.SheetCardBackground
import com.bringyour.network.ui.theme.themedDataColor
import com.bringyour.sdk.Sdk

/**
 * The statistics sections in the connect sheet: client statistics,
 * local statistics, and custom dns
 */
@Composable
fun ConnectStatsSections(
    navController: NavController,
    throughputViewModel: ThroughputViewModel,
    blockActionsViewModel: BlockActionsViewModel,
    dnsSettingsViewModel: DnsSettingsViewModel,
    blockerViewModel: BlockerViewModel,
    // the window's providers with their state and IP version, for the
    // family status row under the transport bar
    ipFamilyPoints: List<IpFamilyPoint> = listOf(),
    // the device's extender network, for the panel under the status row
    extenderStatusViewModel: ExtenderStatusViewModel = hiltViewModel(),
) {

    /**
     * Client statistics: remote and blocked traffic.
     * Tap to open the client contract details (not on the blocked plot).
     */
    StatsCard(
        title = stringResource(id = R.string.client_statistics),
        onClick = {
            navController.navigate(Route.ContractStats(provider = false))
        }
    ) {

        key(throughputViewModel.chartKey) {
            TransferChart(
                points = throughputViewModel.clientPoints,
                route = ThroughputRoute.REMOTE,
                title = stringResource(id = R.string.remote),
                windowSeconds = throughputViewModel.windowSeconds,
            )
        }

        Spacer(modifier = Modifier.height(KitSpace.m))

        /**
         * The remote traffic of the window by transport, full width under
         * the remote plot. Tap to open the transport settings. The child tap
         * wins over the card's tap.
         */
        key(throughputViewModel.chartKey) {
            TransportDistributionBar(
                distribution = throughputViewModel.clientTransportDistribution,
                onClick = {
                    navController.navigate(Route.TransportSettings(provider = false))
                }
            )
        }

        Spacer(modifier = Modifier.height(KitSpace.m))

        /**
         * The window's providers by the IP version they carry: Dualstack,
         * IPv4 and IPv6 columns, each with its connected and connecting
         * counts, under the transports. Tapping it does nothing.
         */
        IpFamilyStatusRow(
            points = ipFamilyPoints,
            modifier = Modifier.blocksCardTap(),
        )

        Spacer(modifier = Modifier.height(KitSpace.m))

        /**
         * The extenders carrying this client right now, the usable reserve
         * behind them and the gossip network's state, under the families,
         * with the always use extenders switch. Always shown, as on the other
         * platforms: with no extender found it reads 0 of 0 and a
         * disconnected gossip network, and the switch is there to turn on
         * (owner, 2026-12-04). Tapping the rows does nothing.
         */
        ExtenderPanel(
            panel = extenderStatusViewModel.panel,
            alwaysUseExtenders = extenderStatusViewModel.alwaysUseExtenders,
            setAlwaysUseExtenders = extenderStatusViewModel.setAlwaysUseExtenders,
            modifier = Modifier.blocksCardTap(),
        )

        Spacer(modifier = Modifier.height(KitSpace.m))

        /**
         * Tapping the blocked plot does nothing: it is not part of the
         * client contracts.
         */
        Box(modifier = Modifier.blocksCardTap()) {
            key(throughputViewModel.chartKey) {
                TransferChart(
                    points = throughputViewModel.clientPoints,
                    route = ThroughputRoute.BLOCK,
                    title = stringResource(id = R.string.blocked),
                    windowSeconds = throughputViewModel.windowSeconds,
                    byteColor = Red,
                    packetColor = MutedCoral,
                )
            }
        }

    }

    Spacer(modifier = Modifier.height(KitSpace.l))

    /**
     * App split rules: its own touch target above the local statistics.
     * Opens the app split rules. The active apps (included when any exist,
     * else excluded) show as an overlapping icon deck next to the label.
     */
    val includedAppIds = blockActionsViewModel.tunnelIncludedAppIds
    val excludedAppIds = blockActionsViewModel.tunnelExcludedAppIds
    AppSplitRulesPanel(
        includedCount = includedAppIds.size,
        excludedCount = excludedAppIds.size,
        activeAppIds = if (includedAppIds.isNotEmpty()) includedAppIds else excludedAppIds,
        onClick = {
            navController.navigate(Route.AppSplitRules)
        }
    )

    Spacer(modifier = Modifier.height(KitSpace.l))

    /**
     * Local statistics: traffic routed to the local network.
     * Tap to open the split rules.
     */
    StatsCard(
        title = stringResource(id = R.string.local_statistics),
        onClick = {
            navController.navigate(Route.SplitRules)
        }
    ) {

        key(throughputViewModel.chartKey) {
            TransferChart(
                points = throughputViewModel.clientPoints,
                route = ThroughputRoute.LOCAL,
                title = stringResource(id = R.string.local),
                windowSeconds = throughputViewModel.windowSeconds,
            )
        }

        Spacer(modifier = Modifier.height(KitSpace.m))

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

    Spacer(modifier = Modifier.height(KitSpace.l))

    /**
     * Custom dns summary. Tap to open the dns settings.
     */
    StatsCard(
        title = stringResource(id = R.string.custom_dns),
        onClick = {
            navController.navigate(Route.DnsSettings)
        }
    ) {

        // sits at the top of the card, above the status rows, when the applied
        // settings differ from the recommended ones
        DnsRecommendationPill(dnsSettingsViewModel)

        val settings = dnsSettingsViewModel.settings
        // what the settings select, from the sdk: "DNS: URnetwork", a
        // preset's name, which says what it does, Custom or Regional
        val summary = dnsSettingsViewModel.selection?.let {
            dnsKeyText(it.summaryKey, dnsPresetName(it.name))
        }

        if (settings != null) {
            if (summary != null) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(KitSpace.s))
            }
            DnsStatusRow(stringResource(id = R.string.dns_over_https), settings.dohEnabled)
            Spacer(modifier = Modifier.height(KitSpace.s))
            DnsStatusRow(stringResource(id = R.string.unencrypted_dns), settings.unencryptedDnsEnabled)
            Spacer(modifier = Modifier.height(KitSpace.s))
            DnsStatusRow(stringResource(id = R.string.local_dns), settings.localDnsEnabled)
            Spacer(modifier = Modifier.height(KitSpace.s))
            DnsStatusRow(stringResource(id = FastDnsOnConnectToggle.labelRes), settings.fastDnsOnConnectEnabled)
        } else if (!dnsSettingsViewModel.reported) {
            // the device has not reported its resolver settings yet: the
            // summary and the four status rows as placeholders in their exact
            // layout, so the card and the connect drawer measure their final
            // height at first open (mmm/DESIGNSTYLE.md "Placeholders, not
            // pop-in"). A device that reports no settings resolves to the
            // unavailable line below.
            SkeletonGroup {
                SkeletonText(
                    stringResource(id = R.string.dns_summary_default),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(KitSpace.s))
                DnsStatusRow(stringResource(id = R.string.dns_over_https), false, placeholder = true)
                Spacer(modifier = Modifier.height(KitSpace.s))
                DnsStatusRow(stringResource(id = R.string.unencrypted_dns), false, placeholder = true)
                Spacer(modifier = Modifier.height(KitSpace.s))
                DnsStatusRow(stringResource(id = R.string.local_dns), false, placeholder = true)
                Spacer(modifier = Modifier.height(KitSpace.s))
                DnsStatusRow(stringResource(id = FastDnsOnConnectToggle.labelRes), false, placeholder = true)
            }
        } else {
            Text(
                stringResource(id = R.string.dns_settings_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = TextFaint
            )
        }

    }

    Spacer(modifier = Modifier.height(KitSpace.l))

    /**
     * Ad and tracker blocker toggle. The device applies it immediately and
     * persists it to local settings.
     */
    BlockerTogglePanel(
        enabled = blockerViewModel.blockerEnabled,
        toggle = {
            blockerViewModel.setBlockerEnabled(!blockerViewModel.blockerEnabled)
        }
    )
}

/**
 * The ad and tracker blocker toggle, as its own panel under the custom dns
 * summary and on the dns screen. It is named as URnetwork's own, so it is not
 * taken for the dns providers under "Block ads and trackers" (connect
 * ADBLOCK3RD F1): it works beside any dns choice and checks each name first.
 */
@Composable
fun BlockerTogglePanel(
    enabled: Boolean,
    toggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                SheetCardBackground,
                shape = KitShape.group
            )
            // the switch's 48 dp touch target fills the rest of the height
            .padding(horizontal = KitSpace.l, vertical = KitSpace.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = KitSpace.s)
        ) {
            Text(
                stringResource(id = R.string.dns_builtin_blocker_label),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
            Text(
                stringResource(id = R.string.dns_builtin_blocker_note),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }

        Spacer(modifier = Modifier.width(KitSpace.m))

        URSwitch(
            checked = enabled,
            toggle = toggle
        )
    }
}

/**
 * "X apps excluded" or "X apps included", as its own tappable panel.
 * Inclusions take precedence. Tap to open the app split rules. The active
 * apps show as an overlapping icon deck next to the label.
 */
@Composable
fun AppSplitRulesPanel(
    includedCount: Int,
    excludedCount: Int,
    activeAppIds: List<String>,
    onClick: () -> Unit,
) {

    val text = when {
        0 < includedCount -> pluralStringResource(
            id = R.plurals.apps_included_count,
            count = includedCount,
            includedCount,
        )
        0 < excludedCount -> pluralStringResource(
            id = R.plurals.apps_excluded_count,
            count = excludedCount,
            excludedCount,
        )
        // no rules configured yet: a generic starter label rather than "0 apps excluded"
        else -> stringResource(R.string.app_split_starter)
    }

    val icons = rememberAppIcons(activeAppIds)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                SheetCardBackground,
                shape = KitShape.group
            )
            .clickable { onClick() }
            .padding(KitSpace.l),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary
        )

        Spacer(modifier = Modifier.width(KitSpace.m))

        AppIconDeck(
            icons = icons,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(KitSpace.s))

        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextFaint,
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * A horizontal row of app icons that collapses into an overlapping deck
 * (leftmost on top) when the icons are wider than the available width.
 */
@Composable
private fun AppIconDeck(
    icons: List<ImageBitmap>,
    modifier: Modifier = Modifier,
) {
    if (icons.isEmpty()) {
        Box(modifier = modifier)
        return
    }

    val iconSize = 22.dp
    val ring = 1.dp

    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val cellPx = with(density) { (iconSize + ring * 2).toPx() }
        val fullGapPx = with(density) { 4.dp.toPx() }
        val fullStepPx = cellPx + fullGapPx
        val n = icons.size

        // step between icon left edges: full spacing when they fit, else
        // overlap to fit within the available width (floored so they never
        // fully collapse)
        val stepPx = if (n <= 1 || n * fullStepPx <= maxWidthPx) {
            fullStepPx
        } else {
            ((maxWidthPx - cellPx) / (n - 1)).coerceAtLeast(cellPx * 0.4f)
        }

        // how many actually fit; the rest are dropped
        val maxVisible = if (stepPx <= 0f) {
            1
        } else {
            (((maxWidthPx - cellPx) / stepPx).toInt() + 1).coerceIn(1, n)
        }
        val visible = icons.take(maxVisible)

        Box {
            visible.forEachIndexed { index, icon ->
                Box(
                    modifier = Modifier
                        .offset { IntOffset((index * stepPx).toInt(), 0) }
                        // leftmost on top
                        .zIndex((n - index).toFloat())
                        .size(iconSize + ring * 2)
                        .background(SheetCardBackground, KitShape.small)
                        .padding(ring)
                ) {
                    Image(
                        bitmap = icon,
                        contentDescription = null,
                        modifier = Modifier
                            .size(iconSize)
                            .clip(KitShape.small)
                    )
                }
            }
        }
    }
}

/**
 * Loads the app icons for the given package names off the main thread.
 */
@Composable
private fun rememberAppIcons(packageNames: List<String>): List<ImageBitmap> {
    val context = LocalContext.current
    val key = packageNames.joinToString(",")
    val icons by produceState(initialValue = emptyList<ImageBitmap>(), key) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            packageNames.mapNotNull { packageName ->
                runCatching {
                    pm.getApplicationIcon(packageName).toBitmap(64, 64).asImageBitmap()
                }.getOrNull()
            }
        }
    }
    return icons
}

/**
 * A small pill at the top of the custom dns card and of the selection on the
 * dns settings screen, shown when the applied dns settings differ from the
 * recommended ones.
 *
 * The sdk decides it (DescribeDnsResolverSettings, connect ADBLOCK3RD F2). A
 * connected country with a known-better regional recommendation takes
 * precedence: the pill reads "unapplied recommended settings for {country}" and
 * carries that country's color dot. Otherwise, when the safe defaults are not
 * applied, it reads "the default safe settings are not applied" with no dot.
 * Never while a preset is selected, an explicit choice whose problems show as
 * its status, and nothing once the applied settings already match the best
 * recommendation.
 *
 * Kept in its own composable so it only recomposes when the dns settings change,
 * rather than with the rest of the card.
 */
@Composable
internal fun DnsRecommendationPill(
    dnsSettingsViewModel: DnsSettingsViewModel,
) {
    // no pill until the settings load
    val selection = dnsSettingsViewModel.selection ?: return

    // a regional recommendation names its country
    val countryCode = selection.pillCountryCode
    val countryName = if (countryCode.isEmpty()) {
        stringResource(id = R.string.this_region)
    } else {
        dnsSettingsViewModel.countryName(countryCode)
    }
    val message = dnsKeyText(selection.pillKey, countryName) ?: return

    Row(
        modifier = Modifier
            .padding(bottom = KitSpace.s)
            .background(
                MutedCoral.copy(alpha = 0.15f),
                shape = KitShape.full
            )
            .padding(horizontal = KitSpace.s, vertical = KitSpace.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // a regional recommendation dots the pill with the connected country color
        if (countryCode.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(
                        color = countryColor(countryCode),
                        shape = CircleShape
                    )
            )
            Spacer(modifier = Modifier.width(KitSpace.s))
        }
        Text(
            message,
            style = KitType.caption,
            color = TextPrimary
        )
    }
}

/**
 * The color associated with a country code, falling back to a muted gray when
 * the sdk has no color or the hex is unparseable.
 */
private fun countryColor(countryCode: String): Color {
    return try {
        themedDataColor(Color(android.graphics.Color.parseColor("#${Sdk.getColorHex(countryCode)}")))
    } catch (e: Throwable) {
        TextMuted
    }
}

/**
 * One dns status row: dot + label, and on / off at the end. As a placeholder
 * the same layout renders skeleton bars sized by the same texts, so the row
 * height is identical before and after the settings load.
 */
@Composable
private fun DnsStatusRow(
    label: String,
    enabled: Boolean,
    placeholder: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(
                        color = when {
                            placeholder -> MainBorderBase
                            enabled -> Green
                            else -> FaintMark.copy(alpha = 0.4f)
                        },
                        shape = CircleShape
                    )
            )
            Spacer(modifier = Modifier.width(KitSpace.s))
            if (placeholder) {
                SkeletonText(label, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
            }
        }

        if (placeholder) {
            SkeletonText(
                stringResource(id = R.string.off),
                style = MaterialTheme.typography.bodyMedium
            )
        } else {
            Text(
                stringResource(id = if (enabled) R.string.on else R.string.off),
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) Green else TextMuted
            )
        }
    }
}

@Composable
private fun StatsCard(
    title: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                SheetCardBackground,
                shape = KitShape.group
            )
            .clickable { onClick() }
            .padding(KitSpace.l)
    ) {

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                style = KitType.body.copy(color = TextMuted)
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = TextFaint,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(modifier = Modifier.height(KitSpace.s))

        content()
    }
}

/**
 * Keeps a tap on an informational panel inside a stats card from opening the
 * card's details. The panel sees the pointer before the card's clickable, like
 * the transport bar, and consumes the tap without doing anything with it.
 */
private fun Modifier.blocksCardTap(): Modifier =
    pointerInput(Unit) { detectTapGestures(onTap = {}) }
