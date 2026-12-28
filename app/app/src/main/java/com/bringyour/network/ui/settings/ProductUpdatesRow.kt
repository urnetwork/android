package com.bringyour.network.ui.settings

import android.text.BidiFormatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import com.bringyour.network.R
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.ProductUpdatesView
import com.bringyour.sdk.Sdk

/*
 * The account Settings "Send me product updates" row. A network that signs in
 * with an email keeps today's plain tick: its product updates go to the login.
 * A network that signs in with a seed phrase, a wallet or as a guest has
 * nowhere to send them, so an email field sits under its tick with the line
 * that says what turning it on agrees to (owner, 2026-11-30). The tick starts
 * off, turning it on sends the address with that consent, and nothing is
 * mailed until the address confirms from the email the server sends.
 *
 * What the row shows and every rule are the sdk's (ProductUpdatesView, and the
 * account preferences controller's UpdateProductUpdates, which checks the
 * address, records the consent and reports a refusal); this file holds only
 * the controls and the words. The tick's label and the line under the field
 * are the consent's exact words (Sdk.ProductUpdatesConsentTextVersion): they
 * wrap, and are never reworded, hidden or cut short.
 */

/**
 * The row as the sdk's ProductUpdatesView has it: a copy Compose can compare,
 * which previews make without the sdk.
 */
@Immutable
data class ProductUpdatesRowState(
    // the tick
    val checked: Boolean = false,
    // the email field and its consent line show under the tick
    val showsEmail: Boolean = false,
    // the address on file, "" for none
    val email: String = "",
    // on, and the confirmation email waits for its click
    val pendingConfirmation: Boolean = false,
    // on, and the address confirmed it
    val confirmed: Boolean = false,
)

/** The fields the row shows, read once on the listener's thread. */
internal fun ProductUpdatesView.toRowState(): ProductUpdatesRowState = ProductUpdatesRowState(
    checked = checked,
    showsEmail = showsEmail,
    email = email ?: "",
    pendingConfirmation = pendingConfirmation,
    confirmed = confirmed,
)

/**
 * The line for a change's refusal (Sdk.ProductUpdatesEmailError*). Null for
 * none, and for an email login, after which the row only shows the server's
 * answer; a code this build has no words for reads as the change failing.
 *
 * The sdk's view controller re-reads the row when a change's outcome is
 * unknown (android audit AND-9): a read that shows the change is no error,
 * and one that doesn't is outcome_unknown, which says the row shows what's
 * saved rather than that the change failed. not_sent and retry_shortly
 * changed nothing.
 */
@StringRes
internal fun productUpdatesErrorTextId(errorCode: String): Int? = when (errorCode) {
    "", Sdk.ProductUpdatesEmailErrorEmailLogin -> null
    Sdk.ProductUpdatesEmailErrorEmpty -> R.string.product_updates_email_empty
    Sdk.ProductUpdatesEmailErrorInvalid -> R.string.email_change_invalid_email
    Sdk.ProductUpdatesEmailErrorRateLimited -> R.string.product_updates_email_rate_limited
    Sdk.ProductUpdatesEmailErrorOutcomeUnknown -> R.string.product_updates_email_outcome_unknown
    Sdk.ProductUpdatesEmailErrorNotSent -> R.string.api_error_sign_in_again
    Sdk.ProductUpdatesEmailErrorRetryShortly -> R.string.api_error_busy
    else -> R.string.product_updates_email_failed
}

/**
 * The row. [onCheckedChange] asks for the tick on, with the field's address,
 * or off. The switch moves only with the sdk's answer, so a refusal leaves it
 * where it was; while a change of the email row is on its way, the switch and
 * the field wait. The field is editable only while the tick is off: to change
 * the address, turn the tick off, edit it, and turn it on. [landHere] (Settings
 * opened from the one-time prompt) brings the row into view and puts the
 * cursor in its field, then runs [onLanded].
 */
