package com.bringyour.network.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.theme.FloatingShadowDrawn
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.ShadowKey
import com.bringyour.network.ui.theme.ShadowPenumbra
import com.bringyour.network.ui.theme.ShadowAmbient
import com.bringyour.network.ui.theme.DialogBackground
import com.bringyour.network.ui.theme.DialogOverlay
import com.bringyour.network.ui.theme.floatingEdge

@Composable
fun URDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {

    if (visible) {
        // centered, or with a fold dividing the window, on one side of it
        FoldSafeDialog(onDismissRequest = { onDismiss() }) {
            val shape = CardDefaults.shape
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        // the floating edge: the light theme's shadow and
                        // hairline; the dark theme's three shadows, and its
                        // hairline
                        if (FloatingShadowDrawn) {
                            Modifier.floatingEdge(shape)
                        } else {
                            Modifier
                                .shadow(
                                    elevation = 15.dp,
                                    spotColor = ShadowKey,
                                    ambientColor = ShadowKey
                                )
                                .shadow(
                                    elevation = 46.dp,
                                    spotColor = ShadowAmbient,
                                    ambientColor = ShadowAmbient
                                )
                                .shadow(
                                    elevation = 38.dp,
                                    spotColor = ShadowPenumbra,
                                    ambientColor = ShadowPenumbra
                                )
                                .floatingEdge(shape)
                        }
                    ),
                shape = shape,
            ) {
                Box(
                    modifier = Modifier
                        .background(color = DialogBackground)
                        .background(color = DialogOverlay)
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    content()
                }
            }
        }
    }

}

@Preview(showBackground = true)
@Composable
private fun URDialogPreview() {
    URNetworkTheme {
        Scaffold() { innerPadding ->

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                URDialog(
                    visible = true,
                    onDismiss = {}
                ) {
                    Column() {
                        Text(
                            "Connect Bittensor wallet",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            "Paste the coldkey that should receive SN25α.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        URTextInput(
                            value = TextFieldValue(""),
                            onValueChange = {},
                            label = "Wallet Address",
                            placeholder = "Copy and paste here"
                        )
                    }
                }
            }
        }
    }
}