package com.bringyour.network.ui.bot.programs

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.amplifiers.MemoryRows
import com.bringyour.network.ui.bot.amplifiers.MemorySwitch
import com.bringyour.network.ui.bot.amplifiers.alwaysOn
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.util.Locale

/** What a program's page asks its controller for. */
internal interface ProgramActions {
    fun refresh() = Unit
    fun olderRuns() = Unit
    fun favorite(on: Boolean) = Unit
    fun stop() = Unit
    fun unschedule(key: String) = Unit
    // the person's yes to going on with one of the texts
    fun keepText(version: String) = Unit
    fun revoke(key: String) = Unit

    // leaves a link that any account could open to the network's members, for good
    fun narrow(key: String) = Unit
    fun parallelAttempts(version: String, on: Boolean) = Unit
    fun notifies(on: Boolean) = Unit
    fun openRun() = Unit
    fun input(name: String, value: String) = Unit
    fun due(atMillis: Long) = Unit
    fun place(key: String) = Unit
    fun startRun() = Unit
    fun reviewTrust() = Unit
    fun reviewRefine(on: Boolean, model: String) = Unit
    fun confirm(reviewVersion: Long) = Unit
    fun closeSheet() = Unit

    // how many agents fit side by side in the drawing, 0 for none
    fun graphColumns(count: Int) = Unit

    // draws more of the agents that are folded under one
    fun openFold(name: String) = Unit
}

/** Where a program's page leads. */
internal interface ProgramLinks {
    fun plan(runId: String) = Unit
    fun run(runId: String) = Unit
    fun deadline(runId: String) = Unit
    fun agent(name: String) = Unit
    fun schedule() = Unit
    fun export() = Unit
    fun share() = Unit
    fun checks() = Unit
    fun report() = Unit
    fun update() = Unit
    fun drafts() = Unit
    fun problem(key: String) = Unit
    fun reviewer() = Unit
    fun model() = Unit
    fun mentor() = Unit

    // picks the model that refines each run; the change is reviewed after
    fun refineModel() = Unit

    // what helps after a run that didn't start: the person's own rules for models, a disclosure to read, a first enclave
    fun modelRules() = Unit
    fun disclosure(id: String) = Unit
    fun enclave() = Unit

    // a skill's import, on the page where it is talked to
    fun import(name: String) = Unit
}

/** What the page asks before it does it. */
private sealed interface ProgramAsk {
    data object Stop : ProgramAsk
    data object Unschedule : ProgramAsk
    data class Revoke(val link: ProgramLink) : ProgramAsk
    data class Narrow(val link: ProgramLink) : ProgramAsk
    data class Attempts(val on: Boolean) : ProgramAsk
    data class Keep(val text: ProgramTextUi) : ProgramAsk
}

