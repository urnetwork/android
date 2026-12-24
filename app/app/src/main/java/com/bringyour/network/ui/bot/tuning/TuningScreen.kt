package com.bringyour.network.ui.bot.tuning

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** From how many models on a search helps. */
private const val SEARCH_FROM = 13

/**
 * Settings > Models > Tuning: finds, for a model the person has, the settings
 * that solve more for less. The models by what pays for them, and one model's
 * page beside the list or over it. They are this device's, or those of another
 * computer of the person, which then runs them.
 */
@Composable
internal fun TuningScreen(onBack: () -> Unit, openSupport: (() -> Unit)? = null, viewModel: TuningViewModel = hiltViewModel()) {
    val host by viewModel.host.collectAsState()
    val ui = viewModel.list.shown() ?: TuningUi(read = pageReadOf(host))
    var device by rememberSaveable { mutableStateOf("") }
    var model by rememberSaveable { mutableStateOf("") }
    // a controller that was opened anew looks at this device, and takes another once it has read of it
    LaunchedEffect(viewModel.list.holder, device, ui.devices) { viewModel.setDevice(device) }
    val opened = if (model.isEmpty()) {
        null
    } else {
        remember(viewModel, device, model) { viewModel.open(device, model) }.shown()
            ?: ModelTuningUi(read = pageReadOf(host), name = ui.rows.find { it.key == model }?.name.orEmpty())
    }
    // a closed page follows nothing any more
    LaunchedEffect(model) { if (model.isEmpty()) viewModel.leave() }
    TuningFrame(
        ui, viewModel, opened, viewModel.actions, model,
        onOpen = { model = it },
        onBack = onBack,
        openSupport = openSupport,
        host = host,
        onDevice = {
            // the open page is about the computer that was chosen before
            if (it != device) model = ""
            device = it
        },
    )
}

/** The pages over their values. [model] is the row whose page is open, "" for none. */
@Composable
internal fun TuningFrame(
    ui: TuningUi,
    actions: TuningActions,
    opened: ModelTuningUi?,
    modelActions: ModelTuningActions,
    model: String,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    openSupport: (() -> Unit)? = null,
    host: SidecarHostState = SidecarHostState.Online,
    onDevice: (String) -> Unit = {},
) {
    val beside = LocalWindowLayout.current.isMediumWidthOrWider
    val sending = opened?.send != null
    val close = { if (sending) modelActions.closeSend() else onOpen("") }
    val covered = opened != null && !beside
    if (opened != null && beside) BackHandler(onBack = close)
    KitScreen(
        title = when {
            !covered -> stringResource(R.string.tuning_title)
            sending -> stringResource(R.string.tuning_send_title)
            else -> opened?.name.orEmpty()
        },
        onBack = if (covered) close else onBack,
    ) {
        KitPanes(
            detail = if (opened == null) null else ({ ModelTuningPage(opened, modelActions, openSupport, host, named = beside) }),
            onCloseDetail = close,
        ) {
            TuningList(ui, actions, model, onOpen, host, onDevice)
        }
    }
    opened?.let { ModelTuningSheets(it, modelActions, host) }
}

@Composable
private fun TuningList(
    ui: TuningUi,
    actions: TuningActions,
    model: String,
    onOpen: (String) -> Unit,
    host: SidecarHostState,
    onDevice: (String) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val failed = stringResource(R.string.models_unread)
    val away = tuningAwayWords(ui.read.errorId, ui.device)
    val words = pageWords(
        ui.read, host, empty = stringResource(R.string.bot_run_models_empty), failed = away ?: failed, unavailable = away,
    )
    val line = stringResource(if (ui.runsHere) R.string.tuning_line else R.string.tuning_elsewhere)
    val titles = ui.groups.map { tuningGroupWords(it, ui.device) }
    val byGroup = remember(ui.rows) { ui.rows.groupBy { it.groupKey } }
    KitColumn {
        note(line, "line")
        if (ui.devices.isNotEmpty() || ui.device != null) group("device") { TuningDeviceRow(ui, onDevice) }
        read(ui.read.shown, words, actions::refresh, skeletonRows = 6) {
            if (SEARCH_FROM <= ui.groups.sumOf { it.count } || ui.query.isNotEmpty()) {
                block("search") { TuningSearch(ui.query, actions::setQuery) }
            }
            if (ui.noMatch) block("none") { KitMessage(stringResource(R.string.picker_none), inCard = true) }
            ui.groups.forEachIndexed { index, group ->
                val held = byGroup[group.key].orEmpty()
                if (held.isEmpty()) return@forEachIndexed
                title(titles[index], "group:" + group.key)
                rows(held, { it.key }) { row ->
                    KitRow(
                        title = row.name,
                        supporting = tuningRowWords(row, ui.device, locale),
                        selected = row.key == model,
                        end = tuningEnd(row.state),
                        onClick = { onOpen(row.key) },
                    )
                }
            }
            more(ui.more, failed, onMore = actions::loadOlder)
        }
    }
}

/** Whose tunings the page shows, and the choice of another of the person's computers. */
@Composable
private fun TuningDeviceRow(ui: TuningUi, onDevice: (String) -> Unit) {
    var asks by rememberSaveable { mutableStateOf(false) }
    val runsOn = stringResource(R.string.bot_agent_runs_on)
    KitRow(
        title = runsOn,
        supporting = ui.device?.takeIf { it.status == Sdk.SidecarHarnessNotAnswering }?.let { tuningDeviceStatus(it.status) },
        end = KitEnd.Go(ui.device?.let { tuningDeviceName(it) } ?: stringResource(R.string.bot_run_this_device)),
        onClick = { asks = true },
    )
    if (!asks) return
    KitSheet(title = runsOn, onDismiss = { asks = false }) {
        TuningDeviceChoice(ui) {
            asks = false
            onDevice(it)
        }
    }
}

/** This device and the person's other computers, each with how it is. One that this device may not open can't be chosen. */
@Composable
internal fun TuningDeviceChoice(ui: TuningUi, onDevice: (String) -> Unit) {
    KitGroup {
        KitRow(stringResource(R.string.bot_run_this_device), end = KitEnd.Choice(ui.device == null), onClick = { onDevice("") })
        ui.devices.forEach { device ->
            val chosen = device.key == ui.device?.key
            KitRow(
                title = tuningDeviceName(device),
                supporting = tuningDeviceStatus(device.status),
                end = KitEnd.Choice(chosen),
                enabled = chosen || device.status != Sdk.SidecarHarnessDenied,
                onClick = { onDevice(device.key) },
            )
        }
    }
}

/** What needs a look in the list: a tuning that runs, or that waits. */
@Composable
private fun tuningEnd(state: String): KitEnd = when (state) {
    Sdk.SidecarTuningRunning -> KitEnd.Go(stringResource(R.string.bot_harnesses_working), KitDot.Working)
    Sdk.SidecarTuningPaused -> KitEnd.Go(stringResource(R.string.burner_paused), KitDot.Waiting)
    else -> KitEnd.Go()
}

@Composable
private fun TuningSearch(query: String, onQuery: (String) -> Unit) {
    // the field is the person's while they type; the controller's answer comes back a moment later
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    KitSearch(
        field,
        onChange = {
            val changed = it.text != field.text
            field = it
            if (changed) onQuery(it.text)
        },
        label = stringResource(R.string.burner_search_title),
    )
}
