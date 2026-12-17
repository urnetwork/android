package com.bringyour.network.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material.ripple.createRippleModifierNode
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// One edge for the surfaces that float over the app (the connect drawer,
// sheets, dialogs, menus and the snack bar): a hairline in both themes (light
// theme review, 2026-12-07; dark theme review, 2026-12-08), with the light
// theme's shadow of ink at 14%, blur 16, down 4, and in the dark theme the
// surfaces' own shadows. And in the light theme a hover that lightens a row
// or a card one step up the ladder (#DCDFE4 > #E4E7EB > #E9EBEF > #F1F3F7).

/** Whether the theme draws the floating shadow: the light theme. The dark theme keeps the surfaces' own. */
val FloatingShadowDrawn: Boolean get() = FloatingShadow.alpha != 0f

/**
 * The floating edge on a surface of [shape]: its hairline (ink at 16% in the
 * light theme, white at 12% in the dark one), and in the light theme the
 * shadow. Place it before the surface's clip and background.
 */
fun Modifier.floatingEdge(shape: Shape): Modifier {
    val shadow = FloatingShadow
    val hairline = FloatingHairline
    var edged = this
    if (shadow.alpha != 0f) {
        edged = edged.dropShadow(shape, Shadow(radius = 16.dp, color = shadow, offset = DpOffset(0.dp, 4.dp)))
    }
    if (hairline.alpha != 0f) {
        edged = edged.border(1.dp, hairline, shape)
    }
    return edged
}

/** The floating edge's hairline as a border, for a surface that takes one (a menu). */
val FloatingEdgeBorder: BorderStroke? get() =
    FloatingHairline.takeIf { it.alpha != 0f }?.let { BorderStroke(1.dp, it) }

/**
 * The light theme's indication for the app's own rows and cards (a clickable
 * that takes the theme's indication): Material's ripple in the content color
 * for a press, focus and a drag, as before, and under the pointer a
 * lightening of the surface one step up the ladder (HoverLighten) in place of
 * Material's darkening hover layer. Material's own components keep their
 * ripple.
 */
object HoverLightenIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        HoverLightenNode(interactionSource)

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = System.identityHashCode(this)
}

// the theme's state layers (URRippleConfiguration) without the hover layer,
// which the lightening replaces
private val HoverLightenRippleAlpha = RippleAlpha(
    pressedAlpha = 0.10f,
    focusedAlpha = 0.20f,
    draggedAlpha = 0.16f,
    hoveredAlpha = 0f,
)

private class HoverLightenNode(
    private val interactionSource: InteractionSource,
) : DelegatingNode(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private var hovered = false

    init {
        delegate(
            createRippleModifierNode(
                interactionSource = interactionSource,
                bounded = true,
                radius = Dp.Unspecified,
                color = ColorProducer { currentValueOf(LocalContentColor) },
                rippleAlpha = { HoverLightenRippleAlpha },
            )
        )
    }

    override fun onAttach() {
        coroutineScope.launch {
            var entered = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is HoverInteraction.Enter -> entered++
                    is HoverInteraction.Exit -> entered = maxOf(0, entered - 1)
                }
                val now = entered > 0
                if (now != hovered) {
                    hovered = now
                    invalidateDraw()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (hovered) {
            drawRect(HoverLighten)
        }
    }
}