/** T14 in its frame, drawn from state alone. */
@Composable
internal fun ProgramFrame(
    ui: ProgramUi?,
    host: SidecarHostState,
    actions: ProgramActions,
    links: ProgramLinks,
    onBack: () -> Unit,
    // null until it is read
    memory: MemorySwitch? = null,
    // the system shows none of this app's notifications
    notificationsOff: Boolean = false,
) {
    val read = ui?.read ?: pageReadOf(host)
    val page = ui?.page
    val failed = stringResource(R.string.programs_failed)
    val words = pageWords(read = read, host = host, empty = failed, failed = failed)
    val text = programPageText()
    var ask by remember { mutableStateOf<ProgramAsk?>(null) }
    var allRuns by rememberSaveable { mutableStateOf(false) }
    // the drawing stands over the agents' rows where there is room, and in a sheet where there isn't
    val wide = LocalWindowLayout.current.isMediumWidthOrWider
    var drawn by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(wide, drawn) { if (!wide && !drawn) actions.graphColumns(0) }
    KitScreen(
        title = page?.let { untrusted(it.item.name) } ?: stringResource(R.string.bot_programs_title),
        onBack = onBack,
        overflow = if (page == null) emptyList() else programMenu(page, actions, links) { ask = ProgramAsk.Unschedule },
        foot = when {
            page == null -> null
            page.canStop -> ({
                KitButton(
                    KitAction(stringResource(R.string.bot_run_stop), danger = true) { ask = ProgramAsk.Stop },
                    KitWeight.Secondary,
                    fill = true,
                    busy = ui.makingId == Sdk.SidecarProgramActStop,
                )
            })
            page.canRun -> ({
                KitButton(
                    KitAction(stringResource(R.string.programs_run_again), onClick = actions::openRun),
                    KitWeight.Primary,
                    fill = true,
                    busy = ui.makingId == Sdk.SidecarProgramActRun,
                )
            })
            page.importName.isNotEmpty() -> ({
                KitNote(stringResource(R.string.programs_import_runs_apart), Modifier.padding(bottom = KitSpace.s))
                KitButton(KitAction(stringResource(R.string.programs_open_import)) { links.import(page.importName) }, KitWeight.Primary, fill = true)
            })
            else -> null
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                if (ui == null || page == null) return@read
                page.notChecked?.let { notChecked(ui, it) { kept -> ask = ProgramAsk.Keep(kept) } }
                // why a run didn't start is known, and stands in its form
                if (ui.failedId.isNotEmpty() && ui.failedId != Sdk.SidecarProgramActKeep && ui.refusal == null) note(text.unconfirmed)
                if (page.partial || ui.statusFailed) note(text.partial)
                now(page, links)
                agents(ui, page, text, wide, actions, links, onDraw = { drawn = true })
                runs(ui, text, allRuns, links, onAll = { allRuns = true }, onOlder = actions::olderRuns)
                how(ui, page, text, actions, links, notificationsOff)
                amplifiers(ui, page, text, memory, links) { ask = it }
                about(ui, page, text, links) { ask = it }
            }
        }
    }
    if (page != null) ask?.let { ProgramAskDialog(it, page, actions) { ask = null } }
    if (ui != null) ProgramSheets(ui, actions, links)
    if (ui != null && page != null && drawn && !wide) {
        KitSheet(title = text.agents, onDismiss = { drawn = false }) { Drawing(ui.graph, page, actions, links) }
    }
}

@Composable
private fun programMenu(page: ProgramPageUi, actions: ProgramActions, links: ProgramLinks, onUnschedule: () -> Unit): List<KitAction> =
    listOfNotNull(
        if (!page.isOwner) null else {
            KitAction(stringResource(if (page.item.favorite) R.string.remove_from_favorites else R.string.add_to_favorites)) {
                actions.favorite(!page.item.favorite)
            }
        },
        if (page.canExport) KitAction(stringResource(R.string.programs_export), onClick = links::export) else null,
        if (page.canShare) KitAction(stringResource(R.string.share), onClick = links::share) else null,
        if (page.canSchedule) KitAction(stringResource(R.string.programs_schedule), onClick = links::schedule) else null,
        if (page.canTrust) KitAction(stringResource(R.string.programs_trust), onClick = actions::reviewTrust) else null,
        if (page.canUnschedule) KitAction(stringResource(R.string.programs_unschedule), danger = true, onClick = onUnschedule) else null,
    )

/** The titles of the page's cards, read before its column is laid out. */
private class ProgramPageText(
    val partial: String,
    val unconfirmed: String,
    val agents: String,
    val graph: String,
    val runs: String,
    val how: String,
    val amplifiers: String,
    val always: String,
    val about: String,
)

@Composable
private fun programPageText() = ProgramPageText(
    partial = stringResource(R.string.programs_partial),
    unconfirmed = stringResource(R.string.connected_apps_unconfirmed),
    agents = stringResource(R.string.bot_agents_title),
    graph = stringResource(R.string.programs_graph),
    runs = stringResource(R.string.bot_runs),
    how = stringResource(R.string.programs_how),
    amplifiers = stringResource(R.string.amp_title),
    always = stringResource(R.string.amp_always),
    about = stringResource(R.string.programs_about),
)

/** A removed device's name, or that it was one. */
@Composable
internal fun programRemovedDevice(name: String): String =
    if (name.isEmpty()) stringResource(R.string.programs_removed_device) else pageName(name)

