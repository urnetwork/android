package com.bringyour.network.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.ui.components.buttonTextStyle
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.InkBlack
import com.bringyour.network.ui.theme.WhiteFill

// The one look of every single sign-on button, Google, Apple, Microsoft and X,
// on the sign-in screen (LoginStack) and in Add a sign-in method: the login
// stack's white pill, the size and shape of its other full-width buttons
// (URButton), with the provider's logo at a fixed size immediately left of the
// label, the two centered as one group. Only the logo and the label differ;
// the state layers, the spinner and the disabled fade are the same for all.
//
// Brand rules: each logo is the provider's own on white (Google's full-color
// G, Apple's and X's black marks, Microsoft's four squares). Microsoft's guide
// suggests a 1 px grey border on a white button; it is left out, so the four
// stay alike.

/** The shared look's measures. */
object SsoButtonMetrics {
    // the login stack's pill: URButton's minimum height and corner radius
    val height = 48.dp
    val cornerRadius = 12.dp
    // URButton's focus ring, just outside the button
    val focusRingOutset = 3.dp
    // the provider's logo, and the gap between it and the label
    val logoSize = 18.dp
    val logoGap = 8.dp
    // a button that cannot be pressed (another sign-in runs), or whose
    // provider is switched off, keeps its white and fades, so a black logo
    // never sinks into a grey disabled fill
    const val DISABLED_ALPHA = 0.5f
    // the label is buttonTextStyle's size; a long translation shrinks down to
    // this rather than wrap, so every button keeps one line and one height
    val labelMinFontSize = 16.sp
}

/**
 * One single sign-on button: [provider]'s logo and "Sign in with <provider>"
 * on the shared look. [processing] shows the spinner at the end and takes no
 * press; a button not [enabled] fades. The button of a provider that is
 * switched off ([off]) fades and still takes the press, which says so.
 */
@Composable
fun SsoSignInButton(
    provider: SsoSignInMethod,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    processing: Boolean = false,
    off: Boolean = false,
) {
    val shape = RoundedCornerShape(SsoButtonMetrics.cornerRadius)
    Button(
        onClick = onClick,
        enabled = enabled && !processing,
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = WhiteFill,
            contentColor = InkBlack,
            disabledContainerColor = WhiteFill,
            disabledContentColor = InkBlack,
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(SsoButtonMetrics.height)
            // the keyboard's ring, just outside the button, as on URButton:
            // Enter and Space press it
            .focusRing(
                shape = RoundedCornerShape(SsoButtonMetrics.cornerRadius + SsoButtonMetrics.focusRingOutset),
                outset = SsoButtonMetrics.focusRingOutset,
            )
            .alpha(if (processing || enabled && !off) 1f else SsoButtonMetrics.DISABLED_ALPHA)
            .testTag("sso.${provider.method}"),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = provider.logoRes),
                    contentDescription = null,
                    modifier = Modifier.size(SsoButtonMetrics.logoSize),
                )
                Spacer(modifier = Modifier.width(SsoButtonMetrics.logoGap))
                Text(
                    text = stringResource(id = provider.labelRes),
                    color = InkBlack,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = SsoButtonMetrics.labelMinFontSize,
                        maxFontSize = buttonTextStyle.fontSize,
                        stepSize = 1.sp,
                    ),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    style = buttonTextStyle,
                )
            }

            // URButton's spinner, at the same place
            if (processing) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = KitSpace.xs)
                        .size(24.dp),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = TextMuted,
                )
            }
        }
    }
}

@Preview
@Composable
private fun SsoSignInButtonsPreview() {
    URNetworkTheme {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
            SsoSignInButton(provider = SsoSignInMethod.GOOGLE, onClick = {})
            SsoSignInButton(provider = SsoSignInMethod.APPLE, onClick = {}, processing = true)
            SsoSignInButton(provider = SsoSignInMethod.MICROSOFT, onClick = {}, enabled = false)
            SsoSignInButton(provider = SsoSignInMethod.X, onClick = {}, off = true)
        }
    }
}
