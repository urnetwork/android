package com.bringyour.network.ui.bot.programs

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitCount
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitFolds
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.StatusGreen
import com.bringyour.network.ui.theme.StatusRed
import com.bringyour.network.ui.theme.StatusYellow
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.util.Locale

/** What the plan page asks its controller for. */
internal interface PlanActions {
    fun refresh() = Unit
    fun earlier() = Unit
    fun openStep(key: String) = Unit
    fun closeStep() = Unit
    fun itemsState(stateId: String) = Unit
    fun itemsSearch(text: String) = Unit

    // one cell's items alone, -1 for all; and how many cells fit
    fun itemsCell(index: Int) = Unit
    fun itemsCellCount(count: Int) = Unit
    fun nextItems() = Unit
    fun previousItems() = Unit
    fun refreshItems() = Unit
    fun itemsAtStart(atStart: Boolean) = Unit
}

/** T25 in its frame, drawn from state alone: every step on one list, and beside or over it the items of one (T27). */
@Composable
internal fun PlanFrame(
    ui: PlanUi?,
    host: SidecarHostState,
    actions: PlanActions,
    onBack: () -> Unit,
    // what waits for the person, and words for the agent that works; null where neither opens from here
    onNeedsYou: (() -> Unit)? = null,
    onSteer: (() -> Unit)? = null,
) {
    val list: @Composable () -> Unit = { PlanList(ui, host, actions, onBack, onNeedsYou, onSteer) }
    // a second pane only for a plan that has something to open in it
    if (ui == null || ui.steps.none { it.items != null }) {
        list()
        return
    }
    KitPanes(
        detail = ui.items?.let { items -> ({ PlanItemsPane(ui, items, host, actions) }) },
        onCloseDetail = actions::closeStep,
        list = list,
    )
}

/** Why a run has no plan to show here, and for one on another device what brings it. */
@StringRes
internal fun planUnavailable(errorId: String): Int = when (errorId) {
    Sdk.SidecarPlanRunNotHere -> R.string.bot_work_not_here
    Sdk.SidecarPlanNotKnown -> R.string.bot_work_not_known
    else -> R.string.bot_work_unavailable
}

@Composable
private fun PlanList(
    ui: PlanUi?,
    host: SidecarHostState,
    actions: PlanActions,
    onBack: () -> Unit,
    onNeedsYou: (() -> Unit)?,
    onSteer: (() -> Unit)?,
) {
    val read = ui?.read ?: pageReadOf(host)
    val unavailable = stringResource(planUnavailable(read.errorId))
    val words = pageWords(read = read, host = host, empty = unavailable, failed = unavailable, unavailable = unavailable)
    val folds = rememberKitFolds(ui?.steps?.size ?: 0)
    val text = planText()
    val steer = onSteer?.takeIf { ui?.status?.over == false }
    KitScreen(
        title = stringResource(R.string.programs_plan),
        onBack = onBack,
        foot = steer?.let { onClick ->
            ({ KitButton(KitAction(stringResource(R.string.plan_steer), onClick = onClick), KitWeight.Secondary, fill = true) })
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                val status = ui?.status ?: return@read
                group("now") { PlanNow(ui, status, onNeedsYou) }
                // a run that has said nothing is not a plan of no steps
                if (!ui.hasPlan) note(text.noGoal, key = "no-goal")
                planSteps(ui, folds, text, actions)
                if (0 < ui.omittedCount) note(text.omitted, key = "omitted")
                earlierGoals(ui, text, actions)
            }
        }
    }
}

