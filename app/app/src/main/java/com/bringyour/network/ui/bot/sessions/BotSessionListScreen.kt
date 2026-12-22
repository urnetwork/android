package com.bringyour.network.ui.bot.sessions

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.InstalledSkills
import com.bringyour.network.ui.bot.programs.ProgramsViewModel
import com.bringyour.network.ui.bot.programs.SkillPageModel
import com.bringyour.network.ui.bot.programs.SkillScreen
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.bot.BotModelEntry
import com.bringyour.network.ui.bot.BotModels
import com.bringyour.network.ui.bot.agents.botAgentsAgo
import com.bringyour.network.ui.bot.botModelShortName
import com.bringyour.network.ui.bot.harnesses.RemoteHarnessesActions
import com.bringyour.network.ui.bot.harnesses.RemoteHarnessesSection
import com.bringyour.network.ui.bot.harnesses.RemoteHarnessesUi
import com.bringyour.network.ui.bot.harnesses.RemoteHarnessesViewModel
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.expandableRow
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

/** What T9 hands to the run screen (T1), which holds the session. */
internal interface BotSessionListRunActions {
    // T11 over the run: T1's Compact sheet for its current session
    fun compact()

    // T1's /new: the next message starts a session on this device
    fun newSession()

    // T1 takes [agentId], an agent of this device's Harness, as its session
    fun select(agentId: String)

    fun file(path: String, agent: String) = Unit
}

/**
 * T9 (DESIGN-UI T9) over [viewModel]: every session newest first, each naming
 * its agent and where it last ran, Switch (T10, ContinuePlan's answer shown
 * before Continue), Compact on the current one (T11, T1's sheet), and New
 * session. [currentAgent] is T1's session; [run] carries the person's choice
 * back to T1, after which [onBack] closes this page.
 */
@Composable
internal fun BotSessionListPage(
    viewModel: BotSessionListViewModel,
    currentAgent: String?,
    run: BotSessionListRunActions,
    onBack: () -> Unit,
) {
    LifecycleResumeEffect(viewModel) {
        viewModel.show(BotSessionListScreenModel.PAGE_LIST)
        onPauseOrDispose { viewModel.hide(BotSessionListScreenModel.PAGE_LIST) }
    }
    LaunchedEffect(viewModel, currentAgent) { viewModel.setCurrent(currentAgent) }
    val searching = remember(viewModel) { mutableStateOf(false) }
    if (searching.value) {
        BotSessionsRoute(
            owner = viewModel.searchOwner,
            onBack = { searching.value = false },
            onFile = { path, agent ->
                run.file(path, agent)
                onBack()
            },
        )
        return
    }
    val ui = viewModel.model.ui
    val selected = ui.selected
    LaunchedEffect(selected) {
        if (selected != null) {
            viewModel.selectedTaken()
            run.select(selected)
            onBack()
        }
    }
    BotSessionListFrame(
        ui = ui,
        nowMillis = rememberBotSessionsNow(viewModel.settings),
        settings = viewModel.settings,
        actions = viewModel.actions,
        onBack = onBack,
        onSearch = {
            viewModel.searchOwner.refresh()
            searching.value = true
        },
        onCompact = {
            run.compact()
            onBack()
        },
        onNewSession = {
            run.newSession()
            onBack()
        },
    )
    ui.switch?.let { BotSwitchSheet(it, ui.models, viewModel.settings, viewModel.actions) }
    ui.joined?.let { BotSessionJoinSheet(it, viewModel.actions) }
}

/** The clock the rows' times are drawn against, ticking at [BotSessionListSettings.clockTickMillis]. */
@Composable
internal fun rememberBotSessionsNow(settings: BotSessionListSettings): Long {
    val now by produceState(System.currentTimeMillis(), settings) {
        while (true) {
            delay(settings.clockTickMillis.coerceAtLeast(1_000))
            value = System.currentTimeMillis()
        }
    }
    return now
}

/**
 * T9 in its frame, on the kit's parts and drawn from state alone: every
 * session newest first, search in the bar, and New session at the foot. Past
 * twelve sessions a phone opens the latest group and the current session's,
 * and folds the rest under their counts.
 */
