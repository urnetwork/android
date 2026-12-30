package com.bringyour.network.ui.connect

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.StatusGreen
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.text.NumberFormat

// The Optimize line as drawn: a quiet caption with its mark, a button while
// the sdk lets it be tapped, the ring of the speed check with the overall
// progress during a run, then the result. Its place under the status line is
// always kept, empty or not, and one size in every state: the connect graphic
// is sized to the room the status leaves (ConnectGraphicLayout), so a line
// that came and went would move it.

/** The line's height, and its touch target's. */
private val OptimizeLineHeight = 48.dp

/** The mark's square, and the viewport of its paths. */
private const val OPTIMIZE_MARK_SIZE = 16f

/** The tap reaches this far past the words on each side. */
private val OptimizeSidePadding = 12.dp

private val OptimizeShape = KitShape.full

/**
 * The line of the device's sdk panel. The view model is read here, so the
 * ring's progress recomposes only the line and not the connect screen.
 *
 * [covered]: the status line above says something of the app's own in place of
 * the connection (the tunnel to reconnect, a purchase being confirmed), which
 * the sdk's line would be read as belonging to; it stays empty.
 */
@Composable
internal fun OptimizeLineHost(viewModel: OptimizeViewModel, covered: Boolean) {
    LifecycleStartEffect(viewModel) {
        viewModel.open()
        onStopOrDispose { viewModel.close() }
    }
    OptimizeLine(line = viewModel.line.takeUnless { covered }, onOptimize = viewModel::optimize)
}

@Composable
internal fun OptimizeLine(line: OptimizeLineReading?, onOptimize: () -> Unit) {
    val words = line?.takeIf { it.shown }?.let { optimizeWords(it.textKey, it.removedCount) }

    // a screen reader hears the start of a run asked for here, and each result
    val view = LocalView.current
    var tapped by remember { mutableStateOf(false) }
    var before by remember { mutableStateOf<OptimizeLineReading?>(null) }
    LaunchedEffect(line) {
        if (words != null && optimizeLineSpoken(before, line, tapped)) {
            announce(view, words)
        }
        if (line?.canTap != true) {
            tapped = false
        }
        before = line
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = OptimizeLineHeight),
        contentAlignment = Alignment.Center,
    ) {
        // the place of every text the line can show: one size in every state,
        // also where a large font or a long language wraps one of them
        OptimizeTextKeys.forEach { key ->
            OptimizeRow(
                words = optimizeWords(key, removedCount = 12).orEmpty(),
                color = Color.Transparent,
                modifier = Modifier
                    .alpha(0f)
                    .clearAndSetSemantics { },
            ) { }
        }
        if (line != null && words != null) {
            val canTap = line.canTap
            val tap = {
                if (canTap) {
                    tapped = true
                    onOptimize()
                }
            }
            val spoken = when {
                canTap -> "$words\n${stringResource(id = R.string.connect_optimize_hint)}"
                line.state == Sdk.OptimizeStateRunning ->
                    "$words ${NumberFormat.getPercentInstance().format(line.progress)}"
                else -> words
            }
            val interactionSource = remember { MutableInteractionSource() }
            val hovered by interactionSource.collectIsHoveredAsState()
            val focusedNow by interactionSource.collectIsFocusedAsState()
            OptimizeRow(
                words = words,
                color = if (hovered && canTap) TextPrimary else TextMuted,
                // the same modifiers in every state, so a remote's or a
                // keyboard's focus stays here when the tap starts the run
                modifier = Modifier
                    .testTag("acceptance.connect.optimize")
                    // in place of the clickable's own: a button only while it
                    // can be tapped, never a dead one
                    .clearAndSetSemantics {
                        contentDescription = spoken
                        focused = focusedNow
                        if (canTap) {
                            role = Role.Button
                            onClick {
                                tap()
                                true
                            }
                        }
                    }
                    .focusRing(OptimizeShape)
                    .clip(OptimizeShape)
                    .pointerHoverIcon(if (canTap) PointerIcon.Hand else PointerIcon.Default)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = if (canTap) LocalIndication.current else null,
                        onClick = tap,
                    )
                    .resultFade(line.state),
            ) {
                OptimizeMarkIcon(optimizeMark(line), line.progress)
            }
        }
    }
}

