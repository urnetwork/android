package com.bringyour.network.ui.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.SwipeToRevealRow
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.buttonTextStyle
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.navigateToUpgrade
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueLight
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.ChipBackground
import com.bringyour.network.ui.theme.InkBlack
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.ProGold
import com.bringyour.network.ui.theme.ReferralGoldInk
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.SheetCardBackground
import com.bringyour.network.ui.theme.StepperOutline
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.TextSubtle
import com.bringyour.network.ui.theme.labelOnButtonBlue
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import kotlinx.coroutines.launch

// Material's alpha for disabled content: a row whose setting is unused
private const val ADVANCED_DISABLED_ALPHA = 0.38f

/**
 * The connect drawer's Advanced row, under the provider controls
 * (ConnectOptions): "Advanced", a chip for each advanced provider setting that
 * differs from its default (the sdk's summary, in the editor's order) and a
 * chevron. A tap opens the editor (design, Drawer.dc.html).
 */
@Composable
fun AdvancedSettingsRow(
    navController: NavController,
    // Fixed IP is on: the editor offers its backup
    fixedIp: Boolean,
    isPro: Boolean,
    // where the connection draws its providers: the carrier list's
    selectedLocation: ConnectLocation?,
    viewModel: AdvancedSettingsViewModel = hiltViewModel(),
) {
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    val chipTexts = viewModel.state?.chips.orEmpty().mapNotNull { advancedChipText(it) }

    HorizontalDivider(color = MainBorderBase)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .focusRing(shape = RoundedCornerShape(8.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable { editorOpen = true }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(id = R.string.advanced),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
            if (chipTexts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    chipTexts.forEach { text -> AdvancedChip(text) }
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextFaint,
            modifier = Modifier.size(18.dp)
        )
    }

    if (editorOpen) {
        AdvancedSettingsSheet(
            viewModel = viewModel,
            navController = navController,
            fixedIp = fixedIp,
            isPro = isPro,
            selectedLocation = selectedLocation,
            onDismiss = { editorOpen = false },
        )
    }
}

/**
 * A chip's words, or null for a kind of the sdk's summary this app does not
 * know. A range of providers is "3–6 providers", and "3 providers" when the
 * fewest and the most are the same.
 */
@Composable
private fun advancedChipText(chip: AdvancedSummaryChip): String? = when (chip.kind) {
    Sdk.AdvancedSummaryKindProviders ->
        if (chip.minProviders == chip.maxProviders) {
            pluralStringResource(id = R.plurals.widget_provider_count, count = chip.minProviders, chip.minProviders)
        } else {
            stringResource(id = R.string.advanced_chip_providers, chip.minProviders, chip.maxProviders)
        }
    Sdk.AdvancedSummaryKindResidentialOnly -> stringResource(id = R.string.advanced_chip_residential_only)
    Sdk.AdvancedSummaryKindUniqueIp -> stringResource(id = R.string.advanced_unique_ip)
    Sdk.AdvancedSummaryKindCarrier -> stringResource(id = R.string.advanced_chip_carrier, chip.carrierName)
    Sdk.AdvancedSummaryKindExcludedLocations ->
        pluralStringResource(id = R.plurals.advanced_chip_excluded_locations, count = chip.count, chip.count)
    Sdk.AdvancedSummaryKindFixedIpBackup -> stringResource(id = R.string.advanced_fixed_ip_backup)
    else -> null
}

@Composable
private fun AdvancedChip(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = BlueLight,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .background(ChipBackground, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/**
 * The Advanced editor (design, AdvancedEditor.dc.html): providers, exit type
 * (Pro), speed check, mobile carrier, excluded locations and, with Fixed IP
 * on, Fixed IP's backup; Reset to defaults and Done. Every value is the sdk's
 * and every change goes to it (AdvancedSettingsViewModel). Without Pro, turning
 * on an exit type opens the upgrade screen, as the app's other Pro features do.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedSettingsSheet(
    viewModel: AdvancedSettingsViewModel,
    navController: NavController,
    fixedIp: Boolean,
    isPro: Boolean,
    selectedLocation: ConnectLocation?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberFoldSafeSheetState()
    val scope = rememberCoroutineScope()
    // slides away as a swipe down does, then closes
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) {
                onDismiss()
            }
        }
    }
    var carrierPickerOpen by rememberSaveable { mutableStateOf(false) }
    var backupPickerOpen by rememberSaveable { mutableStateOf(false) }
    val state = viewModel.state

    // the speed check's view controller, while the editor is open
    DisposableEffect(viewModel) {
        viewModel.openSpeedCheck()
        onDispose { viewModel.closeSpeedCheck() }
    }

    FoldSafeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetBackground,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = close) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(id = R.string.close))
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                stringResource(id = R.string.advanced),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
        }

        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state != null) {
                AdvancedProvidersSection(state, viewModel)
                AdvancedExitTypeSection(
                    state = state,
                    exitFilterStatus = viewModel.exitFilterStatus,
                    isPro = isPro,
                    setResidentialOnly = viewModel::setResidentialOnly,
                    setUniqueIp = viewModel::setUniqueIp,
                    upgrade = { feature ->
                        close()
                        navController.navigateToUpgrade(Sdk.PaywallEntryPointFeatureGate, feature)
                    },
                )
                AdvancedSpeedCheckSection(
                    speedCheck = viewModel.speedCheck,
                    test = viewModel::testConnectedProviders,
                    stop = viewModel::stopSpeedCheck,
                    removeSlow = viewModel::removeSlowProviders,
                    removeProvider = viewModel::removeSpeedCheckProvider,
                )
                AdvancedSection(title = stringResource(id = R.string.advanced_mobile_carrier)) {
                    AdvancedLinkRow(
                        label = stringResource(id = R.string.advanced_carrier),
                        value = state.carrierName.ifEmpty { stringResource(id = R.string.advanced_carrier_any) },
                        onClick = { carrierPickerOpen = true },
                        // the sdk ignores the carrier for a unique exit
                        enabled = !state.uniqueIp,
                    )
                    if (state.uniqueIp) {
                        AdvancedNote(stringResource(id = R.string.advanced_unused_with_unique_ip))
                    } else if (viewModel.exitFilterStatus == Sdk.ExitFilterStatusCarrierUnsupported) {
                        // the server does not filter by carrier yet
                        AdvancedStatus(stringResource(id = R.string.advanced_carrier_note))
                    }
                }
                AdvancedSection(title = stringResource(id = R.string.advanced_excluded_locations)) {
                    val excluded = state.chips.firstOrNull { it.kind == Sdk.AdvancedSummaryKindExcludedLocations }?.count ?: 0
                    AdvancedLinkRow(
                        label = stringResource(id = R.string.excluded_exit_locations),
                        value = excluded.toString(),
                        onClick = {
                            close()
                            navController.navigate(Route.ExcludedExitLocations)
                        },
                    )
                    AdvancedNote(stringResource(id = R.string.advanced_excluded_locations_note))
                }
                // the Fixed IP backup in every mode (owner, 2026-12-07): its
                // row works with Fixed IP on, and greys out otherwise, still
                // showing the backup or None; the sdk ignores the backup for a
                // unique exit, which has its own note
                AdvancedSection(title = stringResource(id = R.string.advanced_fixed_ip_backup)) {
                    AdvancedLinkRow(
                        label = stringResource(id = R.string.advanced_backup_exit),
                        value = state.fixedIpBackup?.let { locationDisplayName(it) }
                            ?: stringResource(id = R.string.none),
                        onClick = { backupPickerOpen = true },
                        enabled = fixedIp && !state.uniqueIp,
                    )
                    AdvancedNote(
                        stringResource(
                            id = if (state.uniqueIp) R.string.advanced_unused_with_unique_ip else R.string.advanced_fixed_ip_backup_note
                        )
                    )
                }
            }
        }

        HorizontalDivider(color = MainBorderBase)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { viewModel.resetToDefaults() }) {
                Text(
                    stringResource(id = R.string.advanced_reset_defaults),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Pink
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Button(
                onClick = close,
                colors = ButtonDefaults.buttonColors(containerColor = ButtonBlue, contentColor = labelOnButtonBlue(buttonTextStyle)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.done), style = buttonTextStyle)
            }
        }
    }

    if (carrierPickerOpen && state != null) {
        LaunchedEffect(selectedLocation) {
            viewModel.loadCarriers(selectedLocation)
        }
        AdvancedCarrierPicker(
            carrierId = state.carrierId,
            carriers = viewModel.carriers,
            choose = { carrier ->
                viewModel.setCarrier(carrier.carrierId, carrier.carrierName)
                carrierPickerOpen = false
            },
            onDismiss = { carrierPickerOpen = false },
        )
    }

    if (backupPickerOpen && state != null) {
        AdvancedBackupPicker(
            backup = state.fixedIpBackup,
            choose = { location ->
                // best available cannot be one: it leaves none
                viewModel.setFixedIpBackup(location?.takeIf { viewModel.canBeFixedIpBackup(it) })
                backupPickerOpen = false
            },
            onDismiss = { backupPickerOpen = false },
        )
    }
}

@Composable
private fun AdvancedProvidersSection(
    state: AdvancedSettingsState,
    viewModel: AdvancedSettingsViewModel,
) {
    AdvancedSection(title = stringResource(id = R.string.site_app_providers)) {
        AdvancedStepperRow(
            label = stringResource(id = R.string.advanced_min_providers),
            value = state.minProviders,
            canFewer = state.minProvidersLowerBound < state.minProviders,
            canMore = state.minProviders < state.minProvidersUpperBound,
            step = viewModel::stepMinProviders,
        )
        AdvancedStepperRow(
            label = stringResource(id = R.string.advanced_max_providers),
            value = state.maxProviders,
            canFewer = state.maxProvidersLowerBound < state.maxProviders,
            canMore = state.maxProviders < state.maxProvidersUpperBound,
            step = viewModel::stepMaxProviders,
        )
        AdvancedNote(stringResource(id = R.string.advanced_providers_note))
    }
}

@Composable
private fun AdvancedExitTypeSection(
    state: AdvancedSettingsState,
    exitFilterStatus: String,
    isPro: Boolean,
    setResidentialOnly: (Boolean) -> Unit,
    setUniqueIp: (Boolean) -> Unit,
    // the upgrade screen, for a Pro feature (Sdk.PaywallFeature*, or "")
    upgrade: (String) -> Unit,
) {
    AdvancedSection(
        title = stringResource(id = R.string.advanced_exit_type),
        badge = { AdvancedProBadge() },
    ) {
        AdvancedSwitchRow(
            title = stringResource(id = R.string.advanced_residential_only),
            note = stringResource(id = R.string.advanced_residential_only_note),
            checked = state.residentialOnly,
            // turning it off needs no Pro
            toggle = {
                if (isPro || state.residentialOnly) {
                    setResidentialOnly(!state.residentialOnly)
                } else {
                    upgrade("")
                }
            },
        )
        AdvancedSwitchRow(
            title = stringResource(id = R.string.advanced_unique_ip),
            note = stringResource(id = R.string.advanced_unique_ip_note),
            checked = state.uniqueIp,
            toggle = {
                if (isPro || state.uniqueIp) {
                    setUniqueIp(!state.uniqueIp)
                } else {
                    upgrade(Sdk.PaywallFeatureUniqueExit)
                }
            },
        )
        // why the exit type cannot be met (Device.GetExitFilterStatus)
        when (exitFilterStatus) {
            Sdk.ExitFilterStatusUpgradeRequired -> {
                AdvancedStatus(stringResource(id = R.string.advanced_residential_requires_pro))
                TextButton(onClick = { upgrade("") }) {
                    Text(
                        stringResource(id = R.string.get_pro),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Pink
                    )
                }
            }
            Sdk.ExitFilterStatusNoResidentialSupply ->
                AdvancedStatus(stringResource(id = R.string.advanced_no_residential_supply))
            Sdk.ExitFilterStatusNoUniqueSupply ->
                AdvancedStatus(stringResource(id = R.string.advanced_no_unique_supply))
            Sdk.ExitFilterStatusUniqueRateLimited ->
                AdvancedStatus(stringResource(id = R.string.advanced_unique_rate_limited))
        }
    }
}

@Composable
private fun AdvancedSpeedCheckSection(
    // null until the speed check's view controller answers
    speedCheck: ProviderSpeedCheckState?,
    test: () -> Unit,
    // stops the running test
    stop: () -> Unit,
    removeSlow: () -> Unit,
    // disconnects one provider by its client id: a row's remove
    removeProvider: (String) -> Unit,
) {
    val running = speedCheck?.running == true
    val connected = speedCheck?.connected == true
    val rows = speedCheck?.rows.orEmpty()
    AdvancedSection(title = stringResource(id = R.string.advanced_speed_check)) {
        AdvancedNote(stringResource(id = R.string.advanced_speed_check_note))
        // Test connected providers, and while a test runs Stop testing in the
        // secondary style (owner, 2026-12-07: ""speed check" testing button
        // needs to turn into a "stop testing" when testing is running"), at
        // the same place and size; a test needs a connection and its providers
        val testing = stringResource(id = R.string.advanced_testing_providers)
        URButton(
            onClick = if (running) stop else test,
            style = if (running) ButtonStyle.SECONDARY else ButtonStyle.OUTLINE,
            enabled = running || (speedCheck != null && connected && rows.isNotEmpty()),
            borderColor = BlueMedium,
            modifier = Modifier
                .fillMaxWidth()
                // TalkBack hears that a test runs as the button's state
                .semantics { if (running) stateDescription = testing },
        ) { _ ->
            Text(
                stringResource(
                    id = if (running) R.string.advanced_speed_stop else R.string.advanced_test_providers
                ),
                style = MaterialTheme.typography.bodyMedium,
                // the secondary style's ink on its fill
                color = if (running) InkBlack else TextPrimary
            )
        }
        if (speedCheck == null) {
            // the view controller has not answered yet: nothing to say
        } else if (!connected) {
            AdvancedNote(stringResource(id = R.string.advanced_speed_connect_first))
        } else if (rows.isEmpty()) {
            AdvancedNote(stringResource(id = R.string.conn_finding_providers))
        } else {
            // a row for every connected provider from the start, in the sdk's
            // order, each updating in place as the test reaches it. A row
            // swipes to reveal its remove, as the provider list's rows do, and
            // TalkBack offers the remove as the row's action.
            val removeLabel = stringResource(id = R.string.advanced_remove_provider)
            Column(modifier = Modifier.fillMaxWidth()) {
                rows.forEach { row ->
                    key(row.clientId) {
                        SwipeToRevealRow(
                            onAction = { removeProvider(row.clientId) },
                            accessibilityLabel = removeLabel,
                            mergeDescendants = true,
                            containerColor = SheetCardBackground,
                        ) {
                            AdvancedSpeedRow(row, running)
                        }
                    }
                }
            }
        }
        val canRemove = speedCheck?.hasSlowProviders == true && !running
        TextButton(onClick = removeSlow, enabled = canRemove) {
            Text(
                stringResource(id = R.string.advanced_remove_slow_providers),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (canRemove) Pink else TextMuted
            )
        }
    }
}

/** The row's indicator box: always reserved, so the text never shifts. */
private val SpeedIndicatorBox = 20.dp

/** A value's format with a dash for its number, its unit kept: "— ms". */
private fun pendingValue(format: String): String = format.replace(Regex("%(\\d+\\$)?d"), "—")

/**
 * A provider's row in the speed check (owner, 2026-12-07: "the latency and
 * speed should be combined into a single component with a single progress
 * spinner"): the place on its first line, named as the provider list names
 * it; its latency and speed on one line under it, in tabular figures, a
 * pending value a dash with its unit kept so nothing jumps; and one indicator
 * at the right edge, in a box always reserved (speedRowIndicator). The values
 * line is faint before any measure with no test running, and in the warning
 * color with Slow for a slow provider; No answer replaces it. TalkBack reads
 * the row as one item: the place, then the state or the values.
 */
@Composable
private fun AdvancedSpeedRow(row: ProviderSpeedRow, running: Boolean) {
    val place = row.place.ifEmpty { stringResource(id = R.string.provider_location_unknown) }
    val indicator = speedRowIndicator(row, running)
    val tone = speedLineTone(row, running)

    val latencyValue = row.latencyMillis?.let { stringResource(id = R.string.dns_lookup_latency, it) }
    val speedValue = row.speedMbps?.let { stringResource(id = R.string.provide_share_speed_mbps, it) }
    val latencyText = latencyValue ?: pendingValue(stringResource(id = R.string.dns_lookup_latency))
    val speedText = speedValue ?: pendingValue(stringResource(id = R.string.provide_share_speed_mbps))
    val slow = stringResource(id = R.string.advanced_speed_slow)
    val noAnswer = stringResource(id = R.string.advanced_speed_no_answer)
    val line = when {
        row.state == ProviderSpeedRowState.NO_ANSWER -> noAnswer
        row.state == ProviderSpeedRowState.DONE && row.slow -> "$latencyText · $speedText · $slow"
        else -> "$latencyText · $speedText"
    }
    val lineColor = when (tone) {
        SpeedLineTone.WARNING -> Amber
        SpeedLineTone.FAINT -> TextFaint
        SpeedLineTone.NORMAL -> TextMuted
    }

    // what TalkBack reads: the place, then the state, then the values
    val latencyLabel = stringResource(id = R.string.advanced_latency)
    val speedLabel = stringResource(id = R.string.advanced_speed)
    val waiting = stringResource(id = R.string.advanced_speed_waiting)
    val testingLatency = stringResource(id = R.string.advanced_speed_testing_latency)
    val testingSpeed = stringResource(id = R.string.advanced_speed_testing_speed)
    val description = buildList {
        add(place)
        when (indicator) {
            is SpeedRowIndicator.Measuring -> {
                val testing = if (indicator.metric == SpeedMetric.LATENCY) testingLatency else testingSpeed
                add("$testing ${NumberFormat.getPercentInstance().format(indicator.progress.toDouble())}")
            }
            SpeedRowIndicator.Queued -> add(waiting)
            SpeedRowIndicator.None -> {}
        }
        if (row.state == ProviderSpeedRowState.NO_ANSWER) {
            add(noAnswer)
        } else {
            latencyValue?.let { add("$latencyLabel $it") }
            speedValue?.let { add("$speedLabel $it") }
            if (row.state == ProviderSpeedRowState.DONE && row.slow) {
                add(slow)
            }
        }
    }.joinToString(", ")

    Row(
        // tall enough for the swipe's remove button
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                place,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                line,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = lineColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Box(modifier = Modifier.size(SpeedIndicatorBox), contentAlignment = Alignment.Center) {
            when (indicator) {
                is SpeedRowIndicator.Measuring -> CircularProgressIndicator(
                    progress = { indicator.progress },
                    modifier = Modifier.size(SpeedIndicatorBox),
                    color = ButtonBlue,
                    strokeWidth = 2.dp,
                    trackColor = TextMuted.copy(alpha = 0.24f),
                )
                SpeedRowIndicator.Queued -> CircularProgressIndicator(
                    modifier = Modifier.size(SpeedIndicatorBox),
                    color = ButtonBlue,
                    strokeWidth = 2.dp,
                    trackColor = TextMuted.copy(alpha = 0.24f),
                )
                SpeedRowIndicator.None -> {}
            }
        }
    }
}

/** A card of the editor: its heading, a badge beside it, and its rows. */
@Composable
private fun AdvancedSection(
    title: String,
    badge: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SheetCardBackground, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = TextSubtle,
                modifier = Modifier.semantics { heading() },
            )
            badge?.invoke()
        }
        content()
    }
}

