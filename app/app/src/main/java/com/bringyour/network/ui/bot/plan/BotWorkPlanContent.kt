package com.bringyour.network.ui.bot.plan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotWorkPages
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.bot.BotWorkDot
import com.bringyour.network.ui.bot.BotWorkIndicatorText
import com.bringyour.network.ui.bot.BotWorkLabels
import com.bringyour.network.ui.bot.BotWorkLayout
import com.bringyour.network.ui.bot.BotWorkStep
import com.bringyour.network.ui.bot.BotWorkStepState
import com.bringyour.network.ui.bot.BotRunWaitRows
import com.bringyour.network.ui.bot.BotWorkTrack
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.TextFaint

internal data class BotWorkPlanLabels(
    val work: BotWorkLabels,
    val back: String,
    val reported: String,
    val noGoal: String,
    val progressUnavailable: String,
    val lastObserved: (String) -> String,
    val additions: (Int) -> String,
    val group: (BotWorkStepState, Int) -> String,
    val expanded: String,
    val collapsed: String,
)

internal data class BotWorkPlanLayout(
    val work: BotWorkLayout = BotWorkLayout(),
    val contentPadding: Dp = 16.dp,
    val titleLines: Int = 2,
    val provenanceLines: Int = 2,
    val compactTodoLimit: Int = 3,
)

/** Read-only detail for a selection and observation already authorized by its host. */
@Composable
internal fun BotWorkPlanContent(
    request: BotWorkPlanRequest,
    currentOwner: BotWorkPlanOwner?,
    labels: BotWorkPlanLabels,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    retained: BotWorkPlanObservation? = null,
    layout: BotWorkPlanLayout = BotWorkPlanLayout(),
    pages: BotWorkPages? = null,
    earlier: ULong? = null,
    onSteer: (() -> Unit)? = null,
    evidence: (@Composable (ULong) -> Unit)? = null,
) {
    val live by request.owner.live.collectAsStateWithLifecycle()
    val ui = remember(request, currentOwner, retained, layout.work.tiers, live) {
        presentBotWorkPlan(request, currentOwner, retained, layout.work.tiers)
    }
    if (ui == BotWorkPlanUi.Retired) {
        val exit by rememberUpdatedState(onBack)
        LaunchedEffect(request) { exit() }
        return
    }

    BackHandler(onBack = onBack)
    // a newer report of the same goal keeps the place, the open groups and the focus; another goal starts afresh
    key(request.owner, request.reference?.pair, request.reference?.goalRevision) {
        val scroll = rememberScrollState()
        val reference = request.reference
        var opened by remember(reference) { mutableStateOf<BotWorkStep?>(null) }
        val selected = opened
        val current = ui is BotWorkPlanUi.Ready && !ui.lastObserved && retained == null
        if (selected != null && pages != null && reference != null && current && ui is BotWorkPlanUi.Ready) {
            PlanItems(pages, reference, selected, ui.snapshot.activity, labels, layout.work.tiers) { opened = null }
            return@key
        }
        Column(modifier.tabletReadableColumn().fillMaxWidth()) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.sizeIn(minWidth = layout.work.minimumTarget, minHeight = layout.work.minimumTarget),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = labels.back)
            }
            val compact = !LocalWindowLayout.current.isMediumWidthOrWider
            Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).padding(layout.contentPadding),
                verticalArrangement = Arrangement.spacedBy(layout.work.spacing),
            ) {
                BotWorkPlanHeader(ui, request.reference != null, labels, layout)
                if (ui is BotWorkPlanUi.Ready) {
                    ui.added?.let { Text(labels.additions(it), style = MaterialTheme.typography.bodySmall) }
                    if (ui.finalStateUnavailable) {
                        Text(labels.work.finalStateUnavailable, style = MaterialTheme.typography.bodySmall)
                    }
                    ui.snapshot.activity?.let { activity ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(layout.work.spacing),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BotWorkDot(activity.displayBusy, layout.work)
                            Text(labels.work.activity(activity), style = MaterialTheme.typography.bodySmall)
                        }
                        activity.needsYou?.takeIf { it > 0 }?.let {
                            Text(labels.work.needsYou(it), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    BotRunWaitRows(ui.snapshot)
                    if (current) evidence?.invoke(ui.snapshot.revision)
                    if (current && onSteer != null) {
                        TextButton(onClick = onSteer) { Text(stringResource(R.string.plan_steer)) }
                    }
                    ui.snapshot.work?.let { report ->
                        val links = remember(report) { report.links() }
                        BotWorkPlanStepList(
                            report.steps, compact, labels, layout, links,
                            if (pages != null && current) { step -> opened = step } else null,
                        )
                    }
                }
                if (pages != null && (current || earlier != null)) {
                    EarlierPlanGoals(pages, labels, earlier)
                }
            }
        }
    }
}