@Composable
internal fun BotSessionListFrame(
    ui: BotSessionListUi,
    nowMillis: Long,
    settings: BotSessionListSettings,
    actions: BotSessionListActions,
    onBack: () -> Unit,
    onCompact: () -> Unit,
    onNewSession: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    onSearch: () -> Unit = {},
) {
    val host = ui.host
    val rows = (ui.sessions as? BotSessionPart.Ready)?.value
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val sections = rememberBotSessionSections(rows.orEmpty(), today, zone, settings)
    val folds = rememberKitFolds(rows.orEmpty().size)
    val shown = when {
        host != null || ui.sessions == BotSessionPart.NoHarness -> KitShown(KitBody.Unavailable)
        ui.sessions == BotSessionPart.Failed -> KitShown(KitBody.Failed, retry = true)
        rows == null -> KitShown(KitBody.Skeleton)
        else -> KitShown(if (rows.isEmpty()) KitBody.Empty else KitBody.Content)
    }
    val words = KitReadWords(
        empty = stringResource(id = R.string.bot_sessions_empty),
        failed = stringResource(id = R.string.bot_sessions_list_failed),
        unavailable = stringResource(id = host?.let { sidecarStateWords(it).lineId } ?: R.string.bot_sessions_no_harness),
    )
    KitScreen(
        title = stringResource(id = R.string.bot_sessions_title),
        onBack = onBack,
        action = if (host != null) null else {
            KitAction(stringResource(id = R.string.bot_sessions_search_field), icon = Icons.Outlined.Search, onClick = onSearch)
        },
        foot = if (host != null) null else {
            {
                KitButton(
                    KitAction(stringResource(id = R.string.bot_run_new_session), onClick = onNewSession),
                    KitWeight.Primary,
                    fill = true,
                )
            }
        },
    ) {
        KitColumn {
            read(shown, words, onRetry = actions::retry, skeletonRows = 5) {
                sections(sections, folds, key = { "run:" + it.runId }, selected = { it.current }, plainWhenSmall = true) { row ->
                    BotSessionItem(row, nowMillis, settings, actions, onCompact)
                }
            }
        }
    }
}

// the rows under the names of when they last ran, worked out only when they or the day change
@Composable
private fun rememberBotSessionSections(
    rows: List<BotSessionRow>,
    today: LocalDate,
    zone: ZoneId,
    settings: BotSessionListSettings,
): List<KitSection<BotSessionRow>> {
    val names = mapOf(
        BotSessionsPeriod.Today to stringResource(id = R.string.burner_today),
        BotSessionsPeriod.Yesterday to stringResource(id = R.string.burner_yesterday),
        BotSessionsPeriod.PastWeek to stringResource(id = R.string.burner_search_past_week),
        BotSessionsPeriod.Earlier to stringResource(id = R.string.bot_sessions_earlier),
    )
    return remember(rows, today, zone, settings, names) {
        botSessionGroups(rows, today, zone, settings).map { group ->
            KitSection(key = group.period.toString(), title = names[group.period].orEmpty(), items = group.rows)
        }
    }
}

/**
 * One session of T9: its name, who has it in use or where it last ran, when,
 * and the one thing to do with it, which a tap anywhere on the row does.
 * Switch, Join and Compact ask on their sheet first (T10, T11); a session this
 * device's harness already holds becomes the current one, and nothing moves.
 */
