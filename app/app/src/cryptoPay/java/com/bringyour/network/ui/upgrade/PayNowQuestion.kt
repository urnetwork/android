package com.bringyour.network.ui.upgrade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel

/**
 * [purchaser], whose [PlanPurchaser.payNow] asks first once the server refused to start
 * the account's free trial (owner 2026-12-29): the button "Skip the trial and pay now"
 * stays, and says what is charged today before anything is paid. Whether to ask is the
 * sdk's rule (Api.stripePayNowQuestion), which keeps the refused trial whichever screen
 * started it. "Wait for the free trial", back and a tap beside the dialog buy nothing.
 *
 * A yes counts for one start, and for the price and the offer it named: with others by
 * then it is asked anew, and with nothing to ask any more (another account, or a trial
 * that started since) nothing is bought.
 */
@Composable
fun rememberPurchaserThatAsks(
    planViewModel: PlanViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    purchaser: PlanPurchaser,
): PlanPurchaser {
    // the year's price as the plan screens show it now
    val priceTier by subscriptionBalanceViewModel.priceTier.collectAsState()
    val onboardingOffer by subscriptionBalanceViewModel.onboardingOffer.collectAsState()
    val shown = rememberPlanPresentation(planViewModel, priceTier, onboardingOffer)
    var asked by remember { mutableStateOf<PayNowQuestion?>(null) }
    asked?.let { question ->
        PayNowDialog(
            question = question,
            onPay = {
                val now = payNowQuestion(planViewModel, shown)
                val agreed = now != null && question.yesCountsFor(now)
                asked = if (agreed) null else now
                if (agreed) purchaser.payNow(shown)
            },
            onWait = { asked = null },
        )
    }
    return remember(planViewModel, purchaser) {
        PlanPurchaser(
            store = purchaser.store,
            payNow = { presentation ->
                val question = payNowQuestion(planViewModel, presentation)
                asked = question
                if (question == null) purchaser.payNow(presentation)
            },
            purchase = purchaser.purchase,
        )
    }
}

/** What to ask before the year is paid at the prices of [presentation]; null to pay at once. */
private fun payNowQuestion(planViewModel: PlanViewModel, presentation: PlanPresentation): PayNowQuestion? =
    planViewModel.api?.stripePayNowQuestion(
        presentation.firstChargeAmount(PlanType.YEARLY),
        presentation.yearlyAmount,
    )?.let { PayNowQuestion(presentation, it.firstYear, it.retryTimeUnixMillis) }

/** The question for the prices of [presentation]; [retryAtMillis] is 0 when the server didn't say when. */
private class PayNowQuestion(
    val presentation: PlanPresentation,
    val firstYear: Boolean,
    val retryAtMillis: Long,
) {
    fun yesCountsFor(now: PayNowQuestion): Boolean =
        presentation.firstChargeAmount(PlanType.YEARLY) == now.presentation.firstChargeAmount(PlanType.YEARLY) &&
            presentation.yearlyAmount == now.presentation.yearlyAmount && firstYear == now.firstYear
}

@Composable
private fun PayNowDialog(question: PayNowQuestion, onPay: () -> Unit, onWait: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val price = question.presentation.offer?.firstYearPrice ?: question.presentation.yearlyPrice
    val laterPrice = question.presentation.offer?.regularYearPrice ?: question.presentation.yearlyPrice
    FoldSafeAlertDialog(
        onDismissRequest = onWait,
        title = { Text(stringResource(id = R.string.trial_refused_pay_title, price)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
                if (question.retryAtMillis != 0L) {
                    Text(stringResource(id = R.string.trial_refused_pay_time, CheckoutRefusal.retryTime(question.retryAtMillis, locale)))
                }
                Text(
                    if (question.firstYear) stringResource(id = R.string.trial_refused_pay_charge_offer, price, laterPrice)
                    else stringResource(id = R.string.trial_refused_pay_charge, price)
                )
            }
        },
        confirmButton = {
            URTextButton(onClick = onPay) {
                Text(stringResource(id = R.string.trial_refused_pay_now, price))
            }
        },
        dismissButton = {
            URTextButton(onClick = onWait) {
                Text(stringResource(id = R.string.trial_refused_wait))
            }
        },
    )
}
