package com.bringyour.network.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.style.TextAlign
import com.bringyour.network.ui.kit.KIT_DISABLED
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.ControlOutline
import com.bringyour.network.ui.theme.OnHueFill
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
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.ppNeueBitBold
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.InkOnBright
import com.bringyour.network.ui.theme.InkBlack
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.labelOnButtonBlue

enum class ButtonStyle {
    // the one act that goes on: filled blue
    PRIMARY,
    // another act of the same step, and Cancel: no fill, one control outline
    SECONDARY,
    // a secondary button whose act is dangerous: its words in the danger color
    WARNING,
    // a dangerous act that stands alone, filled: coral under ink in the dark
    // theme, dark red under white in the light one (the payout key's Delete)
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

/** The words of a primary or secondary button: the Button style, centered where they take a second line. */
internal val buttonTextStyle = KitType.button.copy(textAlign = TextAlign.Center)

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

    // a filled button darkens under the pointer and pressed; its ripple, in the
    // label's color, would only wash that out
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val filled = style == ButtonStyle.PRIMARY || style == ButtonStyle.DESTRUCTIVE
    val container = when (style) {
        ButtonStyle.PRIMARY -> when {
            pressed -> ButtonBluePressed
            hovered -> ButtonBlueHover
            else -> ButtonBlue
        }
        ButtonStyle.DESTRUCTIVE -> when {
            pressed -> InkOnBright.copy(alpha = 0.12f).compositeOver(TextDanger)
            hovered -> InkOnBright.copy(alpha = 0.08f).compositeOver(TextDanger)
            else -> TextDanger
        }
        ButtonStyle.SECONDARY, ButtonStyle.WARNING -> Color.Transparent
    }
    val words = when (style) {
        ButtonStyle.PRIMARY -> labelOnButtonBlue(buttonTextStyle)
        ButtonStyle.DESTRUCTIVE -> OnHueFill
        ButtonStyle.SECONDARY -> TextPrimary
        ButtonStyle.WARNING -> TextDanger
    }
    val colors = ButtonDefaults.buttonColors(
        containerColor = container,
        contentColor = words,
        // the whole button dims, edge and all
        disabledContainerColor = container,
        disabledContentColor = words,
    )

    val rippleConfiguration = if (filled) FilledRippleConfiguration else LocalRippleConfiguration.current

    CompositionLocalProvider(LocalRippleConfiguration provides rippleConfiguration) {
        Button(
            onClick = onClick,
            interactionSource = interactionSource,
            colors = colors,
            border = if (filled) null else BorderStroke(KitSpace.hairline, borderColor ?: ControlOutline),
            contentPadding = PaddingValues(horizontal = KitSpace.l, vertical = KitSpace.s),
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = KitSpace.target)
                // a busy button keeps its look and takes no second press
                .alpha(if (enabled) 1f else KIT_DISABLED)
                // the keyboard's ring, just outside the button, where it shows on
                // every style (Drawable_Focus): Enter and Space press it
                .focusRing(shape = KitShape.ring, outset = FocusRingOutset),
            enabled = enabled && !isProcessing,
            shape = KitShape.group,
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    // the spinner stands at the end, clear of the words
                    modifier = if (isProcessing) Modifier.padding(horizontal = KitSpace.xl) else Modifier,
                    horizontalArrangement = Arrangement.Center
                ) {
                    content(buttonTextStyle)
                }

                if (isProcessing) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(KitSpace.l),
                        color = words,
                        strokeWidth = KitSpace.segment,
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
