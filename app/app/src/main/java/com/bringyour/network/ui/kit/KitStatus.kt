package com.bringyour.network.ui.kit

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.RedIcon
import com.bringyour.network.ui.theme.StatusBlue
import com.bringyour.network.ui.theme.StatusGreen
import com.bringyour.network.ui.theme.StatusRed
import com.bringyour.network.ui.theme.StatusYellow
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary

/**
 * A state as a mark. The first four are the busy indicator (DESIGN-UI "The
 * busy indicator"), told apart by shape as well as color, and only Working
 * moves. The rest are for things that don't work: a repair, a check, a link.
 */
internal enum class KitDot {
    /** Something works right now: a blue dot that pulses. */
    Working,

    /** It isn't finished and every piece of it waits: a hollow dot. */
    Waiting,

    /** Nothing to do for now, or off: a grey dot. */
    Idle,

    /** It can't be reached: a grey dot with a slash. */
    Offline,

    Good,
    Caution,
    Failed,
}

/** The dot alone, which says nothing to a screen reader: its words stand beside it ([KitStatus]) or in the row. */
@Composable
internal fun KitDotMark(dot: KitDot, modifier: Modifier = Modifier) {
    val motion = kitMotion()
    // the pulse is read while drawing, so a dot at work redraws itself and recomposes nothing
    val pulse: State<Float>? = if (dot == KitDot.Working && !motion.reduced) {
        rememberInfiniteTransition(label = "kitDot").animateFloat(
            initialValue = 1f,
            targetValue = 0.45f,
            animationSpec = infiniteRepeatable(tween(motion.pulseMillis), RepeatMode.Reverse),
            label = "kitDotPulse",
        )
    } else {
        null
    }
    Spacer(modifier.size(KitSpace.dot).drawBehind { drawDot(dot, pulse?.value ?: 1f) })
}

