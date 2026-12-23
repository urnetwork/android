package com.bringyour.network.ui.bot

import com.bringyour.network.ui.settings.privacy.RunPrivacy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.ui.bot.files.BotFileScreen
import com.bringyour.network.ui.bot.amplifiers.AmplifierEntry
import com.bringyour.network.ui.bot.amplifiers.AmplifierScope
import com.bringyour.network.ui.bot.amplifiers.RunCheckCard

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.PersonalGalleryPage
import com.bringyour.network.ui.bot.programs.PersonalGallery
import com.bringyour.network.ui.bot.models.ModelTask
import com.bringyour.network.ui.bot.models.title
import com.bringyour.network.ui.bot.attached.AttachedSessions
import com.bringyour.network.ui.bot.limit.PlanLimitActions
import com.bringyour.network.ui.bot.limit.PlanLimitCards
import com.bringyour.network.ui.bot.limit.PlanLimitUi
import com.bringyour.network.ui.bot.limit.planLimitActions
import com.bringyour.network.ui.bot.intent.QuestionCard
import com.bringyour.network.ui.bot.intent.WhatIUnderstood
import com.bringyour.network.ui.bot.intent.confirmedIntent
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenRoute
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenUi
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenViewModel
import com.bringyour.network.ui.bot.leftopen.botLeftOpenIndicator
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.components.LocalWindowLayout
import androidx.window.core.layout.WindowSizeClass
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import java.time.ZoneId
import kotlinx.coroutines.flow.drop
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.SheetBackground

/**
 * The Bot tab's run (T1): the pills above (this device's harness, the model,
 * the agents, the balance, the session and its context), the run as a
 * terminal, the slash commands, and the composer. The model pill opens
 * [openModels] (T4), the agent pill [openAgents] (T5), the balance pill
 * [openBalance] (T7), the harness pill [openHarnesses] (T2), the session pill
 * [openSessions] (T9) and the programs pill [openPrograms] (T13), where given.
 */
@Composable
internal fun BotRunScreen(
    viewModel: BotRunViewModel = hiltViewModel(),
    leftOpen: BotLeftOpenViewModel = hiltViewModel(),
    openModels: (() -> Unit)? = null,
    openBalance: (() -> Unit)? = null,
    openAgents: (() -> Unit)? = null,
    openSessions: (() -> Unit)? = null,
    openHarnesses: (() -> Unit)? = null,
    openPrograms: (() -> Unit)? = null,
    openPrivacy: (() -> Unit)? = null,
    openLeftOpen: ((BotLeftOpenRoute) -> Unit)? = null,
    pickerTask: String = "chat",
    onPickerTask: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val fileUi by viewModel.files.ui.collectAsStateWithLifecycle()
    if (fileUi.selection != null) {
        BotFileScreen(fileUi, viewModel.files, viewModel.fileHost)
        return
    }
    LifecycleResumeEffect(viewModel, pickerTask) {
        viewModel.resumePicker(pickerTask)
        onPauseOrDispose { }
    }
    val failure = viewModel.ui.notice as? BotRunNotice.Failed
    LaunchedEffect(failure) {
        if (failure?.kind == BotFailure.NEW_AGENT && failure.message.contains("Pick a model to start") && openModels != null) {
            viewModel.actions.dismissNotice()
            openModels()
        }
    }
    // T23: a plan's limit that arrived while the run was away is read when it shows again
    LifecycleResumeEffect(viewModel) {
        viewModel.limits.setVisible(true)
        onPauseOrDispose { viewModel.limits.setVisible(false) }
    }
    val gallery = remember(viewModel) { mutableStateOf<PersonalGallery?>(null) }
    val shown = gallery.value
    if (shown != null) {
        PersonalGalleryPage(shown, onBack = { gallery.value = null }, onTalk = { agent ->
            gallery.value = null
            viewModel.selectSession(agent)
        })
        return
    }
    val composer = remember(viewModel) {
        object : BotRunActions by viewModel.actions {
            override fun send() {
                val target = when (viewModel.draft.trim()) {
                    "/skills" -> PersonalGallery.Skills
                    "/templates" -> PersonalGallery.Templates
                    else -> return viewModel.actions.send()
                }
                viewModel.actions.editDraft("")
                gallery.value = target
            }
        }
    }
    RunPrivacy(
        run = viewModel.ui.planOpens?.run,
        revision = viewModel.ui.terminal.entries.lastOrNull()?.key,
        openPrivacy = openPrivacy,
    ) {
        BotRunContent(
            ui = viewModel.ui,
            leftOpen = leftOpen.sidecar.shown(),
            openLeftOpen = openLeftOpen,
            work = viewModel.work,
            draft = viewModel.draft,
            settings = viewModel.settings,
            actions = composer,
            // a search result's link opens only when the person taps it, in their browser
            openLink = { url ->
                val uri = Uri.parse(url)
                if (uri.scheme == "https" || uri.scheme == "http") {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                }
            },
            openModels = openModels?.let { open ->
                {
                    onPickerTask(viewModel.ui.modelTask.ifEmpty { pickerTask })
                    open()
                }
            },
            openBalance = openBalance,
            openAgents = openAgents,
            openSessions = openSessions,
            openHarnesses = openHarnesses,
            openPrograms = openPrograms,
            limits = viewModel.limits.ui,
            limitActions = planLimitActions(viewModel.limits),
            sessions = {
                val ui = viewModel.ui
                if (ui.ready) {
                    AttachedSessions(
                        ui.canonicalModel, ui.deadline, ui.deadlinePending, ui.deadlineError,
                        viewModel.actions::deadline,
                    )
                }
            },
        )
    }
}