@Composable
internal fun ProductUpdatesRow(
    state: ProductUpdatesRowState,
    // the last change's refusal (Sdk.ProductUpdatesEmailError*), "" for none
    errorCode: String,
    // a change is on its way to the server
    updating: Boolean,
    onCheckedChange: (checked: Boolean, email: String) -> Unit,
    // the pending address's confirmation email again; the server limits how often
    onResend: () -> Unit,
    // the typed address changed, so a refusal of the last one no longer applies
    onEmailEdited: () -> Unit = {},
    landHere: Boolean = false,
    onLanded: () -> Unit = {},
) {
    val addressValue: (String) -> TextFieldValue = { address ->
        TextFieldValue(address, TextRange(address.length))
    }
    var email by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(addressValue(state.email))
    }
    // the sdk's address and tick the field last took: an answer that changes
    // either fills the field with the address on file, and one that changes
    // neither (a refusal, a read again) keeps what was typed
    var takenEmail by rememberSaveable { mutableStateOf(state.email) }
    var takenChecked by rememberSaveable { mutableStateOf(state.checked) }
    LaunchedEffect(state.email, state.checked) {
        if (takenEmail != state.email || takenChecked != state.checked) {
            takenEmail = state.email
            takenChecked = state.checked
            email = addressValue(state.email)
        }
    }

    val rowBringIntoView = remember { BringIntoViewRequester() }
    val emailFocus = remember { FocusRequester() }
    LaunchedEffect(landHere, state.showsEmail) {
        if (landHere) {
            // once the row is laid out. The field comes with the first read of
            // the preferences, which makes the row taller: it comes into view
            // again then
            withFrameNanos { }
            rowBringIntoView.bringIntoView()
            if (state.showsEmail) {
                if (!state.checked) {
                    runCatching { emailFocus.requestFocus() }
                }
                onLanded()
            }
        }
    }

    // the address keeps its own order inside a sentence in either direction
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val bidi = remember(rtl) { BidiFormatter.getInstance(rtl) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(rowBringIntoView)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(id = R.string.send_product_updates),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                // wraps beside the switch in any language, never cut short
                modifier = Modifier
                    .weight(1f)
                    .padding(end = KitSpace.s)
            )

            URSwitch(
                checked = state.checked,
                // the plain tick answers as it always has
                enabled = !(state.showsEmail && updating),
                toggle = {
                    onCheckedChange(!state.checked, email.text)
                },
            )
        }

        if (state.showsEmail) {
            Spacer(modifier = Modifier.height(KitSpace.s))

            URTextInput(
                value = email,
                onValueChange = { next ->
                    if (next.text != email.text) {
                        onEmailEdited()
                    }
                    email = next
                },
                label = stringResource(id = R.string.site_app_email),
                placeholder = stringResource(id = R.string.your_email_com),
                // the email keyboard, from which Compose also marks the field
                // for the platform's email autofill (its content type); an
                // address is neither corrected nor capitalized
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done,
                ),
                // a refused address marks the field as well as the line below
                isValid = errorCode != Sdk.ProductUpdatesEmailErrorEmpty &&
                    errorCode != Sdk.ProductUpdatesEmailErrorInvalid,
                // while the tick is on, the address on file, read-only
                enabled = !state.checked && !updating,
                modifier = Modifier.focusRequester(emailFocus),
            )

            Text(
                stringResource(id = R.string.product_updates_email_consent),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )

            if (state.pendingConfirmation) {
                Spacer(modifier = Modifier.height(KitSpace.s))
                Text(
                    stringResource(id = R.string.product_updates_email_pending, bidi.unicodeWrap(state.email)),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                URTextButton(
                    onClick = onResend,
                    enabled = !updating,
                ) {
                    Text(
                        stringResource(id = R.string.product_updates_email_resend),
                        color = if (updating) TextMuted else BlueMedium
                    )
                }
            } else if (state.confirmed) {
                Spacer(modifier = Modifier.height(KitSpace.s))
                Text(
                    stringResource(id = R.string.product_updates_email_confirmed, bidi.unicodeWrap(state.email)),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            productUpdatesErrorTextId(errorCode)?.let { textId ->
                Spacer(modifier = Modifier.height(KitSpace.s))
                URInlineErrorText(
                    stringResource(id = textId),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}

@Preview
@Composable
private fun ProductUpdatesRowEmailOffPreview() {
    URNetworkTheme {
        Column(modifier = Modifier.background(PageBackground).padding(KitSpace.l)) {
            ProductUpdatesRow(
                state = ProductUpdatesRowState(showsEmail = true),
                errorCode = Sdk.ProductUpdatesEmailErrorInvalid,
                updating = false,
                onCheckedChange = { _, _ -> },
                onResend = {},
            )
        }
    }
}

@Preview
@Composable
private fun ProductUpdatesRowEmailPendingPreview() {
    URNetworkTheme {
        Column(modifier = Modifier.background(PageBackground).padding(KitSpace.l)) {
            ProductUpdatesRow(
                state = ProductUpdatesRowState(
                    checked = true,
                    showsEmail = true,
                    email = "reader@example.com",
                    pendingConfirmation = true,
                ),
                errorCode = Sdk.ProductUpdatesEmailErrorRateLimited,
                updating = false,
                onCheckedChange = { _, _ -> },
                onResend = {},
            )
        }
    }
}

@Preview
@Composable
private fun ProductUpdatesRowEmailConfirmedPreview() {
    URNetworkTheme {
        Column(modifier = Modifier.background(PageBackground).padding(KitSpace.l)) {
            ProductUpdatesRow(
                state = ProductUpdatesRowState(
                    checked = true,
                    showsEmail = true,
                    email = "reader@example.com",
                    confirmed = true,
                ),
                errorCode = "",
                updating = false,
                onCheckedChange = { _, _ -> },
                onResend = {},
            )
        }
    }
}

@Preview
@Composable
private fun ProductUpdatesRowPlainPreview() {
    URNetworkTheme {
        Column(modifier = Modifier.background(PageBackground).padding(KitSpace.l)) {
            ProductUpdatesRow(
                state = ProductUpdatesRowState(checked = true),
                errorCode = "",
                updating = false,
                onCheckedChange = { _, _ -> },
                onResend = {},
            )
        }
    }
}
