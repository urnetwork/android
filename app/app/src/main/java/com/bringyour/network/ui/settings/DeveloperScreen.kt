package com.bringyour.network.ui.settings

import com.bringyour.network.ui.components.tabletReadableColumn
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.BuildConfig
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.wallet.EarningsDebugFlags
import com.bringyour.network.sidecar.BetaChannel
import com.bringyour.network.sidecar.SidecarHostDetail
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import androidx.compose.runtime.collectAsState
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.URTextInputLabel
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.RedDark
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import androidx.compose.ui.tooling.preview.Preview
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.utils.formatByteCountCompact
import com.bringyour.sdk.Exit
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

/**
 * Developer tools for diagnosing connection problems.
 *
 * Its own screen rather than a section at the bottom of Settings: the logs, how
 * much is written to them, the address family of the control connections, and a
 * readout of the live connection. Nothing here changes how the connection picks
 * or drops providers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeveloperScreen(
    navController: NavController,
    developerViewModel: DeveloperViewModel = hiltViewModel(),
) {
    // The counters below change while this screen is open. Without polling, a
    // stale zero reads as "no provider failures" rather than "nothing measured
    // yet".
    LaunchedEffect(Unit) {
        while (true) {
            delay(DeveloperViewModel.REFRESH_POLL_MILLIS)
            developerViewModel.refresh()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(stringResource(id = R.string.developer), style = TopBarTitleTextStyle)
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .tabletReadableColumn()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = KitSpace.l),
        ) {
            DeveloperContent(developerViewModel)
        }
    }
}

@Composable
private fun DeveloperContent(developerViewModel: DeveloperViewModel) {
    Text(
        stringResource(id = R.string.developer_description),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
    )

    Spacer(modifier = Modifier.height(KitSpace.l))

    // A diagnostics export is most needed exactly when the connection is
    // broken or the user is signed out -- i.e. exactly when `connected` is
    // false. This
    // section therefore renders above the !connected guard below rather than
    // being gated on the healthy connection it exists to help diagnose the
    // absence of. The export tolerates a null device on its own
    // (deviceManager.device?.let { ... }), which is what makes that safe.
    URTextInputLabel(text = stringResource(id = R.string.dev_section_diagnostics))

    // Above the export rows on purpose: the order of operations is set the
    // level, reproduce the fault, then export. A verbosity control placed
    // under the export actions is found only after the capture it was supposed
    // to widen, and the bundle it produced is the useless one -- close to half
    // the log statements in `connect` (roughly 290 of some 700), every
    // contract, transport and window line among them, sit behind V(1)/V(2) and
    // are simply not written at level 0.
    DeveloperVerbositySetting(
        level = developerViewModel.logVerbosity,
        onSelect = developerViewModel.setLogVerbosity,
    )

    // Beside the verbosity row and, like it, above the !connected guard below.
    // An address family that fails after connecting is what makes the api
    // unreachable, so this row is reached while signed out or with the tunnel
    // down -- exactly where a row gated on `connected` would not be drawn.
    DeveloperIpFamilySetting(
        policy = developerViewModel.ipFamilyPolicy,
        status = developerViewModel.ipFamilyStatus,
        onSelect = developerViewModel.setIpFamilyPolicy,
    )

    // Debug builds only: drive the Earnings screen from in-memory protocol data so the
    // wallet, unclaimed, claim dialog and Top 200 states can be exercised without a chain.
    if (BuildConfig.DEBUG) {
        EarningsSampleDataSettings()
    }

    // Only ordinary debug builds offer the local switch and diagnostics.
    // The store's test build has neither, even as a debug build.
    if (BetaChannel.developerShellAllowed) {
        SidecarShellSetting(
            on = developerViewModel.sidecarShell.collectAsState().value,
            setOn = developerViewModel.setSidecarShell,
        )
        SidecarHostLine(
            state = developerViewModel.sidecarHostState.collectAsState().value,
            detail = developerViewModel.sidecarHostDetail.collectAsState().value,
        )
    }

    // Persistent, not a one-shot toast: it has to be on screen at the moment
    // the user reaches for "Export all logs (raw)", which can be many minutes
    // after the level was raised. This pairing is the point -- raising the
    // verbosity is what makes the redaction stop being decorative, so the
    // warning names the redacted export rather than just describing the risk.
    if (logVerbosityRecordsDestinations(developerViewModel.logVerbosity)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = KitSpace.s)
                .background(RedDark, KitShape.small)
                .padding(KitSpace.m),
        ) {
            Text(
                stringResource(id = R.string.dev_log_verbosity_warning_title),
                style = MaterialTheme.typography.bodyMedium,
                color = TextDanger,
            )
            Text(
                stringResource(id = R.string.dev_log_verbosity_warning),
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
            )
        }
    }

    val context = LocalContext.current
    val shareBundle: (File) -> Unit = { file ->
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.dev_export_share)),
        )
    }

    // cacheDir/share is already declared to the FileProvider as "share"
    // (res/xml/file_paths.xml), so a bundle written there is shareable with no
    // manifest change. remember{} because a composable body runs on every
    // recomposition -- and this one recomposes on each reliability/metrics
    // poll -- while the directory is created by the exporter itself, on
    // Dispatchers.IO: File.mkdirs() stats the path before it can return, which
    // is a disk hit the ui thread should never take.
    val shareDir = remember(context) { File(context.cacheDir, "share") }

    // The bundle comes back as state rather than through a completion lambda:
    // a lambda declared here captures this composition's Activity, so an
    // export outliving a rotation would call startActivity on a destroyed one,
    // and the viewmodel would hold it alive for the whole export.
    val pendingShare = developerViewModel.pendingShare
    LaunchedEffect(pendingShare) {
        pendingShare?.let { file ->
            shareBundle(file)
            developerViewModel.consumePendingShare()
        }
    }

    // The total size before exporting, and any unavailable source with its
    // reason, are both shown before the user commits to a bundle of up to
    // 4x16MB per process -- not afterwards in the summary. The read is
    // directory i/o plus a stat per file across the gomobile bridge, so it
    // happens once on entry, off the main thread.
    LaunchedEffect(Unit) {
        developerViewModel.refreshDiagnostics()
    }

    val exporting = developerViewModel.exporting

    Text(
        inventoryLabel(developerViewModel.inventory.size, developerViewModel.inventoryByteCount),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
    )

    developerViewModel.unavailableSources.forEach { unavailable ->
        Text(
            stringResource(id = R.string.dev_export_unavailable, unavailable),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }

    DeveloperAction(
        label = stringResource(id = R.string.dev_export_all_logs),
        enabled = !exporting,
    ) {
        developerViewModel.exportDiagnostics(
            shareDir,
            redact = false,
            selected = emptyList(),
            nowMillis = System.currentTimeMillis(),
        )
    }

    DeveloperAction(
        label = stringResource(id = R.string.dev_export_redacted_logs),
        enabled = !exporting,
    ) {
        developerViewModel.exportDiagnostics(
            shareDir,
            redact = true,
            selected = emptyList(),
            nowMillis = System.currentTimeMillis(),
        )
    }

    val clearingLogs = developerViewModel.clearingLogs

    DeveloperAction(
        label = stringResource(id = if (clearingLogs) R.string.dev_clearing_logs else R.string.dev_clear_logs),
        enabled = !exporting && !clearingLogs,
    ) {
        developerViewModel.clearLogs(context.filesDir)
    }


    var showPicker by rememberSaveable { mutableStateOf(false) }

    DeveloperAction(
        label = stringResource(id = R.string.dev_choose_logs),
        enabled = !exporting && !developerViewModel.refreshingDiagnostics,
    ) {
        developerViewModel.refreshDiagnostics()
        showPicker = !showPicker
    }

    if (showPicker) {
        developerViewModel.inventory.forEach { info ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { developerViewModel.toggleLogSelection(info.name) }
                    .padding(vertical = KitSpace.s),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    logFileRowLabel(info.source, info.severity, info.byteCount, info.modifiedMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (developerViewModel.selectedLogNames.contains(info.name)) {
                        BlueMedium
                    } else {
                        TextMuted
                    },
                )
            }
        }

        Text(
            selectionLabel(
                developerViewModel.selectedLogNames.size,
                developerViewModel.selectedByteCount,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )

        // Disabled -- and a no-op even if it were somehow tapped -- with
        // nothing checked, or while an export is already running: an empty
        // selection means "no filter" to the sdk, which would otherwise export
        // every log file unredacted, the opposite of what this row's label
        // promises.
        DeveloperAction(
            label = stringResource(id = R.string.dev_export_selected),
            enabled = !exporting && canExportSelection(developerViewModel.selectedLogNames),
        ) {
            developerViewModel.exportSelectedDiagnostics(shareDir, System.currentTimeMillis())
        }
    }

    if (exporting) {
        Text(
            stringResource(id = R.string.dev_exporting),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }

    developerViewModel.lastExport?.let { lastExport ->
        // Resolved here rather than in the viewmodel because this is where a
        // <plurals> can be read: "Exported 1 log files" is a count formatted
        // into a fixed English phrase, and a selective export of one file is
        // the common case that produces it.
        val failure = lastExport.failure
        Text(
            if (failure != null) {
                stringResource(id = R.string.dev_export_failed, failure)
            } else {
                pluralStringResource(
                    id = R.plurals.dev_export_summary,
                    count = lastExport.fileCount,
                    lastExport.fileCount,
                    formatByteCountCompact(lastExport.byteCount),
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )

        lastExport.missingSources.forEach { missing ->
            Text(
                stringResource(id = R.string.dev_export_not_included, missing),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }

    Spacer(modifier = Modifier.height(KitSpace.l))

    if (!developerViewModel.connected) {
        Text(
            stringResource(id = R.string.developer_disconnected),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
        )
        return
    }

    /**
     * Measurements come first because they are what the rest of this screen is
     * for: how long a freeze felt says little, how many connections a failure
     * cost and how long they took to come back says it.
     */
    URTextInputLabel(text = stringResource(id = R.string.dev_measurements))

    Text(
        stringResource(id = R.string.dev_measurements_detail),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
    )

    Spacer(modifier = Modifier.height(KitSpace.s))

    val metrics = developerViewModel.metrics

    DeveloperMetric(
        label = stringResource(id = R.string.dev_flows_opened),
        detail = stringResource(id = R.string.dev_flows_opened_detail),
        value = (metrics?.flowsOpened ?: 0L).toString(),
    )

    // dial failures are independent of exit-loss events -- a re-raced flow is
    // one that did *not* cost an exit removal -- so these stay always-shown
    // beside flows opened rather than behind the exit-loss guard below
    DeveloperMetric(
        label = stringResource(id = R.string.dev_dial_failures),
        detail = stringResource(id = R.string.dev_dial_failures_detail),
        value = (metrics?.dialFailuresIntercepted ?: 0L).toString(),
    )
    DeveloperMetric(
        label = stringResource(id = R.string.dev_flows_reraced),
        detail = stringResource(id = R.string.dev_flows_reraced_detail),
        value = (metrics?.flowsReraced ?: 0L).toString(),
    )
    // provider-qualification proof-of-life: sent climbs within seconds of
    // connecting when the sweep is working, answered follows for providers
    // that reach real destinations. Always shown -- a zero is itself the
    // measurement
    DeveloperMetric(
        label = stringResource(id = R.string.dev_probes),
        detail = stringResource(id = R.string.dev_probes_detail),
        value = stringResource(
            id = R.string.dev_probes_value,
            metrics?.probesSent ?: 0L,
            metrics?.probesAnswered ?: 0L,
        ),
    )
    // proof-of-life for the busy-flow liveness probe: acquitted counts the
    // stalled exits that answered the probe and were kept, the removals it
    // prevented. Always shown -- a zero is itself the measurement
    DeveloperMetric(
        label = stringResource(id = R.string.dev_busy_probes),
        detail = stringResource(id = R.string.dev_busy_probes_detail),
        value = stringResource(
            id = R.string.dev_busy_probes_value,
            metrics?.busyProbesSent ?: 0L,
            metrics?.busyProbesAcquitted ?: 0L,
        ),
    )
    // proof-of-life for the uplink gates: nonzero here during a network
    // change means a false conviction was prevented. Always shown -- a zero
    // is itself the measurement
    DeveloperMetric(
        label = stringResource(id = R.string.dev_verdicts_held),
        detail = stringResource(id = R.string.dev_verdicts_held_detail),
        value = stringResource(
            id = R.string.dev_verdicts_held_value,
            metrics?.verdictsHeldUplinkStale ?: 0L,
            metrics?.verdictsHeldTransportDown ?: 0L,
        ),
    )
    if ((metrics?.removalsDeferred ?: 0L) > 0L) {
        DeveloperMetric(
            label = stringResource(id = R.string.dev_removals_deferred),
            detail = stringResource(id = R.string.dev_removals_deferred_detail),
            value = (metrics?.removalsDeferred ?: 0L).toString(),
        )
    }
    // host suspends the pause detector caught -- rare and device-specific, so
    // shown only once it has fired, like removals deferred above
    if ((metrics?.schedulerPausesDetected ?: 0L) > 0L) {
        DeveloperMetric(
            label = stringResource(id = R.string.dev_scheduler_pauses),
            detail = stringResource(id = R.string.dev_scheduler_pauses_detail),
            value = (metrics?.schedulerPausesDetected ?: 0L).toString(),
        )
    }
    // the field answer to whether servers accept a quic path change: rebinds
    // split into migrations the server took vs flows the app re-dialed
    if ((metrics?.flowsRebound ?: 0L) > 0L) {
        DeveloperMetric(
            label = stringResource(id = R.string.dev_flows_rebound),
            detail = stringResource(id = R.string.dev_flows_rebound_detail),
            value = stringResource(
                id = R.string.dev_flows_rebound_value,
                metrics?.flowsRebound ?: 0L,
                metrics?.rebindsAccepted ?: 0L,
                metrics?.rebindsRedialed ?: 0L,
            ),
        )
    }

    // the loss numbers are meaningless until something has actually failed,
    // and showing zeros reads as "nothing is wrong" rather than "nothing has
    // been measured yet"
    if (metrics == null || metrics.exitLossEvents == 0L) {
        Text(
            stringResource(id = R.string.dev_no_provider_failures),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
        )
    } else {
        DeveloperMetric(
            label = stringResource(id = R.string.dev_blast_radius),
            detail = stringResource(id = R.string.dev_blast_radius_detail),
            value = stringResource(
                id = R.string.dev_blast_radius_value,
                formatBlastRadius(metrics.meanFlowsLostPerExitLoss),
            ),
        )
        DeveloperMetric(
            label = stringResource(id = R.string.dev_worst_loss),
            detail = stringResource(id = R.string.dev_worst_loss_detail),
            value = stringResource(
                id = R.string.dev_worst_loss_value,
                metrics.maxFlowsLostInOneEvent,
            ),
        )
        DeveloperMetric(
            label = stringResource(id = R.string.dev_recovery),
            detail = stringResource(id = R.string.dev_recovery_detail),
            value = stringResource(
                id = R.string.dev_recovery_value,
                formatDurationMillis(metrics.recoveryMeanMillis),
                formatDurationMillis(metrics.recoveryMaxMillis),
            ),
        )
        // read together with recovery time: a change that abandons flows
        // instead of recovering them makes the average look better while this
        // climbs
        DeveloperMetric(
            label = stringResource(id = R.string.dev_recovery_missed),
            detail = stringResource(id = R.string.dev_recovery_missed_detail),
            value = stringResource(
                id = R.string.dev_recovery_missed_value,
                metrics.recoveryMissed,
                metrics.flowsLostToExit,
            ),
        )
    }

    DeveloperAction(
        label = stringResource(id = R.string.dev_reset_measurements),
        onClick = developerViewModel.resetMetrics,
    )

    Spacer(modifier = Modifier.height(KitSpace.l))

    /**
     * Exit readout. A site split across exits shows up as flows spread over
     * several rows instead of collected on one.
     */
    URTextInputLabel(text = stringResource(id = R.string.dev_exits))

    if (developerViewModel.exits.isEmpty()) {
        Text(
            stringResource(id = R.string.dev_no_exits),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
        )
    } else {
        developerViewModel.exits.forEach { exit ->
            DeveloperExitRow(exit)
        }
    }

    DeveloperAction(
        label = stringResource(id = R.string.dev_refresh),
        onClick = { developerViewModel.refresh() },
    )

    Spacer(modifier = Modifier.height(KitSpace.xxl))
}