@Composable
internal fun BotRunContent(
    ui: BotRunUi,
    draft: String,
    settings: BotRunSettings,
    actions: BotRunActions,
    openLink: (String) -> Unit,
    work: BotWorkUi = BotWorkUi.Hidden,
    openModels: (() -> Unit)? = null,
    openBalance: (() -> Unit)? = null,
    openAgents: (() -> Unit)? = null,
    openSessions: (() -> Unit)? = null,
    openHarnesses: (() -> Unit)? = null,
    openPrograms: (() -> Unit)? = null,
    // T23's cards, a plan's limit each, where given
    limits: PlanLimitUi = PlanLimitUi(),
    limitActions: PlanLimitActions? = null,
    // what the Bot left open (T35)
    leftOpen: BotLeftOpenUi? = null,
    openLeftOpen: ((BotLeftOpenRoute) -> Unit)? = null,
    sessions: @Composable () -> Unit = {},
) {
    val workLabels = rememberBotWorkLabels()
    // the run's place, kept while the plan shows over it
    val terminalState = rememberLazyListState()
    val follow = remember { mutableStateOf(true) }
    val plan = ui.plan
    var focusComposer by remember(ui.planOpens) { mutableStateOf(false) }
    if (plan != null) {
        Column(Modifier.fillMaxSize().background(PageBackground)) {
            val steer: (() -> Unit)? = if (ui.ready && ui.terminal.running && ui.planOpens == plan.owner.pair) {
                {
                    focusComposer = true
                    actions.closePlan()
                }
            } else null
            BotRunPlanContent(plan, rememberBotWorkPlanLabels(workLabels), settings.workTiers, actions::closePlan, steer) { revision ->
                val card = ui.deadline
                if (card != null && card.pair == ui.planOpens && card.pair == plan.owner.pair &&
                    card.workRevision >= 0 && card.workRevision.toULong() == revision) {
                    BotRunDeadline(card, ui.deadlinePending, ui.deadlineError, actions::deadline)
                    card.ready?.let { Text(stringResource(R.string.bot_deadline_delivered, botClockTime(it, card.observed))) }
                    BotDeadlineEvidence(card.copy(hosts = emptyList(), results = emptyList()), ui.deadlinePending, actions::deadline)
                }
            }
        }
        return
    }
    Column(modifier = Modifier.fillMaxSize().background(PageBackground).imePadding()) {
        if (ui.body == BotRunBody.Open) {
            com.bringyour.network.ui.bot.balance.ComputeFirstSuggestion(burner = false, used = ui.sessionAgent != null) {
                openModels?.invoke()
            }
        }
        BotPills(
            ui, work, workLabels, settings.workTiers, actions, openModels, openBalance, openAgents,
            BotPillsOpen(sessions = openSessions, harnesses = openHarnesses, programs = openPrograms),
            leftOpen,
            openLeftOpen,
        )
        BotRunDeadline(ui.deadline, ui.deadlinePending, ui.deadlineError, actions::deadline)
        sessions()
        if (ui.ready && !ui.sending) {
            AmplifierScope.forRun(ui.sessionAgent, ui.session?.name, ui.canonicalModel, ui.modelTask)?.let { scope ->
                AmplifierEntry(scope, ui.choices.takeIf { ui.sessionAgent == null }, actions::nextSession)
            }
        }
        ui.terminal.result?.let { check ->
            Column(Modifier.heightIn(max = 184.dp).verticalScroll(rememberScrollState())) {
                val owner = ui.terminal.resultOwner?.takeIf { it == ui.planOpens && it.agent == ui.sessionAgent }
                val preview: ((String) -> Unit)? = if (owner != null && openLeftOpen != null) {
                    { id -> openLeftOpen(BotLeftOpenRoute(runId = owner.run, agentId = owner.agent, itemKey = id)) }
                } else null
                RunCheckCard(check, retry = { actions.command(BotSlash.Model("")) }, openLeftOpenWork = preview)
            }
        }
        ui.session?.let { BotHarnessStrength(it.strength, settings = it.harnessSettings) }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (val body = ui.body) {
                is BotRunBody.Host -> BotCentered {
                    Text(
                        stringResource(id = body.words.lineId),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                    )
                    if (body.words.message.isNotEmpty()) {
                        Text(body.words.message, style = MaterialTheme.typography.bodySmall, color = TextFaint, textAlign = TextAlign.Center)
                    }
                }
                BotRunBody.Opening -> BotCentered {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp, color = TextMuted)
                    Text(stringResource(id = R.string.bot_run_opening), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                }
                is BotRunBody.Failed -> BotCentered {
                    Text(
                        stringResource(id = R.string.bot_run_open_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextOnBackground,
                        textAlign = TextAlign.Center,
                    )
                    if (body.message.isNotEmpty()) {
                        Text(body.message, style = MaterialTheme.typography.bodySmall, color = TextMuted, textAlign = TextAlign.Center)
                    }
                    OutlinedButton(onClick = actions::retry) { Text(stringResource(id = R.string.try_again)) }
                }
                BotRunBody.Open -> BotTerminalList(ui, settings, actions, openLink, workLabels, terminalState, follow, work) {
                    focusComposer = true
                }
            }
        }
        // T23: a plan's limit stopped the run; nothing runs or is charged until the person picks
        limitActions?.let { limitActs ->
            PlanLimitCards(
                limits,
                limitActs,
                nowMillis = System.currentTimeMillis(),
                zone = ZoneId.systemDefault(),
                modifier = Modifier.fillMaxWidth().tabletReadableColumn().padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        BotNoticeLine(ui.notice, actions)
        ui.attachedHold?.let { shown ->
            val reasonResId = when (shown.reason) {
                AttachedHold.REVIEW -> R.string.attached_title
                AttachedHold.TEAM -> R.string.models_team_tee_floor
                AttachedHold.TEE_ONLY -> R.string.models_tee_only_active
                AttachedHold.REFUSED -> R.string.models_not_allowed
            }
            Column(Modifier.fillMaxWidth().tabletReadableColumn().padding(horizontal = 16.dp)) {
                Text(stringResource(reasonResId), color = TextOnBackground)
                shown.local?.let { name ->
                    TextButton(enabled = ui.ready && !ui.sending, onClick = { actions.chooseLocal(shown) }) {
                        Text("${stringResource(R.string.bot_run_this_device)} · ${botSanitize(name)}")
                    }
                }
            }
        }
        BotQueueLines(ui.terminal)
        BotSlashRow(enabled = ui.ready && !ui.sending, actions = actions)
        val composer = remember { FocusRequester() }
        BotComposer(ui, draft, actions, composer)
        LaunchedEffect(focusComposer) {
            if (focusComposer) {
                focusComposer = false
                if (ui.ready && ui.terminal.running && !ui.sending) composer.requestFocus()
            }
        }
    }
    BotSheet(ui, settings, actions)
}

@Composable
private fun BotCentered(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        content()
    }
}

@Composable
private fun BotPills(
    ui: BotRunUi,
    work: BotWorkUi,
    workLabels: BotWorkLabels,
    tiers: BotWorkTierSettings,
    actions: BotRunActions,
    openModels: (() -> Unit)?,
    openBalance: (() -> Unit)?,
    openAgents: (() -> Unit)?,
    opens: BotPillsOpen,
    leftOpen: BotLeftOpenUi?,
    openLeftOpen: ((BotLeftOpenRoute) -> Unit)?,
) {
    Column(modifier = Modifier.fillMaxWidth().tabletReadableColumn().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotPill(onClick = opens.harnesses, icon = { BotPillIcon(Icons.Outlined.Memory) }) {
                    Text(stringResource(id = R.string.bot_run_this_device), style = MaterialTheme.typography.labelMedium, color = TextOnBackground)
                }
                val model = ui.model
                val task = ModelTask.entries.firstOrNull { it.id == ui.modelTask }
                val suffix = if (task == null) "" else " · " + task.title()
                if (model == null && openModels != null) {
                    // no model yet: the pill still opens Models (T4)
                    BotPill(onClick = openModels, icon = { BotPillIcon(Icons.Outlined.Psychology) }) {
                        Text(stringResource(id = R.string.models_title) + suffix, style = MaterialTheme.typography.labelMedium, color = TextOnBackground)
                    }
                }
                if (model != null) {
                    BotPill(onClick = openModels, icon = {
                        when (model.assurance) {
                            BotAssurance.TEE -> BotPillIcon(Icons.Outlined.Shield, stringResource(id = R.string.bot_run_badge_tee))
                            BotAssurance.LOCAL -> BotPillIcon(Icons.Outlined.Smartphone, stringResource(id = R.string.bot_run_badge_local))
                            else -> Unit
                        }
                    }) {
                        Text(model.name + suffix, style = MaterialTheme.typography.labelMedium, color = TextOnBackground, maxLines = 1)
                    }
                }
                val agentCount = ui.agents
                if (agentCount == null && openAgents != null) {
                    // no count read yet: the pill still opens the agents (T5)
                    BotPill(onClick = openAgents, icon = { BotPillIcon(Icons.Outlined.Group) }) {
                        Text(stringResource(id = R.string.support_agents), style = MaterialTheme.typography.labelMedium, color = TextOnBackground)
                    }
                }
                agentCount?.let { agents ->
                    val described = if (agents.waiting) {
                        stringResource(id = R.string.bot_run_agents_waiting, agents.active)
                    } else {
                        stringResource(id = R.string.bot_run_agents_active, agents.active)
                    }
                    BotPill(
                        modifier = Modifier.semantics { contentDescription = described },
                        onClick = openAgents,
                        icon = { BotPillIcon(Icons.Outlined.Group) },
                    ) {
                        Text(agents.active.toString(), style = MaterialTheme.typography.labelMedium, color = TextOnBackground)
                        if (agents.waiting) {
                            Spacer(Modifier.width(4.dp))
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Amber))
                        }
                    }
                }
                // T13, the programs over the sdk's Programs() (ProgramsPage)
                opens.programs?.let { openPrograms ->
                    BotPill(onClick = openPrograms, icon = { BotPillIcon(Icons.Outlined.AccountTree) }) {
                        Text(stringResource(id = R.string.bot_programs_title), style = MaterialTheme.typography.labelMedium, color = TextOnBackground)
                    }
                }
            }
            BotPill(
                modifier = Modifier.semantics {
                    ui.balanceNanoUsd?.let { contentDescription = botUsd(it) }
                },
                onClick = openBalance,
                icon = { BotPillIcon(Icons.Outlined.AccountBalanceWallet) },
            ) {
                Text(ui.balanceNanoUsd?.let(::botUsd) ?: "—", style = MaterialTheme.typography.labelMedium, color = TextOnBackground)
            }
            if (openLeftOpen != null) {
                BotPill(onClick = { openLeftOpen(BotLeftOpenRoute()) }, icon = { BotPillIcon(Icons.Outlined.Schedule) }) {
                    Text(
                        botLeftOpenIndicator(leftOpen, narrow = LocalWindowLayout.current.widthDp < WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) ?: stringResource(R.string.bot_thr_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (leftOpen?.amber == true) Amber else TextOnBackground,
                        maxLines = 1,
                    )
                    if (leftOpen?.hasReminder == true) {
                        Spacer(Modifier.width(4.dp))
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Amber))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        BotSessionPillRow(ui.session, opens.sessions)
        // under the session pill, the session's Work: its bar and busy dot, which open its plan (T26)
        BotRunWorkStrip(
            work = work,
            labels = workLabels,
            opens = ui.planOpens != null,
            onOpen = { actions.openPlan(null) },
            modifier = Modifier.padding(top = 4.dp),
            layout = BotWorkLayout(tiers = tiers),
        )
    }
}

