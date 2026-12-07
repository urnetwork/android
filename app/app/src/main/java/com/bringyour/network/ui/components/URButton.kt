package com.bringyour.network.ui.components

import androidx.compose.foundation.border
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
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.ppNeueBitBold
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.OnAccent
import com.bringyour.network.ui.theme.InkOnBright
import com.bringyour.network.ui.theme.InkBlack
import com.bringyour.network.ui.theme.WhiteFill
import com.bringyour.network.ui.theme.CoralFill
import com.bringyour.network.ui.theme.DarkURColors

enum class ButtonStyle {
    PRIMARY, SECONDARY, OUTLINE, WARNING,
    // a destructive action that stands alone: filled coral with dark text, which
    // reads at 6.8:1 where white on coral is 2.8:1 (the payout key's Delete)
    DESTRUCTIVE,
}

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

    val buttonColors = when (style) {
        ButtonStyle.PRIMARY -> ButtonDefaults.buttonColors(
            containerColor = ButtonBlue,
            contentColor = OnAccent
        )
        ButtonStyle.SECONDARY -> ButtonDefaults.buttonColors(
            containerColor = WhiteFill,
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
        ButtonStyle.DESTRUCTIVE -> Modifier
            .fillMaxWidth()
        ButtonStyle.WARNING -> Modifier
            .fillMaxWidth()
            .border(1.dp, Red, RoundedCornerShape(12.dp))
        ButtonStyle.OUTLINE -> when(enabled) {
            true -> Modifier
                .border(1.dp, borderColor ?: TextFaint, RoundedCornerShape(12.dp))
            false -> Modifier
        }
    }

    return Button(
        onClick = onClick,
        colors = buttonColors,
        modifier = modifier.then(baseModifier).then(
            Modifier.defaultMinSize(minHeight = 48.dp)
        )
            // the keyboard's ring, just outside the button, where it shows on
            // every style (Drawable_Focus): Enter and Space press it
            .focusRing(shape = RoundedCornerShape(15.dp), outset = 3.dp),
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
                    // on the primary button's blue fill, the same in both
                    // themes; elsewhere, the theme's
                    color = if (style == ButtonStyle.PRIMARY) DarkURColors.blueLight else MaterialTheme.colorScheme.secondary,
                    trackColor = if (style == ButtonStyle.PRIMARY) DarkURColors.textMuted else TextMuted,
                )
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
