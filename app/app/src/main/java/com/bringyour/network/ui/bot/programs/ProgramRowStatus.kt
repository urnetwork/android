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
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.referral.rememberReducedMotion
import java.util.Locale

internal const val PROGRAM_ROW_AVAILABILITY_TAG = "program_row_availability"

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
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(programRowStyle.lineGap),
    ) {
        when (status) {
            ProgramRowStatusPresentation.Loading -> ProgramRowAvailability(loading = true)
            ProgramRowStatusPresentation.Unavailable -> ProgramRowAvailability(loading = false)
            ProgramRowStatusPresentation.NoRuns -> ProgramRowLabel(stringResource(R.string.program_status_no_runs))
            is ProgramRowStatusPresentation.Summary -> ProgramRowSummary(status)
        }
    }
}

@Composable
private fun ProgramRowAvailability(loading: Boolean) {
    val unavailable = stringResource(R.string.program_status_unavailable)
    val loadingName = stringResource(R.string.program_status_loading)
    val style = MaterialTheme.typography.bodyMedium
    val accessibility = if (loading) {
        Modifier.clearAndSetSemantics {
            contentDescription = loadingName
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            liveRegion = LiveRegionMode.Polite
        }
    } else Modifier.semantics { liveRegion = LiveRegionMode.Polite }

    // Lay out the same localized text at the actual width and font scale in both states.
    Box(Modifier.fillMaxWidth().testTag(PROGRAM_ROW_AVAILABILITY_TAG).then(accessibility)) {
        Text(
            unavailable,
            style = style,
            color = if (loading) Color.Transparent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (loading) SkeletonText(unavailable, style, Modifier.align(Alignment.CenterStart))
    }
}

@Composable
private fun ProgramRowSummary(status: ProgramRowStatusPresentation.Summary) {
    val locale = LocalConfiguration.current.locales[0]
    val progress = status.progress
    when (progress) {
        is ProgramProgressPresentation.Finite -> {
            Text(progress.goal, style = MaterialTheme.typography.titleSmall)
            ProgramRowBar(progress)
        }
        is ProgramProgressPresentation.OpenEnded -> {
            Text(progress.goal, style = MaterialTheme.typography.titleSmall)
            ProgramRowBar()
        }
        is ProgramProgressPresentation.NoGoal -> ProgramRowBar()
        null -> Unit
    }
    val progressWords = programProgressWords(progress, status.outcome, locale)
    if (progressWords.visible.isNotEmpty()) ProgramRowLabel(progressWords)
    status.activity?.let { activity ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(programRowStyle.lineGap),
        ) {
            ProgramActivityDot(activity)
            ProgramRowLabel(programActivityWords(activity, locale))
        }
    }
    status.needsYou?.let { ProgramRowLabel(programAttentionWords(it, locale)) }
    status.additionalRuns?.let { count ->
        ProgramRowLabel(pluralStringResource(R.plurals.program_status_extra_runs, count, count))
    }
}

@Composable
private fun ProgramRowLabel(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun ProgramRowLabel(words: ProgramStatusWords) {
    val semantics = if (words.visible == words.accessible) Modifier else {
        Modifier.clearAndSetSemantics { contentDescription = words.accessible }
    }
    Text(
        words.visible,
        modifier = semantics,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Stripes have no range announcement. A finite bar reports the supplied fraction. */
@Composable
private fun ProgramRowBar(progress: ProgramProgressPresentation.Finite? = null) {
    val colors = MaterialTheme.colorScheme
    val accessibility = if (progress == null) Modifier else {
        Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress.fraction.toFloat(), 0f..1f) }
    }
    Canvas(
        Modifier.fillMaxWidth().height(programRowStyle.barHeight)
            .clip(RoundedCornerShape(50)).then(accessibility),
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
