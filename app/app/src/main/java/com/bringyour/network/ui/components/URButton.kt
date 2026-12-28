package com.bringyour.network.ui.components

import androidx.compose.foundation.border
import com.bringyour.network.ui.theme.ControlOutline
import com.bringyour.network.ui.theme.SecondaryButtonFill
import com.bringyour.network.ui.theme.SecondaryButtonBorder
import com.bringyour.network.ui.theme.ButtonBluePressed
import com.bringyour.network.ui.theme.ButtonBlueHover
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.ppNeueBitBold
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.InkOnBright
import com.bringyour.network.ui.theme.InkBlack
import com.bringyour.network.ui.theme.CoralFill
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.labelOnButtonBlue

enum class ButtonStyle {
    PRIMARY, SECONDARY, OUTLINE, WARNING,
    // a destructive action that stands alone: filled coral with dark text, which
    // reads at 6.8:1 where white on coral is 2.8:1 (the payout key's Delete)
    DESTRUCTIVE,
}

// the light theme's filled blue: a pointer and a press show as its darker
// fills, and focus as its ring and its layer
internal val FilledRippleConfiguration = RippleConfiguration(
    rippleAlpha = RippleAlpha(
        pressedAlpha = 0f,
        focusedAlpha = 0.20f,
        draggedAlpha = 0.16f,
        hoveredAlpha = 0f,
    ),
)

val buttonTextStyle = TextStyle(
    fontFamily = ppNeueBitBold,
    fontSize = 24.sp
)

@Composable
fun URButton(
    onClick: () -> Unit,
    style: ButtonStyle = ButtonStyle.PRIMARY,
    enabled: Boolean = true,
    borderColor: Color? = null,
    isProcessing: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable (TextStyle) -> Unit,
) {

    // the filled blue darkens under the pointer and pressed in the light theme
    // (light theme review, 2026-12-07); the dark theme's stays as it is
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val primaryContainer = when {
        pressed -> ButtonBluePressed
        hovered -> ButtonBlueHover
        else -> ButtonBlue
    }

    val buttonColors = when (style) {
        // the label's colour by its size (labelOnButtonBlue): #101010 on the
        // dark theme's blue, white on the light theme's
        ButtonStyle.PRIMARY -> ButtonDefaults.buttonColors(
            containerColor = primaryContainer,
            contentColor = labelOnButtonBlue(buttonTextStyle)
        )
        // the app's own secondary button: white in the dark theme, the
        // ladder's top with a hairline in the light one (white belongs to the
        // sign-in buttons of other brands)
        ButtonStyle.SECONDARY -> ButtonDefaults.buttonColors(
            containerColor = SecondaryButtonFill,
            contentColor = InkBlack,
        )
        ButtonStyle.OUTLINE -> ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = TextMuted
        )
        ButtonStyle.WARNING -> ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = Red
        )
        ButtonStyle.DESTRUCTIVE -> ButtonDefaults.buttonColors(
            containerColor = CoralFill,
            contentColor = InkOnBright,
            disabledContainerColor = CoralFill.copy(alpha = 0.4f),
            disabledContentColor = InkOnBright.copy(alpha = 0.6f),
        )
    }

    val baseModifier = when(style) {
        ButtonStyle.PRIMARY -> Modifier
            .fillMaxWidth()
        ButtonStyle.SECONDARY -> Modifier
            .fillMaxWidth()
            .border(1.dp, SecondaryButtonBorder, RoundedCornerShape(12.dp))
        ButtonStyle.DESTRUCTIVE -> Modifier
            .fillMaxWidth()
        ButtonStyle.WARNING -> Modifier
            .fillMaxWidth()
            .border(1.dp, Red, RoundedCornerShape(12.dp))
        ButtonStyle.OUTLINE -> when(enabled) {
            true -> Modifier
                .border(1.dp, borderColor ?: ControlOutline, RoundedCornerShape(12.dp))
            false -> Modifier
        }
    }

    // the filled blue shows a pointer and a press by its color, darker in both
    // themes, so Material's state layers, in its label's colour, would only
    // wash it out
    val rippleConfiguration = if (style == ButtonStyle.PRIMARY) {
        FilledRippleConfiguration
    } else {
        LocalRippleConfiguration.current
    }

    CompositionLocalProvider(LocalRippleConfiguration provides rippleConfiguration) {
        Button(
            onClick = onClick,
            interactionSource = interactionSource,
            colors = buttonColors,
            modifier = modifier.then(baseModifier).then(
                Modifier.defaultMinSize(minHeight = 48.dp)
            )
                // the keyboard's ring, just outside the button, where it shows on
                // every style (Drawable_Focus): Enter and Space press it
                .focusRing(shape = RoundedCornerShape(16.dp), outset = FocusRingOutset),
            enabled = enabled && !isProcessing,
            shape = RoundedCornerShape(12.dp)

        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center
                ) {
                    content(buttonTextStyle)
                }

                if (isProcessing) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 4.dp)
                            .size(24.dp),
                        // on the primary button's blue fill, its label's colour;
                        // elsewhere, the theme's
                        color = if (style == ButtonStyle.PRIMARY) labelOnButtonBlue(buttonTextStyle) else MaterialTheme.colorScheme.secondary,
                        trackColor = if (style == ButtonStyle.PRIMARY) DarkURColors.textMuted else TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
fun URInlineErrorText(
    message: String?,
    modifier: Modifier = Modifier
) {
    if (!message.isNullOrEmpty()) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = Red,
            modifier = modifier.fillMaxWidth()
        )
    }
}

@Preview
@Composable
private fun PrimaryButtonPreview() {
    URNetworkTheme {
        URButton(
            onClick = {},
        ) { buttonTextStyle ->
            Text("Get Started", style = buttonTextStyle)
        }
    }
}

@Preview
@Composable
private fun PrimaryButtonIsProcessingPreview() {
    URNetworkTheme {
        URButton(
            onClick = {},
            isProcessing = true
        ) { buttonTextStyle ->
            Text("Get Started", style = buttonTextStyle)
        }
    }
}

@Preview
@Composable
private fun SecondaryButtonPreview() {
    URNetworkTheme {
        URButton(
            style = ButtonStyle.SECONDARY,
            onClick = {}
        ) { buttonTextStyle ->
            Text("Get Started", style = buttonTextStyle)
        }
    }
}

@Preview
@Composable
private fun OutlineButtonPreview() {
    URNetworkTheme {
        URButton(
            style = ButtonStyle.OUTLINE,
            onClick = {}
        ) { buttonTextStyle ->
            Text("Disconnect", style = buttonTextStyle)
        }
    }
}

@Preview
@Composable
private fun WarningButtonPreview() {
    URNetworkTheme {
        URButton(
            style = ButtonStyle.WARNING,
            onClick = {}
        ) { buttonTextStyle ->
            Text("Disconnect", style = buttonTextStyle)
        }
    }
}
