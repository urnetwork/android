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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.FloatingShadowDrawn
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.ShadowKey
import com.bringyour.network.ui.theme.ShadowPenumbra
import com.bringyour.network.ui.theme.ShadowAmbient
import com.bringyour.network.ui.theme.DialogBackground
import com.bringyour.network.ui.theme.DialogOverlay
import com.bringyour.network.ui.theme.floatingEdge

/*
 * The app's dialog card, which every dialog in the app draws on: URDialog's
 * own, and the Material dialogs' (FoldSafeAlertDialog and
 * FoldSafeBasicAlertDialog, FoldSafeDialogs.kt), which keep Material's
 * window, width, layout and behaviour. The card is the dialog colour (the
 * sheet's #151515 in dark, Dim100 in light), the card's corners, and the
 * floating edge.
 */

/** A dialog card's corners. */
val DialogShape: Shape
    @Composable get() = KitShape.group

/** A dialog card's colour: the dialog overlay over the dialog background. */
val DialogColor: Color
    get() = DialogOverlay.compositeOver(DialogBackground)

/**
 * The floating edge around a dialog card of [shape]: in light the floating
 * shadow and the hairline ([floatingEdge]); in dark three platform shadows,
 * and the hairline.
 */
fun Modifier.dialogEdge(shape: Shape): Modifier = if (FloatingShadowDrawn) {
    this.floatingEdge(shape)
} else {
    this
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

@Composable
fun URDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {

    if (visible) {
        // centered, or with a fold dividing the window, on one side of it
        FoldSafeDialog(onDismissRequest = { onDismiss() }) {
            val shape = DialogShape
            // TalkBack names the dialog as it names Material's
            val paneDescription = stringResource(id = R.string.dialog_pane_title)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .dialogEdge(shape)
                    .semantics { paneTitle = paneDescription },
                shape = shape,
            ) {
                Box(
                    modifier = Modifier
                        .background(color = DialogColor)
                        .fillMaxWidth()
                        .padding(KitSpace.dialog(LocalWindowLayout.current.widthDp))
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
                        Spacer(modifier = Modifier.height(KitSpace.l))
                        Text(
                            "Paste the coldkey that should receive SN25α.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(KitSpace.l))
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