@Composable
private fun BotWorkPlanHeader(
    ui: BotWorkPlanUi,
    expectsReport: Boolean,
    labels: BotWorkPlanLabels,
    layout: BotWorkPlanLayout,
) {
    val ready = ui as? BotWorkPlanUi.Ready
    val snapshot = ready?.snapshot
    val progress = snapshot?.progress?.let { BotWorkIndicatorText(it, snapshot?.activeBatch()) }
    val loading = ui == BotWorkPlanUi.Loading
    val title = when (ui) {
        BotWorkPlanUi.Retired, BotWorkPlanUi.Loading -> null
        BotWorkPlanUi.Unavailable -> labels.work.unavailable
        BotWorkPlanUi.FinalStateUnavailable -> labels.work.finalStateUnavailable
        is BotWorkPlanUi.Ready -> snapshot?.work?.goal ?: labels.noGoal
    }
    val formatProgress = if (ready?.lastObserved == true) labels.lastObserved else { text: String -> text }
    val indicator = when {
        progress != null -> formatProgress(labels.work.visibleProgress(progress))
        ready != null && !ready.finalStateUnavailable -> labels.progressUnavailable
        else -> null
    }
    val status = if (loading) Modifier.clearAndSetSemantics {
        contentDescription = labels.work.loading
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    } else Modifier
    Column(
        Modifier.fillMaxWidth().testTag("bot-work-plan-header").then(status),
        verticalArrangement = Arrangement.spacedBy(layout.work.spacing),
    ) {
        BotWorkPlanHeaderLine(
            title, MaterialTheme.typography.titleLarge, layout.titleLines, loading,
            if (title == null) Modifier else Modifier.semantics { heading() },
        )
        when {
            loading -> SkeletonLine(layout.work.trackHeight)
            progress != null -> BotWorkTrack(snapshot, formatProgress(labels.work.spokenProgress(progress)), layout.work)
            else -> Spacer(Modifier.height(layout.work.trackHeight))
        }
        BotWorkPlanHeaderLine(
            indicator, MaterialTheme.typography.bodySmall, layout.work.summaryLines, loading,
            if (progress == null) Modifier else Modifier.clearAndSetSemantics {},
        )
        if (expectsReport) {
            BotWorkPlanHeaderLine(
                labels.reported.takeIf { snapshot?.work != null },
                MaterialTheme.typography.bodySmall,
                layout.provenanceLines,
                loading,
            )
        }
    }
}

