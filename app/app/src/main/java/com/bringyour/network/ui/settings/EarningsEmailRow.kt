package com.bringyour.network.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.bringyour.network.R
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.EarningsEmailView
import com.bringyour.sdk.Sdk

/*
 * The account Settings "Send me earnings emails" row, under the product
 * updates row (owner, 2026-12-09: "Keep it, add a toggle (Recommended)").
 * After each epoch a network earned in, the server emails its points, share
 * and rank to the email login. The email's one-click unsubscribe link turns
 * it off, and before this row only support could turn it back on.
 *
 * What the row shows and every rule are the sdk's (EarningsEmailView, and the
 * account preferences controller's UpdateEarningsEmail): the row is drawn
 * only for a network with an email login once the server answered, the
 * switch moves only with the server's answer and waits while a change is on
 * its way, and a change that did not take reports why. This file holds only
 * the controls and the words.
 */

/**
 * The row as the sdk's EarningsEmailView has it: a copy Compose can compare,
 * which previews make without the sdk.
 */
@Immutable
data class EarningsEmailRowState(
    // draw the row
    val shown: Boolean = false,
    // the switch
    val checked: Boolean = false,
    // a change is on its way to the server; the switch waits
    val updating: Boolean = false,
)

/** The fields the row shows, read once on the listener's thread. */
internal fun EarningsEmailView.toRowState(): EarningsEmailRowState = EarningsEmailRowState(
    shown = shown,
    checked = checked,
    updating = updating,
)

/**
 * The line for a change that did not take (Sdk.EarningsEmailError*). Null for
 * none, and for no email login, after which the row is no longer drawn.
 */
@StringRes
internal fun earningsEmailErrorTextId(errorCode: String): Int? = when (errorCode) {
    "", Sdk.EarningsEmailErrorNoEmailLogin -> null
    // Sdk.EarningsEmailErrorFailed, and a code this build has no words for,
    // as the product-updates row reads one
    else -> R.string.product_updates_email_failed
}

/**
 * The row, drawn only while the sdk shows it. [onCheckedChange] asks for the
 * switch's other side. The switch shows only the sdk's view: it moves with
 * the server's answer, stays where it was when a change fails, and waits
 * while a change is on its way.
 */
@Composable
internal fun EarningsEmailRow(
    state: EarningsEmailRowState,
    // the last change's error (Sdk.EarningsEmailError*), "" for none
    errorCode: String,
    onCheckedChange: (checked: Boolean) -> Unit,
) {
    if (!state.shown) {
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
    ) {
        // under the product updates switch, spaced as the reminder switches
        // are; the switches' 48 dp touch targets fill the rest
        Spacer(modifier = Modifier.height(KitSpace.s))

        Row(
            modifier = Modifier
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(id = R.string.earnings_emails_setting),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                // wraps beside the switch in any language, never cut short
                modifier = Modifier
                    .weight(1f)
                    .padding(end = KitSpace.s)
            )

            URSwitch(
                checked = state.checked,
                enabled = !state.updating,
                toggle = {
                    onCheckedChange(!state.checked)
                },
            )
        }

        earningsEmailErrorTextId(errorCode)?.let { textId ->
            URInlineErrorText(
                stringResource(id = textId),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

@Preview
@Composable
private fun EarningsEmailRowUnderProductUpdatesPreview() {
    URNetworkTheme {
        Column(modifier = Modifier.background(PageBackground).padding(KitSpace.l)) {
            // an email login: the plain tick, with the earnings email under it
            ProductUpdatesRow(
                state = ProductUpdatesRowState(checked = true),
                errorCode = "",
                updating = false,
                onCheckedChange = { _, _ -> },
                onResend = {},
            )
            EarningsEmailRow(
                state = EarningsEmailRowState(shown = true, checked = true),
                errorCode = "",
                onCheckedChange = {},
            )
        }
    }
}

@Preview
@Composable
private fun EarningsEmailRowFailedPreview() {
    URNetworkTheme {
        Column(modifier = Modifier.background(PageBackground).padding(KitSpace.l)) {
            EarningsEmailRow(
                state = EarningsEmailRowState(shown = true),
                errorCode = Sdk.EarningsEmailErrorFailed,
                onCheckedChange = {},
            )
        }
    }
}

@Preview
@Composable
private fun EarningsEmailRowUpdatingPreview() {
    URNetworkTheme {
        Column(modifier = Modifier.background(PageBackground).padding(KitSpace.l)) {
            EarningsEmailRow(
                state = EarningsEmailRowState(shown = true, updating = true),
                errorCode = "",
                onCheckedChange = {},
            )
        }
    }
}
