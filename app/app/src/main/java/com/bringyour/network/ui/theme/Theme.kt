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
 * Material's colors in the dark theme. Every role is set, so none of
 * Material's purple baseline shows (dark theme review, 2026-12-08: no system
 * colors): surfaces are the dark ladder (the page #101010, sheets and dialogs
 * #151515, cards #1C1C1C), text is white and the secondary #989898 (the
 * navigation's inactive icons), a label on the blue fill under 24px is ink,
 * the error is the one red, the snack bar is the card with white text, and
 * the segmented control's selected fill is the design's #33384A
 * (Appearance.dc.html).
 */
private val DarkColorScheme = darkColorScheme(
    primary = DarkURColors.blueMedium,
    onPrimary = Color(0xFF101010),
    primaryContainer = Blue900,
    onPrimaryContainer = Blue100,
    inversePrimary = Blue600,
    secondary = DarkURColors.blueLight,
    onSecondary = Color(0xFF101010),
    secondaryContainer = Color(0xFF33384A),
    onSecondaryContainer = DarkURColors.textPrimary,
    tertiary = DarkURColors.pink,
    onTertiary = Color(0xFF101010),
    tertiaryContainer = Pink900,
    onTertiaryContainer = Pink100,
    background = DarkURColors.pageBackground,
    onBackground = DarkURColors.textOnBackground,
    surface = DarkURColors.pageBackground,
    onSurface = DarkURColors.textPrimary,
    surfaceVariant = DarkURColors.tintedBackground,
    onSurfaceVariant = DarkURColors.textMuted,
    // no tonal tint: raised surfaces stay the dark ladder
    surfaceTint = DarkURColors.pageBackground,
    // the snack bar: the card with white text, 17.0:1
    inverseSurface = DarkURColors.tintedBackground,
    inverseOnSurface = DarkURColors.textPrimary,
    error = DarkURColors.textDanger,
    onError = Color(0xFF101010),
    errorContainer = Red900,
    onErrorContainer = Red100,
    outline = DarkURColors.controlOutline,
    outlineVariant = DarkURColors.border,
    scrim = Color.Black,
    surfaceBright = Color(0xFF2A2A2A),
    surfaceDim = DarkURColors.pageBackground,
    surfaceContainerLowest = DarkURColors.pageBackground,
    surfaceContainerLow = DarkURColors.sheetBackground,
    surfaceContainer = DarkURColors.sheetBackground,
    surfaceContainerHigh = DarkURColors.sheetBackground,
    surfaceContainerHighest = DarkURColors.tintedBackground,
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
 * The dark theme's state layers follow its ladder (dark theme review,
 * 2026-12-08): white at 5% under the pointer and for focus, which the focus
 * ring marks too, and 6% pressed, so text keeps its contrast in every state
 * (the page #101010 to #1C1C1C, a card to #242424, pressed never past
 * #2A2A2A).
 */
private val URDarkRippleConfiguration = RippleConfiguration(
    rippleAlpha = RippleAlpha(
        pressedAlpha = 0.06f,
        focusedAlpha = 0.05f,
        draggedAlpha = 0.06f,
        hoveredAlpha = 0.05f,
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
        // one provider and one place for the content, whatever the theme: with
        // the content in a branch per theme, a change of the theme would build
        // the whole app anew, and the open page and what was typed would be lost
        CompositionLocalProvider(
            LocalRippleConfiguration provides
                if (colors.isDark) URDarkRippleConfiguration else URRippleConfiguration,
            // the app's rows and cards lighten one step under the pointer in
            // the light theme (HoverLightenIndication); Material's components
            // keep their ripple, and the dark theme keeps it everywhere
            LocalIndication provides
                if (colors.isDark) LocalIndication.current else HoverLightenIndication,
            content = content,
        )
    }
}
