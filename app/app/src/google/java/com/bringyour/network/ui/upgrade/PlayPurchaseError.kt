package com.bringyour.network.ui.upgrade

import androidx.annotation.StringRes
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.bringyour.network.R

/**
 * The line a failed Play purchase shows, for Play's response code (null when
 * the billing client was gone): translated, saying whether money moved and what
 * to do next. The code and Play's own words, which are for developers, go to
 * the log. Never for a purchase Play took the money for: that one is paid and
 * still being confirmed (PlanViewModel.purchaseReportDeferredSequence).
 *
 * [sheetOpened]: Play's purchase sheet had opened for this purchase. Before
 * that nothing can have been charged. After it, a code that says the purchase
 * was refused charged nothing either (BILLING_UNAVAILABLE is then a payment
 * method Play couldn't charge, not a country it doesn't sell in); no answer, a
 * fault at Play, or a code this app doesn't know leaves the charge unknown.
 */
@StringRes
fun playPurchaseErrorLine(responseCode: Int?, sheetOpened: Boolean): Int = when (responseCode) {
    BillingResponseCode.ITEM_UNAVAILABLE -> R.string.site_payment_error_plan_unavailable
    BillingResponseCode.BILLING_UNAVAILABLE ->
        if (sheetOpened) CheckoutRefusal.notChargedLine else R.string.store_paywall_unavailable
    BillingResponseCode.DEVELOPER_ERROR,
    BillingResponseCode.FEATURE_NOT_SUPPORTED,
    BillingResponseCode.ITEM_ALREADY_OWNED,
    BillingResponseCode.ITEM_NOT_OWNED -> CheckoutRefusal.notChargedLine
    else -> if (sheetOpened) CheckoutRefusal.outcomeUnknownLine else CheckoutRefusal.notChargedLine
}
