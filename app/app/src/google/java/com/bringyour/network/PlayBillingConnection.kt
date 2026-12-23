package com.bringyour.network

import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * A billing client that only reads and acknowledges the purchases Play already has
 * (PendingPurchaseReconcileWorker, PurchaseRestorer). It sells nothing, so it never
 * replaces the client a purchase runs on (PlanViewModel). The caller ends it.
 */
internal fun purchaseReadingBillingClient(context: Context): BillingClient =
    BillingClient.newBuilder(context)
        // required by the builder; a caller queries the purchases itself
        .setListener { _, _ -> }
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .enablePrepaidPlans()
                .build()
        )
        .build()

/** Connects the client: whether Play can bill now. */
internal suspend fun BillingClient.connect(): Boolean =
    suspendCancellableCoroutine { continuation ->
        // onBillingServiceDisconnected can fire after onBillingSetupFinished --
        // resume exactly once
        val resumed = AtomicBoolean(false)
        startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (resumed.compareAndSet(false, true)) {
                    continuation.resume(billingResult.responseCode == BillingResponseCode.OK)
                }
            }

            override fun onBillingServiceDisconnected() {
                if (resumed.compareAndSet(false, true)) {
                    continuation.resume(false)
                }
            }
        })
    }
