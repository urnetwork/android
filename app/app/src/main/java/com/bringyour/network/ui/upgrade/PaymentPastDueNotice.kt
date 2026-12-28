package com.bringyour.network.ui.upgrade

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.account.storage.LocalTakeout
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.theme.BlueMedium

/**
 * The payment failed notice under the plan (owner 2026-11-30, "Card check +
 * Radar"), in the account plan area, the Settings plan row and the connect
 * screen's plan card, on every flavor: inline, never a dialog or a system
 * notification. The sdk's state decides whether it shows and its words
 * (SubscriptionState.PaymentFailed, SubscriptionBalanceViewModel.paymentFailed):
 * a free trial's first charge that did not go through, or a renewal. Its
 * actions, where the flavor offers them:
 * - Retry payment opens the failing invoice's page in the browser
 *   (rememberRetryPaymentAction), while the server gave one;
 * - Update payment method opens ur.io's Manage Subscription signed in
 *   (rememberUpdatePaymentAction, PastDueRenewal);
 * - Pay with crypto opens Get Pro on a coin, for the yearly plan
 *   (rememberPayWithCryptoAction), while the sdk offers it.
 * Retry payment leads while there is a page; without one, Update payment
 * method does. On Play no action pays. Take everything out is offered where
 * the app has a Sidecar. Laid out as the crypto renewal notice is
 * (CryptoTermNotice).
 */
@Composable
fun PaymentPastDueNotice(
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    // Get Pro, where Pay with crypto chooses a coin
    openUpgrade: () -> Unit,
) {
    val notice by subscriptionBalanceViewModel.paymentFailed.collectAsState()
    val current = notice ?: return
    val retryPayment = rememberRetryPaymentAction()
    val updatePayment = rememberUpdatePaymentAction(subscriptionBalanceViewModel)
    val payWithCrypto = rememberPayWithCryptoAction(subscriptionBalanceViewModel, openUpgrade)
    val isOpeningUpdatePayment by subscriptionBalanceViewModel.isOpeningUpdatePayment.collectAsState()

    val retry: (() -> Unit)? = if (retryPayment != null && current.retryUrl.isNotEmpty()) {
        { retryPayment(current.retryUrl) }
    } else {
        null
    }
    val crypto = payWithCrypto?.takeIf { current.cryptoOffered }
    // no payment: what the person has can be taken out whatever becomes of the plan
    val takeOut = LocalTakeout.current

    Spacer(modifier = Modifier.height(8.dp))
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(id = SubscriptionStateText.paymentFailedMessage(current.messageKey)),
            style = MaterialTheme.typography.bodyMedium
        )
        if (retry != null || updatePayment != null || crypto != null || takeOut != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (retry != null) {
                    NoticeAction(labelId = R.string.payment_failed_retry, leads = true, onClick = retry)
                }
                if (updatePayment != null) {
                    NoticeAction(
                        labelId = R.string.payment_past_due_update_payment,
                        leads = retry == null,
                        // one code at a time
                        enabled = !isOpeningUpdatePayment,
                        onClick = updatePayment,
                    )
                }
                if (crypto != null) {
                    NoticeAction(labelId = R.string.payment_failed_pay_with_crypto, leads = false, onClick = crypto)
                }
                if (takeOut != null) NoticeAction(labelId = R.string.takeout_title, leads = false, onClick = takeOut)
            }
        }
    }
}

/**
 * One of a plan notice's actions (this one's, and OtherPlanNotice's), a link as
 * the notices' actions are; the one that leads in bold.
 */
@Composable
internal fun NoticeAction(
    @StringRes labelId: Int,
    leads: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    URTextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(0.dp)
    ) {
        Text(
            stringResource(id = labelId),
            color = BlueMedium,
            fontWeight = if (leads) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
