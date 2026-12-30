package com.bringyour.network.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme

@Composable
fun URTextInputLabel(
    text: String,
    inputIsValid: Boolean = true
) {
     Column {
         Row(
             modifier = Modifier.fillMaxWidth(),
             horizontalArrangement = Arrangement.Start
         ) {
             Text(
                 text,
                 style = KitType.caption.copy(color = if (inputIsValid) TextMuted else TextDanger)
             )
         }
         Spacer(modifier = Modifier.height(KitSpace.s))
     }
}

@Preview
@Composable
private fun TextInputLabelPreview() {
    URNetworkTheme {
        URTextInputLabel(text = "Enter your email or phone")
    }
}