// why the program is off and, where this device may choose, the texts it can go on with
private fun KitColumnScope.notChecked(ui: ProgramUi, off: ProgramNotCheckedUi, onKeep: (ProgramTextUi) -> Unit) {
    group("not-checked") {
        KitRow(
            title = stringResource(R.string.programs_not_checked_title),
            titleLines = KIT_WHOLE,
            supporting = stringResource(R.string.programs_not_checked_body, programRemovedDevice(off.deviceName)),
        )
        if (off.texts.isEmpty()) KitRow(stringResource(R.string.programs_not_checked_elsewhere), titleLines = KIT_WHOLE)
        off.texts.forEach { text ->
            val keep = stringResource(R.string.programs_keep)
            KitRow(
                title = untrusted(text.name),
                titleLines = KIT_WHOLE,
                supporting = listOfNotNull(
                    untrusted(text.description).ifEmpty { null },
                    stringResource(R.string.programs_text_saved, pageDate(text.savedAtMillis, time = true), programRemovedDevice(text.deviceName)),
                    if (text.notChecked) stringResource(R.string.programs_text_not_checked) else null,
                ).joinToString("\n"),
                end = if (ui.makingId == Sdk.SidecarProgramActKeep && ui.makingKey == text.version) {
                    KitEnd.Busy(keep)
                } else {
                    KitEnd.Act(KitAction(keep, enabled = ui.makingId.isEmpty()) { onKeep(text) })
                },
            )
        }
    }
    if (ui.failedId == Sdk.SidecarProgramActKeep) block("keep-failed") { KitNote(stringResource(R.string.programs_keep_failed)) }
}

// what it does now: its goal and plan, what it waits on, and when it must end
private fun KitColumnScope.now(page: ProgramPageUi, links: ProgramLinks) {
    val status = page.item.status
    group("now") {
        if (status.isRun) {
            Column(
                Modifier
                    .clickable(onClickLabel = stringResource(R.string.bot_work_open_plan), role = Role.Button) { links.plan(page.item.runId) }
                    .fillMaxWidth()
                    .padding(start = KitSpace.edge, top = KitSpace.m, end = KitSpace.edge, bottom = if (0 < status.needsYou) 0.dp else KitSpace.m),
                verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
            ) {
                if (status.goal.isNotEmpty()) Text(untrusted(status.goal), style = KitType.body, color = TextPrimary)
                WorkStatusLines(status, page = true)
                status.waits.forEach { KitNote(workWaitWords(it)) }
                if (0 < status.devicesOffline) {
                    val count = status.devicesOffline.toInt()
                    KitNote(pluralStringResource(R.plurals.programs_devices_offline, count, count))
                }
            }
            if (0 < status.needsYou) NeedsYou(status.needsYou) { links.run(page.item.runId) }
        } else {
            KitRow(title = workProgressWords(status))
        }
        DeadlineRow(page, links)
    }
}

/** The program's deadline, which opens the run's own while one goes on here (Extend, Change, Stop now). */
@Composable
private fun DeadlineRow(page: ProgramPageUi, links: ProgramLinks) {
    val locale = LocalConfiguration.current.locales[0]
    val title = stringResource(R.string.programs_deadline)
    val value = when {
        0 < page.itemDeadlineSeconds -> stringResource(R.string.programs_deadline_item, workDuration(page.itemDeadlineSeconds, locale))
        0 < page.deadlineSeconds -> workDuration(page.deadlineSeconds, locale)
        else -> stringResource(R.string.bot_deadline_none)
    }
    if (page.hereRunId.isEmpty()) {
        KitRow(title = title, end = KitEnd.Value(value))
    } else {
        KitRow(title = title, end = KitEnd.Go(value), onClick = { links.deadline(page.hereRunId) })
    }
}

/** The agents drawn: who launches whom, and who sends whom messages. */
@Composable
internal fun Drawing(graph: ProgramGraph?, page: ProgramPageUi, actions: ProgramActions, links: ProgramLinks) =
    ProgramGraphView(graph, page.nodes, page.edges, onColumns = actions::graphColumns, onFold = actions::openFold, onAgent = links::agent)

/** Whom the agent [from] launches and sends messages, a fact for each. */
@Composable
internal fun edgeWords(edges: List<ProgramEdge>, from: String): List<String> = edges.filter { it.from == from }.map { edge ->
    stringResource(if (edge.launches) R.string.programs_node_launches else R.string.programs_node_messages, untrusted(edge.to))
}