@Composable
private fun PlanNow(ui: PlanUi, status: WorkStatus, onNeedsYou: (() -> Unit)?) {
    val needsYou = 0 < status.needsYou && onNeedsYou != null
    Column(
        Modifier.padding(start = KitSpace.edge, top = KitSpace.m, end = KitSpace.edge, bottom = if (needsYou) 0.dp else KitSpace.m),
        verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
    ) {
        if (status.goal.isNotEmpty()) {
            Text(untrusted(status.goal), style = KitType.body, color = TextPrimary)
            KitNote(stringResource(R.string.bot_work_reported))
        }
        WorkStatusLines(status, page = true)
        if (ui.endUnknown) KitNote(stringResource(R.string.bot_work_final_unknown))
        status.waits.forEach { KitNote(workWaitWords(it)) }
        ui.holds.forEach { hold ->
            val word = stringResource(if (hold.parked) R.string.bot_wait_parked else R.string.bot_wait_job)
            KitNote(kitFacts(word, untrusted(hold.tool), untrusted(hold.on)).orEmpty())
        }
    }
    if (0 < status.needsYou && onNeedsYou != null) NeedsYou(status.needsYou, onNeedsYou)
}

/** The page's words, read before its column is laid out. */
private class PlanText(
    val noGoal: String,
    val omitted: String,
    val earlier: String,
    val failed: String,
    val firstPass: String,
    val later: String,
    // by Sdk.SidecarPlan* group
    val groups: Map<String, String>,
)

@Composable
private fun planText() = PlanText(
    noGoal = stringResource(R.string.bot_work_no_goal_reported),
    omitted = stringResource(R.string.programs_plan_omitted),
    earlier = stringResource(R.string.plan_earlier_goals),
    failed = stringResource(R.string.programs_partial),
    firstPass = stringResource(R.string.bot_deadline_first),
    later = stringResource(R.string.bot_deadline_later),
    groups = mapOf(
        Sdk.SidecarPlanAll to stringResource(R.string.programs_plan_steps),
        Sdk.SidecarPlanNow to stringResource(R.string.programs_plan_now),
        Sdk.SidecarPlanNext to stringResource(R.string.programs_plan_next),
        Sdk.SidecarPlanTodo to stringResource(R.string.bot_work_step_todo),
        Sdk.SidecarPlanFailed to stringResource(R.string.bot_work_step_failed),
        Sdk.SidecarPlanDone to stringResource(R.string.bot_work_step_done),
        Sdk.SidecarPlanSkipped to stringResource(R.string.bot_work_step_skipped),
        Sdk.SidecarPlanUnknown to stringResource(R.string.plan_other),
    ),
)

// the groups the sdk made; with a deadline, what belongs to the first pass and what is for later
private fun KitColumnScope.planSteps(ui: PlanUi, folds: KitFolds, text: PlanText, actions: PlanActions) {
    val sections = if (ui.steps.any { it.later }) {
        val (later, first) = ui.steps.sortedBy { it.number }.partition { it.later }
        listOf(KitSection("first", text.firstPass, first, urgent = true), KitSection("later", text.later, later))
    } else {
        ui.steps.groupBy { it.groupId }.map { (group, steps) -> KitSection(group, text.groups[group].orEmpty(), steps, group in openGroups) }
    }
    sections(sections, folds, key = { "step:" + it.key }, selected = { it.key == ui.items?.stepKey }) { step ->
        PlanStepRow(step, selected = step.key == ui.items?.stepKey) { actions.openStep(step.key) }
    }
}

private val openGroups = setOf(Sdk.SidecarPlanAll, Sdk.SidecarPlanNow, Sdk.SidecarPlanNext, Sdk.SidecarPlanFailed)

/** "3. Port the parser", then its count, what it waits for and what it said last. */
@Composable
internal fun PlanStepRow(step: PlanStep, selected: Boolean = false, onOpen: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    KitRow(
        title = stringResource(R.string.programs_plan_step, locale.count(step.number.toLong()), untrusted(step.title).ifEmpty { "…" }),
        titleLines = KIT_WHOLE,
        supporting = kitFacts(
            step.count?.let { countWords(it, locale) },
            if (step.blockedBy.isEmpty()) null else stringResource(R.string.bot_work_step_blocked) + ": " + untrusted(step.blockedBy),
            if (step.after.isEmpty()) null else stringResource(R.string.plan_after) + " " + step.after.joinToString { locale.count(it.toLong()) },
            if (step.critical) stringResource(R.string.plan_critical_path) else null,
            if (step.skeleton) stringResource(R.string.programs_plan_skeleton) else null,
            if (step.estimateMinutes == 0L) null else workDuration(step.estimateMinutes * 60, locale),
            untrusted(step.note),
        ),
        end = if (step.items == null) stepEnd(step.stateId) else KitEnd.Go(stepWord(step.stateId)),
        selected = selected,
        onClick = if (step.items == null) null else onOpen,
    )
}

