package com.bringyour.network.ui.bot.sessions

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.deletions.HiddenTextsUi
import com.bringyour.network.ui.burner.deletions.HiddenTextsViewModel
import com.bringyour.network.ui.burner.deletions.hiddenTextsRow
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.bot.harnesses.harnessDeniedWords
import com.bringyour.network.ui.bot.run.withReason
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStaleLine
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pagePercent
import com.bringyour.network.ui.kit.pageHostAction
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageStale
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.shown
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay
import com.bringyour.network.ui.kit.KitHeldMenu
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseRoute

/** What T9 hands to the run screen (T1), which holds the session. */
internal interface BotSessionsRunActions {
    // T11 over the run: T1's Compact sheet for its current session
    fun compact()

    // T1's /new: the next message starts a session on this device
    fun newSession()

    // T1 takes [agentId], an agent of this device's Harness, as its session
    fun select(agentId: String)

    fun file(path: String, agentId: String)
}

/**
 * T9 (DESIGN-UI T9) over [viewModel]: every session newest first with search
 * over what was said in them, going on with one here (T10), watching one that
 * another device runs, Compact on the current one (T11, T1's sheet), and New
 * session. [currentAgent] is T1's session; [run] carries the person's choice
 * back to T1, after which [onBack] closes this page.
 */
@Composable
internal fun BotSessionsPage(
    viewModel: BotSessionsViewModel,
    // what /open looks for, "" for all
    words: String,
    currentAgent: String?,
    onModel: SwitchModel,
    run: BotSessionsRunActions,
    onJoin: (BotRemoteSessionRoute) -> Unit,
    onErase: (RecordEraseRoute) -> Unit,
    onBack: () -> Unit,
    onHiddenTexts: () -> Unit = {},
    hidden: HiddenTextsViewModel = hiltViewModel(),
) {
    val ui = viewModel.sidecar.shown()
    val host by viewModel.host.collectAsStateWithLifecycle()
    val actions = viewModel.actions
    val holder = viewModel.sidecar.holder
    val now = rememberMinute()
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    // a new controller is told again what the page says of itself
    LaunchedEffect(holder, today, zone) { actions.setDay(now, zone) }
    LaunchedEffect(holder, currentAgent) { actions.setCurrentAgent(currentAgent.orEmpty()) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(words)) }
    LaunchedEffect(holder) { if (query.text.isNotEmpty()) actions.setQuery(query.text) }

    fun leaveTo(open: () -> Unit) {
        open()
        onBack()
    }
    BotSessionsFrame(
        ui = ui,
        host = host.takeIf { ui == null },
        query = query,
        nowMillis = now,
        actions = actions,
        onQuery = {
            query = it
            actions.setQuery(it.text)
        },
        onBack = onBack,
        onCompact = { leaveTo(run::compact) },
        onNewSession = { leaveTo(run::newSession) },
        onFile = { file -> leaveTo { run.file(file.path, file.agentId) } },
        onJoin = { row -> onJoin(BotRemoteSessionRoute(row.harnessId, row.harnessAgentId, row.key, row.holderName, row.label)) },
        onErase = { row -> onErase(RecordEraseRoute(row.key)) },
        hidden = hidden.texts.shown(),
        onHiddenTexts = onHiddenTexts,
    )
    BotSessionSheets(ui, onModel, actions, onJoin) { agentId -> leaveTo { run.select(agentId) } }
}

/** The choice of a switch's model, which is made on a page of its own (T4): [chosen] is "" until it is, and [onTaken] says it was heard. */
internal class SwitchModel(val chosen: State<String>, val onTaken: () -> Unit, val onOpen: () -> Unit)

/**
 * What going on with a session opens over a page: Switch (T10), and at the
 * end the agent T1 takes, or [onJoin] for a run that another harness has open.
 */
@Composable
internal fun BotSessionSheets(
    ui: BotSessionsUi?,
    model: SwitchModel,
    actions: BotSessionsActions,
    onJoin: (BotRemoteSessionRoute) -> Unit,
    onOpen: (String) -> Unit,
) {
    val chosen = model.chosen.value
    LaunchedEffect(chosen, ui?.switching != null) {
        if (chosen.isNotEmpty()) {
            // where the switch is gone, so is the choice for it
            if (ui?.switching != null) actions.chooseModel(chosen)
            model.onTaken()
        }
    }
    val openAgent = ui?.openAgentId.orEmpty()
    LaunchedEffect(openAgent) {
        if (openAgent.isNotEmpty()) {
            actions.openTaken()
            onOpen(openAgent)
        }
    }
    val joined = ui?.joined
    LaunchedEffect(joined?.key) {
        if (joined != null) {
            // the page of the session has a link of its own
            actions.leaveJoined()
            onJoin(BotRemoteSessionRoute(joined.harnessId, runId = joined.key, holder = joined.holderName, label = joined.label))
        }
    }
    ui?.switching?.let { BotSwitchSheet(it, model.onOpen, actions) }
}

