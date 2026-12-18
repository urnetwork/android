package com.bringyour.network.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

/*
 * A label's colour on the filled blue (ButtonBlue, and its hover and pressed
 * fills), by the dark theme review's rule (2026-12-08): white only for WCAG
 * large text, else the hue fill's own label colour. Every label on the blue,
 * and every icon beside one, takes its colour from labelOnButtonBlue, so no
 * button can miss the rule.
 */

// PP NeueBit's capitals are half its em, the body face's (PP Neue Montreal)
// 0.715 of it, about Arial's, which WCAG's sizes assume: a NeueBit label draws
// at 0.7 of its size, so the 24 sp button label draws as 16.8 sp text
private const val NeueBitDrawnScale = 0.50f / 0.715f

/** The size [style] draws at, in sp, against the body face; 0 when not in sp. */
private fun drawnSize(style: TextStyle): Float {
    val size = style.fontSize
    if (!size.isSp) {
        return 0f
    }
    return if (style.fontFamily == ppNeueBitBold) size.value * NeueBitDrawnScale else size.value
}

/**
 * True for WCAG large text at the size the label draws: 24 px and up, or
 * 18.67 px and up in bold (PP NeueBit is bold).
 */
fun isLargeText(style: TextStyle): Boolean {
    val drawn = drawnSize(style)
    val bold = style.fontFamily == ppNeueBitBold || (style.fontWeight ?: FontWeight.Normal) >= FontWeight.Bold
    return drawn >= 24f || (bold && drawn >= 18.67f)
}

/**
 * A label's colour on the filled blue: white ([OnAccent]) only for large
 * text ([isLargeText]); else [OnHueFill], #101010 on the dark theme's
 * #638BFC, where white is 3.17:1, and white on the light theme's #2A60FF
 * (4.98:1). An icon beside a label takes the label's colour.
 */
fun labelOnButtonBlue(style: TextStyle): Color = if (isLargeText(style)) OnAccent else OnHueFill
