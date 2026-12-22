package com.bringyour.network.ui.upgrade

import androidx.annotation.StringRes
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.bringyour.network.R

/**
 * The line a failed Play purchase shows, for Play's response code (null when
 * the billing client was gone): translated, saying what to do next. The code
 * and Play's own words, which are for developers, go to the log. Never for a
 * purchase Play took the money for: that one is paid and still being confirmed
 * (PlanViewModel.purchaseReportDeferredSequence).
 */
@StringRes
fun playPurchaseErrorLine(responseCode: Int?): Int = when (responseCode) {
    null,
    BillingResponseCode.SERVICE_DISCONNECTED,
    BillingResponseCode.SERVICE_UNAVAILABLE,
    BillingResponseCode.NETWORK_ERROR -> R.string.site_payment_error_network
    BillingResponseCode.ITEM_UNAVAILABLE -> R.string.site_payment_error_plan_unavailable
    BillingResponseCode.BILLING_UNAVAILABLE -> R.string.store_paywall_unavailable
    else -> R.string.payment_not_completed
}