/** The clock the rows' times and headings are drawn against, once a minute. */
@Composable
private fun rememberMinute(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(MINUTE_MILLIS - System.currentTimeMillis() % MINUTE_MILLIS)
            value = System.currentTimeMillis()
        }
    }
    return now
}

private const val MINUTE_MILLIS = 60_000L

/** T9 drawn from state alone: search over the rows, the rows under when they last ran, and New session at the foot. */
@Composable
internal fun BotSessionsFrame(
    ui: BotSessionsUi?,
    host: SidecarHostState?,
    query: TextFieldValue,
    nowMillis: Long,
    actions: BotSessionsActions,
    onQuery: (TextFieldValue) -> Unit,
    onBack: () -> Unit,
    onCompact: () -> Unit,
    onNewSession: () -> Unit,
    onFile: (BotSessionFile) -> Unit,
    onJoin: (BotSessionItem) -> Unit = {},
    onErase: (BotSessionItem) -> Unit = {},
    hidden: HiddenTextsUi? = null,
    onHiddenTexts: () -> Unit = {},
) {
    val words = KitReadWords(
        empty = stringResource(R.string.bot_sessions_empty),
        failed = stringResource(R.string.bot_sessions_list_failed),
        unavailable = stringResource(
            if (host != null) sidecarStateWords(host).lineId else botSessionErrorWords(ui?.errorId, R.string.bot_sessions_history_unavailable),
        ),
        notAllowed = stringResource(R.string.bot_sessions_refused),
        stale = ui?.let { pageStale(it.shown, it.updatedAtMillis) },
        unavailableAction = host?.let { pageHostAction(it) },
    )
    val shown = when {
        host != null -> pageReadOf(host).shown
        else -> ui?.shown ?: KitShown(KitBody.Skeleton)
    }
    val periods = mapOf(
        "today" to stringResource(R.string.burner_today),
        "yesterday" to stringResource(R.string.burner_yesterday),
        "past_week" to stringResource(R.string.burner_search_past_week),
        "earlier" to stringResource(R.string.bot_sessions_earlier),
    )
    val thisDevice = stringResource(R.string.bot_run_this_device)
    val anotherDevice = stringResource(R.string.bot_sessions_another_device)
    val denied = harnessDeniedWords(ui?.joinDeniedBy.orEmpty())
    val searchLabel = stringResource(R.string.bot_sessions_search_field)
    val groups = (ui?.groupCounts.orEmpty()).mapValues { (period, count) ->
        stringResource(R.string.bot_sessions_group_count, periods[period].orEmpty(), count)
    }
    KitScreen(
        title = stringResource(R.string.bot_sessions_title),
        onBack = onBack,
        primary = if (host != null) null else KitAction(stringResource(R.string.bot_run_new_session), onClick = onNewSession),
    ) {
        KitWindowList(
            window = ui?.window.takeIf { host == null && shown.body == KitBody.Content } ?: KitWindow(emptyList(), KitNewest.First),
            failed = stringResource(R.string.bot_sessions_list_failed),
            onOlder = actions::loadOlder,
            onNewer = actions::loadNewer,
            onFollowing = actions::setAtNewest,
            groupTitle = { groups[it].orEmpty() },
            head = {
                hiddenTextsRow(hidden, onOpen = onHiddenTexts)
                if (ui != null && shown.body == KitBody.Content) {
                    if (0 < ui.sessionCount) {
                        block("search") { KitSearch(query, onQuery, searchLabel, onSearch = actions::search) }
                    }
                    if (ui.canFilter) {
                        block("devices") {
                            KitFilters(
                                ui.devices.map { KitOption(it.id, kitFacts(it.name.ifEmpty { if (it.here) thisDevice else anotherDevice }, kitCount(it.count)).orEmpty()) },
                                setOf(ui.deviceId),
                                onToggle = { actions.setDevice(if (it == ui.deviceId) "" else it) },
                            )
                        }
                    }
                    botSessionsSearchLine(ui, query.text)?.let { line ->
                        block("search:line") { BotSessionsSearchLine(line, ui, actions) { onQuery(TextFieldValue("", TextRange.Zero)) } }
                    }
                }
                read(shown, words, onRetry = actions::retry, skeletonRows = 5) {}
            },
        ) { row ->
            val erase = stringResource(R.string.record_erase_menu)
            KitHeldMenu(listOf(KitAction(erase, danger = true) { onErase(row) }), erase) { BotSessionRow(row, denied, nowMillis, actions, onCompact, onFile, onJoin) }
        }
    }
}

/** What the search came to where its rows alone don't say it; null where they do. */
@StringRes
internal fun botSessionsSearchLine(ui: BotSessionsUi, query: String): Int? = when (ui.search) {
    BotSessionsUi.SEARCH_FAILED -> R.string.bot_sessions_failed
    BotSessionsUi.SEARCH_UNAVAILABLE -> R.string.bot_sessions_history_unavailable
    BotSessionsUi.SEARCH_PARTIAL -> R.string.bot_sessions_partial
    "complete" -> R.string.bot_sessions_no_matches.takeIf { ui.window.rows.isEmpty() && query.isNotBlank() }
    else -> null
}

