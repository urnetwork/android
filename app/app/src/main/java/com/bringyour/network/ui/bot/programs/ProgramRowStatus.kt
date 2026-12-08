package com.bringyour.network.ui.bot.programs

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.referral.rememberReducedMotion

internal const val PROGRAM_ROW_STATUS_TAG = "program_row_status"

private data class ProgramRowStatusStyle(
    val lineGap: Dp = 6.dp,
    val dotSize: Dp = 8.dp,
    val dotLine: Dp = 1.5.dp,
    val barHeight: Dp = 6.dp,
    val segmentGap: Dp = 2.dp,
    val stripeInterval: Dp = 6.dp,
    val stripeLine: Dp = 2.dp,
    val pulseMillis: Int = 850,
    val minimumPulseAlpha: Float = 0.45f,
)

private val programRowStyle = ProgramRowStatusStyle()

/** Passive content. The owning list supplies the pane, the selected run's snapshot and any navigation. */
@Composable
internal fun ProgramRowStatus(input: ProgramRowStatusInput, modifier: Modifier = Modifier) {
    val status = presentProgramRowStatus(input)
    val loading = status == ProgramRowStatusPresentation.Loading
    val availability = when (status) {
        ProgramRowStatusPresentation.Loading -> {
            val loadingName = stringResource(R.string.program_status_loading)
            Modifier.clearAndSetSemantics {
                contentDescription = loadingName
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                liveRegion = LiveRegionMode.Polite
            }
        }
        ProgramRowStatusPresentation.Unavailable -> Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        else -> Modifier
    }
    Box(modifier.fillMaxWidth().testTag(PROGRAM_ROW_STATUS_TAG).then(availability)) {
        ProgramRowFootprint(loading)
        when (status) {
            ProgramRowStatusPresentation.Loading -> Unit
            ProgramRowStatusPresentation.Unavailable -> ProgramRowLabel(stringResource(R.string.program_status_unavailable))
            ProgramRowStatusPresentation.NoRuns -> ProgramRowLabel(stringResource(R.string.program_status_no_runs))
            is ProgramRowStatusPresentation.Summary -> ProgramRowSummary(status)
        }
    }
}

/** A minimum status slot measured with the summary's role styles at the given width and text scale. */
@Composable
private fun ProgramRowFootprint(loading: Boolean) {
    val unavailable = stringResource(R.string.program_status_unavailable)
    val progressUnavailable = stringResource(R.string.program_status_progress_unavailable)
    val wideGoal = stringResource(R.string.program_status_progress_label, unavailable)
    // These are width samples for the translated templates, outside the spoken status.
    val digitWidth = "00"
    val progress = listOf(
        stringResource(R.string.program_status_progress_count, digitWidth, digitWidth),
        stringResource(R.string.program_status_failed_count, digitWidth),
        stringResource(R.string.program_status_time_left, progressUnavailable),
    ).joinToString(" · ")
    val activity = listOf(
        stringResource(R.string.program_status_offline),
        stringResource(R.string.manage_devices_last_seen, unavailable),
    ).joinToString(" · ")
    val body = MaterialTheme.typography.bodyMedium
    ProgramRowLines(Modifier.clearAndSetSemantics { }) {
        ProgramFootprintLine(wideGoal, MaterialTheme.typography.titleSmall, loading)
        if (loading) SkeletonLine(programRowStyle.barHeight)
        else Spacer(Modifier.height(programRowStyle.barHeight))
        ProgramFootprintLine(progress, body, loading)
        Row(horizontalArrangement = Arrangement.spacedBy(programRowStyle.lineGap)) {
            Spacer(Modifier.size(programRowStyle.dotSize))
            ProgramFootprintLine(activity, body, loading)
        }
        ProgramFootprintLine(stringResource(R.string.program_status_needs_you, digitWidth), body, loading)
        ProgramFootprintLine(
            pluralStringResource(R.plurals.program_status_extra_runs, 2, 2),
            body,
            loading,
        )
    }
}

@Composable
private fun ProgramFootprintLine(sample: String, style: TextStyle, loading: Boolean) {
    Box {
        Text(sample, style = style, color = Color.Transparent)
        if (loading) SkeletonText(sample, style, Modifier.align(Alignment.CenterStart))
    }
}

