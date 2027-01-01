package com.bringyour.network.ui.burner

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import com.bringyour.network.R
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.LocalPendingApprovals
import com.bringyour.network.ui.kit.rememberKitFormText
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk

// what the shipped field leaves free under its line, for a line of its own
private val FIELD_FOOT = KitSpace.xl

/** What a form that makes an address asks for. */
internal interface AddressActions {
    fun edit(text: String) = Unit
    fun checkAgain() = Unit
    fun create() = Unit
}

/**
 * The name before the @ with the network's domain after it, what is known of
 * it, and what the last try to make it came to. An address runs left to right
 * in every language.
 */
@Composable
internal fun AddressField(form: AddressForm, actions: AddressActions, modifier: Modifier = Modifier) {
    // what the person types stays theirs, until another form follows this one
    val words = rememberKitFormText(form.text)
    // the form's own text, a suggestion or none after it was used
    LaunchedEffect(form.fillNumber) { words.fill(form.text) }
    val label = stringResource(R.string.burner_address_label)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        // the check stands in the room the shipped field leaves free under its line
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s - FIELD_FOOT)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                    Column(Modifier.weight(1f)) {
                        URTextInput(
                            value = words.field,
                            onValueChange = { next ->
                                val name = Sdk.sidecarMailNameOf(next.text)
                                words.type(if (name == next.text) next else TextFieldValue(name, TextRange(name.length)), actions::edit)
                            },
                            onDone = { if (form.canCreate) actions.create() },
                            placeholder = stringResource(R.string.burner_name_hint),
                            label = label,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Done,
                            ),
                            isValidating = form.check == Sdk.SidecarAddressCheckChecking,
                            enabled = !form.creating,
                            modifier = Modifier.semantics { contentDescription = label },
                        )
                    }
                    Text(
                        form.suffix,
                        style = KitType.body,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).padding(bottom = FIELD_FOOT + KitSpace.s),
                    )
                }
            }
            AddressCheckLine(form, actions)
        }
        addressResult(form)?.let { (line, tone) ->
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(line, style = KitType.detail, color = tone.text)
                if (form.result == Sdk.SidecarAddressResultWaiting) {
                    // the approval makes no address by itself
                    Text(stringResource(R.string.burner_waiting_address_line), style = KitType.detail, color = TextMuted)
                }
            }
            if (form.result == Sdk.SidecarAddressResultWaiting) ToApprovals()
        }
    }
}

/** Under words that something waits for approval: the page where this device decides it, or says which one does. */
@Composable
internal fun ToApprovals() {
    val open = LocalPendingApprovals.current ?: return
    KitButton(KitAction(stringResource(R.string.settings_pending_approvals), onClick = open), KitWeight.Text)
}

// its room is always there, so the button under it stays where it is
@Composable
private fun AddressCheckLine(form: AddressForm, actions: AddressActions) {
    val words = addressCheck(form.check)
    Row(
        Modifier.fillMaxWidth().heightIn(min = KitSpace.icon).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (words != null) {
            Text(stringResource(words.first), style = KitType.detail, color = words.second.text, modifier = Modifier.weight(1f))
        }
        if (form.check == Sdk.SidecarAddressCheckFailed) {
            KitButton(KitAction(stringResource(R.string.retry), onClick = actions::checkAgain), KitWeight.Text)
        }
    }
}

/** What is known of the name typed, null for nothing. */
internal fun addressCheck(check: String): Pair<Int, KitTone>? = when (check) {
    Sdk.SidecarAddressCheckNone -> null
    Sdk.SidecarAddressCheckChecking -> R.string.burner_check_checking to KitTone.Neutral
    Sdk.SidecarAddressCheckAvailable -> R.string.available to KitTone.Good
    Sdk.SidecarAddressCheckTaken -> R.string.burner_check_taken to KitTone.Danger
    Sdk.SidecarAddressCheckReserved -> R.string.burner_check_reserved to KitTone.Danger
    Sdk.SidecarAddressCheckInvalid -> R.string.burner_check_invalid to KitTone.Danger
    Sdk.SidecarAddressCheckFailed -> R.string.burner_check_failed to KitTone.Caution
    else -> R.string.burner_check_not_available to KitTone.Danger
}

@Composable
private fun addressResult(form: AddressForm): Pair<String, KitTone>? = when (form.result) {
    Sdk.SidecarAddressResultNone -> null
    Sdk.SidecarAddressResultWaiting -> stringResource(R.string.waiting_for_approval) to KitTone.Caution
    Sdk.SidecarAddressResultOnApproval -> stringResource(R.string.burner_approval_creates) to KitTone.Caution
    Sdk.SidecarAddressResultRefused -> stringResource(addressRefusal(form.resultErrorId)) to KitTone.Danger
    else -> stringResource(R.string.burner_create_unreadable) to KitTone.Caution
}

/** Why an address was not made, by the sdk's id. */
@StringRes
internal fun addressRefusal(errorId: String): Int = when (errorId) {
    // the line under the name says that it is taken
    "MAIL_TAKEN" -> R.string.burner_create_refused
    "MAIL_INVALID" -> R.string.burner_check_invalid
    "MAIL_NO_MAILBOX" -> R.string.burner_create_no_mailbox
    "MAIL_UNAVAILABLE" -> R.string.burner_unavailable
    Sdk.SidecarMailErrorNotAllowed -> R.string.burner_create_not_allowed
    else -> R.string.burner_create_refused
}

/**
 * The person's choice for this device, off until they make it: an address that
 * waits for their approval is made as they give it, and a message goes out.
 */
@Composable
internal fun SendWhenApprovedRow(on: Boolean, onChange: (Boolean) -> Unit) {
    KitRow(
        title = stringResource(R.string.burner_send_when_approved),
        supporting = stringResource(R.string.burner_send_when_approved_address),
        end = KitEnd.Switch(on, onChange),
    )
}

/** The form's button. After an approval given elsewhere the same address is asked for again. */
@Composable
internal fun AddressCreateButton(form: AddressForm, @StringRes label: Int, actions: AddressActions) {
    KitButton(
        KitAction(
            stringResource(if (form.result == Sdk.SidecarAddressResultWaiting) R.string.retry else label),
            enabled = form.canCreate,
            onClick = actions::create,
        ),
        KitWeight.Primary,
        fill = true,
        busy = form.creating,
    )
}
