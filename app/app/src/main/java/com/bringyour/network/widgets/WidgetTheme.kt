package com.bringyour.network.widgets

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.sp
import androidx.glance.color.ColorProvider
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.ComputeStorageLeft

/**
 * The app's palette for the widgets: the dark theme's (DarkURColors), like
 * the iOS widgets, whatever the app's appearance setting, since they draw on
 * the home screen. Glance wants ColorProviders; the bitmap renderers want
 * ARGB ints.
 */
object WidgetTheme {

    private val palette = DarkURColors

    val background: ColorProvider = ColorProvider(palette.pageBackground)
    val card: ColorProvider = ColorProvider(palette.tintedBackground)
    val text: ColorProvider = ColorProvider(palette.textOnBackground)
    val textMuted: ColorProvider = ColorProvider(palette.textMuted)
    val textFaint: ColorProvider = ColorProvider(palette.textFaint)

    /** The quick connect button's tint when on (the app's accent pink). */
    val tint: ColorProvider = ColorProvider(palette.pink)
    /** The connected mark next to the location (the connect screen's green). */
    val connected: ColorProvider = ColorProvider(palette.green)
    /** The dashboard's slow internet pill: its tunnel, label and worse number (the in-app pill's amber). */
    val slowInternet: ColorProvider = ColorProvider(palette.amber)

    /** Usage bar segments, as the app's UsageBar draws them. */
    val balanceUsed: ColorProvider = ColorProvider(palette.blueMedium)
    val balancePending: ColorProvider = ColorProvider(palette.red)
    val balanceAvailable: ColorProvider = ColorProvider(palette.textFaint)

    val balanceUsedArgb: Int = palette.blueMedium.toArgb()
    val balancePendingArgb: Int = palette.red.toArgb()
    val balanceAvailableArgb: Int = palette.textFaint.toArgb()

    /** The compute balance bar's segments, as the app's ComputeBar draws them; what is available has the usage bar's own. */
    val computeUsedArgb: Int = palette.pink.toArgb()
    val computeSetAsideArgb: Int = palette.amber.toArgb()
    val computeStorageUsedArgb: Int = palette.green.toArgb()
    val computeStorageLeftArgb: Int = ComputeStorageLeft.toArgb()

    /** The throughput charts: bytes in green, packets in pink, for the client and the provider alike (the app's TransferChart). */
    val byteSeriesArgb: Int = palette.green.toArgb()
    val packetSeriesArgb: Int = palette.pink.toArgb()
    val sendStackArgb: Int = palette.green.toArgb()
    val receiveStackArgb: Int = palette.pink.toArgb()

    val title = TextStyle(color = text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    val body = TextStyle(color = text, fontSize = 13.sp)
    val caption = TextStyle(color = textMuted, fontSize = 11.sp)
    val label = TextStyle(color = textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    val faint = TextStyle(color = textFaint, fontSize = 11.sp)
    val mono = TextStyle(color = text, fontSize = 11.sp, fontFamily = FontFamily.Monospace)

    /** The overview's tiles: the card, a touch see-through over the globe, and each tile's figure. */
    val tile: ColorProvider = ColorProvider(palette.tintedBackground.copy(alpha = 0.92f))
    val figure = TextStyle(color = text, fontSize = 16.sp, fontWeight = FontWeight.Medium)

    fun withAlpha(color: Color, alpha: Float): ColorProvider = ColorProvider(color.copy(alpha = alpha))
}