private fun KitColumnScope.agents(
    ui: ProgramUi,
    page: ProgramPageUi,
    text: ProgramPageText,
    wide: Boolean,
    actions: ProgramActions,
    links: ProgramLinks,
    onDraw: () -> Unit,
) {
    if (page.nodes.isEmpty()) return
    // one agent alone is no drawing
    val draws = 1 < page.nodes.size
    title(text.agents, action = if (draws && !wide) KitAction(text.graph, onClick = onDraw) else null)
    if (draws && wide) {
        block("graph") { Drawing(ui.graph, page, actions, links) }
        return
    }
    rows(page.nodes, key = { "agent:" + it.name }) { node ->
        val word = workActivityWord(node.activityId)
        val dot = workDot(node.activityId)
        KitRow(
            title = untrusted(node.name),
            supporting = kitFacts(untrusted(node.role), untrusted(node.model), node.place?.let { programPlace(it) }, *edgeWords(page.edges, node.name).toTypedArray()),
            end = if (word == null || dot == null) KitEnd.Go() else KitEnd.Status(dot, word),
            onClick = { links.agent(node.name) },
        )
    }
}

// the last three runs, and every one on request
private fun KitColumnScope.runs(
    ui: ProgramUi,
    text: ProgramPageText,
    all: Boolean,
    links: ProgramLinks,
    onAll: () -> Unit,
    onOlder: () -> Unit,
) {
    if (ui.runCount == 0L) return
    title(text.runs)
    if (all) {
        rows(ui.runs.rows, key = { "run:" + it.key }) { RunRow(it) { links.run(it.key) } }
        more(ui.runs.older, failed = text.partial, key = "runs-more", onMore = onOlder)
        return
    }
    val shown = ui.runs.rows.take(3)
    group("runs-last") {
        val locale = LocalConfiguration.current.locales[0]
        shown.forEach { run -> RunRow(run) { links.run(run.key) } }
        if (shown.size < ui.runCount) {
            KitRow(title = stringResource(R.string.bot_agents_show_all), end = KitEnd.Go(locale.count(ui.runCount)), onClick = onAll)
        }
    }
}

@Composable
private fun RunRow(run: ProgramRun, onOpen: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val word = if (run.running) workActivityWord(run.status.activityId) else null
    val dot = workDot(run.status.activityId)
    KitRow(
        title = kitFacts(untrusted(run.entry), pageTime(run.startedAtMillis)).orEmpty(),
        supporting = kitFacts(
            workProgressWords(run.status, page = true),
            run.spendNanoUsd?.let { kitMoney(it, KitMoney.Balance, locale) },
            run.refinedNanoUsd?.let { stringResource(R.string.programs_refine_runs) + " " + kitMoney(it, KitMoney.Balance, locale) },
            if (run.plainNanoUsd == 0L) null else {
                stringResource(R.string.programs_refine_previous_plain) + " " + kitMoney(run.plainNanoUsd, KitMoney.Balance, locale)
            },
        ),
        end = if (word == null || dot == null) KitEnd.Go() else KitEnd.Status(dot, word),
        onClick = onOpen,
    )
}

// what a run of it uses, each with its value and its own page
private fun KitColumnScope.how(
    ui: ProgramUi,
    page: ProgramPageUi,
    text: ProgramPageText,
    actions: ProgramActions,
    links: ProgramLinks,
    notificationsOff: Boolean,
) {
    if (page.models == null && page.reviewer == null && page.times == null && !page.canSchedule && !page.canRefine && ui.notifies == null) return
    title(text.how)
    group("how") {
        val locale = LocalConfiguration.current.locales[0]
        page.models?.let {
            KitRow(title = stringResource(R.string.bot_run_models_title), end = KitEnd.Go(untrusted(it.worker)), onClick = links::model)
        }
        page.reviewer?.let { reviewer ->
            KitRow(
                title = stringResource(R.string.programs_reviewer),
                supporting = reviewerPrice(reviewer, locale),
                end = KitEnd.Go(reviewerWord(reviewer)),
                onClick = links::reviewer,
            )
        }
        if (page.canRefine) {
            KitRow(
                title = stringResource(R.string.programs_refine_runs),
                supporting = page.refine?.let { kitFacts(untrusted(it.model), it.label) },
                end = KitEnd.Switch(page.refine?.on == true) { on -> if (on) links.refineModel() else actions.reviewRefine(false, "") },
            )
        }
        if (page.times != null || page.canSchedule) ScheduleRow(page.times, page.canSchedule, locale, links::schedule)
        // one that a removed device turned off has nothing more to say of its last time
        page.times?.takeIf { it.offDeviceId.isEmpty() }?.let { scheduleWordOf(it) }?.let { SentenceRow(it.text(locale)) }
        ui.notifies?.let { on ->
            KitRow(
                title = stringResource(R.string.programs_notify_finish),
                supporting = if (on && notificationsOff) stringResource(R.string.update_notification_settings) else null,
                end = KitEnd.Switch(on, actions::notifies),
            )
        }
    }
}