/** The Pro badge: gold, with the referral panel's dark ink. */
@Composable
private fun AdvancedProBadge() {
    Text(
        stringResource(id = R.string.supporter),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = ReferralGoldInk,
        modifier = Modifier
            .background(ProGold, RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

@Composable
private fun AdvancedNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = TextMuted)
}

/** Why a setting cannot be met right now (the exit filter status). */
@Composable
private fun AdvancedStatus(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Amber)
}

/** A count with Fewer and More, each off at its bound (the sdk's). */
@Composable
private fun AdvancedStepperRow(
    label: String,
    value: Int,
    canFewer: Boolean,
    canMore: Boolean,
    // a step of -1 or 1
    step: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier.border(1.dp, StepperOutline, RoundedCornerShape(24.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { step(-1) }, enabled = canFewer) {
                Icon(Icons.Filled.Remove, contentDescription = stringResource(id = R.string.advanced_fewer))
            }
            Text(
                value.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(28.dp)
            )
            IconButton(onClick = { step(1) }, enabled = canMore) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(id = R.string.advanced_more))
            }
        }
    }
}

@Composable
private fun AdvancedSwitchRow(
    title: String,
    note: String,
    checked: Boolean,
    toggle: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                // the switch's touch target adds 6 dp of its own
                .padding(end = 6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(note, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        URSwitch(checked = checked, toggle = toggle)
    }
}

/**
 * A row that opens a picker or a screen: its label, its value and a chevron.
 * Greyed out and off while what it sets is unused ([enabled] false).
 */
@Composable
private fun AdvancedLinkRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .focusRing(shape = RoundedCornerShape(8.dp))
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            // greyed out as Material's disabled content is, in either theme
            .alpha(if (enabled) 1f else ADVANCED_DISABLED_ALPHA),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSubtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextFaint,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** Any carrier, or one of the sdk's carrier list. */
@Composable
private fun AdvancedCarrierPicker(
    carrierId: String,
    carriers: List<CarrierChoice>,
    choose: (CarrierChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    val any = CarrierChoice(carrierId = "", carrierName = "", providerCount = 0)
    FoldSafeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = R.string.advanced_carrier)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                for (carrier in listOf(any) + carriers) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { choose(carrier) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = carrier.carrierId == carrierId,
                            onClick = { choose(carrier) }
                        )
                        Column {
                            Text(carrier.carrierName.ifEmpty { stringResource(id = R.string.advanced_carrier_any) })
                            if (carrier.carrierId.isNotEmpty()) {
                                Text(
                                    pluralStringResource(
                                        id = R.plurals.widget_provider_count,
                                        count = carrier.providerCount,
                                        carrier.providerCount
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.close))
            }
        }
    )
}