/** "112 of 400 files". */
@Composable
private fun countWords(count: PlanStepCount, locale: Locale): String {
    val counted = stringResource(R.string.program_status_progress_count, locale.count(count.finished), locale.count(count.total))
    return if (count.unit.isEmpty()) counted else stringResource(R.string.program_status_count_with_unit, counted, untrusted(count.unit))
}

/** A step's or an item's state: its word, and a mark where the state has one. */
@Composable
private fun stepEnd(stateId: String): KitEnd {
    val word = stepWord(stateId)
    val dot = when (stateId) {
        Sdk.SidecarWorkStepDoing -> KitDot.Working
        Sdk.SidecarWorkStepBlocked -> KitDot.Waiting
        Sdk.SidecarWorkStepDone -> KitDot.Good
        Sdk.SidecarWorkStepFailed -> KitDot.Failed
        else -> return KitEnd.Value(word)
    }
    return KitEnd.Status(dot, word)
}

@Composable
internal fun stepWord(stateId: String): String = stringResource(
    when (stateId) {
        Sdk.SidecarWorkStepDoing -> R.string.bot_work_step_doing
        Sdk.SidecarWorkStepBlocked -> R.string.bot_work_step_blocked
        Sdk.SidecarWorkStepDone -> R.string.bot_work_step_done
        Sdk.SidecarWorkStepFailed -> R.string.bot_work_step_failed
        Sdk.SidecarWorkStepSkipped -> R.string.bot_work_step_skipped
        Sdk.SidecarWorkStepTodo -> R.string.bot_work_step_todo
        else -> R.string.plan_other
    },
)

// read once the person reaches the end of the steps; nothing is said until there is one, or a read failed
private fun KitColumnScope.earlierGoals(ui: PlanUi, text: PlanText, actions: PlanActions) {
    if (ui.earlierGoals.isNotEmpty() || ui.earlier == KitMore.Failed) title(text.earlier)
    rows(ui.earlierGoals, key = { "goal:" + it.key }) { goal ->
        SentenceRow(
            untrusted(goal.goal),
            kitFacts(
                *goal.counts.map { stringResource(R.string.bot_sessions_group_count, stepWord(it.stateId), it.count.toInt()) }.toTypedArray(),
                if (goal.closedAtMillis == 0L) null else pageTime(goal.closedAtMillis),
            ),
        )
    }
    more(ui.earlier, text.failed, key = "earlier-more", onMore = actions::earlier)
}

