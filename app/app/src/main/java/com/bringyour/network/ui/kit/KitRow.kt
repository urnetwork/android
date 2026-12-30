package com.bringyour.network.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.KitPress
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.pendingForLong
import com.bringyour.network.ui.components.rememberPress
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.ConnectShapeHover
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary

/** One thing a person can do: what it says, and what it does. */
@Immutable
internal data class KitAction(
    val label: String,
    // shown in place of the label in a page's bar, and beside it in a menu
    val icon: ImageVector? = null,
    // it deletes, stops or signs out: drawn in the danger color
    val danger: Boolean = false,
    val enabled: Boolean = true,
    // null for a plain action. In a menu, and there alone, a setting: on with a check, or off
    val checked: Boolean? = null,
    // among others on a card that waits for the person ([KitAttention]), the one that says yes to it
    val agrees: Boolean = false,
    val onClick: () -> Unit,
)

/** What a row ends with: one thing. */
@Immutable
internal sealed interface KitEnd {
    data object None : KitEnd

    /** The row opens a page: a chevron, after what the page holds in short where that helps to decide, with a [dot] where that is a state. */
    data class Go(val value: String? = null, val dot: KitDot? = null) : KitEnd

    /** An amount, a count, or when: the last thing on the row. */
    data class Value(val text: String) : KitEnd

    /** The row's state, its dot and its words. */
    data class Status(val dot: KitDot, val words: String) : KitEnd

    /** The row's state as a chip, where it needs the person or marks the one in use. */
    data class Chip(val text: String, val tone: KitTone = KitTone.Neutral) : KitEnd

    /** The row is a switch: a tap anywhere on it changes it. */
    data class Switch(val checked: Boolean, val onChange: (Boolean) -> Unit, val busy: Boolean) : KitEnd {
        /** [busy] is a save or a read on its way: the switch stays as it looks, takes no press, and after a second is a spinner. */
        constructor(checked: Boolean, onChange: (Boolean) -> Unit) : this(checked, onChange, false)
    }

    /** The row is one of a choice of one: a check on the chosen. */
    /** [toggles] where a press on the chosen row takes the choice away again, as where several can be chosen. */
    data class Choice(val chosen: Boolean, val busy: Boolean = false, val toggles: Boolean = false) : KitEnd

    /** One text action. On a row with no tap of its own the whole row does it. */
    data class Act(val action: KitAction) : KitEnd

    /** The row's actions, in a menu. [label] names the menu to a screen reader. */
    data class Menu(val actions: List<KitAction>, val label: String) : KitEnd

    /** A change to the row is on its way. */
    data class Busy(val label: String) : KitEnd
}

/** As many lines as a text needs. */
internal const val KIT_WHOLE = Int.MAX_VALUE

/**
 * The one list element: an optional [leading] icon or avatar, a [title] on
 * one line, at most one [supporting] line whose facts are joined by " · "
 * (kitFacts), and one thing at its [end]. The whole row is the touch target.
 *
 * It draws no card: put it in a [KitGroup], or list it with
 * KitColumnScope.rows, which gives a long list one card without composing it
 * whole. A value, a state or an action too long to stand beside the title
 * goes under it (kitSplit). [supporting] wraps and is never cut, since a permission, a
 * price or a warning may be in it; [supportingExtra] is a last fact that is
 * drawn only where the line then still is one line; pass [supportingLines] for text someone
 * else wrote, such as a message's first line. A title that the person decides
 * by, such as an answer to choose or a line of a disclosure, passes
 * [KIT_WHOLE] as its [titleLines], so that no part of it is cut. The title of
 * a [KitEnd.Switch] is what the person vouches for with it, and is whole by
 * itself. A command or a path passes [KitType.command] as its [titleStyle],
 * in a row with nothing beside its title: it is then whole, and wrapped as
 * [KitCodeText] does.
 */
