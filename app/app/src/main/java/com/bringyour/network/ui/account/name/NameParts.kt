package com.bringyour.network.ui.account.name

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import java.text.NumberFormat

/** What a field of a form holds, over a rotation and a background. */
@Composable
internal fun rememberNameField(start: String = ""): MutableState<TextFieldValue> =
    rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }

/** One field. The sdk checks it as it is typed; what is wrong is said once the person has left it. */
@Composable
internal fun NameField(
    field: MutableState<TextFieldValue>,
    label: String,
    error: String? = null,
    note: String? = null,
    // several lines for a text, one for a name
    lines: Int = 1,
    keyboard: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
) {
    var isIn by rememberSaveable { mutableStateOf(false) }
    var wasLeft by rememberSaveable { mutableStateOf(false) }
    val said = error?.takeIf { wasLeft }
    URTextInput(
        value = field.value,
        onValueChange = { field.value = it },
        label = label,
        isValid = said == null,
        supportingText = said ?: note,
        enabled = enabled,
        maxLines = lines,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            autoCorrectEnabled = 1 < lines && keyboard == KeyboardType.Text,
            capitalization = if (1 < lines && keyboard == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
        ),
        modifier = Modifier.onFocusChanged {
            if (isIn && !it.hasFocus) wasLeft = true
            isIn = it.hasFocus
        },
    )
}

/** A name that the sdk holds: the field follows it until the person types, and hands on what they type. */
@Composable
internal fun NameTyped(shown: String, label: String, error: String?, onType: (String) -> Unit) {
    var isTyped by rememberSaveable { mutableStateOf(false) }
    val field = rememberNameField(shown)
    LaunchedEffect(shown) { if (!isTyped && field.value.text != shown) field.value = TextFieldValue(shown, TextRange(shown.length)) }
    URTextInput(
        value = field.value,
        onValueChange = {
            val changed = it.text != field.value.text
            field.value = it
            if (changed) {
                isTyped = true
                onType(it.text)
            }
        },
        label = label,
        isValid = error == null,
        supportingText = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None),
    )
}

/** The box without which nothing is sent: what goes to the people who review names is not end-to-end encrypted. Its words open who reads it. */
@Composable
internal fun NameDisclosureBox(accepted: Boolean, onAccepted: (Boolean) -> Unit, enabled: Boolean = true) {
    var reading by rememberSaveable { mutableStateOf(false) }
    val words = stringResource(R.string.name_disclosure_accept)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = accepted,
            onCheckedChange = onAccepted,
            enabled = enabled,
            colors = CheckboxDefaults.colors(checkedColor = BlueMedium, uncheckedColor = TextMuted),
            modifier = Modifier.semantics { contentDescription = words },
        )
        Row(
            Modifier.weight(1f).heightIn(min = KitSpace.target).clickable(role = Role.Button) { reading = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(words, style = KitType.body, color = BlueMedium)
        }
    }
    if (reading) {
        KitSheet(
            title = stringResource(R.string.name_disclosure_title),
            onDismiss = { reading = false },
            foot = { KitButton(KitAction(stringResource(R.string.close)) { reading = false }, KitWeight.Secondary, fill = true) },
        ) { NameDisclosureWords() }
    }
}

@Composable
internal fun NameDisclosureWords() {
    KitText(stringResource(R.string.name_disclosure_summary), KitType.body, TextPrimary, Modifier.padding(top = KitSpace.s))
    listOf(
        R.string.name_disclosure_kept,
        R.string.name_disclosure_agent,
        R.string.name_disclosure_person,
        R.string.name_disclosure_other_side,
        R.string.name_disclosure_private,
        R.string.name_disclosure_law,
    ).forEach { KitNote(stringResource(it), Modifier.padding(top = KitSpace.m)) }
}

/** Opens a page that a person or the server named: one of the web, in the person's own browser, and nothing else that a link can start. */
internal fun UriHandler.openNamePage(url: String) {
    if (url.startsWith("https://") || url.startsWith("http://")) runCatching { openUri(url) }
}

/** How many characters are left, once there are few. */
internal fun nameLeftOver(left: Long): String? = if (left < FEW_LEFT) NumberFormat.getIntegerInstance().format(left) else null

private const val FEW_LEFT = 200L
