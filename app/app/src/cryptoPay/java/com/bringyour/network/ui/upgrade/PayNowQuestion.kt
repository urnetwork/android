package com.bringyour.network.ui.upgrade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel

/**
 * [purchaser], whose [PlanPurchaser.payNow] asks first once the server refused to start
 * the account's free trial (owner 2026-12-29): the button "Skip the trial and pay now"
 * stays, and says what is charged today before anything is paid. Whether to ask is the
 * sdk's rule (Api.stripePayNowQuestion), which keeps the refused trial whichever screen
 * started it. "Wait for the free trial", back and a tap beside the dialog buy nothing.
 */
@Composable
fun rememberPurchaserThatAsks(planViewModel: PlanViewModel, purchaser: PlanPurchaser): PlanPurchaser {
    var asked by remember { mutableStateOf<PayNowQuestion?>(null) }
    asked?.let { question ->
        PayNowDialog(
            question = question,
            onPay = {
                asked = null
                purchaser.payNow(question.presentation)
            },
            onWait = { asked = null },
        )
    }
    return remember(planViewModel, purchaser) {
        PlanPurchaser(
            store = purchaser.store,
            payNow = { presentation ->
                val question = planViewModel.api?.stripePayNowQuestion(
                    presentation.firstChargeAmount(PlanType.YEARLY),
                    presentation.yearlyAmount,
                )
                if (question == null) {
                    purchaser.payNow(presentation)
                } else {
                    asked = PayNowQuestion(presentation, question.firstYear, question.retryTimeUnixMillis)
                }
            },
            purchase = purchaser.purchase,
        )
    }
}

/** The question for the prices of [presentation]; [retryAtMillis] is 0 when the server didn't say when. */
private class PayNowQuestion(
    val presentation: PlanPresentation,
    val firstYear: Boolean,
    val retryAtMillis: Long,
)

@Composable
private fun PayNowDialog(question: PayNowQuestion, onPay: () -> Unit, onWait: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val price = question.presentation.offer?.firstYearPrice ?: question.presentation.yearlyPrice
    val laterPrice = question.presentation.offer?.regularYearPrice ?: question.presentation.yearlyPrice
    FoldSafeAlertDialog(
        onDismissRequest = onWait,
        title = { Text(stringResource(id = R.string.trial_refused_pay_title, price)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            TextButton(onClick = onPay) {
                Text(stringResource(id = R.string.trial_refused_pay_now, price))
            }
        },
        dismissButton = {
            TextButton(onClick = onWait) {
                Text(stringResource(id = R.string.trial_refused_wait))
            }
        },
    )
}