@Composable
internal fun KitRow(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    end: KitEnd = KitEnd.None,
    // the row whose detail is open beside the list
    selected: Boolean = false,
    enabled: Boolean = true,
    supportingLines: Int = KIT_WHOLE,
    supportingExtra: String? = null,
    // [KitTone.Danger] for a line that says what is wrong
    supportingTone: KitTone = KitTone.Neutral,
    // 0 for a title's own: whole beside a switch, else one, and two where the person reads large text
    titleLines: Int = 0,
    titleStyle: TextStyle = KitType.body,
    // the row itself deletes, stops or signs out, and has no other title than that
    danger: Boolean = false,
    // who can read what the row's thing is given, after its title
    pill: KitPill? = null,
    // what a tap does, to a screen reader, where the title doesn't say it
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    // a row that is off only while a save or a read runs looks as it did and takes no press
    val busy = (end is KitEnd.Switch && end.busy) || (end is KitEnd.Choice && end.busy)
    val available = enabled || busy
    // only the pressed row stands at what it was given and shows the spinner
    val press = rememberPress<Boolean>(busy)
    val pending = pendingForLong(busy && press.pressed)
    val loading = stringResource(R.string.loading)
    val checkedWords = if (end is KitEnd.Switch) stringResource(if (press.shown(end.checked, busy)) R.string.on else R.string.off) else null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (pending) {
                    Modifier.semantics { stateDescription = listOfNotNull(checkedWords, loading).joinToString(", ") }
                } else {
                    Modifier
                }
            )
            .then(if (selected) Modifier.background(ConnectShapeHover).semantics { this.selected = true } else Modifier)
            .kitRowTouch(end, available, busy, press, onClickLabel, onClick)
            .heightIn(min = KitSpace.row)
            .padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(KitSpace.m))
        }
        val lines = if (titleLines == 0 && end is KitEnd.Switch) KIT_WHOLE else titleLines
        val beside = kitEndText(end) ?: kitEndAct(end, onClick != null, available)
        if (beside == null) {
            KitRowText(title, titleStyle, danger, lines, pill, supporting, supportingLines, supportingExtra, supportingTone, available, Modifier.weight(1f))
        } else {
            KitSplitRow(
                modifier = Modifier.weight(1f),
                start = { KitRowText(title, titleStyle, danger, lines, pill, supporting, supportingLines, supportingExtra, supportingTone, available) },
                end = beside,
            )
        }
        KitRowEnd(end, onClick != null, available, press)
    }
}

// the row's one touch: its own tap, or what its end is for
@Composable
private fun Modifier.kitRowTouch(
    end: KitEnd,
    enabled: Boolean,
    busy: Boolean,
    press: KitPress<Boolean>,
    onClickLabel: String?,
    onClick: (() -> Unit)?,
): Modifier {
    val touch = when {
        end is KitEnd.Switch -> Modifier.toggleable(press.shown(end.checked, busy), enabled = enabled, role = Role.Switch) {
            if (!busy) {
                press.press(!end.checked)
                end.onChange(!end.checked)
            }
        }
        end is KitEnd.Choice && onClick != null ->
            Modifier.selectable(press.shown(end.chosen, busy), enabled = enabled, role = Role.RadioButton) {
                if (!busy) {
                    press.press(!end.toggles || !end.chosen)
                    onClick()
                }
            }
        onClick != null -> Modifier.clickable(enabled = enabled, onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
        end is KitEnd.Act -> Modifier.clickable(
            enabled = enabled && end.action.enabled,
            role = Role.Button,
            onClick = end.action.onClick,
        )
        // a row that only says something is one thing to a screen reader too
        else -> return semantics(mergeDescendants = true) {}
    }
    return focusRing(KitShape.group).then(if (enabled && !busy) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier).then(touch)
}

@Composable
private fun KitRowText(
    title: String,
    titleStyle: TextStyle,
    danger: Boolean,
    titleLines: Int,
    pill: KitPill?,
    supporting: String?,
    supportingLines: Int,
    supportingExtra: String?,
    supportingTone: KitTone,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        // the supporting line, which says why, keeps its contrast
        val color = when {
            !enabled -> TextMuted
            danger -> TextDanger
            else -> TextPrimary
        }
        val name: @Composable () -> Unit = {
            if (titleStyle == KitType.command) {
                KitCodeText(title, color = color)
            } else {
                KitText(
                    title,
                    style = titleStyle,
                    color = color,
                    maxLines = if (0 < titleLines) titleLines else kitTitleLines(LocalDensity.current.fontScale),
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (pill == null) name() else KitPillTitle(pill, title = name)
        // a controller's "" is no second line
        if (!supporting.isNullOrEmpty()) {
            if (supportingExtra.isNullOrEmpty()) {
                KitText(supporting, KitType.detail, supportingTone.text, maxLines = supportingLines, overflow = TextOverflow.Ellipsis)
            } else {
                KitFittingLine(supporting, supportingExtra, supportingLines)
            }
        }
    }
}

// an end made of words, which stands beside the title or goes under it
private fun kitEndText(end: KitEnd): (@Composable () -> Unit)? = when (end) {
    is KitEnd.Go -> end.value?.let { value ->
        { if (end.dot == null) KitText(value, KitType.detail, TextMuted) else KitStatus(end.dot, value) }
    }
    is KitEnd.Value -> ({ KitText(end.text, KitType.detail, TextMuted) })
    is KitEnd.Status -> ({ KitStatus(end.dot, end.words) })
    is KitEnd.Chip -> ({ KitChip(end.text, end.tone) })
    else -> null
}

// the action of a row with no tap of its own: words alone, since the whole row does it
private fun kitEndAct(end: KitEnd, rowTaps: Boolean, enabled: Boolean): (@Composable () -> Unit)? {
    if (end !is KitEnd.Act || rowTaps) return null
    val color = when {
        !enabled || !end.action.enabled -> TextMuted
        end.action.danger -> TextDanger
        else -> BlueMedium
    }
    return { KitText(end.action.label, KitType.body, color) }
}

// an end that is a control or a mark, always at the row's end
@Composable
private fun RowScope.KitRowEnd(end: KitEnd, rowTaps: Boolean, enabled: Boolean, press: KitPress<Boolean>) {
    when (end) {
        is KitEnd.Go -> Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextFaint,
            modifier = Modifier.padding(start = KitSpace.xs).size(KitSpace.icon),
        )
        // the row is the switch and has the touch target; this one only shows it
        is KitEnd.Switch -> Box(
            Modifier.padding(start = KitSpace.m).clearAndSetSemantics {}.focusProperties { canFocus = false },
        ) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                URSwitch(checked = end.checked, enabled = enabled, busy = end.busy, press = press, toggle = { end.onChange(!end.checked) })
            }
        }
        is KitEnd.Choice -> KitChoiceMark(end.chosen, Modifier.padding(start = KitSpace.m), enabled, end.busy, press)
        is KitEnd.Act -> if (rowTaps) KitButton(end.action, KitWeight.Text, Modifier.padding(start = KitSpace.xs).reachIntoPadding(KitSpace.s))
        is KitEnd.Menu -> KitMenuButton(end.actions, end.label, Modifier.reachIntoPadding(KitSpace.m))
        is KitEnd.Busy -> Box(Modifier.padding(start = KitSpace.m)) { KitSpinner(end.label) }
        KitEnd.None, is KitEnd.Value, is KitEnd.Status, is KitEnd.Chip -> Unit
    }
}

