package com.bringyour.network.ui.wallet

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URDialog
import com.bringyour.network.ui.kit.KitSpace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.bringyour.network.ui.theme.TextPrimary

/*
 * The payout key outside Earnings (apple/BTEASY.md, Edge cases): a sign out
 * or an account deletion while the network's key isn't saved warns first,
 * with Back up first, which opens Earnings with the Key screen, as the key's
 * one notification does. The key survives sign out and comes back for the
 * same person on the same network. Deletion requires matching committed
 * network evidence and the exact reviewed local item.
 */

const val ACCOUNT_LOGOUT_BACK_UP_FIRST_TAG = "acceptance.account.logout.backUpFirst"
const val ACCOUNT_LOGOUT_KEY_WARNING_TAG = "acceptance.account.logout.keyWarning"

/**
 * A request for Earnings with the Key screen open: Back up first, or the
 * reminder's notification (QuickConnectActivity.ROUTE_EARNINGS_KEY). The nav
 * host goes to Earnings once per request, and Earnings opens the Key screen
 * once its flow is ready. Held for the process, like the consent's returns.
 */
internal class PayoutKeyScreenRequest(val owner: PayoutKeyOwner)

internal object BittensorKeyScreenRequests {
    private val reminder = MutableStateFlow<PayoutKeyOwner?>(null)
    private val _navigation = MutableStateFlow<PayoutKeyScreenRequest?>(null)
    val navigation: StateFlow<PayoutKeyScreenRequest?> = _navigation.asStateFlow()

    private val _screen = MutableStateFlow<PayoutKeyScreenRequest?>(null)
    val screen: StateFlow<PayoutKeyScreenRequest?> = _screen.asStateFlow()

    fun prepareReminder(active: PayoutKeyOwner?, expected: String?): Boolean {
        val owner = active?.takeIf { it.storageId == expected && it.current() }
        reminder.value = owner
        return owner != null
    }

    fun openReminder() {
        val pending = reminder.value ?: return
        if (reminder.compareAndSet(pending, null)) request(pending)
    }

    fun request(owner: PayoutKeyOwner?) {
        if (owner == null || !owner.current()) return
        _screen.value = null
        _navigation.value = PayoutKeyScreenRequest(owner)
    }

    fun consumeNavigation(request: PayoutKeyScreenRequest?): Boolean {
        if (request == null || !_navigation.compareAndSet(request, null) || !request.owner.current()) return false
        _screen.value = request
        return true
    }

    fun take(request: PayoutKeyScreenRequest?): Boolean =
        request != null && _screen.compareAndSet(request, null) && request.owner.current()

    fun clear() {
        reminder.value = null
        _navigation.value = null
        _screen.value = null
    }
}

/** The signed-in network's payout key, as the sign out and account deletion confirmations ask about it. */
object BittensorKeySignOut {

    /** The signed-in network's id, "" when signed out. */
    fun networkId(context: Context): String =
        (context.applicationContext as? MainApplication)?.deviceManager?.jwtFlow?.value?.networkId?.toString().orEmpty()

    /** The network has a key on this device whose phrase is not known to be saved: the sdk says. */
    fun needsBackup(context: Context, networkId: String = networkId(context)): Boolean {
        val owner = PayoutKeyOwner.active(context, networkId) ?: return false
        return AndroidBittensorLocalKeyStore.shared(context).needsBackup(owner.storageId) && owner.current()
    }

    /**
     * After an account deletion: the key and its notes go with the network,
     * and its reminder with them. False if the key could not be shown gone.
     */
    internal fun forgetNetwork(context: Context, review: PayoutKeyDeletion): Boolean {
        val removed = AndroidBittensorLocalKeyStore.shared(context).forgetNetwork(review)
        if (removed) BittensorKeyReminderNotice.withdraw(context)
        return removed
    }

    internal fun reviewDeletion(context: Context, networkId: String): PayoutKeyDeletion? {
        val owner = PayoutKeyOwner.active(context, networkId) ?: return null
        return AndroidBittensorLocalKeyStore.shared(context).reviewDeletion(owner)
    }

    /**
     * After an account or Team deletion: the key of the network's Top 200
     * spot, whose own reminder goes at the sign out that follows. False if it
     * could not be shown gone.
     */
    internal fun forgetSpot(context: Context, networkId: String): Boolean =
        AndroidSnFleetClaimStore.shared(context).forgetNetwork(networkId)
}

/**
 * The sign out's confirmation while the key isn't saved (the mocks' 3f): Back
 * up first opens the Key screen instead of signing out.
 */
@Composable
fun BittensorKeySignOutDialog(
    onBackUpFirst: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit,
) {
    URDialog(
        visible = true,
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(id = R.string.bittensor_key_sign_out_title_2),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                stringResource(id = R.string.bittensor_key_sign_out_message_2),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(KitSpace.l))
            URButton(
                onClick = onBackUpFirst,
                modifier = Modifier.testTag(ACCOUNT_LOGOUT_BACK_UP_FIRST_TAG),
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.bittensor_key_back_up_first), style = buttonTextStyle)
            }
            Spacer(modifier = Modifier.height(KitSpace.s))
            URButton(
                onClick = onSignOut,
                style = ButtonStyle.WARNING,
                modifier = Modifier.testTag(ACCOUNT_LOGOUT_KEY_WARNING_TAG),
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.sign_out), style = buttonTextStyle)
            }
            Spacer(modifier = Modifier.height(KitSpace.s))
            URButton(
                onClick = onDismiss,
                style = ButtonStyle.SECONDARY,
                modifier = Modifier.fillMaxWidth(),
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.cancel), style = buttonTextStyle)
            }
        }
    }
}
