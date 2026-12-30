@file:OptIn(ExperimentalMaterial3Api::class)

package com.bringyour.network.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.components.FocusRingOutset
import com.bringyour.network.ui.components.KitPress
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.pendingForLong
import com.bringyour.network.ui.components.rememberPress
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.ButtonBlueHover
import com.bringyour.network.ui.theme.ButtonBluePressed
import com.bringyour.network.ui.theme.ControlOff
import com.bringyour.network.ui.theme.ControlOutline
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextPrimary

// The check box, the check of a chosen row and the slider, one look for each
// (mmm/DESIGNSTYLE.md "Controls"). The switch is URSwitch.

private val BoxSide = 20.dp
private val BoxEdge = 2.dp
private val SliderThumb = 20.dp
private val SliderTrack = 4.dp

/**
 * Which of several things, or "I agree", before a button acts. With a null
 * [onCheckedChange] it only shows: its row takes the press and is the check
 * box to a screen reader.
 */
@Composable
internal fun KitCheckBox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    // a save or a read on its way: it stays as it looks, takes no press, and after a second is a spinner
    busy: Boolean = false,
) {
    // only the one that was pressed stands at what it was given and shows the spinner
    val press = rememberPress<Boolean>(busy)
    val on = press.shown(checked, busy)
    val pending = pendingForLong(busy && press.pressed)
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val fill = when {
        enabled && isPressed -> ButtonBluePressed
        enabled && isHovered -> ButtonBlueHover
        else -> ButtonBlue
    }
    val wash = when {
        !enabled -> 0f
        isPressed -> 0.12f
        isHovered -> 0.08f
        else -> 0f
    }
    Box(
        modifier
            .then(
                if (onCheckedChange == null) {
                    Modifier
                } else {
                    Modifier
                        .minimumInteractiveComponentSize()
                        .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                        .toggleable(
                            value = on,
                            enabled = enabled,
                            role = Role.Checkbox,
                            interactionSource = interactionSource,
                            indication = null,
                            onValueChange = {
                                if (!busy) {
                                    press.press(!checked)
                                    onCheckedChange(!checked)
                                }
                            },
                        )
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        val off = ControlOff
        val washColor = TextPrimary.copy(alpha = wash)
        if (pending) KitSpinner(null)
        if (!pending) Box(
            Modifier
                .focusRing(shape = KitShape.inner, outset = FocusRingOutset)
                .size(BoxSide)
                .alpha(if (enabled) 1f else KIT_DISABLED),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(BoxSide)) {
                val corner = CornerRadius(4.dp.toPx())
                if (on) {
                    drawRoundRect(color = fill, cornerRadius = corner)
                } else {
                    // the edge's middle is half its width inside the box
                    val half = BoxEdge.toPx() / 2
                    val inner = Size(size.width - BoxEdge.toPx(), size.height - BoxEdge.toPx())
                    val edge = Stroke(width = BoxEdge.toPx())
                    drawRoundRect(off, Offset(half, half), inner, corner, edge)
                    drawRoundRect(washColor, Offset(half, half), inner, corner, edge)
                }
            }
            if (on) Icon(Icons.Filled.Check, contentDescription = null, tint = OnHueFill, modifier = Modifier.size(KitSpace.l))
        }
    }
}

/** The check at the end of the chosen row. The space stays where it isn't chosen. */
@Composable
internal fun KitChoiceMark(chosen: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, press: KitPress<Boolean>? = null) {
    // the press is its row's
    val shown = press?.shown(chosen, busy) ?: chosen
    val pending = pendingForLong(busy && press?.pressed == true)
    Box(modifier.size(KitSpace.icon).alpha(if (enabled || busy) 1f else KIT_DISABLED), contentAlignment = Alignment.Center) {
        if (pending) KitSpinner(null) else if (shown) Icon(Icons.Filled.Check, contentDescription = null, tint = BlueMedium)
    }
}

/** About how much, where the exact number doesn't matter; its value stands beside it, which the screen draws. */
@Composable
internal fun KitSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val blue = when {
        enabled && isPressed -> ButtonBluePressed
        enabled && isHovered -> ButtonBlueHover
        else -> ButtonBlue
    }
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else KIT_DISABLED),
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interactionSource,
        thumb = {
            Box(
                Modifier
                    .focusRing(shape = CircleShape, outset = FocusRingOutset)
                    .size(SliderThumb)
                    .background(blue, CircleShape)
            )
        },
        track = {
            val off = ControlOff
            val span = valueRange.endInclusive - valueRange.start
            val part = if (span <= 0f) 0f else ((value - valueRange.start) / span).coerceIn(0f, 1f)
            Canvas(Modifier.fillMaxWidth().height(SliderTrack)) {
                val corner = CornerRadius(size.height / 2)
                drawRoundRect(color = off, cornerRadius = corner)
                val filled = size.width * part
                // it fills from the start, which is the right side where the language runs right to left
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - filled else 0f
                drawRoundRect(color = blue, topLeft = Offset(left, 0f), size = Size(filled, size.height), cornerRadius = corner)
            }
        },
    )
}

/** The one field look (radius 8, a 1dp edge, no fill, the edge button blue with the focus) for a platform field that needs its own parts. */
@Composable
internal fun kitFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = ButtonBlue,
    unfocusedBorderColor = ControlOutline,
    disabledBorderColor = ControlOutline.copy(alpha = ControlOutline.alpha * KIT_DISABLED),
    errorBorderColor = TextDanger,
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedPlaceholderColor = TextFaint,
    unfocusedPlaceholderColor = TextFaint,
)