// a control inside a row or beside a title keeps its 48dp and takes them from the space above it,
// below it and [atEnd] after it, so its row is as tall as the others and its label ends where theirs do
private fun Modifier.reachIntoPadding(atEnd: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity))
    val height = (placeable.height - 2 * KitSpace.s.roundToPx()).coerceAtLeast(0)
    layout((placeable.width - atEnd.roundToPx()).coerceAtLeast(0), height) {
        placeable.placeRelative(0, (height - placeable.height) / 2)
    }
}

/** A row's icon, in the quiet color. The row's title says what it means. */
@Composable
internal fun KitRowIcon(icon: ImageVector, tint: Color = TextMuted) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(KitSpace.icon))
}

/**
 * The one spinner, a ring of 2: 16 beside words and in a button, [KitSpace.icon]
 * where it stands alone. For a change on its way, or what has no shape to
 * show (content that has one takes KitSkeleton). With no [label] a screen
 * reader hears the words beside it alone.
 */
@Composable
internal fun KitSpinner(label: String?, modifier: Modifier = Modifier, size: Dp = KitSpace.l, color: Color = TextMuted) {
    CircularProgressIndicator(
        modifier = modifier.size(size).then(if (label == null) Modifier else Modifier.semantics { contentDescription = label }),
        color = color,
        trackColor = Color.Transparent,
        strokeWidth = KitSpace.segment,
    )
}

/**
 * [start] and [end] beside each other, the end against the far edge, or the
 * end whole under the start where it doesn't fit (kitSplit).
 */
@Composable
internal fun KitSplitRow(
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf(start, end), modifier = modifier) { (startParts, endParts), constraints ->
        val width = constraints.maxWidth
        val gap = KitSpace.m.roundToPx()
        val startWide = startParts.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0
        val endWide = endParts.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0
        val split = kitSplit(startWide.toFloat(), endWide.toFloat(), gap.toFloat(), width.toFloat())
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val endPlaced = endParts.map { it.measure(loose) }
        val endWidth = endPlaced.maxOfOrNull { it.width } ?: 0
        val startRoom = if (split == KitSplit.Beside) (width - gap - endWidth).coerceAtLeast(0) else width
        val startPlaced = startParts.map { it.measure(loose.copy(maxWidth = startRoom)) }
        val startHeight = startPlaced.maxOfOrNull { it.height } ?: 0
        val endHeight = endPlaced.maxOfOrNull { it.height } ?: 0
        if (split == KitSplit.Beside) {
            val height = maxOf(startHeight, endHeight)
            layout(width, height) {
                startPlaced.forEach { it.placeRelative(0, (height - it.height) / 2) }
                endPlaced.forEach { it.placeRelative(width - it.width, (height - it.height) / 2) }
            }
        } else {
            val lineGap = KitSpace.xs.roundToPx()
            layout(width, startHeight + lineGap + endHeight) {
                startPlaced.forEach { it.placeRelative(0, 0) }
                endPlaced.forEach { it.placeRelative(0, startHeight + lineGap) }
            }
        }
    }
}