// T31 for this program: what the person sets for it, then what always runs, each with what it does
private fun KitColumnScope.amplifiers(
    ui: ProgramUi,
    page: ProgramPageUi,
    text: ProgramPageText,
    memory: MemorySwitch?,
    links: ProgramLinks,
    onAsk: (ProgramAsk) -> Unit,
) {
    title(text.amplifiers)
    if (page.models != null || memory != null) {
        group("amplifiers") {
            page.models?.let { AmplifierRows(it, ui.makingId == Sdk.SidecarProgramActAttempts, links, onAsk) }
            memory?.let { MemoryRows(it) }
        }
    }
    alwaysOn(text.always)
}

@Composable
private fun AmplifierRows(models: ProgramModels, making: Boolean, links: ProgramLinks, onAsk: (ProgramAsk) -> Unit) {
    val none = stringResource(R.string.none)
    KitRow(
        title = stringResource(R.string.amp_mentor),
        supporting = stringResource(R.string.amp_mentor_line),
        end = KitEnd.Go(untrusted(models.mentor).ifEmpty { none }),
        onClick = links::mentor,
    )
    models.parallelAttempts?.let { on ->
        val attempts = stringResource(R.string.amp_parallel)
        KitRow(
            title = attempts,
            supporting = stringResource(R.string.amp_parallel_line),
            end = if (making) KitEnd.Busy(attempts) else KitEnd.Switch(on) { onAsk(ProgramAsk.Attempts(it)) },
        )
    }
    KitRow(
        title = stringResource(R.string.amp_fallback),
        end = KitEnd.Go(untrusted(models.fallback).ifEmpty { none }),
        onClick = links::model,
    )
}

@Composable
private fun ScheduleRow(times: ProgramTimes?, canChange: Boolean, locale: Locale, onOpen: () -> Unit) {
    val saved = times?.monthSavingNanoUsd ?: 0
    val off = times?.takeIf { it.offDeviceId.isNotEmpty() }
        ?.let { stringResource(R.string.programs_schedule_off_removed, programRemovedDevice(it.offDeviceName)) }
    KitRow(
        title = stringResource(R.string.programs_schedule),
        supporting = kitFacts(
            // the sentence below says what paused it, where that is known
            off ?: times?.takeIf { it.pausedForId.isEmpty() }?.let { programNext(it.paused, it.nextRunAtMillis, locale) },
            if (saved == 0L) null else stringResource(R.string.programs_local_month_saving, kitMoney(saved, KitMoney.Balance, locale)),
        ),
        end = KitEnd.Go(if (times == null) stringResource(R.string.none) else null),
        enabled = canChange,
        onClick = onOpen,
    )
}

/** What came of the schedule's last time, in a sentence that may name it. */
internal data class ScheduleWord(@StringRes val word: Int, val atMillis: Long = 0) {
    @Composable
    fun text(locale: Locale): String = if (atMillis == 0L) stringResource(word) else stringResource(word, programTime(atMillis, locale))
}

/** Null for a run that ended well, for none, and for a pause this version has no word for. */
internal fun scheduleWordOf(times: ProgramTimes): ScheduleWord? = when {
    times.paused -> when (times.pausedForId) {
        Sdk.SidecarSchedulePausedApproval -> ScheduleWord(R.string.programs_schedule_paused_approval)
        Sdk.SidecarSchedulePausedModel -> ScheduleWord(R.string.programs_schedule_paused_model)
        Sdk.SidecarSchedulePausedBudget -> ScheduleWord(R.string.programs_schedule_paused_budget)
        Sdk.SidecarSchedulePausedBalance -> ScheduleWord(R.string.programs_schedule_paused_balance)
        Sdk.SidecarSchedulePausedProgram -> ScheduleWord(R.string.programs_schedule_paused_program)
        else -> null
    }
    times.failedId.isNotEmpty() -> ScheduleWord(
        when (times.failedId) {
            Sdk.SidecarScheduleFailedProvider -> R.string.programs_schedule_failed_provider
            Sdk.SidecarScheduleFailedPlanLimit -> R.string.programs_schedule_failed_plan_limit
            Sdk.SidecarScheduleFailedSpendLimit -> R.string.programs_schedule_failed_spend_limit
            Sdk.SidecarScheduleFailedUnanswered -> R.string.programs_schedule_failed_unanswered
            else -> R.string.programs_schedule_failed_unfinished
        },
        times.failedAtMillis,
    )
    times.interrupted -> ScheduleWord(R.string.programs_schedule_interrupted)
    else -> when (times.skippedId) {
        Sdk.SidecarScheduleSkippedLate -> ScheduleWord(R.string.programs_schedule_skipped_late, times.skippedAtMillis)
        Sdk.SidecarScheduleSkippedBusy -> ScheduleWord(R.string.programs_schedule_skipped_busy, times.skippedAtMillis)
        Sdk.SidecarScheduleSkippedLimit -> ScheduleWord(R.string.programs_schedule_skipped_limit, times.skippedAtMillis)
        else -> null
    }
}