/** The mark and the words, centered, at least a touch target tall. */
@Composable
private fun OptimizeRow(
    words: String,
    color: Color,
    modifier: Modifier = Modifier,
    mark: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .heightIn(min = OptimizeLineHeight)
            .padding(horizontal = OptimizeSidePadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(OPTIMIZE_MARK_SIZE.dp), contentAlignment = Alignment.Center) {
            mark()
        }
        Spacer(modifier = Modifier.width(KitSpace.s))
        Text(
            words,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            textAlign = TextAlign.Center,
            // the mark keeps its room beside words that wrap
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun OptimizeMarkIcon(mark: OptimizeMark, progress: Double) {
    when (mark) {
        OptimizeMark.RING -> {
            // the speed check's ring (AdvancedSettings); a run that has just
            // begun shows its first bit. With animations off in the system's
            // settings Compose takes each step at once
            val shown by animateFloatAsState(
                targetValue = progress.toFloat().coerceIn(0.02f, 1f),
                animationSpec = tween(durationMillis = 250, easing = LinearEasing),
                label = "optimize progress",
            )
            CircularProgressIndicator(
                progress = { shown },
                modifier = Modifier.size(OPTIMIZE_MARK_SIZE.dp),
                color = ButtonBlue,
                strokeWidth = 2.dp,
                trackColor = TextMuted.copy(alpha = 0.24f),
            )
        }
        OptimizeMark.GAUGE -> OptimizePathIcon(GAUGE_PATHS, TextMuted, strokeWidth = 1.5f)
        OptimizeMark.CHECK -> OptimizePathIcon(CHECK_PATHS, StatusGreen, strokeWidth = 1.8f)
        OptimizeMark.NOTICE -> OptimizePathIcon(NOTICE_PATHS, TextMuted, strokeWidth = 1.5f)
    }
}

// the marks on a 16 unit square, the same in every app and never mirrored
private val GAUGE_PATHS = listOf("M3.4 12.6a6.5 6.5 0 1 1 9.2 0", "M8 8.6l2.6-3")
private val CHECK_PATHS = listOf("M3 8.6l3.2 3.2L13 5")
private val NOTICE_PATHS = listOf("M1.5 8a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0", "M8 4.8v3.8", "M8 11.1v.1")

@Composable
private fun OptimizePathIcon(paths: List<String>, color: Color, strokeWidth: Float) {
    val icon = remember(paths, color, strokeWidth) {
        ImageVector.Builder(
            name = "OptimizeMark",
            defaultWidth = OPTIMIZE_MARK_SIZE.dp,
            defaultHeight = OPTIMIZE_MARK_SIZE.dp,
            viewportWidth = OPTIMIZE_MARK_SIZE,
            viewportHeight = OPTIMIZE_MARK_SIZE,
        ).apply {
            paths.forEach { path ->
                addPath(
                    pathData = addPathNodes(path),
                    stroke = SolidColor(color),
                    strokeLineWidth = strokeWidth,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = Color.Unspecified,
        modifier = Modifier.size(OPTIMIZE_MARK_SIZE.dp),
    )
}

/** The result fades in; the other states change in place. */
@Composable
private fun Modifier.resultFade(state: String): Modifier {
    val fade = remember(state) { Animatable(if (state == Sdk.OptimizeStateDone) 0f else 1f) }
    LaunchedEffect(fade) { fade.animateTo(1f, tween(durationMillis = 200)) }
    return graphicsLayer { alpha = fade.value }
}

private val OptimizeTextKeys = listOf(
    "connect_optimize",
    "connect_optimizing",
    "connect_optimize_removed",
    "connect_optimize_none",
    "connect_optimize_failed",
)

/** This app's words for the sdk's text key, null for none. */
@Composable
private fun optimizeWords(textKey: String, removedCount: Int): String? = when (textKey) {
    "connect_optimize" -> stringResource(id = R.string.connect_optimize)
    "connect_optimizing" -> stringResource(id = R.string.connect_optimizing)
    "connect_optimize_removed" ->
        pluralStringResource(id = R.plurals.connect_optimize_removed, count = removedCount, removedCount)
    "connect_optimize_none" -> stringResource(id = R.string.connect_optimize_none)
    "connect_optimize_failed" -> stringResource(id = R.string.connect_optimize_failed)
    else -> null
}

/**
 * Says [words] once. A live region would say every step of the progress, which
 * the line's own description carries.
 */
@Suppress("DEPRECATION")
private fun announce(view: View, words: String) {
    view.announceForAccessibility(words)
}

private fun previewLine(
    state: String,
    textKey: String,
    canTap: Boolean = false,
    progress: Double = 0.0,
    result: String = "",
    removedCount: Int = 0,
) = OptimizeLineReading(
    version = 1,
    shown = true,
    state = state,
    canTap = canTap,
    progress = progress,
    automatic = false,
    result = result,
    removedCount = removedCount,
    textKey = textKey,
)

@Preview
@Composable
private fun OptimizeLineReadyPreview() {
    URNetworkTheme {
        OptimizeLine(previewLine(Sdk.OptimizeStateReady, "connect_optimize", canTap = true), onOptimize = {})
    }
}

@Preview
@Composable
private fun OptimizeLineRunningPreview() {
    URNetworkTheme {
        OptimizeLine(previewLine(Sdk.OptimizeStateRunning, "connect_optimizing", progress = 0.4), onOptimize = {})
    }
}

@Preview
@Composable
private fun OptimizeLineRemovedPreview() {
    URNetworkTheme {
        OptimizeLine(
            previewLine(
                Sdk.OptimizeStateDone,
                "connect_optimize_removed",
                result = Sdk.OptimizeResultRemoved,
                removedCount = 3,
            ),
            onOptimize = {},
        )
    }
}
