package com.bringyour.network.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

/**
 * Material's colors in the dark theme: the app's few overrides on Material's
 * dark baseline, unchanged since before the light theme.
 */
private val DarkColorScheme = darkColorScheme(
    primary = DarkURColors.blueMedium,
    secondary = DarkURColors.blueLight,
    tertiary = DarkURColors.pink,
    background = DarkURColors.pageBackground,
    onBackground = DarkURColors.textOnBackground,
    onPrimary = DarkURColors.textOnBackground,
)

/**
 * Material's colors in the dim light theme, for the components that draw with
 * Material's defaults (segmented buttons, dialogs, menus, text buttons,
 * progress, the navigation's unselected icons). Every role is set, so none of
 * Material's purple baseline shows: surfaces are the dim neutrals, text is
 * ink, and the accents are the text-safe shades of the app's ramps. The
 * segmented control's selected fill and outline are the design's
 * (Appearance.dc.html).
 */
private val LightColorScheme = lightColorScheme(
    primary = LightURColors.blueMedium,
    onPrimary = Color.White,
    primaryContainer = Blue100,
    onPrimaryContainer = Blue900,
    inversePrimary = Blue400,
    secondary = LightURColors.blueMedium,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC9D5F2),
    onSecondaryContainer = LightURColors.textPrimary,
    tertiary = LightURColors.pink,
    onTertiary = Color.White,
    tertiaryContainer = Pink100,
    onTertiaryContainer = Pink900,
    background = LightURColors.pageBackground,
    onBackground = LightURColors.textOnBackground,
    surface = Dim100,
    onSurface = LightURColors.textPrimary,
    surfaceVariant = Dim200,
    onSurfaceVariant = LightURColors.textMuted,
    // no tonal tint: raised surfaces stay the dim neutrals
    surfaceTint = Dim100,
    // the snack bar: ink with the raised neutral's text, 15.9:1 (light theme
    // review, 2026-12-07)
    inverseSurface = Color(0xFF101010),
    inverseOnSurface = Dim100,
    error = LightURColors.textDanger,
    onError = Color.White,
    errorContainer = Red100,
    onErrorContainer = Red900,
    outline = Color(0x59101010),
    outlineVariant = LightURColors.border,
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Dim200,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Dim100,
    surfaceContainer = Dim100,
    surfaceContainerHigh = Dim100,
    surfaceContainerHighest = Dim200,
)

/**
 * The state layers every clickable draws in its content color. Hover and
 * keyboard focus are stronger than Material's 8% and 10%, which barely show
 * on the app's near-black surfaces, so a pointer over a control and the
 * keyboard's focus are always apparent (adaptive app quality, Hover_States
 * and Drawable_Focus). Neither shows for touch; a press keeps Material's.
 */
private val URRippleConfiguration = RippleConfiguration(
    rippleAlpha = RippleAlpha(
        pressedAlpha = 0.10f,
        focusedAlpha = 0.20f,
        draggedAlpha = 0.16f,
        hoveredAlpha = 0.12f,
    ),
)

/**
 * The app's theme: Material's colors and type for the theme [URTheme] holds,
 * dark until the appearance setting is applied (AppAppearance), so previews
 * and tests draw the dark theme. A change of [URTheme] recomposes it with the
 * other theme's colors.
 */
@Composable
fun URNetworkTheme(
    content: @Composable () -> Unit
) {
    val colors = URTheme.colors
    MaterialTheme(
        colorScheme = if (colors.isDark) DarkColorScheme else LightColorScheme,
        typography = if (colors.isDark) DarkTypography else LightTypography,
    ) {
        if (colors.isDark) {
            CompositionLocalProvider(
                LocalRippleConfiguration provides URRippleConfiguration,
                content = content,
            )
        } else {
            // the app's rows and cards lighten one step under the pointer
            // (HoverLightenIndication); Material's components keep their ripple
            CompositionLocalProvider(
                LocalRippleConfiguration provides URRippleConfiguration,
                LocalIndication provides HoverLightenIndication,
                content = content,
            )
        }
    }
}
