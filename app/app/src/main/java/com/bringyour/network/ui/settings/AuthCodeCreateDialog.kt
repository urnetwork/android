package com.bringyour.network.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.FaintMark

@Composable
fun AuthCodeCreateDialog(
    onDismissRequest: () -> Unit,
    copyAuthCode: () -> Unit,
    authCode: String?,
    // the line when no code came, in place of the spinner; null while one may
    errorText: String? = null,
) {

    FoldSafeAlertDialog(
        icon = {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null)
        },
        title = {
            Text(text = stringResource(id = R.string.auth_code_created))
        },
        text = {

            if (authCode != null) {
                Text(
                    text = authCode,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(
                            FaintMark,
                            shape = KitShape.group
                        )
                        .padding(horizontal = KitSpace.s)
                )
            } else if (errorText != null) {
                Text(text = errorText)
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.width(16.dp)
                )

            }
        },
        onDismissRequest = {
            onDismissRequest()
        },
        confirmButton = {
            URTextButton(
                onClick = {
                    copyAuthCode()
                },
                enabled = (authCode != null)
            ) {
                Text(stringResource(id = R.string.copy_auth_code))
            }
        },
        dismissButton = {
            URTextButton(
                onClick = {
                    onDismissRequest()
                }
            ) {
                Text(stringResource(id = R.string.dismiss))
            }
        }
    )

}