/** The screens the pills open beside the model, agents and balance ones, each where given. */
internal data class BotPillsOpen(
    // T9, from the session pill
    val sessions: (() -> Unit)? = null,
    // T2, from the harness pill
    val harnesses: (() -> Unit)? = null,
    // T13, from the programs pill
    val programs: (() -> Unit)? = null,
)

@Composable
private fun BotSessionPillRow(session: BotSessionPill?, openSessions: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // a control's 48 dp where it opens the sessions
            .then(if (openSessions != null) Modifier.heightIn(min = 48.dp) else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .then(if (openSessions != null) Modifier.clickable(role = Role.Button, onClick = openSessions) else Modifier)
            .background(MainTintedBackgroundBase)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BotPillIcon(Icons.Outlined.Schedule)
        Spacer(Modifier.width(8.dp))
        Text(
            session?.name?.ifEmpty { null } ?: stringResource(id = R.string.bot_run_new_session),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = TextOnBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val percent = session?.percent
        if (session != null && percent != null) {
            Spacer(Modifier.width(8.dp))
            LinearProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.width(56.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = if (session.warn) Amber else BlueMedium,
                trackColor = MainBorderBase,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(id = R.string.bot_run_context_percent, percent),
                style = MaterialTheme.typography.labelSmall,
                color = if (session.warn) Amber else TextMuted,
            )
        }
        if (openSessions != null) {
            // the pill opens every session (T9)
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(id = R.string.bot_sessions_title),
                tint = TextFaint,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun BotPill(
    modifier: Modifier = Modifier,
    // the screen the pill opens, none for a pill that only shows
    onClick: (() -> Unit)? = null,
    icon: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .border(1.dp, MainBorderBase, CircleShape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(6.dp))
        content()
    }
}

@Composable
private fun BotPillIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, described: String? = null) {
    Icon(icon, contentDescription = described, tint = TextMuted, modifier = Modifier.size(16.dp))
}

@Composable
private fun BotTerminalList(
    ui: BotRunUi,
    settings: BotRunSettings,
    actions: BotRunActions,
    openLink: (String) -> Unit,
    workLabels: BotWorkLabels,
    state: LazyListState,
    following: MutableState<Boolean>,
    work: BotWorkUi,
    steer: () -> Unit,
) {
    val terminal = ui.terminal
    // the list follows the newest output until the person scrolls up from
    // it, and again once they scroll back to its end
    var follow by following
    LaunchedEffect(state) {
        // each scroll's end; the first value is where the list starts, not a scroll
        snapshotFlow { state.isScrollInProgress }.drop(1).collect { scrolling ->
            if (!scrolling) {
                follow = !state.canScrollForward
            }
        }
    }
    val questions = if (work is BotWorkUi.Current || work is BotWorkUi.Closed) ui.questions else emptyList()
    val deadline = ui.deadline?.takeIf { it.pair == ui.planOpens }
    val intent = deadline?.confirmedIntent(work)
    val lastIndex = terminal.entries.size + questions.size + if (intent == null) 0 else 1
    LaunchedEffect(lastIndex, terminal.entries.lastOrNull(), questions.lastOrNull()?.card?.id) {
        if (follow && lastIndex > 0) {
            state.scrollToItem(lastIndex)
            // an entry taller than the view shows its end, where its newest lines are
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            if (last != null && last.index == lastIndex) {
                val overflow = last.offset + last.size - info.viewportEndOffset
                if (0 < overflow) {
                    state.scrollBy(overflow.toFloat())
                }
            }
        }
    }
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize().tabletReadableColumn().padding(horizontal = 16.dp),
    ) {
        item(key = "head") {
            if (0 < terminal.trimmed) {
                Text(stringResource(id = R.string.bot_run_trimmed), style = MaterialTheme.typography.labelSmall, color = TextFaint)
            } else if (lastIndex == 0) {
                Text(
                    stringResource(id = R.string.bot_run_empty),
                    modifier = Modifier.padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }
        }
        items(terminal.entries, key = { it.key }) { entry ->
            BotTerminalEntryRow(entry, ui, settings, actions, openLink, workLabels)
        }
        if (deadline != null && intent != null) {
            item(key = "intent") {
                WhatIUnderstood(
                    intent, deadline, ui.deadlinePending,
                    steer.takeIf { ui.ready && terminal.running && !ui.sending }, actions::deadline,
                )
            }
        }
        items(questions, key = { it.card.id }) { row ->
            ui.questionOwner?.let { owner -> QuestionCard(row, owner::send) }
        }
    }
}

@Composable
private fun BotNoticeLine(notice: BotRunNotice?, actions: BotRunActions) {
    notice ?: return
    val text = when (notice) {
        is BotRunNotice.Failed -> stringResource(
            id = when (notice.kind) {
                BotFailure.SEND -> R.string.bot_run_send_failed
                BotFailure.NEW_AGENT -> R.string.bot_run_start_failed
                BotFailure.MODEL -> R.string.bot_run_model_failed
                BotFailure.DECIDE -> R.string.bot_run_decide_failed
                BotFailure.ANSWER -> R.string.bot_run_answer_failed
            },
        ) + if (notice.message.isNotEmpty()) "\n" + notice.message else ""
        is BotRunNotice.UnknownCommand -> stringResource(id = R.string.bot_run_unknown_command, notice.command)
        is BotRunNotice.UnknownModel -> stringResource(id = R.string.bot_run_unknown_model, notice.name)
        BotRunNotice.NoSession -> stringResource(id = R.string.bot_run_no_session)
        is BotRunNotice.NextModel -> stringResource(id = R.string.bot_run_next_model, notice.name)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tabletReadableColumn()
            .clickable(role = Role.Button, onClick = actions::dismissNotice)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (notice is BotRunNotice.Failed) Red else TextMuted,
        )
    }
}

@Composable
private fun BotQueueLines(terminal: BotTerminal) {
    val waiting = terminal.steering + terminal.followUp
    if (waiting.isEmpty()) {
        return
    }
    Column(modifier = Modifier.fillMaxWidth().tabletReadableColumn().padding(horizontal = 16.dp, vertical = 4.dp)) {
        waiting.forEach { text ->
            Text(
                stringResource(id = R.string.bot_run_waiting_to_go, text),
                style = MaterialTheme.typography.labelSmall,
                color = TextFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// the commands as they are typed, the same in every language
private val slashCommands = listOf(BotSlash.New to "/new", BotSlash.Compact("") to "/compact", BotSlash.Model("") to "/model", BotSlash.Open("") to "/open")

@Composable
private fun BotSlashRow(enabled: Boolean, actions: BotRunActions) {
    Row(
        modifier = Modifier
            .tabletReadableColumn()
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        slashCommands.forEach { (slash, command) ->
            TextButton(enabled = enabled, onClick = { actions.command(slash) }) {
                Text(command, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = TextMuted)
            }
        }
    }
}

@Composable
private fun BotComposer(ui: BotRunUi, draft: String, actions: BotRunActions, composer: FocusRequester) {
    val running = ui.terminal.running && ui.session != null
    val name = ui.session?.name.orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tabletReadableColumn()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            BotTextField(
                value = draft,
                onValueChange = actions::editDraft,
                modifier = Modifier.focusRequester(composer),
                placeholder = if (name.isEmpty()) {
                    stringResource(id = R.string.bot_run_placeholder)
                } else {
                    stringResource(id = R.string.bot_run_reply_to, name)
                },
                enabled = ui.ready && !ui.sending,
                singleLine = false,
            )
        }
        if (running) {
            TextButton(enabled = ui.ready && !ui.sending && ui.attachedHold == null && draft.isNotBlank(), onClick = actions::queue) {
                Text(stringResource(id = R.string.bot_run_queue), color = TextMuted)
            }
            IconButton(onClick = actions::abort) {
                Icon(Icons.Filled.Stop, contentDescription = stringResource(id = R.string.bot_run_stop), tint = Red)
            }
        }
        val canSend = ui.ready && !ui.sending && draft.isNotBlank() &&
            (ui.attachedHold == null || botSlash(draft.trim()) != null)
        IconButton(enabled = canSend, onClick = actions::send) {
            if (ui.sending) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TextMuted)
            } else {
                Icon(
                    Icons.Filled.ArrowUpward,
                    contentDescription = stringResource(id = if (running) R.string.bot_run_steer else R.string.send),
                    tint = if (canSend) BlueMedium else TextFaint,
                )
            }
        }
    }
}

/** A field over the dark surface, its placeholder under the text. */
@Composable
internal fun BotTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    singleLine: Boolean,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 6,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextOnBackground),
        cursorBrush = SolidColor(BlueMedium),
        modifier = modifier
            .fillMaxWidth()
            // a touch target of its own, as a button beside it has
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MainTintedBackgroundBase)
            .border(1.dp, MainBorderBase, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        decorationBox = { field ->
            Box {
                if (value.isEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = TextFaint)
                }
                field()
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotSheet(ui: BotRunUi, settings: BotRunSettings, actions: BotRunActions) {
    val sheet = ui.sheet ?: return
    FoldSafeModalBottomSheet(onDismissRequest = actions::dismissSheet, containerColor = SheetBackground) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (sheet) {
                is BotRunSheet.Compact -> BotCompactSheet(sheet, settings, actions)
                is BotRunSheet.Models -> BotModelsSheet(sheet, actions)
                is BotRunSheet.Disclosure -> BotDisclosureSheet(sheet, actions)
            }
        }
    }
}