@Composable
private fun BotSessionItem(
    row: BotSessionRow,
    nowMillis: Long,
    settings: BotSessionListSettings,
    actions: BotSessionListActions,
    onCompact: () -> Unit,
) {
    val holder = row.holder
    val percent = row.contextPercent
    val where = when {
        holder != null -> stringResource(id = R.string.bot_sessions_join_holder, holder)
        row.inUseHere -> stringResource(id = R.string.bot_sessions_in_use_here)
        row.here -> stringResource(id = R.string.bot_run_this_device)
        else -> stringResource(id = R.string.bot_sessions_another_device)
    }
    KitRow(
        title = row.label.ifEmpty { stringResource(id = R.string.bot_sessions_run_id, row.runId.take(settings.runIdShownCharCount)) },
        supporting = kitFacts(
            stringResource(id = R.string.bot_sessions_current).takeIf { row.current },
            stringResource(id = R.string.remote_harnesses_state_unknown).takeIf { row.action == BotSessionAction.UNAVAILABLE },
            where,
            // how full the context is shows here only once it is a reason to compact; Compact's sheet always says it
            if (row.current && percent != null && settings.contextWarnPercent <= percent) {
                stringResource(id = R.string.bot_run_compact_context, row.contextTokens, row.contextWindow)
            } else {
                null
            },
            row.lastMillis?.let { botAgentsAgo(it, nowMillis) },
        ),
        end = when (row.action) {
            BotSessionAction.WORKING -> KitEnd.Status(KitDot.Working, stringResource(id = R.string.bot_harnesses_working))
            BotSessionAction.COMPACT -> KitEnd.Act(KitAction(stringResource(id = R.string.bot_run_compact), onClick = onCompact))
            BotSessionAction.JOIN ->
                KitEnd.Act(KitAction(stringResource(id = R.string.bot_sessions_join), onClick = { actions.choose(row) }))
            BotSessionAction.UNAVAILABLE -> KitEnd.Act(KitAction(stringResource(id = R.string.retry), onClick = actions::retry))
            BotSessionAction.OPEN, BotSessionAction.SWITCH ->
                KitEnd.Act(KitAction(stringResource(id = R.string.bot_sessions_switch), onClick = { actions.choose(row) }))
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotSessionsTopBar(@StringRes titleId: Int, onBack: () -> Unit) {
    CenterAlignedTopAppBar(
        title = { Text(stringResource(id = titleId), style = TopBarTitleTextStyle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
    )
}

@Composable
private fun BotSessionsHostWords(host: SidecarHostState, modifier: Modifier) {
    val words = sidecarStateWords(host)
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(id = words.lineId), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
    }
}

// a part not built yet: its name and that it is coming, never a control that looks broken
@Composable
private fun BotSessionsComingRow(icon: ImageVector, @StringRes nameId: Int, @StringRes lineId: Int? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MainBorderBase, RoundedCornerShape(12.dp))
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = TextFaint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(id = nameId), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
            if (lineId != null) {
                Text(stringResource(id = lineId), style = MaterialTheme.typography.bodySmall, color = TextFaint)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(stringResource(id = R.string.coming_soon), style = MaterialTheme.typography.labelMedium, color = Pink)
    }
}

@Composable
private fun BotSessionsProgress() {
    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp, color = TextMuted)
    }
}

/** T10 over T9, or over the agent's card (T8) a run was opened from, as a sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotSwitchSheet(sheet: BotSwitchUi, models: BotModels?, settings: BotSessionListSettings, actions: BotSessionListActions) {
    FoldSafeModalBottomSheet(onDismissRequest = actions::dismissSwitch, containerColor = SheetBackground) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BotSwitchContent(sheet, models, settings, actions)
        }
    }
}

/**
 * T10: where the session last ran and where it will run, the model (offered
 * again where the old one can't run here), what carries over, and Switch,
 * which asks Continue once with what the plan shown was read for.
 */
@Composable
internal fun ColumnScope.BotSwitchContent(
    sheet: BotSwitchUi,
    models: BotModels?,
    settings: BotSessionListSettings,
    actions: BotSessionListActions,
) {
    val title = sheet.label.ifEmpty { stringResource(id = R.string.bot_sessions_run_id, sheet.spec.runId.take(settings.runIdShownCharCount)) }
    Text(
        stringResource(id = R.string.bot_sessions_switch_title, title),
        style = MaterialTheme.typography.titleMedium,
        color = TextOnBackground,
        modifier = Modifier.semantics { heading() },
    )
    Text(stringResource(id = R.string.bot_sessions_switch_line), style = MaterialTheme.typography.bodySmall, color = TextMuted)
    val plan = sheet.plan
    val refusal = sheet.refusal
    when {
        refusal != null -> {
            Text(stringResource(id = R.string.bot_sessions_switch_failed), style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
            if (refusal.isNotEmpty()) Text(refusal, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        plan == null -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TextMuted)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(id = R.string.bot_sessions_switch_planning), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        else -> {
            val where = stringResource(id = if (sheet.here) R.string.bot_run_this_device else R.string.bot_sessions_another_device)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MainTintedBackgroundBase)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                BotSwitchField(R.string.bot_sessions_switch_from, listOf(where, sheet.label).filter { it.isNotEmpty() }.joinToString(" · "))
                BotSwitchField(R.string.bot_sessions_switch_to, stringResource(id = R.string.bot_run_this_device))
                BotSwitchModelField(sheet, plan, models, actions)
            }
            if (!plan.previousModelHere) {
                val old = botModelShortName(sheet.oldModel, models?.entry(sheet.oldModel))
                Text(
                    stringResource(id = R.string.bot_sessions_switch_model_elsewhere, old),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (sheet.modelSet) TextMuted else Amber,
                )
            }
            if (sheet.choosing) BotSwitchModels(models, plan.model, actions)
            if (plan.tainted) BotSwitchWhy(Icons.Outlined.WarningAmber, Amber, R.string.bot_sessions_switch_tainted)
            if (plan.privateMark) BotSwitchWhy(Icons.Outlined.Lock, BlueMedium, R.string.bot_sessions_switch_private)
            if (plan.limitedUse) BotSwitchWhy(Icons.Outlined.Lock, BlueMedium, R.string.bot_sessions_switch_limited)
            if (plan.cut) BotSwitchWhy(Icons.Outlined.WarningAmber, TextMuted, R.string.bot_sessions_switch_cut)
            if (plan.live) BotSwitchWhy(Icons.Outlined.WarningAmber, Amber, R.string.bot_sessions_switch_live)
            if (!plan.live && plan.liveUnknown) BotSwitchWhy(Icons.Outlined.WarningAmber, Amber, R.string.bot_sessions_switch_live_unknown)
        }
    }
    sheet.failed?.let { failed ->
        Text(stringResource(id = R.string.bot_run_start_failed), style = MaterialTheme.typography.bodySmall, color = Red)
        if (failed.isNotEmpty()) Text(failed, style = MaterialTheme.typography.bodySmall, color = TextMuted)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        URButton(onClick = actions::switch, enabled = sheet.canSwitch, isProcessing = sheet.switching, modifier = Modifier.weight(1f)) { buttonTextStyle ->
            Text(stringResource(id = R.string.bot_sessions_switch_action), style = buttonTextStyle)
        }
        TextButton(enabled = !sheet.switching, onClick = actions::dismissSwitch) {
            Text(stringResource(id = R.string.cancel), color = TextMuted)
        }
    }
}

@Composable
private fun BotSwitchField(@StringRes labelId: Int, value: String) {
    Row(modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(id = labelId), style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.width(72.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// the model the new run takes: tapping it opens the models this device may use
@Composable
private fun BotSwitchModelField(sheet: BotSwitchUi, plan: BotSessionPlan, models: BotModels?, actions: BotSessionListActions) {
    val shown = if (sheet.modelSet) botModelShortName(plan.model, models?.entry(plan.model)) else ""
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, enabled = !sheet.switching, onClick = actions::toggleModels)
            .expandableRow(expanded = sheet.choosing, onToggle = actions::toggleModels),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(id = R.string.bot_run_models_title),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.width(72.dp),
        )
        Text(
            shown,
            style = MaterialTheme.typography.bodyMedium,
            color = Pink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            if (sheet.choosing) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = TextFaint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun BotSwitchModels(models: BotModels?, current: String, actions: BotSessionListActions) {
    val choices: List<BotModelEntry>? = models?.choices
    when {
        choices == null -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TextMuted)
        choices.isEmpty() -> Text(stringResource(id = R.string.bot_run_models_empty), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        else -> Column {
            choices.forEach { entry ->
                val chosen = entry.answers(current)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (chosen) MainTintedBackgroundBase else Color.Transparent)
                        .clickable(role = Role.Button) { actions.chooseModel(entry.name) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(botModelShortName(entry.name, entry), style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
                        if (entry.provider.isNotEmpty()) {
                            Text(entry.provider, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotSwitchWhy(icon: ImageVector, tint: Color, @StringRes textId: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.12f))
            .padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(id = textId), style = MaterialTheme.typography.bodySmall, color = TextOnBackground)
    }
}

/**
 * T2 (DESIGN-UI T2) over [viewModel] and [remote]: this device's harness, the
 * member's other devices from RemoteHarnesses() (RemoteHarnessesViewModel),
 * verified enclave rows when available, and Create remote harness (T3).
 */
@Composable
internal fun BotHarnessesPage(
    viewModel: BotSessionListViewModel,
    remote: RemoteHarnessesViewModel,
    programs: ProgramsViewModel,
    onTalk: ((String) -> Unit)?,
    onBack: () -> Unit,
    onCreate: () -> Unit,
) {
    LifecycleResumeEffect(viewModel, remote) {
        viewModel.show(BotSessionListScreenModel.PAGE_HARNESSES)
        remote.show()
        onPauseOrDispose {
            viewModel.hide(BotSessionListScreenModel.PAGE_HARNESSES)
            remote.hide()
        }
    }
    LifecycleResumeEffect(programs) {
        programs.show()
        onPauseOrDispose { programs.hide() }
    }
    val skills = programs.model.skills
    val page = skills.page
    if (page != null) {
        SkillScreen(page, skills, onTalk)
        return
    }
    BotHarnessesFrame(
        viewModel.model.ui, viewModel.actions, onBack, onCreate, remote.model.ui, remote.model,
        viewModel.remoteKey, openSkills = { skills.open() }, imports = skills,
    )
}

/** T2 in its frame, drawn from state alone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotHarnessesFrame(
    ui: BotSessionListUi,
    actions: BotSessionListActions,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    remote: RemoteHarnessesUi = RemoteHarnessesUi(),
    remoteActions: RemoteHarnessesActions = RemoteHarnessesActions {},
    remoteKey: BotHarnessKeyModel? = null,
    openSkills: (() -> Unit)? = null,
    imports: SkillPageModel? = null,
) {
    val host = ui.host
    Scaffold(
        containerColor = PageBackground,
        topBar = { BotSessionsTopBar(R.string.bot_harnesses_title, onBack) },
        bottomBar = {
            Column {
                if (host == null && openSkills != null) {
                    TextButton(onClick = openSkills, modifier = Modifier.tabletReadableColumn().fillMaxWidth()) {
                        Text(stringResource(R.string.skills_featured))
                    }
                }
                OutlinedButton(
                    onClick = onCreate,
                    modifier = Modifier.tabletReadableColumn().fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(stringResource(id = R.string.bot_harnesses_create))
                }
            }
        },
    ) { padding ->
        val body = Modifier.padding(padding).fillMaxSize()
        if (host != null) {
            BotSessionsHostWords(host, body)
            return@Scaffold
        }
        Column(
            modifier = body.tabletReadableColumn().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BotThisHarness(ui.harness, actions)
            if (imports != null) InstalledSkills(imports)
            if (remoteKey != null) BotHarnessKeyRegistration(remoteKey, (ui.harness as? BotSessionPart.Ready)?.value?.open == true)
            RemoteHarnessesSection(remote, remoteActions)
            if (!remote.enclavesListed) {
                BotSessionsComingRow(Icons.Outlined.Memory, R.string.bot_harnesses_enclaves, R.string.bot_harnesses_others_line)
            }
        }
    }
}

@Composable
private fun BotThisHarness(harness: BotSessionPart<BotHarnessSummary>, actions: BotSessionListActions) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MainBorderBase, RoundedCornerShape(12.dp))
            .heightIn(min = 56.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Memory, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(stringResource(id = R.string.bot_run_this_device), style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
            when (harness) {
                BotSessionPart.Loading -> Unit
                BotSessionPart.NoHarness -> Text(
                    stringResource(id = R.string.bot_harnesses_not_ready),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
                BotSessionPart.Failed -> Text(
                    stringResource(id = R.string.something_went_wrong),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
                is BotSessionPart.Ready -> {
                    val summary = harness.value
                    val state = stringResource(
                        id = when {
                            !summary.open -> R.string.bot_harnesses_not_ready
                            summary.working -> R.string.bot_harnesses_working
                            else -> R.string.bot_harnesses_ready
                        },
                    )
                    val line = if (summary.open) {
                        listOf(state, pluralStringResource(id = R.plurals.bot_harnesses_agents, count = summary.agentCount, summary.agentCount))
                            .joinToString(" · ")
                    } else {
                        state
                    }
                    Text(line, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }
        if (harness is BotSessionPart.Loading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TextMuted)
        }
        if (harness is BotSessionPart.Failed) {
            TextButton(onClick = actions::retry) { Text(stringResource(id = R.string.retry)) }
        }
        if (harness is BotSessionPart.Ready && harness.value.open) {
            // the busy dot: amber while an agent there works
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (harness.value.working) Amber else Green),
            )
        }
    }
}

/** T3 opens the signed launch review on the current enrolled device. */
@Composable
internal fun BotCreateHarnessFrame(@StringRes titleId: Int, @StringRes lineId: Int, onBack: () -> Unit) {
    BotSessionsPage(titleId, onBack) {
        Text(stringResource(id = lineId), style = MaterialTheme.typography.bodyLarge, color = TextMuted)
        Spacer(modifier = Modifier.height(8.dp))
        com.bringyour.network.ui.bot.balance.ComputeEnclaveOffer(indexer = false)
    }
}

/** Keep the existing placeholder for sections whose controls have yet to arrive. */
@Composable
internal fun BotComingFrame(@StringRes titleId: Int, @StringRes lineId: Int, onBack: () -> Unit) {
    BotSessionsPage(titleId, onBack) {
        Text(stringResource(id = R.string.coming_soon), style = MaterialTheme.typography.labelLarge, color = Pink)
        Spacer(modifier = Modifier.height(8.dp))
        Text(stringResource(id = lineId), style = MaterialTheme.typography.bodyLarge, color = TextMuted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotSessionsPage(@StringRes titleId: Int, onBack: () -> Unit, body: @Composable () -> Unit) {
    Scaffold(
        containerColor = PageBackground,
        topBar = { BotSessionsTopBar(titleId, onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .tabletReadableColumn()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            body()
        }
    }
}

/** Only ordinary prompts enter a joined session. The shared terminal remains on T1's local agent. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotSessionJoinSheet(ui: BotSessionJoinUi, actions: BotSessionListActions) {
    FoldSafeModalBottomSheet(onDismissRequest = actions::leaveJoin, containerColor = SheetBackground) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(id = R.string.bot_sessions_join_holder, ui.holder),
                style = MaterialTheme.typography.titleMedium,
            )
            when {
                ui.ended -> Text(stringResource(id = R.string.bot_agents_live_unavailable))
                !ui.attached -> BotSessionsProgress()
                else -> {
                    Text(stringResource(id = R.string.bot_sessions_join_scope))
                    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
                    val last = ui.messages.lastOrNull()?.sequence
                    LaunchedEffect(last) {
                        if (ui.messages.isNotEmpty()) scroll.scrollToItem(ui.messages.lastIndex)
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        state = scroll,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(ui.messages.size, key = { ui.messages[it].sequence }) { index ->
                            val message = ui.messages[index]
                            Column {
                                Text(
                                    if (message.person) stringResource(id = R.string.bot_agents_you)
                                    else stringResource(id = R.string.bot_sessions_agent, ui.label),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Text(message.text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    val draft = remember(ui.sent) { mutableStateOf("") }
                    OutlinedTextField(
                        value = draft.value,
                        onValueChange = { draft.value = it },
                        enabled = !ui.sending,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(id = R.string.bot_run_placeholder)) },
                    )
                    URButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !ui.sending && draft.value.isNotBlank(),
                        onClick = { actions.sendJoin(draft.value) },
                    ) { style -> Text(stringResource(id = R.string.send), style = style) }
                }
            }
            TextButton(onClick = actions::leaveJoin) { Text(stringResource(id = R.string.close)) }
        }
    }
}

/** Separate opt-in for outbound Harness connections. Listing devices never initiates it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotHarnessKeyRegistration(model: BotHarnessKeyModel, ready: Boolean) {
    when (model.stage) {
        BotHarnessKeyModel.Stage.IDLE, BotHarnessKeyModel.Stage.FAILED -> {
            if (model.stage == BotHarnessKeyModel.Stage.FAILED) {
                Text(stringResource(id = R.string.something_went_wrong), color = TextMuted)
            }
            OutlinedButton(onClick = model::preview, enabled = ready) {
                Text(stringResource(id = R.string.bot_harnesses_key_review))
            }
        }
        BotHarnessKeyModel.Stage.READING, BotHarnessKeyModel.Stage.FILING -> BotSessionsProgress()
        BotHarnessKeyModel.Stage.REGISTERED -> Text(stringResource(id = R.string.bot_harnesses_key_registered))
        BotHarnessKeyModel.Stage.REVIEW -> {
            val shown = model.details ?: return
            FoldSafeModalBottomSheet(onDismissRequest = { model.decide(shown, false) }, containerColor = SheetBackground) {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(id = R.string.bot_harnesses_key_confirm), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(id = R.string.bot_harnesses_key_scope))
                    Text(stringResource(id = R.string.network), style = MaterialTheme.typography.labelMedium)
                    Text(shown.network)
                    Text(stringResource(id = R.string.device), style = MaterialTheme.typography.labelMedium)
                    Text(shown.device)
                    Text(stringResource(id = R.string.bot_harnesses_key_fingerprint), style = MaterialTheme.typography.labelMedium)
                    Text(shown.fingerprint)
                    URButton(onClick = { model.decide(shown, true) }, modifier = Modifier.fillMaxWidth()) { style ->
                        Text(stringResource(id = R.string.bot_harnesses_key_confirm), style = style)
                    }
                    TextButton(onClick = { model.decide(shown, false) }) { Text(stringResource(id = R.string.cancel)) }
                }
            }
        }
    }
}