/**
 * Rows on one card, with a hairline between each two of its children. For
 * the few rows a page always has; a list of the person's things goes through
 * KitColumnScope.rows. Each child is one row, so what emits two elements
 * wraps them in one. Never a card in a card.
 */
@Composable
internal fun KitGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // where the hairlines go, from the last measure: read only while drawing
    var lines by remember { mutableStateOf(emptyList<Int>()) }
    val hairline = MainBorderBase
    Layout(
        content = { CompositionLocalProvider(LocalKitInCard provides true, content) },
        modifier = modifier
            .fillMaxWidth()
            .clip(KitShape.group)
            .background(kitCardColor())
            .drawWithContent {
                drawContent()
                lines.forEach { drawHairline(hairline, it.toFloat()) }
            },
    ) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val tops = ArrayList<Int>(placeables.size)
        var height = 0
        placeables.forEach { placeable ->
            // a child that shows nothing takes no hairline
            if (0 < placeable.height && 0 < height) tops.add(height)
            height += placeable.height
        }
        lines = tops
        layout(constraints.maxWidth, height) {
            var top = 0
            placeables.forEach { placeable ->
                placeable.placeRelative(0, top)
                top += placeable.height
            }
        }
    }
}

/** One row's part of a card that a lazy list draws row by row: its corners, its fill and its hairline. */
internal fun Modifier.kitSegment(place: KitPlace, fill: Color, hairline: Color): Modifier {
    val segment = (if (place == KitPlace.Middle) this else clip(KitShape.place(place))).background(fill)
    if (place == KitPlace.Only || place == KitPlace.First) return segment
    return segment.drawWithContent {
        drawContent()
        drawHairline(hairline, 0f)
    }
}

// in from both edges by the rows' own padding, as Account's card draws its lines
private fun DrawScope.drawHairline(color: Color, top: Float) {
    val inset = KitSpace.edge.toPx()
    drawRect(
        color,
        topLeft = Offset(inset, top),
        size = Size((size.width - 2 * inset).coerceAtLeast(0f), KitSpace.hairline.toPx()),
    )
}

/** The name of the cards under it, four words or fewer, and at most one action on them all. */
@Composable
internal fun KitSectionTitle(text: String, modifier: Modifier = Modifier, action: KitAction? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KitText(text, KitType.detail, TextMuted, Modifier.weight(1f).semantics { heading() })
        // its words end where the card does, and its 48dp reach into the space around the title
        if (action != null) KitButton(action, KitWeight.Text, Modifier.reachIntoPadding(KitSpace.s))
    }
}

/** Quiet words under a card: what a setting does, or a disclosure, in full. In a [tone], what to look out for. */
@Composable
internal fun KitNote(text: String, modifier: Modifier = Modifier, tone: KitTone = KitTone.Neutral) {
    KitText(text, KitType.detail, tone.text, modifier.fillMaxWidth())
}

/** A label and its value. */
@Immutable
internal data class KitFact(val label: String, val value: String, val tone: KitTone? = null, val pill: KitPill? = null)

/**
 * Labels and their values, as one child of a [KitGroup]: the values stand in
 * a column at the far edge, a long label wraps beside a short value, and a
 * long value goes whole under its label (kitSplit). A fact that opens
 * something is a [KitRow].
 */
@Composable
internal fun KitFacts(facts: List<KitFact>, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
    ) {
        facts.forEach { fact ->
            KitSplitRow(
                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                start = { KitText(fact.label, KitType.detail, TextMuted) },
                end = {
                    val color = fact.tone?.text ?: TextPrimary
                    if (fact.pill == null) KitText(fact.value, KitType.detail, color) else KitPillLine(fact.value, fact.pill, color = color)
                },
            )
        }
    }
}

/** [text] with [extra] after it where both stand on one line, else [text] alone. A screen reader hears both. */
@Composable
private fun KitFittingLine(text: String, extra: String, lines: Int) {
    val both = kitFacts(text, extra).orEmpty()
    Layout(
        contents = listOf(
            { KitText(both, KitType.detail, TextMuted, maxLines = 1) },
            { KitText(text, KitType.detail, TextMuted, maxLines = lines, overflow = TextOverflow.Ellipsis) },
        ),
        modifier = Modifier.clearAndSetSemantics { this.text = AnnotatedString(both) },
    ) { (whole, short), constraints ->
        val fits = whole.first().maxIntrinsicWidth(Constraints.Infinity) <= constraints.maxWidth
        val line = (if (fits) whole else short).first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(line.width, line.height) { line.placeRelative(0, 0) }
    }
}
