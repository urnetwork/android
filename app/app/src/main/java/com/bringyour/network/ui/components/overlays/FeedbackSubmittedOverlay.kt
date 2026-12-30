package com.bringyour.network.ui.components.overlays

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.InkOnBright
import com.bringyour.network.ui.theme.OverlayPink

@Composable
fun FeedbackSubmittedOverlay(
    onDismiss: () -> Unit
) {

    OverlayBackground(
        onDismiss = onDismiss,
        bgImageResourceId = R.drawable.overlay_feedback_bg
    ) {

        OverlayContent(
            backgroundColor = OverlayPink,
        ) {
            Text(
                stringResource(id = R.string.feedback_submitted),
                style = MaterialTheme.typography.headlineMedium,
                color = InkOnBright
            )

            Text(
                stringResource(id = R.string.thanks_for_the_feedback),
                style = MaterialTheme.typography.headlineLarge,
                color = InkOnBright
            )
            Spacer(modifier = Modifier.height(128.dp))
            URButton(
                onClick = {
                    onDismiss()
                },
                style = ButtonStyle.SECONDARY,
                borderColor = InkOnBright
            ) { buttonTextStyle ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        stringResource(id = R.string.close),
                        style = buttonTextStyle,
                        color = InkOnBright
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun FeedbackSubmittedOverlayPreview() {

    URNetworkTheme {
        FeedbackSubmittedOverlay(
            onDismiss = {}
        )
    }

}

@Preview(
    name = "Landscape Preview",
    device = "spec:width=1920dp,height=1080dp,dpi=480"
)
@Composable
private fun FeedbackSubmittedOverlayLandscape() {

    URNetworkTheme {
        FeedbackSubmittedOverlay(
            onDismiss = {}
        )
    }

}