/**
 * The glog verbosity of the process that writes the logs, cycling
 * Default -> Verbose -> Trace on tap.
 *
 * The value shown is the one the device reports, never the one last asked for.
 * A set can be clamped by the sdk or refused outright by a hosted device, and
 * neither throws -- so a level that failed to apply has to be visible here
 * rather than assumed, or the user reproduces a fault believing they are
 * capturing V(1) contract accounting and exports a bundle that has none.
 *
 * "Unavailable" is not the same as level 0: it means there is no device to ask
 * yet, so the row is inert rather than reporting a default that is not in
 * force.
 */
@Composable
private fun DeveloperVerbositySetting(
    level: Long?,
    onSelect: (Long) -> Unit,
) {
    val named = logVerbosityLevel(level)
    val name = when (named) {
        LogVerbosityLevel.DEFAULT -> R.string.dev_log_verbosity_default
        LogVerbosityLevel.VERBOSE -> R.string.dev_log_verbosity_verbose
        LogVerbosityLevel.TRACE -> R.string.dev_log_verbosity_trace
        null -> R.string.dev_log_verbosity_unavailable
    }
    // the detail line names what this level buys, so the cost of the next step
    // is read before it is taken rather than discovered in the bundle
    val detail = when (named) {
        LogVerbosityLevel.DEFAULT -> R.string.dev_log_verbosity_default_detail
        LogVerbosityLevel.VERBOSE -> R.string.dev_log_verbosity_verbose_detail
        LogVerbosityLevel.TRACE -> R.string.dev_log_verbosity_trace_detail
        null -> R.string.dev_log_verbosity_unavailable_detail
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            // inert with no device: there is nothing to set the level on, and
            // a tap that appeared to work would leave the row claiming a level
            // nothing is running at
            .clickable(enabled = level != null) {
                onSelect(nextLogVerbosity(level ?: LOG_VERBOSITY_DEFAULT))
            }
            .padding(vertical = KitSpace.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.fillMaxWidth(0.72f)) {
            Text(
                stringResource(id = R.string.dev_log_verbosity),
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
            )
            Text(
                stringResource(id = detail),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        Text(
            // the number as well as the name -- it is what the sdk reports and
            // what a support thread compares against the bundle's manifest,
            // and it is the only place a level outside the sdk's range shows
            if (level == null) {
                stringResource(id = name)
            } else {
                logVerbosityValueLabel(level, stringResource(id = name))
            },
            style = MaterialTheme.typography.bodyLarge,
            // a level that records real destinations is not an ordinary
            // setting value, and must not read as one
            color = when {
                level == null -> TextMuted
                logVerbosityRecordsDestinations(level) -> TextDanger
                else -> BlueMedium
            },
        )
    }
}

/**
 * Which address family the control plane dials over, cycling Automatic ->
 * Force IPv4 -> Force IPv6 on tap.
 *
 * Unlike [DeveloperVerbositySetting] this row is always live. That row is
 * inert without a device because there is no process to set a log level on;
 * this policy is process-global sdk state that is always answerable, and the
 * row has to work signed out and with the tunnel down -- those are the states
 * a user is in when the api is unreachable, which is the only reason to reach
 * for it.
 *
 * The value shown is the policy the sdk reports and never a demotion the sdk
 * made on its own: a row that read "Force IPv4" because the heuristic fired
 * could not be set back to Automatic. The demotion is named in the detail
 * line instead, so Automatic does not look identical whether it has fired or
 * not.
 */
@Composable
private fun DeveloperIpFamilySetting(
    policy: Long,
    status: String,
    onSelect: (Long) -> Unit,
) {
    val name = ipFamilyNameResource(policy)
    val detail = ipFamilyDetailResource(policy, status)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(nextIpFamilyPolicy(policy)) }
            .padding(vertical = KitSpace.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.fillMaxWidth(0.72f)) {
            Text(
                stringResource(id = R.string.dev_ip_family),
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
            )
            Text(
                // the demoted variant is a %1$s format string; the quiet one
                // ignores the argument
                stringResource(id = detail, status),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        Text(
            stringResource(id = name),
            style = MaterialTheme.typography.bodyLarge,
            // a forced family is not an ordinary setting value: it overrides
            // the judgement that keeps a user on a working path, and it is
            // what will strand them on the next network that lacks it
            color = if (clampIpFamilyPolicy(policy) == IP_FAMILY_AUTO) BlueMedium else TextDanger,
        )
    }
}

/**
 * A short label that actually distinguishes one exit from another.
 *
 * Client ids are ULIDs, so the leading characters encode creation time. The
 * channels in a window are opened within milliseconds of each other, so a
 * leading substring renders every row identical. The random component is in the
 * tail.
 */
fun exitLabel(exit: Exit): String {
    val clientId = exit.clientId.toString()
    return clientId.takeLast(8)
}

/** Sub-second as ms; otherwise seconds or minutes. */
fun formatDurationMillis(millis: Long): String = when {
    millis < 1000L -> "${millis}ms"
    millis < 60_000L -> {
        val seconds = millis / 1000.0
        if (seconds == seconds.toLong().toDouble()) "${seconds.toLong()}s" else "${seconds}s"
    }
    else -> "${millis / 60_000L}m"
}

/**
 * Blast radius is a ratio, not a count -- 4.0 connections per failure is a
 * different claim from 4 -- so it keeps one decimal rather than rounding to an
 * integer that would hide a change between, say, 4.0 and 4.4.
 */
fun formatBlastRadius(value: Double): String = String.format(Locale.US, "%.1f", value)

/** A read-only counter row: label and detail, with the value at the end. */
@Composable
private fun DeveloperMetric(
    label: String,
    detail: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = KitSpace.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.fillMaxWidth(0.6f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        Text(value, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
    }
}

@Composable
private fun DeveloperAction(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Text(
        label,
        style = MaterialTheme.typography.bodyMedium,
        // a disabled action has to look disabled: an active-looking control
        // that silently does nothing reads as a broken app, and here the
        // "nothing" is deliberate (an empty selection, or an export already
        // running)
        color = if (enabled) BlueMedium else TextMuted,
        modifier = Modifier
            .padding(vertical = KitSpace.s)
            .clickable(enabled = enabled, onClick = onClick),
    )
}

@Composable
private fun DeveloperExitRow(exit: Exit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = KitSpace.xs)
            .background(MainTintedBackgroundBase, KitShape.small)
            .padding(KitSpace.m),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                // client ids are ULIDs: the leading characters encode creation
                // time, so channels opened in the same millisecond share a
                // prefix and a leading substring makes them indistinguishable.
                // the entropy is in the tail.
                exitLabel(exit),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
            )
            Text(
                stringResource(id = R.string.dev_exit_flows, exit.flowCount),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }

        // window type, tier, warning state and lifecycle parts, each word a
        // string resource except the sdk's own tokens (see exitStateTexts)
        val state = exitStateTexts(
            ExitStateFields(
                windowType = exit.windowType,
                tier = exit.tier,
                effectiveTier = exit.effectiveTier,
                quarantined = exit.quarantined,
                warning = exit.warning,
                warningCause = exit.warningCause,
                done = exit.done,
                p2pOnly = exit.p2pOnly,
                proven = exit.proven,
            )
        ).map { text ->
            when (text) {
                is ExitStateText.Resource -> stringResource(text.id, *text.formatArgs.toTypedArray())
                is ExitStateText.SdkToken -> text.token
            }
        }.joinToString(" · ")
        Text(state, style = MaterialTheme.typography.bodySmall, color = TextMuted)

        // shown only when the exit has reported upstream dials it could not
        // open in the recent window -- the out-of-capacity signal the re-race
        // acts on
        if (exit.dialFailureCount > 0) {
            Text(
                stringResource(id = R.string.dev_exit_dial_failures, exit.dialFailureCount),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }

        // the provider's security rules generation, once its first diagnostics
        // arrive. An exit with a lower number than the others runs older rules
        val policyGenerationText = when (
            val policyGenerationLine = exitPolicyGenerationLine(
                providerDiagnosticsAvailable = exit.providerDiagnosticsAvailable,
                providerSecurityPolicyGeneration = exit.providerSecurityPolicyGeneration,
            )
        ) {
            is ExitPolicyGenerationLine.Known ->
                stringResource(id = R.string.dev_exit_policy_generation, policyGenerationLine.generation)
            ExitPolicyGenerationLine.Unknown ->
                stringResource(id = R.string.dev_exit_policy_generation_unknown)
            null -> null
        }
        if (policyGenerationText != null) {
            Text(policyGenerationText, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
    }
}

@Composable
private fun SidecarShellSetting(
    on: Boolean,
    setOn: (Boolean) -> Unit,
) {
    Spacer(modifier = Modifier.height(KitSpace.l))
    URTextInputLabel(text = stringResource(id = R.string.dev_sidecar_debug))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = KitSpace.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(id = R.string.dev_sidecar_shell), style = MaterialTheme.typography.bodyMedium)
        URSwitch(
            checked = on,
            toggle = { setOn(!on) },
        )
    }
}

/**
 * The sidecar's line: its state in a person's words (SidecarStatePresentation),
 * the sdk's message where a refusal carried one, shown as the sdk wrote it,
 * then the core's own state and reason as GetState and GetStateReason name
 * them, and this sidecar's id once it has one.
 */
@Composable
private fun SidecarHostLine(
    state: SidecarHostState,
    detail: SidecarHostDetail,
) {
    val words = sidecarStateWords(state)
    Column(modifier = Modifier.padding(bottom = KitSpace.s)) {
        Text(stringResource(id = words.lineId), style = MaterialTheme.typography.bodyMedium)
        val message = words.message.ifEmpty { detail.message }
        if (message.isNotEmpty()) {
            Text(message, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        if (detail.coreState.isNotEmpty()) {
            Text(
                stringResource(id = R.string.dev_sidecar_core_state, detail.coreState),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        if (detail.coreReason.isNotEmpty()) {
            Text(
                stringResource(id = R.string.dev_sidecar_core_reason, detail.coreReason),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        Text(
            if (detail.sidecarId.isNotEmpty()) {
                stringResource(id = R.string.dev_sidecar_id, detail.sidecarId)
            } else {
                stringResource(id = R.string.dev_sidecar_no_id)
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
}

@Preview
@Composable
private fun SidecarHostLineOnlinePreview() {
    URNetworkTheme {
        SidecarHostLine(
            state = SidecarHostState.Online,
            detail = SidecarHostDetail(coreState = "online", sidecarId = "0a0b0c0d-0e0f-4a1b-8c2d-3e4f5a6b7c8d"),
        )
    }
}

@Preview
@Composable
private fun SidecarHostLineNotPreviewPreview() {
    URNetworkTheme {
        SidecarHostLine(
            state = SidecarHostState.Unavailable(
                SidecarHostState.UNAVAILABLE_NOT_PREVIEW,
                "This network cannot hold sidecar clients yet.",
            ),
            detail = SidecarHostDetail(
                coreState = "unenrolled",
                message = "This network cannot hold sidecar clients yet.",
            ),
        )
    }
}

@Preview
@Composable
private fun SidecarHostLineSessionEndedPreview() {
    URNetworkTheme {
        SidecarHostLine(
            state = SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_SESSION_ENDED),
            detail = SidecarHostDetail(
                coreState = "unenrolled",
                coreReason = "session_ended",
                sidecarId = "0a0b0c0d-0e0f-4a1b-8c2d-3e4f5a6b7c8d",
            ),
        )
    }
}

@Composable
private fun EarningsSampleDataSettings() {
    // observe the flags through their version so the switches redraw on toggle
    val version by EarningsDebugFlags.version.collectAsState()

    Spacer(modifier = Modifier.height(KitSpace.l))
    URTextInputLabel(text = "Earnings (debug)")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = KitSpace.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Sample protocol data", style = MaterialTheme.typography.bodyMedium)
        URSwitch(
            checked = EarningsDebugFlags.useSampleData,
            toggle = { EarningsDebugFlags.setUseSampleData(!EarningsDebugFlags.useSampleData) },
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = KitSpace.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Sample gas key unfunded (v$version)", style = MaterialTheme.typography.bodyMedium)
        URSwitch(
            checked = EarningsDebugFlags.sampleGasUnfunded,
            enabled = EarningsDebugFlags.useSampleData,
            toggle = { EarningsDebugFlags.setSampleGasUnfunded(!EarningsDebugFlags.sampleGasUnfunded) },
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = KitSpace.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Sample starts without a wallet", style = MaterialTheme.typography.bodyMedium)
        URSwitch(
            checked = EarningsDebugFlags.sampleStartDisconnected,
            enabled = EarningsDebugFlags.useSampleData,
            toggle = { EarningsDebugFlags.setSampleStartDisconnected(!EarningsDebugFlags.sampleStartDisconnected) },
        )
    }
}
