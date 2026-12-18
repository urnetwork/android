package com.bringyour.network.ui.bot

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.referral.rememberReducedMotion
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.MainBorderBase

/** Visible and spoken text comes from the eventual localized owner or a fixture. */
internal data class BotWorkLabels(
    val loading: String,
    val unavailable: String,
    val finalStateUnavailable: String,
    val openPlan: String,
    val visibleProgress: (BotWorkIndicatorText) -> String,
    val spokenProgress: (BotWorkIndicatorText) -> String,
    val activity: (BotWorkActivity) -> String,
    val needsYou: (Int) -> String,
    val change: (BotWorkChangeCounts) -> String,
    val stepState: (BotWorkStepState) -> String,
    val stepCounts: (BotWorkStep) -> String?,
    // a card's title for a plan's first report of its goal
    val newGoal: String = "",
)

/** One projection with the optional active batch from its own report. */
internal data class BotWorkIndicatorText(val progress: BotWorkProgress, val activeBatch: BotWorkStep?)

internal data class BotWorkLayout(
    val tiers: BotWorkTierSettings = BotWorkTierSettings(),
    val trackHeight: Dp = 6.dp,
    val segmentGap: Dp = 2.dp,
    val stripeSpacing: Dp = 7.dp,
    val spacing: Dp = 4.dp,
    val dotDiameter: Dp = 8.dp,
    val dotStroke: Dp = 1.dp,
    val dotPulseMillis: Int = 850,
    val summaryLines: Int = 2,
    val activityLines: Int = 2,
    val attentionLines: Int = 1,
    val cardPadding: Dp = 12.dp,
    val cardRadius: Dp = 12.dp,
    val rowPadding: Dp = 8.dp,
    val outlineWidth: Dp = 1.dp,
    val focusWidth: Dp = 2.dp,
    val minimumTarget: Dp = 48.dp,
)

/** In-session indicator for a single local agent. Its owner supplies the adjacent session pill. */
@Composable
internal fun BotWorkInline(
    state: BotWorkUi,
    labels: BotWorkLabels,
    modifier: Modifier = Modifier,
    layout: BotWorkLayout = BotWorkLayout(),
) {
    if (state == BotWorkUi.Hidden) return
    val column = modifier.tabletReadableColumn().fillMaxWidth()
    val semantics = if (state == BotWorkUi.Loading) Modifier.clearAndSetSemantics {
        contentDescription = labels.loading
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    } else Modifier
    Column(column.then(semantics)) { BotWorkInlineRows(state, labels, layout) }
}

@Composable
private fun BotWorkInlineRows(state: BotWorkUi, labels: BotWorkLabels, layout: BotWorkLayout) {
    val loading = state == BotWorkUi.Loading
    val snapshot = when (state) {
        is BotWorkUi.Current -> state.snapshot
        is BotWorkUi.Closed -> state.last
        else -> null
    }
    val activity = snapshot?.activity.takeIf { state is BotWorkUi.Current }
    val progress = snapshot?.progress?.let { reported ->
        reported.copy(timeLeftSeconds = reported.timeLeftSeconds?.takeIf {
            reported.ended == null && state is BotWorkUi.Current &&
                (reported.kind == BotWorkKind.Steps || reported.kind == BotWorkKind.Count) &&
                !(activity?.displayBusy == BotWorkBusy.Waiting && (activity?.needsYou ?: 0) > 0)
        })
    }
    val indicator = progress?.let { BotWorkIndicatorText(it, snapshot?.activeBatch()) }
    val finalUnavailable = state is BotWorkUi.Closed && !state.finalStateAvailable
    val summary = when {
        indicator != null -> labels.visibleProgress(indicator)
        finalUnavailable -> labels.finalStateUnavailable
        state == BotWorkUi.Failed || (state is BotWorkUi.Current && activity == null) -> labels.unavailable
        else -> null
    }
    val activityText = if (finalUnavailable && progress != null) labels.finalStateUnavailable else activity?.let(labels.activity)
    val attention = activity?.needsYou?.takeIf { it > 0 }?.let(labels.needsYou)
    val spokenProgress = indicator?.let(labels.spokenProgress)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(layout.spacing)) {
        if (loading) SkeletonLine(layout.trackHeight) else BotWorkTrack(snapshot, spokenProgress, layout)
        BotWorkLine(summary, layout.summaryLines, loading, describeText = spokenProgress == null)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(layout.spacing)) {
            Box(Modifier.padding(top = layout.spacing), contentAlignment = Alignment.Center) {
                if (activity != null) {
                    BotWorkDot(activity.displayBusy, layout)
                } else {
                    Box(Modifier.size(layout.dotDiameter))
                }
            }
            BotWorkLine(activityText, layout.activityLines, loading, Modifier.weight(1f))
        }
        BotWorkLine(attention, layout.attentionLines, loading, Modifier.padding(start = layout.dotDiameter + layout.spacing))
    }
}

