package com.bringyour.network.ui.upgrade

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.theme.TextMuted

/**
 * The other-plan notice (owner, 2026-12-22), wherever the payment failed notice
 * shows (PaymentPastDueNotice) and laid out as it is, on every flavor: a crypto
 * or card payment was credited beside another plan. The sdk's state decides whether it
 * shows, its words and its page (SubscriptionState.OtherPlan,
 * SubscriptionBalanceViewModel.otherPlan):
 * - we turned the other plan's renewal off: the words, which the user can
 *   close, and the sdk keeps closed;
 * - it still renews: the words, which stay, and Cancel the other plan, which
 *   opens the page where it is canceled. ur.io's opens signed in
 *   (rememberUpdatePaymentAction). On Play the sdk names Google Play's
 *   subscriptions page alone, and any other store's plan is the text alone.
 */
@Composable
fun OtherPlanNotice(subscriptionBalanceViewModel: SubscriptionBalanceViewModel) {
    val notice by subscriptionBalanceViewModel.otherPlan.collectAsState()
    val current = notice ?: return
    // words from a newer sdk: nothing rather than the wrong sentence
    val message = SubscriptionStateText.otherPlanMessage(current.messageKey) ?: return
    val context = LocalContext.current
    // null on Play, which links to no billing outside Play Billing
    val openOnUrIo = rememberUpdatePaymentAction(subscriptionBalanceViewModel)
    val isOpeningUrIo by subscriptionBalanceViewModel.isOpeningUpdatePayment.collectAsState()

    val cancel: (() -> Unit)? = when {
        current.cancelUrl.isEmpty() -> null
        current.cancelOnUrIo -> openOnUrIo
        else -> {
            {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, current.cancelUrl.toUri()))
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(KitSpace.s))
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            // words that wrap keep the close at their first line
            verticalAlignment = Alignment.Top
        ) {
            Text(
                stringResource(id = message),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .weight(1f)
                    .testTag("acceptance.other_plan_notice")
            )
            if (current.renewalOff) {
                // small; Compose still gives it a 48 dp touch target
                IconButton(
                    onClick = { subscriptionBalanceViewModel.closeOtherPlanNotice() },
                    modifier = Modifier
                        .size(24.dp)
                        .testTag("acceptance.other_plan_close")
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(id = R.string.close),
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        if (cancel != null) {
            NoticeAction(
                labelId = R.string.other_plan_cancel,
                leads = true,
                // one code at a time
                enabled = !(current.cancelOnUrIo && isOpeningUrIo),
                onClick = cancel,
            )
        }
    }
}
