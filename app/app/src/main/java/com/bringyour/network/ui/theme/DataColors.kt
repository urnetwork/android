package com.bringyour.network.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import java.util.concurrent.ConcurrentHashMap

// the least contrast a data color has on the light theme's surfaces: the
// icons' and marks' 3:1
private const val DATA_COLOR_MINIMUM_CONTRAST = 3.0

// the lightness (HSL) each darkening step takes
private const val DATA_COLOR_LIGHTNESS_STEP = 0.02f

// the light theme's darkened colors, by the data color's ARGB: there are as
// many as the sdk has country colors
private val lightDataColors = ConcurrentHashMap<Int, Int>()

/**
 * A data color, a country's from the sdk (Sdk.GetColorHex, the locations view
 * controller's GetColorHex), as the theme draws it as text, an icon or a mark
 * on its page, sheets and cards. The dark theme draws the color as it is. The
 * light theme lowers its lightness (HSL), a step at a time, until it is at
 * least 3:1 on both dim surfaces, the page and raised surfaces; the sdk's
 * bright colors are made for the dark page. Deterministic, and each color's
 * result is kept.
 *
 * Read where it is drawn, as a theme token is, so it follows the theme. A
 * color drawn on a surface of its own keeps the sdk's: the provider globe's
 * marks, on its land, and the widgets'.
 */
fun themedDataColor(color: Color): Color {
    if (URTheme.colors.isDark) {
        return color
    }
    val argb = color.toArgb()
    return Color(lightDataColors.getOrPut(argb) { darkenedForLight(argb) })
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