/** Each state lays out the same number of lines in the actual text style at the current font scale. */
@Composable
private fun BotWorkLine(
    text: String?,
    lines: Int,
    loading: Boolean,
    modifier: Modifier = Modifier,
    describeText: Boolean = true,
) {
    Box(modifier.fillMaxWidth()) {
        Text(
            text = text.orEmpty(),
            modifier = if (text == null || !describeText) Modifier.clearAndSetSemantics {} else Modifier,
            style = MaterialTheme.typography.bodySmall,
            minLines = lines,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
        if (loading) {
            Box(Modifier.matchParentSize().padding(vertical = 2.dp).clip(RoundedCornerShape(50))
                .background(MainBorderBase).skeletonShimmer())
        }
    }
}

@Composable
internal fun BotWorkTrack(snapshot: BotWorkSnapshot?, spoken: String?, layout: BotWorkLayout) {
    val progress = snapshot?.progress
    val fraction = progress?.determinateFraction
    val striped = progress?.kind == BotWorkKind.OpenEnded || progress?.kind == BotWorkKind.NoGoal
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val colors = MaterialTheme.colorScheme
    val steps = snapshot?.work?.takeIf {
        fraction != null && it.hasCompleteSteps() && it.steps.size in 1..layout.tiers.smallPlanSteps
    }?.steps
    val progressSemantics = if (fraction == null && !striped && spoken == null) Modifier else Modifier.semantics {
        when {
            striped -> progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            fraction != null -> progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
        }
        if (spoken != null) stateDescription = spoken
    }
    Canvas(Modifier.fillMaxWidth().height(layout.trackHeight)
        .clip(RoundedCornerShape(layout.trackHeight / 2)).then(progressSemantics)) {
        fun fill(color: Color, start: Float, width: Float) {
            if (width <= 0f) return
            val left = if (rtl) size.width - start - width else start
            drawRect(color, topLeft = Offset(left, 0f), size = Size(width, size.height))
        }

        if (striped) {
            fill(colors.surfaceVariant, 0f, size.width)
            val spacing = layout.stripeSpacing.toPx().coerceAtLeast(1f)
            var x = -size.height
            while (x < size.width) {
                drawLine(colors.outline, Offset(x, size.height), Offset(x + size.height, 0f), layout.dotStroke.toPx())
                x += spacing
            }
        } else if (steps != null) {
            val gap = layout.segmentGap.toPx().coerceAtMost(size.width / (steps.size * 2))
            val width = (size.width - gap * (steps.size - 1)) / steps.size
            steps.forEachIndexed { index, step ->
                val start = (width + gap) * index
                fill(colors.surfaceVariant, start, width)
                val stepFraction = step.filledShare
                val failed = if (step.state == BotWorkStepState.Failed) 1f else step.items?.let {
                    botWorkShare(it.counts?.failed, it.total)
                } ?: 0f
                val failedShare = failed.coerceAtMost(stepFraction)
                fill(colors.primary, start, width * (stepFraction - failedShare))
                fill(colors.error, start + width * (stepFraction - failedShare), width * failedShare)
            }
        } else if (fraction != null && progress != null) {
            val failed = botWorkShare(progress.failed, progress.total).coerceAtMost(fraction)
            fill(colors.surfaceVariant, 0f, size.width)
            fill(colors.primary, 0f, size.width * (fraction - failed))
            fill(colors.error, size.width * (fraction - failed), size.width * failed)
        }
    }
}

@Composable
internal fun BotWorkDot(busy: BotWorkBusy, layout: BotWorkLayout) {
    val colors = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val opacity = if (busy == BotWorkBusy.Working && !reducedMotion) {
        val phase by rememberInfiniteTransition(label = "botWorkDot").animateFloat(
            initialValue = 1f,
            targetValue = 0.55f,
            animationSpec = infiniteRepeatable(tween(layout.dotPulseMillis), RepeatMode.Reverse),
            label = "botWorkPulse",
        )
        phase
    } else 1f
    Canvas(Modifier.size(layout.dotDiameter)) {
        val stroke = layout.dotStroke.toPx()
        when (busy) {
            BotWorkBusy.Working -> drawCircle(colors.primary.copy(alpha = opacity))
            BotWorkBusy.Waiting, BotWorkBusy.Blocked -> drawCircle(colors.onSurface, radius = size.minDimension / 2 - stroke / 2, style = Stroke(stroke))
            BotWorkBusy.Idle -> drawCircle(colors.outline)
            BotWorkBusy.Offline -> {
                drawCircle(colors.outline)
                drawLine(colors.onSurface, Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = stroke)
            }
        }
    }
}

/** One transcript card and one optional, matching plan action. Step rows are read-only. */
@Composable
internal fun BotWorkChangeCard(
    card: BotWorkChangeCardModel,
    labels: BotWorkLabels,
    modifier: Modifier = Modifier,
    onOpenPlan: ((BotWorkPlanRef) -> Unit)? = null,
    layout: BotWorkLayout = BotWorkLayout(),
) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val action = if (onOpenPlan == null) Modifier else Modifier
        .heightIn(min = layout.minimumTarget)
        .onFocusChanged { focused = it.isFocused }
        .clickable(onClickLabel = labels.openPlan, role = Role.Button) { onOpenPlan(card.target) }
    Surface(
        modifier = modifier.tabletReadableColumn().fillMaxWidth().then(action),
        color = colors.surface,
        shape = RoundedCornerShape(layout.cardRadius),
        border = if (focused) BorderStroke(layout.focusWidth, colors.primary) else BorderStroke(layout.outlineWidth, colors.outlineVariant),
    ) {
        Column(Modifier.padding(layout.cardPadding)) {
            Text(
                if (card.newGoal) labels.newGoal else labels.change(card.counts),
                style = MaterialTheme.typography.titleSmall,
            )
            if (card.runningTogether > 1) {
                Text(stringResource(R.string.plan_simultaneous, card.runningTogether), style = MaterialTheme.typography.bodySmall)
            }
            // the goal as the program reported it, plain text
            card.goal.takeIf { it.isNotBlank() }?.let { goal ->
                Text(goal, style = MaterialTheme.typography.bodyMedium, maxLines = layout.summaryLines, overflow = TextOverflow.Ellipsis)
            }
            card.steps.forEachIndexed { index, step ->
                if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                Column(Modifier.fillMaxWidth().padding(vertical = layout.rowPadding), verticalArrangement = Arrangement.spacedBy(layout.spacing)) {
                    step.title?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text(
                        labels.stepState(step.state),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (step.state == BotWorkStepState.Failed) colors.error else colors.onSurfaceVariant,
                    )
                    labels.stepCounts(step)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    step.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}
