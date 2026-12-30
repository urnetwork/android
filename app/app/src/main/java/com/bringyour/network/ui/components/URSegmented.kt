package com.bringyour.network.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import com.bringyour.network.ui.kit.KIT_DISABLED
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.ControlOutline
import com.bringyour.network.ui.theme.TextPrimary

/**
 * The segmented control, one of a few (mmm/DESIGNSTYLE.md): a track with the
 * corners of what sits on a card, and in it the chosen segment, 4 inside. With
 * [fill] the segments share the width in equal parts; else each is as wide as
 * its words.
 */
@Composable
fun URSegmented(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = true,
    // the mark before the chosen one's words, so the choice is not a color alone
    check: Boolean = true,
    enabled: (Int) -> Boolean = { true },
    // a choice on its way: nothing fades or takes a press, and after a second a spinner is in the check's place
    busy: Boolean = false,
    label: @Composable (Int) -> Unit,
) {
    // the pressed segment stands as chosen while its change is on its way
    val press = rememberPress<Int>(busy)
    val shown = press.shown(selected, busy)
    val pending = pendingForLong(busy && press.pressed)
    Row(
        modifier
            .border(KitSpace.hairline, ControlOutline, KitShape.small)
            .padding(KitSpace.xs)
            .height(IntrinsicSize.Min)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.xs),
    ) {
        for (index in 0 until count) {
            val chosen = index == shown
            Row(
                (if (fill) Modifier.weight(1f) else Modifier)
                    .fillMaxHeight()
                    .heightIn(min = KitSpace.avatar)
                    .focusRing(KitShape.inner)
                    .clip(KitShape.inner)
                    .background(if (chosen) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .selectable(selected = chosen, enabled = enabled(index), role = Role.RadioButton) {
                        if (!busy) {
                            press.press(index)
                            onSelect(index)
                        }
                    }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .alpha(if (enabled(index)) 1f else KIT_DISABLED)
                    .padding(horizontal = KitSpace.s, vertical = KitSpace.xs),
                horizontalArrangement = Arrangement.spacedBy(KitSpace.xs, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (chosen && pending) KitSpinner(null) else if (chosen && check) Icon(Icons.Filled.Check, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(KitSpace.l))
                ProvideTextStyle(KitType.detail.copy(color = TextPrimary)) { label(index) }
            }
        }
    }
}