/** T27: every item of one step, by state and by name, read as it scrolls. */
@Composable
private fun PlanItemsPane(ui: PlanUi, items: PlanItems, host: SidecarHostState, actions: PlanActions) {
    val step = ui.steps.firstOrNull { it.key == items.stepKey }
    var typed by rememberSaveable(items.stepKey, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(items.search)) }
    val locale = LocalConfiguration.current.locales[0]
    val search = stringResource(R.string.programs_plan_search)
    val elsewhere = stringResource(R.string.programs_plan_elsewhere)
    val failed = stringResource(R.string.load_failed)
    val none = stringResource(R.string.programs_plan_no_items)
    val words = pageWords(
        read = items.read,
        host = host,
        empty = if (items.search.isBlank()) none else stringResource(R.string.search_none_found, items.search.trim()),
        failed = failed,
    )
    val counts = step?.items.orEmpty().map { KitCount(it.stateId, stepWord(it.stateId), it.count.toInt(), stepTone(it.stateId)) }
    KitScreen(title = step?.let { untrusted(it.title) } ?: stringResource(R.string.programs_plan), onBack = actions::closeStep) {
        KitWindowList(
            window = items.window,
            failed = failed,
            onOlder = actions::nextItems,
            onNewer = actions::previousItems,
            onFollowing = actions::itemsAtStart,
            head = {
                val state = if (items.stateId.isEmpty()) emptySet() else setOf(items.stateId)
                val onState: (String) -> Unit = { actions.itemsState(if (it == items.stateId) "" else it) }
                if (!items.elsewhere && (items.cells.isNotEmpty() || items.read.isLoading)) {
                    block("cells") { PlanCells(items, actions) }
                    if (1 < counts.size) block("states") { KitFilters(counts.map { KitOption(it.key, it.label + " " + locale.count(it.count.toLong())) }, state, onState) }
                } else if (1 < counts.size) {
                    counts(counts, state, onToggle = onState)
                }
                if (items.elsewhere) {
                    note(elsewhere, key = "elsewhere")
                } else {
                    block("search") {
                        KitSearch(
                            value = typed,
                            onChange = {
                                val changed = it.text != typed.text
                                typed = it
                                if (changed) actions.itemsSearch(it.text)
                            },
                            label = search,
                        )
                    }
                    read(items.read.shown, words, onRetry = actions::refreshItems, skeletonRows = 8, skeletonLines = 1) {}
                }
            },
        ) { item ->
            KitRow(title = untrusted(item.name), titleLines = KIT_WHOLE, supporting = untrusted(item.note).ifEmpty { null }, end = stepEnd(item.stateId))
        }
    }
}

/**
 * The whole list as cells, each a run of its items in the color of the one that
 * needs a look first. A tap shows a cell's items alone, and another tap all of
 * them. It keeps its height until the cells are read.
 */
@Composable
private fun PlanCells(items: PlanItems, actions: PlanActions) {
    val locale = LocalConfiguration.current.locales[0]
    BoxWithConstraints(Modifier.fillMaxWidth().height(KitSpace.target)) {
        // each wide enough to touch
        val count = (maxWidth / KitSpace.target).toInt().coerceAtLeast(1)
        LaunchedEffect(count) { actions.itemsCellCount(count) }
        Row(Modifier.fillMaxSize()) {
            var before = 0L
            items.cells.forEachIndexed { index, cell ->
                val first = locale.count(before + 1)
                before += cell.count
                val range = if (cell.count == 1L) first else first + "–" + locale.count(before)
                val spoken = kitFacts(range, stepWord(cell.stateId)).orEmpty()
                val selected = index == items.cell
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .focusRing(KitShape.small)
                        .selectable(selected = selected, onClick = { actions.itemsCell(if (selected) -1 else index) })
                        .semantics { contentDescription = spoken }
                        .padding(horizontal = KitSpace.hairline),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            // the one that is open stands out by its height, not by its color alone
                            .height(if (selected) KitSpace.xxl else KitSpace.l)
                            .background(cellColor(cell.stateId), KitShape.small),
                    )
                }
            }
        }
    }
}

private fun cellColor(stateId: String): Color = when (stateId) {
    Sdk.SidecarWorkStepFailed -> StatusRed
    Sdk.SidecarWorkStepBlocked -> StatusYellow
    Sdk.SidecarWorkStepDoing -> BlueMedium
    Sdk.SidecarWorkStepDone -> StatusGreen
    Sdk.SidecarWorkStepSkipped -> MainBorderBase
    else -> TextFaint
}

private fun stepTone(stateId: String): KitTone = when (stateId) {
    Sdk.SidecarWorkStepFailed -> KitTone.Danger
    Sdk.SidecarWorkStepBlocked -> KitTone.Caution
    Sdk.SidecarWorkStepDone -> KitTone.Good
    else -> KitTone.Neutral
}
