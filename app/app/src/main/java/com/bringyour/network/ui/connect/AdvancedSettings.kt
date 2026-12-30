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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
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
 * chevron. Under them, with nearby locations off, that the chosen place has no
 * provider right now. A tap opens the editor (design, Drawer.dc.html).
 */
@Composable
fun AdvancedSettingsRow(
    navController: NavController,
    isPro: Boolean,
    viewModel: AdvancedSettingsViewModel = hiltViewModel(),
) {
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    // the panel, while the row shows: the row's chips, and all of the editor
    DisposableEffect(viewModel) {
        viewModel.openPanel()
        onDispose { viewModel.closePanel() }
    }
    val chipTexts = viewModel.snapshot?.chips.orEmpty().mapNotNull { advancedChipText(it) }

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
            if (viewModel.snapshot?.exitFilterStatus == Sdk.ExitFilterStatusNoLocationSupply) {
                Spacer(modifier = Modifier.height(6.dp))
                AdvancedStatus(stringResource(id = R.string.advanced_no_location_supply))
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
            isPro = isPro,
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
    Sdk.AdvancedSummaryKindNearbyLocationsOff -> stringResource(id = R.string.advanced_chip_nearby_locations_off)
    Sdk.AdvancedSummaryKindPostQuantumOff -> stringResource(id = R.string.advanced_chip_post_quantum_off)
    else -> null
}

/**
 * The note under a greyed row, for its reason (Sdk.AdvancedRowReason*): null
 * for a row that picks, and for a reason this app does not know.
 */
@Composable
private fun advancedRowReasonText(reason: String): String? = when (reason) {
    Sdk.AdvancedRowReasonUniqueIp -> stringResource(id = R.string.advanced_unused_with_unique_ip)
    Sdk.AdvancedRowReasonFixedIpOff -> stringResource(id = R.string.advanced_works_with_fixed_ip_on)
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
 * (Pro), speed check, mobile carrier, excluded locations, Fixed IP's backup
 * and post quantum encryption; Reset to defaults and Done. It draws the sdk's
 * Advanced panel
 * (AdvancedSettingsViewController, through AdvancedSettingsViewModel), which
 * the row holds open: every value, bound, list, state and greyed row is its
 * snapshot's, and every change is its action. Without Pro, turning on an exit
 * type opens the upgrade screen, as the app's other Pro features do.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedSettingsSheet(
    viewModel: AdvancedSettingsViewModel,
    navController: NavController,
    isPro: Boolean,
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
    val snapshot = viewModel.snapshot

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
            if (snapshot != null) {
                AdvancedProvidersSection(snapshot, viewModel)
                AdvancedExitTypeSection(
                    snapshot = snapshot,
                    isPro = isPro,
                    setResidentialOnly = viewModel::setResidentialOnly,
                    setUniqueIp = viewModel::setUniqueIp,
                    requestNewAddress = viewModel::requestNewAddress,
                    upgrade = { feature ->
                        close()
                        navController.navigateToUpgrade(Sdk.PaywallEntryPointFeatureGate, feature)
                    },
                )
                AdvancedSpeedCheckSection(
                    snapshot = snapshot,
                    test = viewModel::testConnectedProviders,
                    stop = viewModel::stopTest,
                    removeSlow = viewModel::removeSlowProviders,
                    removeProvider = viewModel::removeProvider,
                )
                AdvancedSection(title = stringResource(id = R.string.advanced_mobile_carrier)) {
                    AdvancedLinkRow(
                        label = stringResource(id = R.string.advanced_carrier),
                        value = snapshot.carrierName.ifEmpty { stringResource(id = R.string.advanced_carrier_any) },
                        onClick = { carrierPickerOpen = true },
                        enabled = snapshot.carrierEnabled,
                    )
                    // a greyed row says why; else the server's word on carriers
                    val carrierReason = advancedRowReasonText(snapshot.carrierReason)
                    if (carrierReason != null) {
                        AdvancedNote(carrierReason)
                    } else if (snapshot.exitFilterStatus == Sdk.ExitFilterStatusCarrierUnsupported) {
                        // the server does not filter by carrier yet
                        AdvancedStatus(stringResource(id = R.string.advanced_carrier_note))
                    }
                }
                AdvancedSection(title = stringResource(id = R.string.advanced_excluded_locations)) {
                    val excluded = snapshot.chips
                        .firstOrNull { it.kind == Sdk.AdvancedSummaryKindExcludedLocations }?.count ?: 0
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
                // row picks where the panel says it does and greys out
                // otherwise, still showing the backup or None, over the reason
                // it is greyed, or the backup's own note
                AdvancedSection(title = stringResource(id = R.string.advanced_fixed_ip_backup)) {
                    AdvancedLinkRow(
                        label = stringResource(id = R.string.advanced_backup_exit),
                        value = snapshot.fixedIpBackup?.let { locationDisplayName(it) }
                            ?: stringResource(id = R.string.none),
                        onClick = { backupPickerOpen = true },
                        enabled = snapshot.fixedIpBackupEnabled,
                    )
                    AdvancedNote(
                        advancedRowReasonText(snapshot.fixedIpBackupReason)
                            ?: stringResource(id = R.string.advanced_fixed_ip_backup_note)
                    )
                }
                // nearby locations in every mode (owner, 2026-12-29): its
                // switch alone, with no title
                AdvancedSection {
                    AdvancedSwitchRow(
                        title = stringResource(id = R.string.use_nearby_locations),
                        note = stringResource(id = R.string.use_nearby_locations_note),
                        checked = snapshot.useNearbyLocations,
                        toggle = { viewModel.setUseNearbyLocations(!snapshot.useNearbyLocations) },
                    )
                    if (snapshot.exitFilterStatus == Sdk.ExitFilterStatusNoLocationSupply) {
                        // off, and the chosen place has no provider
                        AdvancedStatus(stringResource(id = R.string.advanced_no_location_supply))
                    }
                }
                if (snapshot.postQuantumEncryptionAvailable) {
                    // its switch alone, with no title
                    AdvancedSection {
                        AdvancedSwitchRow(
                            title = stringResource(id = R.string.post_quantum_encryption),
                            checked = snapshot.postQuantumEncryption,
                            toggle = { viewModel.setPostQuantumEncryption(!snapshot.postQuantumEncryption) },
                        )
                    }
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

    if (carrierPickerOpen && snapshot != null) {
        // the panel asks for the carriers only while the picker shows
        DisposableEffect(viewModel) {
            viewModel.setCarriersWanted(true)
            onDispose { viewModel.setCarriersWanted(false) }
        }
        AdvancedCarrierPicker(
            snapshot = snapshot,
            choose = { carrierId, carrierName ->
                viewModel.setCarrier(carrierId, carrierName)
                carrierPickerOpen = false
            },
            reload = viewModel::reloadCarriers,
            onDismiss = { carrierPickerOpen = false },
        )
    }

    if (backupPickerOpen && snapshot != null) {
        AdvancedBackupPicker(
            backup = snapshot.fixedIpBackup,
            // a location that cannot be a backup (best available) changes
            // nothing: the sdk's
            choose = { location ->
                viewModel.setFixedIpBackup(location)
                backupPickerOpen = false
            },
            onDismiss = { backupPickerOpen = false },
        )
    }
}

@Composable
private fun AdvancedProvidersSection(
    snapshot: AdvancedSettingsReading,
    viewModel: AdvancedSettingsViewModel,
) {
    AdvancedSection(title = stringResource(id = R.string.site_app_providers)) {
        AdvancedStepperRow(
            label = stringResource(id = R.string.advanced_min_providers),
            value = snapshot.minProviders.toInt(),
            canFewer = snapshot.minProvidersLowerBound < snapshot.minProviders,
            canMore = snapshot.minProviders < snapshot.minProvidersUpperBound,
            step = viewModel::stepMinProviders,
        )
        AdvancedStepperRow(
            label = stringResource(id = R.string.advanced_max_providers),
            value = snapshot.maxProviders.toInt(),
            canFewer = snapshot.maxProvidersLowerBound < snapshot.maxProviders,
            canMore = snapshot.maxProviders < snapshot.maxProvidersUpperBound,
            step = viewModel::stepMaxProviders,
        )
        AdvancedNote(stringResource(id = R.string.advanced_providers_note))
    }
}

@Composable
private fun AdvancedExitTypeSection(
    snapshot: AdvancedSettingsReading,
    isPro: Boolean,
    setResidentialOnly: (Boolean) -> Unit,
    setUniqueIp: (Boolean) -> Unit,
    // another unique exit in the same location
    requestNewAddress: () -> Unit,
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
            checked = snapshot.residentialOnly,
            // turning it off needs no Pro
            toggle = {
                if (isPro || snapshot.residentialOnly) {
                    setResidentialOnly(!snapshot.residentialOnly)
                } else {
                    upgrade("")
                }
            },
        )
        AdvancedSwitchRow(
            title = stringResource(id = R.string.advanced_unique_ip),
            note = stringResource(id = R.string.advanced_unique_ip_note),
            checked = snapshot.uniqueIp,
            toggle = {
                if (isPro || snapshot.uniqueIp) {
                    setUniqueIp(!snapshot.uniqueIp)
                } else {
                    upgrade(Sdk.PaywallFeatureUniqueExit)
                }
            },
        )
        if (snapshot.uniqueIp) {
            AdvancedNewAddress(snapshot, requestNewAddress)
        }
        // why the exit type cannot be met (the snapshot's exit filter status)
        when (snapshot.exitFilterStatus) {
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

/** The words of a New address note (Sdk.AdvancedNewAddressNote*), or null for none. */
@Composable
private fun advancedNewAddressText(note: String): String? = when (note) {
    Sdk.AdvancedNewAddressNoteNotConnected -> stringResource(id = R.string.advanced_new_address_not_connected)
    Sdk.AdvancedNewAddressNoteChanging -> stringResource(id = R.string.advanced_new_address_changing)
    Sdk.AdvancedNewAddressNoteChanged -> stringResource(id = R.string.advanced_new_address_changed)
    Sdk.AdvancedNewAddressNoteRateLimited -> stringResource(id = R.string.advanced_new_address_rate_limited)
    Sdk.AdvancedNewAddressNoteNoSupply -> stringResource(id = R.string.advanced_new_address_no_supply)
    Sdk.AdvancedNewAddressNoteUnconfirmed -> stringResource(id = R.string.advanced_new_address_unconfirmed)
    Sdk.AdvancedNewAddressNoteFailed -> stringResource(id = R.string.advanced_new_address_failed)
    else -> null
}

/** Whether a New address note says that the address could not be changed. */
internal fun isAdvancedNewAddressRefusal(note: String): Boolean =
    note == Sdk.AdvancedNewAddressNoteRateLimited ||
        note == Sdk.AdvancedNewAddressNoteNoSupply ||
        note == Sdk.AdvancedNewAddressNoteFailed

// every note, for the room the note's line keeps
private val AdvancedNewAddressNotes = listOf(
    Sdk.AdvancedNewAddressNoteNotConnected,
    Sdk.AdvancedNewAddressNoteChanging,
    Sdk.AdvancedNewAddressNoteChanged,
    Sdk.AdvancedNewAddressNoteRateLimited,
    Sdk.AdvancedNewAddressNoteNoSupply,
    Sdk.AdvancedNewAddressNoteUnconfirmed,
    Sdk.AdvancedNewAddressNoteFailed,
)

/**
 * Unique IP's New address, while Unique IP is on: another exit that no other
 * device of the network uses, in the same location, as ur.io has it for a
 * hosted proxy. The panel says when it can be pressed and what its note is.
 * The note's place is as tall as the longest note in the language, so a note
 * that comes, changes or goes moves nothing under it.
 */
@Composable
private fun AdvancedNewAddress(
    snapshot: AdvancedSettingsReading,
    requestNewAddress: () -> Unit,
) {
    // URButton is at least 48 dp tall
    URButton(
        onClick = requestNewAddress,
        style = ButtonStyle.OUTLINE,
        enabled = snapshot.newAddressEnabled,
        borderColor = BlueMedium,
        modifier = Modifier.fillMaxWidth(),
    ) { _ ->
        Text(
            stringResource(id = R.string.advanced_new_address),
            style = MaterialTheme.typography.bodyMedium,
            color = if (snapshot.newAddressEnabled) TextPrimary else TextMuted
        )
    }
    Box(modifier = Modifier.fillMaxWidth()) {
        AdvancedNewAddressNotes.forEach { note ->
            Text(
                advancedNewAddressText(note).orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .alpha(0f)
                    .clearAndSetSemantics {},
            )
        }
        Text(
            advancedNewAddressText(snapshot.newAddressNote).orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = if (isAdvancedNewAddressRefusal(snapshot.newAddressNote)) Amber else TextMuted,
            // TalkBack says a note that comes after the press
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/**
 * The speed check, as the snapshot has it: its button (Test connected
 * providers, Stop testing while a test runs, or off), a row for every
 * connected provider from the start in the sdk's order, and Remove slow
 * providers once a test found some.
 */
@Composable
private fun AdvancedSpeedCheckSection(
    snapshot: AdvancedSettingsReading,
    test: () -> Unit,
    // stops the running test
    stop: () -> Unit,
    removeSlow: () -> Unit,
    // disconnects one provider by its client id: a row's remove
    removeProvider: (String) -> Unit,
) {
    val button = snapshot.speedButton
    val stopping = button == Sdk.ProviderSpeedButtonStop
    val rows = snapshot.speedRows
    AdvancedSection(title = stringResource(id = R.string.advanced_speed_check)) {
        AdvancedNote(stringResource(id = R.string.advanced_speed_check_note))
        // Test connected providers, and while a test runs Stop testing in the
        // secondary style (owner, 2026-12-07: ""speed check" testing button
        // needs to turn into a "stop testing" when testing is running"), at
        // the same place and size; the sdk's button says which, or off
        val testing = stringResource(id = R.string.advanced_testing_providers)
        URButton(
            onClick = if (stopping) stop else test,
            style = if (stopping) ButtonStyle.SECONDARY else ButtonStyle.OUTLINE,
            enabled = button != Sdk.ProviderSpeedButtonDisabled,
            borderColor = BlueMedium,
            modifier = Modifier
                .fillMaxWidth()
                // TalkBack hears that a test runs as the button's state
                .semantics { if (stopping) stateDescription = testing },
        ) { _ ->
            Text(
                stringResource(
                    id = if (stopping) R.string.advanced_speed_stop else R.string.advanced_test_providers
                ),
                style = MaterialTheme.typography.bodyMedium,
                // the secondary style's ink on its fill
                color = if (stopping) InkBlack else TextPrimary
            )
        }
        if (!snapshot.speedConnected) {
            AdvancedNote(stringResource(id = R.string.advanced_speed_connect_first))
        } else if (rows.isEmpty()) {
            AdvancedNote(stringResource(id = R.string.conn_finding_providers))
        } else {
            // a row for every connected provider from the start, in the sdk's
            // order, each updating in place as the test reaches it. A row the
            // sdk can remove swipes to reveal its remove, as the provider
            // list's rows do, and TalkBack offers it as the row's action.
            val removeLabel = stringResource(id = R.string.advanced_remove_provider)
            Column(modifier = Modifier.fillMaxWidth()) {
                rows.forEach { row ->
                    val clientId = row.clientId
                    key(clientId) {
                        if (row.removable) {
                            SwipeToRevealRow(
                                onAction = { removeProvider(clientId) },
                                accessibilityLabel = removeLabel,
                                mergeDescendants = true,
                                containerColor = SheetCardBackground,
                            ) {
                                AdvancedSpeedCheckRow(row)
                            }
                        } else {
                            AdvancedSpeedCheckRow(row)
                        }
                    }
                }
            }
        }
        // the slow and the legacy providers (owner, 2026-12-09: "Call it
        // remove slow and legacy providers"), as the sdk decides
        val canRemove = snapshot.speedHasSlowProviders
        TextButton(onClick = removeSlow, enabled = canRemove) {
            Text(
                stringResource(id = R.string.advanced_remove_slow_legacy_providers),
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
 * spinner"), as the sdk draws it: the place on its first line; its latency
 * and speed ("10 Mbps or more" when the test could measure no more) on one
 * line under it, in tabular figures, a pending value a dash
 * with its unit kept so nothing jumps, in the row's tone, with Slow for a
 * slow provider, Speed test not supported in place of a legacy provider's
 * speed, and No answer in its place for one that answered no ping; and
 * the row's indicator at the right edge, in a box always reserved: the ring
 * with its progress, the spinner, a dash for a row the running test does not
 * measure, or nothing. TalkBack reads the row as one item: the place, then
 * the state or the values.
 */
@Composable
private fun AdvancedSpeedCheckRow(row: AdvancedSpeedRowReading) {
    val place = row.place.ifEmpty { stringResource(id = R.string.provider_location_unknown) }
    val noAnswer = row.state == Sdk.ProviderSpeedStateNoAnswer
    val progress = row.indicatorProgress.toFloat()

    val latencyValue = if (row.hasLatency) stringResource(id = R.string.dns_lookup_latency, row.latencyMillis.toInt()) else null
    val speedValue = when {
        !row.hasSpeed -> null
        row.speedAtLeast -> stringResource(id = R.string.advanced_speed_at_least, row.speedMbps.toInt())
        else -> stringResource(id = R.string.provide_share_speed_mbps, row.speedMbps.toInt())
    }
    val latencyText = latencyValue ?: pendingValue(stringResource(id = R.string.dns_lookup_latency))
    val notSupported = stringResource(id = R.string.advanced_speed_not_supported)
    val speedText = when {
        row.legacy -> notSupported
        else -> speedValue ?: pendingValue(stringResource(id = R.string.provide_share_speed_mbps))
    }
    val slow = stringResource(id = R.string.advanced_speed_slow)
    val noAnswerText = stringResource(id = R.string.advanced_speed_no_answer)
    val line = when {
        noAnswer -> noAnswerText
        row.slow -> "$latencyText · $speedText · $slow"
        else -> "$latencyText · $speedText"
    }
    val lineColor = when (row.tone) {
        Sdk.ProviderSpeedToneWarning -> Amber
        Sdk.ProviderSpeedToneFaint -> TextFaint
        else -> TextMuted
    }

    // what TalkBack reads: the place, then the state, then the values
    val latencyLabel = stringResource(id = R.string.advanced_latency)
    val speedLabel = stringResource(id = R.string.advanced_speed)
    val waiting = stringResource(id = R.string.advanced_speed_waiting)
    val testingLatency = stringResource(id = R.string.advanced_speed_testing_latency)
    val testingSpeed = stringResource(id = R.string.advanced_speed_testing_speed)
    val description = buildList {
        add(place)
        when (row.indicator) {
            Sdk.ProviderSpeedIndicatorRing -> {
                val testing = if (row.state == Sdk.ProviderSpeedStateTestingSpeed) testingSpeed else testingLatency
                add("$testing ${NumberFormat.getPercentInstance().format(progress.toDouble())}")
            }
            Sdk.ProviderSpeedIndicatorSpinner -> add(waiting)
        }
        if (noAnswer) {
            add(noAnswerText)
        } else {
            latencyValue?.let { add("$latencyLabel $it") }
            if (row.legacy) {
                add(notSupported)
            } else {
                speedValue?.let { add("$speedLabel $it") }
            }
            if (row.slow) {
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
            when (row.indicator) {
                Sdk.ProviderSpeedIndicatorRing -> CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.size(SpeedIndicatorBox),
                    color = ButtonBlue,
                    strokeWidth = 2.dp,
                    trackColor = TextMuted.copy(alpha = 0.24f),
                )
                Sdk.ProviderSpeedIndicatorSpinner -> CircularProgressIndicator(
                    modifier = Modifier.size(SpeedIndicatorBox),
                    color = ButtonBlue,
                    strokeWidth = 2.dp,
                    trackColor = TextMuted.copy(alpha = 0.24f),
                )
                Sdk.ProviderSpeedIndicatorDash -> Text(
                    "—",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextFaint,
                )
                // Sdk.ProviderSpeedIndicatorNone: the box stays empty
            }
        }
    }
}

/** A card of the editor: its heading, a badge beside it, and its rows. */
@Composable
private fun AdvancedSection(
    title: String? = null,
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
        if (title != null) {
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
    checked: Boolean,
    toggle: () -> Unit,
    note: String? = null,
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
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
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

/**
 * Any carrier, or one of the carriers where the connection would draw, each
 * with its providers and marked when it is the one chosen (the snapshot's);
 * while they are asked for, a spinner, and when the ask failed, the shared
 * error with Try again.
 */
@Composable
private fun AdvancedCarrierPicker(
    snapshot: AdvancedSettingsReading,
    // a carrier's id and name, both empty for any carrier
    choose: (String, String) -> Unit,
    // asks for the carriers again
    reload: () -> Unit,
    onDismiss: () -> Unit,
) {
    FoldSafeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = R.string.advanced_carrier)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                AdvancedCarrierChoice(
                    name = stringResource(id = R.string.advanced_carrier_any),
                    providerCount = null,
                    // no carrier chosen
                    selected = snapshot.carrierId.isEmpty(),
                    choose = { choose("", "") },
                )
                for (carrier in snapshot.carriers) {
                    AdvancedCarrierChoice(
                        name = carrier.name,
                        providerCount = carrier.providerCount.toInt(),
                        selected = carrier.selected,
                        choose = { choose(carrier.carrierId, carrier.name) },
                    )
                }
                if (snapshot.carriersLoading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(SpeedIndicatorBox),
                            color = ButtonBlue,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            stringResource(id = R.string.loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                } else if (snapshot.carriersFailed) {
                    Spacer(modifier = Modifier.height(8.dp))
                    AdvancedStatus(stringResource(id = R.string.load_failed))
                    TextButton(onClick = reload) {
                        Text(
                            stringResource(id = R.string.try_again),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Pink
                        )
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

/** One choice of the carrier picker: its name and, for a carrier, its providers. */
@Composable
private fun AdvancedCarrierChoice(
    name: String,
    // null for any carrier
    providerCount: Int?,
    selected: Boolean,
    choose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { choose() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = choose
        )
        Column {
            Text(name)
            if (providerCount != null) {
                Text(
                    pluralStringResource(
                        id = R.plurals.widget_provider_count,
                        count = providerCount,
                        providerCount
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }
    }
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
    // what the list says over its rows, the sdk's, as the location chooser has it
    val feedNotice by remember { locationsListViewModel.feedNotice }.collectAsState()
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
                feedNotice = feedNotice,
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