/**
 * Fixed IP's backup: None, or a place or an exit from the locations list (the
 * provider chooser's). Best available cannot be one, so it leaves none.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdvancedBackupPicker(
    backup: ConnectLocation?,
    choose: (ConnectLocation?) -> Unit,
    onDismiss: () -> Unit,
    locationsListViewModel: LocationsListViewModel = hiltViewModel(),
) {
    val fetchLocationsState by remember { locationsListViewModel.filterLocationsState }.collectAsState()
    val lazyListState = rememberLocationListState(rememberLocationListPosition())
    val keyboardController = LocalSoftwareKeyboardController.current

    FoldSafeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFoldSafeSheetState(),
        containerColor = SheetBackground,
    ) {
        Text(
            stringResource(id = R.string.advanced_backup_exit),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .semantics { heading() },
        )
        Spacer(modifier = Modifier.height(8.dp))
        AdvancedLinkRowPadded {
            AdvancedLinkRow(
                label = stringResource(id = R.string.none),
                value = "",
                onClick = { choose(null) },
            )
        }
        Box(modifier = Modifier.fillMaxSize()) {
            BrowseLocations(
                selectedLocation = backup,
                connectCountries = locationsListViewModel.connectCountries,
                cities = locationsListViewModel.cities,
                regions = locationsListViewModel.regions,
                devices = locationsListViewModel.devices,
                bestSearchMatches = locationsListViewModel.bestSearchMatches,
                getLocationColor = locationsListViewModel.getLocationColor,
                filterLocations = locationsListViewModel.filterLocations,
                connect = choose,
                fetchLocationsState = fetchLocationsState,
                searchQueryTextFieldValue = locationsListViewModel.searchQueryTextFieldValue,
                setSearchQueryTextFieldValue = locationsListViewModel.setSearchQueryTextFieldValue,
                currentSearchQuery = locationsListViewModel.currentSearchQuery,
                keyboardController = keyboardController,
                lazyListState = lazyListState,
                refreshLocations = locationsListViewModel.refreshLocations,
                favorites = locationsListViewModel.favoriteLocations,
                isFavorite = locationsListViewModel.isFavorite,
            )
        }
    }
}

@Composable
private fun AdvancedLinkRowPadded(content: @Composable () -> Unit) {
    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
        content()
    }
}
