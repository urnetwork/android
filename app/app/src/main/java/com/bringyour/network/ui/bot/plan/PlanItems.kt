package com.bringyour.network.ui.bot.plan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotWorkActivity
import com.bringyour.network.ui.bot.BotWorkLabels
import com.bringyour.network.ui.bot.BotWorkPages
import com.bringyour.network.ui.bot.BotWorkPlanRef
import com.bringyour.network.ui.bot.BotWorkStep
import com.bringyour.network.ui.bot.BotWorkStepState
import com.bringyour.network.ui.bot.BotWorkTierSettings
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium

@Composable
private fun cellColor(state: BotWorkStepState): Color = when (state) {
    BotWorkStepState.Failed -> MaterialTheme.colorScheme.error
    BotWorkStepState.Blocked -> Amber
    BotWorkStepState.Doing -> BlueMedium
    BotWorkStepState.Todo -> MaterialTheme.colorScheme.surfaceVariant
    BotWorkStepState.Done -> MaterialTheme.colorScheme.primary
    BotWorkStepState.Skipped -> MaterialTheme.colorScheme.outline
}

@Composable
private fun PlanItemStrip(
    rows: List<PlanItem>,
    labels: BotWorkLabels,
    selected: IntRange?,
    select: (IntRange?) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = (maxWidth.value / 48).toInt().coerceAtLeast(1)
        val cells = remember(rows, count) { planCells(rows, count) }
        Row(Modifier.fillMaxWidth().focusGroup()) {
            cells.forEach { cell ->
                val group = rows.subList(cell.range.first, cell.range.last + 1)
                val words = group.groupingBy { it.state }.eachCount().entries.joinToString { (state, n) ->
                    labels.stepState(state) + " " + n
                }
                val range = (cell.range.first + 1).toString() + "–" + (cell.range.last + 1)
                val spokenRange = stringResource(R.string.bot_work_parts, range, words)
                var focused by remember { mutableStateOf(false) }
                val outline = if (selected == cell.range || focused) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary)
                } else Modifier
                Box(
                    Modifier.weight(1f).sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .onFocusChanged { focused = it.isFocused }
                        .then(outline)
                        .semantics { contentDescription = spokenRange }
                        .clickable { select(cell.range.takeUnless { it == selected }) }
                        .padding(2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.fillMaxWidth().height(14.dp).background(cellColor(cell.state)))
                }
            }
        }
    }
}

@Composable
internal fun PlanItems(
    pages: BotWorkPages,
    reference: BotWorkPlanRef,
    step: BotWorkStep,
    activity: BotWorkActivity?,
    labels: BotWorkPlanLabels,
    tiers: BotWorkTierSettings,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var filter by remember { mutableStateOf(PlanFilter(null, "")) }
    val counts = step.items?.counts
    val position = rememberLazyListState()
    var list by remember(filter) { mutableStateOf(PlanList(filter)) }
    var failed by remember(filter) { mutableStateOf(false) }
    var selected by remember(filter) { mutableStateOf<IntRange?>(null) }
    // The summary supplies counts but no map from a cell to its items. Build the strip from the
    // exact cursor chain in order. The list can render its first page while the other cells load.
    LaunchedEffect(pages, reference, step, filter, tiers) {
        val requested = filter
        var current = PlanList(requested)
        while (!current.complete) {
            val raw = pages.items(reference, requested.query(step.id, current.next))
            val result = current.append(step, raw, tiers)
            if (requested != filter) break
            if (result == null) {
                failed = true
                break
            }
            list = result
            current = result
        }
    }
    LaunchedEffect(filter, selected) { position.scrollToItem(0) }
    val rows = list.rows
    val shown = selected?.let { rows.subList(it.first, it.last + 1) } ?: rows
    Column(Modifier.tabletReadableColumn().fillMaxSize().padding(horizontal = 16.dp)) {
        TextButton(onClick = onBack) { Text(labels.back) }
        LazyColumn(state = position, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(botSanitize(step.title.orEmpty()), style = MaterialTheme.typography.titleLarge)
                activity?.let { Text(labels.work.activity(it)) }
                LinearProgressIndicator(progress = { step.filledShare }, modifier = Modifier.fillMaxWidth())
                labels.work.stepCounts(step)?.let { Text(it) }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemFilters.forEach { state ->
                        FilterChip(
                            selected = filter.state == state,
                            onClick = { filter = filter.copy(state = state.takeUnless { it == filter.state }) },
                            label = { Text(labels.work.stepState(state) + " · " + counts?.count(state)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = filter.search,
                    onValueChange = { filter = filter.copy(search = it) },
                    label = { Text(stringResource(R.string.bot_sessions_search_action)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                when {
                    failed -> Text(labels.work.unavailable)
                    !list.complete -> SkeletonLine(48.dp)
                    rows.isEmpty() -> Text(stringResource(R.string.compute_breakdown_empty))
                    else -> {
                        PlanItemStrip(rows, labels.work, selected) { selected = it }
                        if (selected != null) {
                            TextButton(onClick = { selected = null }) { Text(stringResource(R.string.bot_agents_show_all)) }
                        }
                    }
                }
            }
            if (!failed) {
                items(shown, key = { it.id }) { row ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(botSanitize(row.name), style = MaterialTheme.typography.bodyLarge)
                        Text(labels.work.stepState(row.state), style = MaterialTheme.typography.labelMedium)
                        row.note?.let { Text(botSanitize(it)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EarlierPlanGoals(pages: BotWorkPages, labels: BotWorkPlanLabels, target: ULong?) {
    var goals by remember(pages, target) { mutableStateOf(EarlierGoals()) }
    var failed by remember(pages, target) { mutableStateOf(false) }
    var load by remember(pages, target) { mutableStateOf(target != null) }
    if (load) {
        LaunchedEffect(pages, target) {
            val more = goals.append(pages.earlierGoals(goals.next.orEmpty()))
            if (more != null) goals = more else failed = true
            load = false
        }
    }
    if (goals.next != null && !failed) {
        TextButton(onClick = { load = true }, enabled = !load) {
            Text(if (load) labels.work.loading else stringResource(R.string.plan_earlier_goals))
        }
    }
    if (failed) Text(labels.work.unavailable)
    for (goal in goals.goals) {
        key(goal.revision) {
            Text(botSanitize(goal.goal), style = if (target == goal.revision) {
                MaterialTheme.typography.titleMedium
            } else MaterialTheme.typography.bodyLarge)
            Text(goal.closed, style = MaterialTheme.typography.bodySmall)
            Text(itemFilters.filter { goal.counts.count(it) > 0 }.joinToString(" · ") {
                labels.work.stepState(it) + " " + goal.counts.count(it)
            })
        }
    }
}
