package com.bringyour.network.ui.bot.balance

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import com.bringyour.network.R

/*
 * The plan sheet's payment by coin on the play flavor, which sells through Play Billing only: none. The other flavors
 * define these in src/cryptoPay. The sdk offers no coin to a build whose store is Google Play, so none is ever asked for.
 */

@StringRes
internal val PLAN_QUOTE_WORDS = R.string.retry

/** One way to pay, so nothing to choose. */
@Composable
internal fun PlanPayMethods(@Suppress("UNUSED_PARAMETER") credits: PlanCredits, @Suppress("UNUSED_PARAMETER") actions: PlanSheetActions) {
}

/** No coin's invoice to show. */
@Composable
internal fun PlanInvoiceBody(@Suppress("UNUSED_PARAMETER") invoice: PlanInvoice, @Suppress("UNUSED_PARAMETER") actions: PlanSheetActions) {
}
