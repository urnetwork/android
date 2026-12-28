package com.bringyour.network

import android.content.Context
import android.util.Log
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryPurchasesAsync

/**
 * "Restore purchases" (settings/RestorePurchasesRow.kt): the one report the user
 * starts.
 *
 * Every other reconcile stays quiet about a purchase the server once answered
 * terminally (PurchaseReporter.actionFor). An answer can change, so this one asks
 * again about every subscription Play has for the signed-in Google account,
 * whatever was answered before. Each report is idempotent server side.
 */
internal object PurchaseRestorer {

    suspend fun restore(context: Context): PurchaseReportPolicy.RestoreOutcome {
        val client = purchaseReadingBillingClient(context)
        try {
            if (!client.connect()) {
                Log.i(TAG, "PurchaseRestorer: billing connection failed")
                return PurchaseReportPolicy.RestoreOutcome.Failed
            }

            val queryResult = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder()
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build()
            )
            if (queryResult.billingResult.responseCode != BillingResponseCode.OK) {
                Log.i(
                    TAG,
                    "PurchaseRestorer: queryPurchasesAsync error " +
                            "${queryResult.billingResult.responseCode} ${queryResult.billingResult.debugMessage}"
                )
                return PurchaseReportPolicy.RestoreOutcome.Failed
            }

            val purchased = queryResult.purchasesList.filter {
                it.purchaseState == Purchase.PurchaseState.PURCHASED
            }
            val hasPending = queryResult.purchasesList.any {
                it.purchaseState == Purchase.PurchaseState.PENDING
            }

            // the proofs first, then the daily worker: from here on process death
            // loses nothing
            purchased.forEach { PurchaseReporter.persist(context, it) }
            if (purchased.isNotEmpty() || hasPending) {
                PendingPurchaseReconcileWorker.markPendingSeen(context)
            }

            val api = (context.applicationContext as? MainApplication)?.api
            val outcomes = purchased.map {
                PurchaseReporter.reportAndAcknowledge(context, api, client, it).outcome
            }

            // a proof is dropped only once its purchase is answered and acknowledged
            if (!hasPending && !PurchaseReporter.hasEntries(context)) {
                PendingPurchaseReconcileWorker.markSettled(context)
            }

            return PurchaseReportPolicy.restoreOutcomeOf(outcomes, hasPending)
        } finally {
            client.endConnection()
        }
    }
}