@Composable
private fun ProgramRowSummary(status: ProgramRowStatusPresentation.Summary) {
    val locale = LocalConfiguration.current.locales[0]
    val progress = status.progress
    val words = programRowSummaryWords(status, locale)
    ProgramRowLines(Modifier.clearAndSetSemantics {
        contentDescription = words.spoken
        if (progress is ProgramProgressPresentation.Finite) {
            progressBarRangeInfo = ProgressBarRangeInfo(progress.fraction.toFloat(), 0f..1f)
        }
    }) {
        words.goal?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        if (progress != null) ProgramRowBar(progress as? ProgramProgressPresentation.Finite)
        if (words.progress.isNotEmpty()) ProgramRowLabel(words.progress)
        val activity = status.activity
        val activityLabel = words.activity
        if (activity != null && activityLabel != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(programRowStyle.lineGap),
            ) {
                ProgramActivityDot(activity)
                ProgramRowLabel(activityLabel)
            }
        }
        words.attention?.let { ProgramRowLabel(it) }
        words.additionalRuns?.let { ProgramRowLabel(it) }
    }
}

@Composable
private fun ProgramRowLines(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(programRowStyle.lineGap), content = content)

@Composable
private fun ProgramRowLabel(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** The summary announces this bar's progress, so the drawing is silent. */
@Composable
private fun ProgramRowBar(progress: ProgramProgressPresentation.Finite? = null) {
    val colors = MaterialTheme.colorScheme
    Canvas(
        Modifier.fillMaxWidth().height(programRowStyle.barHeight)
            .clip(RoundedCornerShape(50)),
    ) {
        val track = colors.outlineVariant
        val ordered = progress?.ordered
        when {
            progress == null -> {
                drawRect(track)
                val interval = programRowStyle.stripeInterval.toPx()
                var x = -size.height
                while (x < size.width) {
                    drawLine(
                        color = colors.onSurfaceVariant,
                        start = Offset(x, size.height),
                        end = Offset(x + size.height, 0f),
                        strokeWidth = programRowStyle.stripeLine.toPx(),
                    )
                    x += interval
                }
            }
            ordered != null -> {
                val pitch = size.width / ordered.size
                val gap = programRowStyle.segmentGap.toPx().coerceAtMost(pitch / 3)
                ordered.forEachIndexed { index, step ->
                    val start = index * pitch + if (index == 0) 0f else gap / 2
                    val end = (index + 1) * pitch - if (index == ordered.lastIndex) 0f else gap / 2
                    drawBarSpan(if (step.state == ProgramStepState.Unknown) track.copy(alpha = 0.55f) else track, start, end)
                    val fill = when (step.state) {
                        ProgramStepState.Failed -> colors.error
                        ProgramStepState.Skipped -> colors.onSurfaceVariant
                        else -> colors.primary
                    }
                    drawBarSpan(fill, start, start + (end - start) * step.fill.toFloat())
                }
            }
            else -> {
                drawRect(track)
                val filled = size.width * progress.fraction.toFloat()
                val failedShare = if (progress.total == 0L) 0.0 else progress.failed.toDouble() / progress.total
                val failed = (size.width * failedShare.toFloat()).coerceAtMost(filled)
                drawBarSpan(colors.primary, 0f, filled - failed)
                drawBarSpan(colors.error, filled - failed, filled)
            }
        }
    }
}

private fun DrawScope.drawBarSpan(color: Color, start: Float, end: Float) {
    if (end <= start) return
    val x = if (layoutDirection == LayoutDirection.Ltr) start else size.width - end
    drawRect(color, topLeft = Offset(x, 0f), size = Size(end - start, size.height))
}

@Composable
private fun ProgramActivityDot(activity: ProgramRunActivity) {
    val colors = MaterialTheme.colorScheme
    val pulse: State<Float>? = if (activity == ProgramRunActivity.Working && !rememberReducedMotion()) {
        rememberInfiniteTransition(label = "Program activity").animateFloat(
            initialValue = 1f,
            targetValue = programRowStyle.minimumPulseAlpha,
            animationSpec = infiniteRepeatable(tween(programRowStyle.pulseMillis), RepeatMode.Reverse),
            label = "Working dot opacity",
        )
    } else null
    Canvas(Modifier.size(programRowStyle.dotSize)) {
        val line = programRowStyle.dotLine.toPx()
        when (activity) {
            ProgramRunActivity.Working -> drawCircle(colors.primary, alpha = pulse?.value ?: 1f)
            ProgramRunActivity.Waiting -> drawCircle(
                colors.onSurfaceVariant,
                radius = size.minDimension / 2 - line / 2,
                style = Stroke(line),
            )
            is ProgramRunActivity.Idle -> drawCircle(colors.onSurfaceVariant)
            is ProgramRunActivity.Offline -> {
                drawCircle(colors.onSurfaceVariant.copy(alpha = 0.55f))
                drawLine(colors.onSurfaceVariant, Offset(0f, size.height), Offset(size.width, 0f), line)
            }
        }
    }
}