@Composable
private fun BotWorkPlanHeaderLine(
    text: String?,
    style: TextStyle,
    lines: Int,
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(Modifier.fillMaxWidth()) {
        Text(
            text.orEmpty(),
            modifier = if (text == null) Modifier.clearAndSetSemantics {} else modifier,
            style = style,
            minLines = lines,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
        if (loading) {
            Box(Modifier.matchParentSize()
                .padding(vertical = 2.dp)
                .clip(RoundedCornerShape(50))
                .background(MainBorderBase)
                .skeletonShimmer())
        }
    }
}

private sealed interface BotWorkPlanFocus {
    data class Step(val id: String) : BotWorkPlanFocus
    data class Group(val state: BotWorkStepState) : BotWorkPlanFocus
}

@Composable
internal fun BotWorkPlanStepList(
    steps: List<BotWorkStep>,
    compact: Boolean,
    labels: BotWorkPlanLabels,
    layout: BotWorkPlanLayout,
    links: Map<String, PlanLinks> = emptyMap(),
    openItems: ((BotWorkStep) -> Unit)? = null,
) {
    val narrowed = compactBotWorkPlanSteps(steps, layout.work.tiers, layout.compactTodoLimit)
    val stepFocus = remember(steps.map { it.id }) { steps.associate { it.id to FocusRequester() } }
    val groupFocus = remember { BotWorkStepState.entries.associateWith { FocusRequester() } }
    var focused by remember { mutableStateOf<BotWorkPlanFocus?>(null) }
    var hasFocus by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(arrayListOf<String>()) }

    val focusBeforeResize = focused.takeIf { hasFocus }
    LaunchedEffect(compact) {
        when (val previous = focusBeforeResize) {
            is BotWorkPlanFocus.Step -> {
                val group = narrowed.groups.firstOrNull { group -> group.steps.any { it.id == previous.id } }
                val destination = if (compact && group != null) groupFocus[group.state] else stepFocus[previous.id]
                destination?.requestFocus()
            }
            is BotWorkPlanFocus.Group -> {
                val first = narrowed.groups.firstOrNull { it.state == previous.state }?.steps?.firstOrNull()
                if (!compact && first != null) stepFocus[first.id]?.requestFocus()
            }
            null -> Unit
        }
    }

    val showSteps: @Composable (List<BotWorkStep>) -> Unit = { rows ->
        rows.forEach { step ->
            key(step.id) {
                BotWorkPlanStepRow(
                    step, labels, layout, stepFocus.getValue(step.id), links.getValue(step.id),
                    if (links.values.any { it.after.isNotEmpty() }) steps.indexOf(step) + 1 else null,
                    openItems,
                ) {
                    focused = BotWorkPlanFocus.Step(step.id)
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth().onFocusChanged { hasFocus = it.hasFocus }.focusGroup()) {
        showSteps(if (compact) narrowed.first else steps)
        if (compact) {
            narrowed.groups.forEach { group ->
                key(group.state) {
                    val groupName = group.state.name
                    val isExpanded = groupName in expanded
                    BotWorkPlanGroupRow(
                        group, isExpanded, labels, layout, groupFocus.getValue(group.state),
                        onFocus = { focused = BotWorkPlanFocus.Group(group.state) },
                        onToggle = {
                            expanded = ArrayList(if (isExpanded) expanded - groupName else expanded + groupName)
                        },
                    )
                    if (isExpanded) showSteps(group.steps)
                }
            }
        }
    }
}

@Composable
private fun BotWorkPlanStepRow(
    step: BotWorkStep,
    labels: BotWorkPlanLabels,
    layout: BotWorkPlanLayout,
    requester: FocusRequester,
    links: PlanLinks,
    number: Int?,
    openItems: ((BotWorkStep) -> Unit)?,
    onFocus: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val tap = if (step.items != null && openItems != null) {
        Modifier.clickable(role = Role.Button) { openItems(step) }
    } else Modifier.focusable()
    Column(
        Modifier.fillMaxWidth().focusRequester(requester).onFocusChanged {
            focused = it.isFocused
            if (focused) onFocus()
        }.then(tap).botWorkPlanFocusBorder(focused, layout)
            .semantics(mergeDescendants = true) {}.padding(layout.work.rowPadding),
        verticalArrangement = Arrangement.spacedBy(layout.work.spacing),
    ) {
        Text(
            (number?.let { "$it. " } ?: "") + botSanitize(step.title.orEmpty()),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (links.after.isNotEmpty()) Text(stringResource(R.string.plan_after) + " " + links.after.joinToString())
        if (links.critical) Text(stringResource(R.string.plan_critical_path), style = MaterialTheme.typography.labelMedium)
        links.blockedBy?.let { Text(labels.work.stepState(BotWorkStepState.Blocked) + " · " + botSanitize(it)) }
        Text(
            labels.work.stepState(step.state),
            color = if (step.state == BotWorkStepState.Failed) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            style = MaterialTheme.typography.bodySmall,
        )
        labels.work.stepCounts(step)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (step.state == BotWorkStepState.Blocked) {
            step.note?.takeIf { it.isNotBlank() }?.let { Text(botSanitize(it), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun BotWorkPlanGroupRow(
    group: BotWorkPlanGroup,
    expanded: Boolean,
    labels: BotWorkPlanLabels,
    layout: BotWorkPlanLayout,
    requester: FocusRequester,
    onFocus: () -> Unit,
    onToggle: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = layout.work.minimumTarget)
            .focusRequester(requester).onFocusChanged {
                focused = it.isFocused
                if (focused) onFocus()
            }
            .botWorkPlanFocusBorder(focused, layout)
            .onPreviewKeyEvent { event ->
                if (event.key != Key.Spacebar) {
                    false
                } else {
                    if (event.type == KeyEventType.KeyUp) onToggle()
                    true
                }
            }
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = if (expanded) labels.expanded else labels.collapsed }
            .padding(layout.work.rowPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(labels.group(group.state, group.steps.size), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Icon(
            if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = TextFaint,
        )
    }
}

@Composable
private fun Modifier.botWorkPlanFocusBorder(focused: Boolean, layout: BotWorkPlanLayout): Modifier =
    border(
        layout.work.focusWidth,
        if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
        RoundedCornerShape(layout.work.cardRadius),
    )
