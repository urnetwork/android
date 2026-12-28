package com.bringyour.network.ui.account

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URTextButton

/**
 * What a sign out asks first (owner, 2026-12-22). [asks] is true while the
 * sign out would lose what a guest paid for, as nothing signs back in to its
 * network (the sdk's SubscriptionStateTracker.AsksBeforeSignOut); [addSignIn]
 * opens what the request after the payment opens.
 */
class GuestPaidSignOut(val asks: () -> Boolean, val addSignIn: () -> Unit)

/** Provided by MainNavHost, for the account menu and the Sessions screen. */
val LocalGuestPaidSignOut = staticCompositionLocalOf { GuestPaidSignOut(asks = { false }, addSignIn = {}) }

/**
 * A sign out the user asked for: it runs at once, or waits in [pending] for
 * the question's Sign out anyway. An account that was deleted, or a session
 * another device ended, doesn't come through here.
 */
class GuestPaidSignOutGate(private val asks: () -> Boolean) {
    var pending by mutableStateOf<(() -> Unit)?>(null)
        private set

    fun signOut(signOut: () -> Unit) {
        if (asks()) pending = signOut else signOut()
    }

    /** Sign out anyway. */
    fun confirm() {
        val signOut = pending
        pending = null
        signOut?.invoke()
    }

    /** Closed any other way: the user stays signed in. */
    fun close() {
        pending = null
    }
}

@Composable
fun rememberGuestPaidSignOutGate(): GuestPaidSignOutGate {
    val guestPaid = LocalGuestPaidSignOut.current
    return remember(guestPaid) { GuestPaidSignOutGate(guestPaid.asks) }
}

/** The question of [gate], while a sign out waits for it. */
@Composable
fun GuestPaidSignOutAlert(
    gate: GuestPaidSignOutGate,
    addSignIn: () -> Unit = LocalGuestPaidSignOut.current.addSignIn,
    // the user stays signed in
    onStay: () -> Unit = {},
) {
    if (gate.pending == null) {
        return
    }
    FoldSafeAlertDialog(
        onDismissRequest = {
            gate.close()
            onStay()
        },
        title = { Text(stringResource(id = R.string.guest_paid_sign_out_title)) },
        text = { Text(stringResource(id = R.string.guest_paid_sign_out_body)) },
        confirmButton = {
            URTextButton(
                onClick = {
                    gate.close()
                    onStay()
                    addSignIn()
                },
                modifier = Modifier.testTag("acceptance.guest_paid_sign_out.add_sign_in"),
            ) {
                Text(stringResource(id = R.string.add_a_sign_in_method))
            }
        },
        dismissButton = {
            URTextButton(onClick = gate::confirm, modifier = Modifier.testTag("acceptance.guest_paid_sign_out.anyway")) {
                Text(stringResource(id = R.string.guest_paid_sign_out_anyway))
            }
        },
    )
}