@Composable
private fun BotSessionsSearchLine(@StringRes line: Int, ui: BotSessionsUi, actions: BotSessionsActions, onClear: () -> Unit) {
    val action = if (ui.canRetrySearch) {
        KitAction(stringResource(R.string.retry), onClick = actions::search)
    } else {
        KitAction(stringResource(R.string.clear), onClick = onClear)
    }
    if (ui.window.rows.isEmpty()) KitMessage(stringResource(line), action = action) else KitStaleLine(stringResource(line), onRetry = action.onClick)
}

/** A refusal's sentence, by its SidecarSessionError* id. */
@StringRes
internal fun botSessionErrorWords(errorId: String?, @StringRes other: Int): Int = when (errorId) {
    "no_harness" -> R.string.bot_sessions_no_harness
    "session_live" -> R.string.bot_sessions_switch_live
    "session_live_unknown" -> R.string.bot_sessions_switch_live_unknown
    "session_not_held" -> R.string.bot_sessions_switch_not_held
    "session_context_refused" -> R.string.bot_sessions_switch_context
    "session_not_found" -> R.string.bot_sessions_switch_not_found
    "session_held" -> R.string.bot_sessions_switch_held
    else -> other
}

@Composable
internal fun botSessionName(label: String, key: String): String =
    label.ifEmpty { stringResource(R.string.bot_sessions_run_id, key.take(RUN_ID_SHOWN_CHAR_COUNT)) }

// as much of a run's id as tells two apart
private const val RUN_ID_SHOWN_CHAR_COUNT = 8

/**
 * One session: its name, who has it in use or where it last ran, when, and
 * the one thing to do with it, which a tap anywhere on the row does. Under it
 * are the files a search found named in it, by their exact paths.
 */
@Composable
private fun BotSessionRow(
    row: BotSessionItem,
    // why a session of another device can't be joined from here, null where it can
    denied: String?,
    nowMillis: Long,
    actions: BotSessionsActions,
    onCompact: () -> Unit,
    onFile: (BotSessionFile) -> Unit,
    onJoin: (BotSessionItem) -> Unit,
) {
    val another = stringResource(R.string.bot_sessions_another_device)
    val locale = LocalConfiguration.current.locales[0]
    val context = LocalContext.current
    val where = when {
        row.held -> stringResource(R.string.bot_sessions_join_holder, row.holderName.ifEmpty { another })
        row.inUseHere -> stringResource(R.string.bot_sessions_in_use_here)
        row.here -> stringResource(R.string.bot_run_this_device)
        else -> row.deviceName.ifEmpty { another }
    }
    // under Yesterday the hour alone: the heading says the day
    val time = row.lastMillis.takeIf { 0 < it }?.let { if (row.group == "yesterday") DateUtils.formatDateTime(context, it, DateUtils.FORMAT_SHOW_TIME) else pageTime(it, nowMillis) }
    val choose = { actions.choose(row) }
    // where the network's setting is the reason, trying again changes nothing
    val refused = denied.takeIf { row.held && row.action == "unavailable" }
    Column {
        KitRow(
            title = botSessionName(row.label, row.key),
            supporting = withReason(kitFacts(
                stringResource(R.string.bot_sessions_current).takeIf { row.current },
                stringResource(R.string.sessions_not_checked).takeIf { row.notChecked },
                stringResource(R.string.remote_harnesses_state_unknown).takeIf { row.action == "unavailable" && refused == null },
                // "Current" says that it is in use
                if (row.current && row.here) stringResource(R.string.bot_run_this_device) else where,
                // how full the context is shows here only once it is a reason to compact; Compact's sheet always says it
                if (row.contextNearFull) stringResource(R.string.bot_sessions_context_used, pagePercent(row.contextPercent, locale)) else null,
                time.takeUnless { row.current },
            ).orEmpty(), if (row.cutOff) stringResource(R.string.bot_session_cut_off) else refused),
            // a long line loses its time first, never the device
            supportingExtra = time.takeIf { row.current },
            end = when (row.action) {
                "working" -> KitEnd.Status(KitDot.Working, stringResource(R.string.bot_harnesses_working))
                "compact" -> KitEnd.Act(KitAction(stringResource(R.string.bot_run_compact), onClick = onCompact))
                "join" -> KitEnd.Act(KitAction(stringResource(R.string.bot_sessions_join)) { onJoin(row) })
                "open", "switch" -> KitEnd.Act(KitAction(stringResource(R.string.bot_sessions_switch), onClick = choose))
                "unavailable" -> if (refused != null) KitEnd.None else KitEnd.Act(KitAction(stringResource(R.string.retry), onClick = actions::retry))
                else -> KitEnd.None
            },
        )
        row.files.forEach { file ->
            KitRow(
                title = file.path.substringAfterLast('/'),
                supporting = file.path,
                end = KitEnd.Go(),
                onClick = { onFile(file) },
            )
        }
    }
}