/** T11: what compacting keeps, and Compact. */
@Composable
private fun BotCompactSheet(sheet: BotRunSheet.Compact, settings: BotRunSettings, actions: BotRunActions) {
    Text(stringResource(id = R.string.bot_run_compact_title), style = MaterialTheme.typography.titleMedium, color = TextOnBackground)
    if (0 < sheet.contextWindow) {
        Text(
            stringResource(id = R.string.bot_run_compact_context, sheet.contextTokens, sheet.contextWindow),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
    BotTextField(
        value = sheet.focus,
        onValueChange = actions::editCompactFocus,
        placeholder = stringResource(id = R.string.bot_run_compact_focus),
        enabled = !sheet.compacting,
        singleLine = false,
    )
    // Q-UI-37's automatic compaction at 90% waits on the sdk (AN-14)
    Text(
        stringResource(id = R.string.bot_run_compact_auto, settings.contextWarnPercent),
        style = MaterialTheme.typography.bodySmall,
        color = TextFaint,
    )
    sheet.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Red) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = !sheet.compacting, onClick = actions::compact) {
            Text(stringResource(id = R.string.bot_run_compact))
        }
        TextButton(enabled = !sheet.compacting, onClick = actions::dismissSheet) {
            Text(stringResource(id = R.string.cancel), color = TextMuted)
        }
    }
}

