package com.bringyour.network.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.kit.KitCheckBox
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme

@Composable
fun TermsCheckbox(
    checked: Boolean,
    onCheckChanged: (Boolean) -> Unit,
    focusRequester: FocusRequester? = null,
    enabled: Boolean = true,
    // the form is on its way
    busy: Boolean = false,
    modifier: Modifier = Modifier,
    checkboxModifier: Modifier = Modifier,
) {

    val linkColor = BlueMedium
    val checkboxStr = remember(linkColor) { buildAnnotatedString {
        append("I agree to URnetwork's ")

        withLink(LinkAnnotation.Url("https://ur.io/terms")) {
            withStyle(
                style = SpanStyle(
                    color = linkColor
                )
            ) {
                append("Terms and Services")
            }
        }

        append(" and ")

        withLink(LinkAnnotation.Url("https://ur.io/privacy")) {
            withStyle(
                style = SpanStyle(
                    color = linkColor
                )
            ) {
                append("Privacy Policy")
            }
        }

    } }

    Row(
        modifier = modifier.fillMaxWidth(),
    ) {
        KitCheckBox(
            checked = checked,
            onCheckedChange = onCheckChanged,
            enabled = enabled,
            busy = busy,
            modifier = Modifier
                .size(20.dp)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .then(checkboxModifier),
        )
        Spacer(modifier = Modifier.width(KitSpace.m))

        Text(
            text = checkboxStr,
            style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted),
        )
    }

}

@Preview(showBackground = true)
@Composable
private fun TermsCheckboxCheckedPreview() {

    val focusRequester = remember { FocusRequester() }

    URNetworkTheme {
        TermsCheckbox(
            checked = true,
            onCheckChanged = {},
            focusRequester
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TermsCheckboxUncheckedPreview() {

    val focusRequester = remember { FocusRequester() }

    URNetworkTheme {
        TermsCheckbox(
            checked = false,
            onCheckChanged = {},
            focusRequester
        )
    }
}
