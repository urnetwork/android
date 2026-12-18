package com.bringyour.network.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import java.util.concurrent.ConcurrentHashMap

// the least contrast a data color has on a theme's surfaces: the icons' and
// marks' 3:1
private const val DATA_COLOR_MINIMUM_CONTRAST = 3.0

// the lightness (HSL) each step takes
private const val DATA_COLOR_LIGHTNESS_STEP = 0.02f

// the dark theme's surfaces a data color sits on: a card and a card under the
// pointer (dark theme review, 2026-12-08)
private val DARK_DATA_SURFACES = intArrayOf(0xFF1C1C1C.toInt(), 0xFF242424.toInt())

// each theme's adjusted colors, by the data color's ARGB: there are as many as
// the sdk has country colors
private val lightDataColors = ConcurrentHashMap<Int, Int>()
private val darkDataColors = ConcurrentHashMap<Int, Int>()

/**
 * A data color, a country's from the sdk (Sdk.GetColorHex, the locations view
 * controller's GetColorHex), as the theme draws it as text, an icon or a mark
 * on its page, sheets and cards. The light theme lowers its lightness (HSL), a
 * step at a time, until it is at least 3:1 on both dim surfaces, the page and
 * raised surfaces; the dark theme raises it the same way until it is at least
 * 3:1 on a card #1C1C1C and a hovered card #242424 (dark theme review,
 * 2026-12-08: eight of 67 were under 3:1 on a card). A color that passes is
 * drawn as it is. Deterministic, and each color's result is kept.
 *
 * Read where it is drawn, as a theme token is, so it follows the theme. A
 * color drawn on a surface of its own keeps the sdk's: the provider globe's
 * marks, on its land, and the widgets'.
 */
fun themedDataColor(color: Color): Color {
    val argb = color.toArgb()
    if (URTheme.colors.isDark) {
        return Color(darkDataColors.getOrPut(argb) { lightenedForDark(argb) })
    }
    return Color(lightDataColors.getOrPut(argb) { darkenedForLight(argb) })
}

// [argb] with its lightness raised until it passes on the dark theme's
// surfaces; white, the last step, passes on both
private fun lightenedForDark(argb: Int): Int {
    val passes = { candidate: Int ->
        DARK_DATA_SURFACES.all { surface -> DATA_COLOR_MINIMUM_CONTRAST <= ColorUtils.calculateContrast(candidate, surface) }
    }
    var candidate = ColorUtils.setAlphaComponent(argb, 255)
    if (passes(candidate)) {
        return argb
    }
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(candidate, hsl)
    while (!passes(candidate) && hsl[2] < 1f) {
        hsl[2] = (hsl[2] + DATA_COLOR_LIGHTNESS_STEP).coerceAtMost(1f)
        candidate = ColorUtils.HSLToColor(hsl)
    }
    return ColorUtils.setAlphaComponent(candidate, argb ushr 24)
}

// [argb] with its lightness lowered until it passes on the light theme's
// surfaces; black, the last step, passes on both
private fun darkenedForLight(argb: Int): Int {
    val surfaces = intArrayOf(LightURColors.pageBackground.toArgb(), LightURColors.tintedBackground.toArgb())
    val passes = { candidate: Int ->
        surfaces.all { surface -> DATA_COLOR_MINIMUM_CONTRAST <= ColorUtils.calculateContrast(candidate, surface) }
    }
    var candidate = ColorUtils.setAlphaComponent(argb, 255)
    if (passes(candidate)) {
        return argb
    }
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(candidate, hsl)
    while (!passes(candidate) && 0f < hsl[2]) {
        hsl[2] = (hsl[2] - DATA_COLOR_LIGHTNESS_STEP).coerceAtLeast(0f)
        candidate = ColorUtils.HSLToColor(hsl)
    }
    return ColorUtils.setAlphaComponent(candidate, argb ushr 24)
}