/** The SDK supplies the running session’s own strength separately from the current catalog. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotHarnessStrength(
    strength: String,
    measured: Boolean? = null,
    settings: Map<String, String> = emptyMap(),
) {
    val strengthResId = when (strength) {
        "strong" -> R.string.bot_harness_strong
        "weak" -> R.string.bot_harness_weak
        else -> return
    }
    val status = when (measured) {
        true -> stringResource(id = R.string.bot_harness_measured)
        false -> stringResource(id = R.string.bot_harness_unmeasured)
        null -> null
    }
    Column {
        Text(
            listOfNotNull(stringResource(id = strengthResId), status).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = TextOnBackground,
        )
        Text(stringResource(id = R.string.bot_harness_strength_explanation), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        if (settings.isNotEmpty()) {
            var open by remember(settings) { mutableStateOf(false) }
            TextButton(onClick = { open = true }) {
                Text(stringResource(id = R.string.settings))
            }
            if (open) {
                FoldSafeModalBottomSheet(onDismissRequest = { open = false }, containerColor = SheetBackground) {
                    Column(
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(stringResource(id = strengthResId), style = MaterialTheme.typography.titleMedium, color = TextOnBackground)
                        settings["measured_on"]?.let {
                            Text(stringResource(id = R.string.bot_harness_measured) + " · " + it, color = TextMuted)
                        }
                        for ((key, value) in settings) {
                            if (key == "measured_on") continue
                            val shown = when (value) {
                                "true" -> stringResource(id = R.string.on)
                                "false" -> stringResource(id = R.string.off)
                                else -> value
                            }
                            Text("$key = $shown", color = TextOnBackground)
                        }
                        TextButton(onClick = { open = false }) {
                            Text(stringResource(id = R.string.close))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotModelsSheet(sheet: BotRunSheet.Models, actions: BotRunActions) {
    Text(stringResource(id = R.string.bot_run_models_title), style = MaterialTheme.typography.titleMedium, color = TextOnBackground)
    sheet.quote?.let { quote ->
        com.bringyour.network.ui.bot.balance.ComputeSwitchCost(quote)
        OutlinedButton(onClick = { actions.chooseModel(quote.to) }, enabled = !sheet.choosing) {
            Text(stringResource(R.string.continue_txt))
        }
        return
    }
    if (sheet.choices.isEmpty()) {
        Text(stringResource(id = R.string.bot_run_models_empty), style = MaterialTheme.typography.bodySmall, color = TextMuted)
    }
    sheet.choices.forEach { entry ->
        val current = entry.answers(sheet.current)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (current) MainTintedBackgroundBase else Color.Transparent)
                .clickable(role = Role.Button, enabled = !sheet.choosing) { actions.chooseModel(entry.name) }
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(botModelShortName(entry.name, entry), style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
                val badge = botBadgeId(botAssurance(entry.label))?.let { stringResource(id = it) }
                Text(
                    listOfNotNull(entry.provider.ifEmpty { null }, badge).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
                BotHarnessStrength(entry.strength, entry.measured)
                if (entry.disclosureLine.isNotEmpty()) {
                    Text(entry.disclosureLine, style = MaterialTheme.typography.labelSmall, color = TextFaint)
                }
            }
        }
    }
    sheet.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Red) }
}

/** A disclosure a run asks for: its whole text, at the version asked, then I understand. */
@Composable
private fun BotDisclosureSheet(sheet: BotRunSheet.Disclosure, actions: BotRunActions) {
    val disclosure = sheet.disclosure
    Text(disclosure.summary, style = MaterialTheme.typography.titleMedium, color = TextOnBackground)
    if (disclosure.exposedLines.isNotEmpty()) {
        Text(stringResource(id = R.string.bot_run_exposed), style = MaterialTheme.typography.labelLarge, color = Amber)
        disclosure.exposedLines.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = TextOnBackground) }
    }
    if (disclosure.privateLines.isNotEmpty()) {
        Text(stringResource(id = R.string.bot_run_private), style = MaterialTheme.typography.labelLarge, color = BlueMedium)
        disclosure.privateLines.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = TextOnBackground) }
    }
    sheet.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Red) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = !sheet.acknowledging, onClick = actions::acknowledge) {
            Text(stringResource(id = R.string.bot_run_understand))
        }
        TextButton(
            enabled = !sheet.acknowledging,
            onClick = { actions.answer(sheet.requestId, BotUiAnswer(cancelled = true)) },
        ) {
            Text(stringResource(id = R.string.bot_run_not_now), color = TextMuted)
        }
    }
}
