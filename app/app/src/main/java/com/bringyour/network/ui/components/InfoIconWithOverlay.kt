package com.bringyour.network.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.bringyour.network.R
import com.bringyour.network.ui.theme.BlueDark
import com.bringyour.network.ui.theme.BlueLight
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.TextPrimary

/**
 * An info icon that opens a popup explaining something. The 16 dp glyph sits
 * in a standard 48 dp icon button (Touch_Targets): Compose would grow a
 * 16 dp button's touch area to 48 dp anyway, but a neighbor's could cut into
 * it, so the button keeps the room in the layout, and its own margin around
 * the glyph is the space between it and its label.
 */
@Composable
fun InfoIconWithOverlay(
    // what the popup explains; a generic "Learn more" when the caller does not say
    contentDescription: String = stringResource(id = R.string.learn_more),
    content: @Composable () -> Unit
) {

    var showOverlay by rememberSaveable { mutableStateOf(false) }

    Box() {
        IconButton(
            onClick = {
                showOverlay = true
            },
        ) {
            Icon(
                painter = painterResource(R.drawable.icon_info),
                contentDescription = contentDescription,
                tint = TextMuted,
                modifier = Modifier.size(16.dp),
            )

            if (showOverlay) {
                InfoPopup(
                    onDismiss = {
                        showOverlay = false
                    }
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
fun InfoPopup(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Popup(
            onDismissRequest = onDismiss,
            alignment = Alignment.TopStart,
            offset = with(density) { IntOffset(0, 96.dp.roundToPx()) },
            properties = PopupProperties(
                focusable = true
            )
        ) {
            Box(
                modifier = Modifier
                    .background(BlueDark, shape = RoundedCornerShape(12.dp))
                    .padding(16.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            // Prevent closing when tapping inside the overlay
                        })
                    }
                    .width(192.dp)
            ) {
                content()
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun InfoIconWithOverlayPreview() {
    URNetworkTheme {
        InfoIconWithOverlay() {
            Text("This is some information.")
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun InfoPopupPreview() {
    URNetworkTheme {
        Scaffold { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                InfoPopup(
                    onDismiss = {}
                ) {
                    Column() {
                        Row {
                            Text(
                                stringResource(id = R.string.unlock_supporter_tooltip),
                                style = MaterialTheme.typography.bodySmall,
                                color = BlueLight
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                // the Pro naming every plan surface uses (store key get_pro);
                                // this was a literal "Become a supporter"
                                stringResource(id = R.string.get_pro),
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight(700),
                                    color = BlueLight,
                                )
                            )
                            Icon(imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
