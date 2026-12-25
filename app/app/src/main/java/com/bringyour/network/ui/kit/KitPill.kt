package com.bringyour.network.ui.kit

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary

/** How a pill is drawn. The words in it say the same, so nothing is told by color alone. */
internal enum class KitPillTone { Good, Plain, Quiet }

/** A class that a thing belongs to, as words in an outline: who can read what a model is given. */
@Immutable
internal data class KitPill(val text: String, val tone: KitPillTone = KitPillTone.Plain)

private val KitPillTone.text: Color
    get() = when (this) {
        KitPillTone.Good -> Green
        KitPillTone.Plain -> TextPrimary
        KitPillTone.Quiet -> TextMuted
    }

private val KitPillTone.outline: Color
    get() = when (this) {
        KitPillTone.Good -> Green
        KitPillTone.Plain -> TextMuted
        KitPillTone.Quiet -> MainBorderBase
    }

/** The pill itself, whole and on one line in every language. Not a button: what it stands on is. */
@Composable
internal fun KitPillMark(pill: KitPill, modifier: Modifier = Modifier) {
    Text(
        pill.text,
        style = KitType.caption,
        color = pill.tone.text,
        maxLines = 1,
        softWrap = false,
        modifier = modifier.border(KitSpace.hairline, pill.tone.outline, KitShape.full).padding(horizontal = KitSpace.s),
    )
}

/** Words with the pill of what they name behind them, and what follows it. What doesn't fit goes on under them, and a pill is never broken. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KitPillLine(words: String?, pill: KitPill?, modifier: Modifier = Modifier, after: String? = null, color: Color = TextMuted) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(KitSpace.s), itemVerticalAlignment = Alignment.CenterVertically) {
        if (!words.isNullOrEmpty()) KitText(words, KitType.detail, color)
        if (pill != null) KitPillMark(pill)
        if (!after.isNullOrEmpty()) KitText(after, KitType.detail, color)
    }
}

/** A row's title with its pill after it, or under it where both don't fit on one line: neither is cut for the other. */
@Composable
internal fun KitPillTitle(pill: KitPill, modifier: Modifier = Modifier, title: @Composable () -> Unit) {
    Layout(contents = listOf(title, { KitPillMark(pill) }), modifier = modifier) { (titles, pills), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = KitSpace.s.roundToPx()
        val mark = pills.first().measure(loose)
        val beside = titles.first().maxIntrinsicWidth(Constraints.Infinity) + gap + mark.width <= constraints.maxWidth
        val name = titles.first().measure(loose)
        if (beside) {
            val height = maxOf(name.height, mark.height)
            layout(name.width + gap + mark.width, height) {
                name.placeRelative(0, (height - name.height) / 2)
                mark.placeRelative(name.width + gap, (height - mark.height) / 2)
            }
        } else {
            layout(maxOf(name.width, mark.width), name.height + mark.height) {
                name.placeRelative(0, 0)
                mark.placeRelative(0, name.height)
            }
        }
    }
}

/** A pill whose switch says whether what it names may be used. [spoken] is the switch's name to a screen reader. */
@Composable
internal fun KitPillSwitch(pill: KitPill, spoken: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    KitSplitRow(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = spoken }
            .focusRing(KitShape.small)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = KitSpace.target),
        start = { KitPillMark(pill, Modifier.clearAndSetSemantics {}) },
        end = {
            Box(Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    URSwitch(checked = checked, enabled = enabled, toggle = { onChange(!checked) })
                }
            }
        },
    )
}

/** One name of a line of names that each open something: [mark] stands after it, such as New. */
@Immutable
internal data class KitName(val key: String, val text: String, val mark: String? = null, val onOpen: (() -> Unit)? = null)

/** Names with " · " between them, which wrap. Each is touched in 48dp. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KitNames(names: List<KitName>, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically) {
        names.forEachIndexed { index, name ->
            FlowRow(
                Modifier
                    .then(if (name.onOpen == null) Modifier else Modifier.focusRing(KitShape.small).clickable(role = Role.Button, onClick = name.onOpen))
                    .semantics(mergeDescendants = true) {}
                    .heightIn(min = KitSpace.target),
                horizontalArrangement = Arrangement.spacedBy(KitSpace.xs),
                verticalArrangement = Arrangement.Center,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                KitText(name.text, KitType.detail, TextMuted)
                if (name.mark != null) KitPillMark(KitPill(name.mark, KitPillTone.Quiet))
            }
            if (index < names.lastIndex) KitText(" · ", KitType.detail, TextMuted, Modifier.clearAndSetSemantics {})
        }
    }
}
