package com.bringyour.network.ui.account

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URTextButton

/**
 * A guest that has paid is asked to add a sign-in (owner, 2026-12-22: "Pay
 * first, sign-in after"): what was paid for is on this device alone, and
 * nothing could sign back in to it. It shows right after the payment and again
 * at every start until one is added (the sdk's GuestSignIn, through
 * SubscriptionBalanceViewModel.guestSignInAsked), and can be put off each time.
 */
@Composable
fun GuestPaidSignInAlert(addSignIn: () -> Unit, putOff: () -> Unit) {
    FoldSafeAlertDialog(
        onDismissRequest = putOff,
        title = { Text(stringResource(id = R.string.add_a_sign_in_method)) },
        text = { Text(stringResource(id = R.string.guest_paid_add_sign_in_body)) },
        confirmButton = {
            URTextButton(onClick = addSignIn, modifier = Modifier.testTag("acceptance.guest_paid_add_sign_in")) {
                Text(stringResource(id = R.string.add_a_sign_in_method))
            }
        },
        dismissButton = {
            URTextButton(onClick = putOff) {
                Text(stringResource(id = R.string.not_now))
            }
        },
    )
}