// where it came from, its template, what went wrong with it, and who has its link
private fun KitColumnScope.about(
    ui: ProgramUi,
    page: ProgramPageUi,
    text: ProgramPageText,
    links: ProgramLinks,
    onAsk: (ProgramAsk) -> Unit,
) {
    title(text.about)
    group("about") {
        KitRow(
            title = programFrom(page.item.kindId, page.item.source) ?: stringResource(R.string.bot_programs_title),
            supporting = untrusted(page.description).ifEmpty { null },
        )
        ui.checks?.let { checks ->
            KitRow(
                title = stringResource(R.string.templates_checks),
                supporting = kitFacts(*checks.pulls.flatMap { listOf(untrusted(it.name), pullCiWord(it.ci)) }.toTypedArray()),
                end = KitEnd.Go(templateCheckWord(checks.worstId)),
                onClick = links::checks,
            )
            KitRow(title = stringResource(R.string.templates_evaluation), end = KitEnd.Go(), onClick = links::report)
        }
        if (page.updateVersion.isNotEmpty()) {
            KitRow(
                title = stringResource(R.string.update),
                supporting = if (page.updateIsProposal) stringResource(R.string.templates_proposal) else null,
                end = KitEnd.Go(page.updateVersion),
                onClick = links::update,
            )
        }
        if (page.canSetDrafts) KitRow(title = stringResource(R.string.templates_drafts), end = KitEnd.Go(), onClick = links::drafts)
        page.problems.forEach { problem ->
            KitRow(
                title = untrusted(problem.title),
                supporting = kitFacts(
                    stringResource(R.string.bot_run_untrusted_text),
                    untrusted(problem.reason),
                    stringResource(R.string.bot_sessions_group_count, stringResource(R.string.bot_runs), problem.runCount.toInt()),
                ),
                end = KitEnd.Go(),
                onClick = { links.problem(problem.key) },
            )
        }
        page.links.forEach { link ->
            val revoke = stringResource(R.string.programs_revoke)
            KitRow(
                title = untrusted(link.host),
                titleLines = KIT_WHOLE,
                supporting = kitFacts(
                    if (link.history) stringResource(R.string.epoch_history) else null,
                    if (link.createdAtMillis == 0L) null else pageTime(link.createdAtMillis),
                    shareWarningWord(link.warningId),
                ),
                end = if (ui.makingId == Sdk.SidecarProgramActRevoke && ui.makingKey == link.key) {
                    KitEnd.Busy(revoke)
                } else {
                    KitEnd.Act(KitAction(revoke, danger = true) { onAsk(ProgramAsk.Revoke(link)) })
                },
            )
            LinkAudienceRow(link, page.canShare, busy = ui.makingId == Sdk.SidecarProgramActNarrow && ui.makingKey == link.key, onAsk)
        }
    }
}

