package com.bringyour.network.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.bringyour.network.R

val gravityFamily = FontFamily(
    Font(R.font.abcgravity_extended, FontWeight.Normal),
)

val gravityCondensedFamily = FontFamily(
    Font(R.font.abcgravity_extra_condensed, FontWeight.Normal),
)

val ppNeueMontreal = FontFamily(
    Font(R.font.pp_neue_montreal_regular, FontWeight.Normal),
    Font(R.font.pp_neue_montreal_bold, FontWeight.Bold),
)

val ppNeueBitBold = FontFamily(
    Font(R.font.pp_neue_bit_bold, FontWeight.Bold),
)

/**
 * Material's type for one theme: the app's faces in the guide's sizes, with the
 * text color of the styles that carry one ([text]: white in the dark theme, ink
 * in the light). Every style is set, so no component falls back to the system's
 * face.
 */
private fun urTypography(text: Color): Typography {
    val body = TextStyle(fontFamily = ppNeueMontreal, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp)
    val detail = body.copy(fontSize = 14.sp, lineHeight = 20.sp)
    val caption = body.copy(fontSize = 12.sp, lineHeight = 16.sp)
    val heading = TextStyle(fontFamily = gravityFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, lineHeight = 32.sp, color = text)
    val figure = TextStyle(fontFamily = gravityCondensedFamily, fontWeight = FontWeight.Medium, fontSize = 32.sp, lineHeight = 32.sp, color = text)
    return Typography(
        displayLarge = figure,
        displayMedium = figure,
        displaySmall = figure,
        headlineLarge = heading.copy(fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium),
        headlineMedium = figure,
        headlineSmall = heading,
        titleLarge = heading,
        titleMedium = body,
        titleSmall = detail,
        bodyLarge = body.copy(color = text),
        bodyMedium = detail,
        bodySmall = caption,
        labelLarge = body,
        labelMedium = caption,
        labelSmall = caption,
    )
}

// The typography of each theme (URNetworkTheme picks one)
internal val DarkTypography = urTypography(DarkURColors.textPrimary)
internal val LightTypography = urTypography(LightURColors.textPrimary)

// The styles below carry the theme's primary text color, read where they are
// used, so they follow the theme.

// todo - rename NeueBitMediumTextStyle
val TopBarTitleTextStyle: TextStyle
    get() = TextStyle(
        fontSize = 24.sp,
        lineHeight = 24.sp,
        fontFamily = ppNeueBitBold,
        fontWeight = FontWeight(700),
        color = TextPrimary,
        textAlign = TextAlign.Center,
    )

val NeueBitLargeTextStyle: TextStyle
    get() = TextStyle(
        fontSize = 28.sp,
//        lineHeight = 24.sp,
        fontFamily = ppNeueBitBold,
        fontWeight = FontWeight(700),
        color = TextPrimary,
        textAlign = TextAlign.Center,
    )

val NeueBitSmallTextStyle: TextStyle
    get() = TextStyle(
        fontSize = 18.sp,
//        lineHeight = 24.sp,
        fontFamily = ppNeueBitBold,
        fontWeight = FontWeight(700),
        color = TextPrimary,
        textAlign = TextAlign.Center,
    )

val HeadingLargeCondensed = TextStyle(
    fontSize = 40.sp,
    fontFamily = gravityCondensedFamily,
    fontWeight = FontWeight(900),
)