private fun DrawScope.drawDot(dot: KitDot, alpha: Float) {
    val stroke = size.minDimension / 5
    when (dot) {
        KitDot.Working -> drawCircle(StatusBlue, alpha = alpha)
        KitDot.Waiting -> drawCircle(TextPrimary, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
        KitDot.Idle -> drawCircle(TextFaint)
        KitDot.Offline -> {
            drawCircle(TextFaint, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
            drawLine(TextFaint, Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = stroke)
        }
        KitDot.Good -> drawCircle(StatusGreen)
        KitDot.Caution -> drawCircle(StatusYellow)
        KitDot.Failed -> drawCircle(StatusRed)
    }
}

/** A state: its dot and its words, always both. */
@Composable
internal fun KitStatus(dot: KitDot, words: String, modifier: Modifier = Modifier) {
    Row(
        modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KitDotMark(dot)
        KitText(words, KitType.detail, TextMuted)
    }
}

/** The parts of a line that is never cut in the middle of one: [whole] where all of them fit, else as many of [narrow] as do. */
@Immutable
internal data class KitCutFacts(val whole: List<String>, val narrow: List<String>)

/** [facts] on one line. A screen reader hears all of them, as one sentence. */
@Composable
internal fun KitFactsLine(facts: KitCutFacts, modifier: Modifier = Modifier) {
    val spoken = kitFacts(facts.whole).orEmpty()
    BoxWithConstraints(modifier.semantics { contentDescription = spoken }) {
        val measurer = rememberTextMeasurer()
        val room = constraints.maxWidth.toFloat()
        fun widthOf(parts: List<String>) = measurer.measure(kitFacts(parts).orEmpty(), KitType.detail, maxLines = 1).size.width.toFloat()
        val shown = remember(facts, room, measurer) {
            if (widthOf(facts.whole) <= room) facts.whole else facts.narrow.take(kitFactsThatFit(facts.narrow.indices.map { widthOf(facts.narrow.take(it + 1)) }, room))
        }
        Text(kitFacts(shown).orEmpty(), Modifier.clearAndSetSemantics {}, color = TextMuted, style = KitType.detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One or two words that mark a thing: the one in use, what needs the person, a tag. Not a button. */
@Composable
internal fun KitChip(text: String, tone: KitTone = KitTone.Neutral, modifier: Modifier = Modifier) {
    Text(
        text,
        style = KitType.caption,
        color = tone.text,
        maxLines = 1,
        modifier = modifier
            .clip(KitShape.small)
            .background(tone.tint)
            .padding(horizontal = KitSpace.s, vertical = KitSpace.xs),
    )
}

/**
 * How far along a thing is (DESIGN-UI "Program progress and activity"): a
 * segment for each step of a short plan, one bar for a longer plan or a
 * count, and still stripes for work with no end. Failed work fills in the
 * error color. The bar never moves by itself. [spoken] is what a screen
 * reader says for it, the same facts as the words beside it.
 */
@Composable
internal fun KitProgressBar(progress: KitProgress, spoken: String, modifier: Modifier = Modifier) {
    val share = kitProgressShare(progress)
    Spacer(
        modifier
            .fillMaxWidth()
            .height(KitSpace.track)
            .clip(KitShape.full)
            .semantics {
                contentDescription = spoken
                progressBarRangeInfo =
                    if (share == null) ProgressBarRangeInfo.Indeterminate else ProgressBarRangeInfo(share, 0f..1f)
            }
            .drawBehind { drawProgress(progress) },
    )
}

private fun DrawScope.drawProgress(progress: KitProgress) {
    fun part(part: KitPart, start: Float, width: Float) {
        fill(MainBorderBase, start, width)
        val worked = part.filled - part.failed
        fill(BlueMedium, start, width * worked)
        fill(RedIcon, start + width * worked, width * part.failed)
    }
    when (progress) {
        is KitProgress.Filled -> part(progress.part, 0f, size.width)
        is KitProgress.Segments -> {
            val count = progress.parts.size
            val gap = KitSpace.segment.toPx().coerceAtMost(size.width / (count * 2))
            val width = (size.width - gap * (count - 1)) / count
            progress.parts.forEachIndexed { index, step -> part(step, (width + gap) * index, width) }
        }
        KitProgress.Indefinite -> {
            fill(MainBorderBase, 0f, size.width)
            val step = size.height
            var x = -size.height
            while (x < size.width) {
                drawLine(FaintMark, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = size.height / 3)
                x += step * 1.5f
            }
        }
    }
}

// from the side the language reads from
private fun DrawScope.fill(color: Color, start: Float, width: Float) {
    if (width <= 0f) return
    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - start - width else start
    drawRect(color, topLeft = Offset(left, 0f), size = Size(width, size.height))
}

/**
 * A program's two answers together: how far along ([progress], its bar and
 * its [words]) and whether anything works right now ([dot], and [activity],
 * what it does or waits for). One thing to a screen reader. A progress that
 * isn't known shows no bar, never an empty one. [short] leaves one line under
 * the bar, what it does now or else how far it is, and says both. [spoken] is
 * what the bar is called, and [facts] the words' parts where they stand on one
 * line alone. Without words there is no line for them.
 */
@Composable
internal fun KitProgressLines(
    progress: KitProgress?,
    dot: KitDot,
    // "12 of 20 · 1 failed · about 10 min left"
    words: String,
    modifier: Modifier = Modifier,
    // "Working · running go test"
    activity: String? = null,
    short: Boolean = false,
    spoken: String = words,
    facts: KitCutFacts? = null,
) {
    Column(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { if (activity != null) stateDescription = activity },
        verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
    ) {
        if (progress != null) KitProgressBar(progress, spoken, Modifier.padding(vertical = KitSpace.xs))
        // the bar says its words to a screen reader, and the state says the activity
        val said = if (progress != null) Modifier.clearAndSetSemantics {} else Modifier
        if (activity == null) {
            KitStatus(dot, words, said)
        } else {
            when {
                short || words.isEmpty() -> Unit
                facts != null -> KitFactsLine(facts, said)
                else -> KitText(words, KitType.detail, TextMuted, said)
            }
            KitStatus(dot, activity, Modifier.clearAndSetSemantics { if (short && progress == null) contentDescription = words })
        }
    }
}