// whom a link is for, and what the network's own setting makes of it now; nothing where either is a word that this version doesn't know
@Composable
private fun LinkAudienceRow(link: ProgramLink, canNarrow: Boolean, busy: Boolean, onAsk: (ProgramAsk) -> Unit) {
    if (linkFor(link.audienceId) == LinkFor.Unsaid || link.audienceNowId.isNotEmpty() && linkFor(link.audienceNowId) == LinkFor.Unsaid) return
    val narrow = stringResource(R.string.programs_share_narrow)
    KitRow(
        title = stringResource(R.string.programs_audience),
        supporting = kitFacts(
            audienceWord(link.audienceId),
            when (link.audienceNowId) {
                link.audienceId -> null
                "" -> if (link.offDeviceId.isEmpty()) {
                    stringResource(R.string.programs_share_closed)
                } else {
                    stringResource(R.string.programs_share_off_removed, programRemovedDevice(link.offDeviceName))
                }
                else -> stringResource(R.string.programs_share_held)
            },
        ),
        end = when {
            link.audienceId != Sdk.SidecarShareAnyone || !canNarrow -> KitEnd.None
            busy -> KitEnd.Busy(narrow)
            else -> KitEnd.Act(KitAction(narrow) { onAsk(ProgramAsk.Narrow(link)) })
        },
    )
}

@Composable
private fun ProgramAskDialog(ask: ProgramAsk, page: ProgramPageUi, actions: ProgramActions, onDone: () -> Unit) {
    val name = untrusted(page.item.name)
    when (ask) {
        ProgramAsk.Stop -> KitConfirm(
            title = stringResource(R.string.programs_stop_title, name),
            body = stringResource(R.string.programs_stop_local),
            confirm = KitAction(stringResource(R.string.bot_run_stop), danger = true) {
                onDone()
                actions.stop()
            },
            onDismiss = onDone,
        )
        ProgramAsk.Unschedule -> KitConfirm(
            title = stringResource(R.string.programs_unschedule_title, name),
            body = stringResource(R.string.programs_unschedule_body),
            confirm = KitAction(stringResource(R.string.programs_unschedule), danger = true) {
                onDone()
                page.times?.let { actions.unschedule(it.key) }
            },
            onDismiss = onDone,
        )
        is ProgramAsk.Revoke -> KitConfirm(
            title = stringResource(R.string.programs_revoke_title),
            body = stringResource(R.string.programs_revoke_body, untrusted(ask.link.host)),
            confirm = KitAction(stringResource(R.string.programs_revoke), danger = true) {
                onDone()
                actions.revoke(ask.link.key)
            },
            onDismiss = onDone,
        )
        is ProgramAsk.Narrow -> KitConfirm(
            title = stringResource(R.string.programs_share_narrow_title),
            body = stringResource(R.string.programs_share_narrow_body),
            confirm = KitAction(stringResource(R.string.programs_share_narrow)) {
                onDone()
                actions.narrow(ask.link.key)
            },
            onDismiss = onDone,
        )
        is ProgramAsk.Keep -> KitConfirm(
            title = stringResource(R.string.programs_keep_title),
            body = (
                listOf(stringResource(R.string.programs_keep_body)) +
                    ask.text.plans.map { stringResource(R.string.programs_keep_plan, untrusted(it.agent), untrusted(it.model)) }
                ).joinToString("\n"),
            confirm = KitAction(stringResource(R.string.programs_keep)) {
                onDone()
                actions.keepText(ask.text.version)
            },
            onDismiss = onDone,
        )
        is ProgramAsk.Attempts -> KitConfirm(
            title = stringResource(R.string.amp_parallel),
            body = stringResource(R.string.amp_future_runs),
            confirm = KitAction(stringResource(if (ask.on) R.string.compute_auto_renew_turn_on else R.string.turn_off)) {
                onDone()
                page.models?.let { actions.parallelAttempts(it.version, ask.on) }
            },
            onDismiss = onDone,
        )
    }
}

/** What a reviewer is, in a word: off, automatic or the model. */
@Composable
internal fun reviewerWord(terms: ReviewerTerms): String = when (terms.reviewerId) {
    Sdk.SidecarReviewerNone -> stringResource(R.string.off)
    Sdk.SidecarReviewerAuto -> kitFacts(stringResource(R.string.dev_ip_family_auto), untrusted(terms.reviewerModel)).orEmpty()
    else -> untrusted(terms.reviewerModel)
}

/** What two checks of a delivery reserve, and that the reviewer is of the worker's own family. */
@Composable
internal fun reviewerPrice(terms: ReviewerTerms, locale: Locale): String? = kitFacts(
    if (terms.holdNanoUsd == 0L) null else stringResource(R.string.programs_review_hold, kitMoney(terms.holdNanoUsd, KitMoney.Exact, locale)),
    if (terms.sameFamily) stringResource(R.string.programs_review_same_family) else null,
)
