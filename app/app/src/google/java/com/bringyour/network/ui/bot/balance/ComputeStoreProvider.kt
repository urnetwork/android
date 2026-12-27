package com.bringyour.network.ui.bot.balance

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingFlowParams.ProductDetailsParams.SubscriptionProductReplacementParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.bringyour.network.PendingPurchaseReconcileWorker
import com.bringyour.network.PurchaseReporter
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sdk
import java.security.MessageDigest
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** Google Play, for the build it installed, with [productIds] of it. [api] is the signed-in network's, which a purchase is reported with. */
@Composable
internal fun rememberPlanStore(api: () -> Api?, productIds: List<String> = PRODUCTS): PlanStore? {
    val context = LocalContext.current
    return remember(context, productIds) {
        generateSequence<Context>(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
            ?.let { PlanPlayStore(it, api, productIds) }
    }
}

private val PRODUCTS = listOf("compute.mini.monthly", "compute.pro.monthly", "compute.ultra.monthly")

/** How long Play may take to connect before a press says that it didn't answer. */
private val CONNECT_TIMEOUT = 20.seconds

private class PlanPlayStore(private val activity: Activity, private val api: () -> Api?, private val productIds: List<String>) : PlanStore {
    private val app = activity.applicationContext

    override suspend fun read(): PlanStoreRead? = connected { client ->
        val details = details(client, productIds) ?: return@connected null
        val owned = owned(client) ?: return@connected null
        PlanStoreRead(
            products = details.mapNotNull { product ->
                renewing(product)?.let { PlanStoreRead.Product(product.productId, it.price) }
            },
            subscriptions = owned.flatMap { purchase ->
                purchase.products.map { productId ->
                    PlanStoreRead.Subscription(
                        productId = productId,
                        accountId = purchase.accountIdentifiers?.obfuscatedAccountId.orEmpty(),
                        pending = purchase.purchaseState != Purchase.PurchaseState.PURCHASED,
                    )
                }
            },
        )
    }

    override suspend fun buy(handoff: PlanHandoff): PlanStoreAnswer {
        val answer = CompletableDeferred<PlanStoreAnswer>()
        // of the purchase that this one takes the place of, once it is known
        var oldToken = ""
        // nothing opened when this is null
        val sheet = connected(
            listener = { response, purchases -> answer.complete(answered(handoff, response, purchases?.filter { it.purchaseToken != oldToken })) },
            // Play went away with its sheet, so no one knows
            lost = { answer.complete(PlanStoreAnswer(Sdk.SidecarComputeOutcomeUnknown)) },
        ) { client ->
            val details = details(client, listOf(handoff.productId))?.singleOrNull() ?: return@connected null
            val offer = renewing(details) ?: return@connected null
            val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).setOfferToken(offer.token)
            val flow = BillingFlowParams.newBuilder().setObfuscatedAccountId(handoff.accountId)
            if (handoff.replaceProductId.isNotEmpty()) {
                // the one the controller chose, and no other: never a plan of another network
                val old = owned(client)?.singleOrNull {
                    handoff.replaceProductId in it.products && it.accountIdentifiers?.obfuscatedAccountId == handoff.accountId
                } ?: return@connected null
                val mode = when (handoff.replaceMode) {
                    Sdk.SidecarComputeReplaceFullPrice -> SubscriptionProductReplacementParams.ReplacementMode.CHARGE_FULL_PRICE
                    Sdk.SidecarComputeReplaceProrated -> SubscriptionProductReplacementParams.ReplacementMode.CHARGE_PRORATED_PRICE
                    // the plan in force stays to its renewal, and nothing is charged before
                    Sdk.SidecarComputeReplaceAtRenewal -> SubscriptionProductReplacementParams.ReplacementMode.DEFERRED
                    // the plan in force itself, which takes such a change back and keeps its date
                    Sdk.SidecarComputeReplaceKeepDate -> SubscriptionProductReplacementParams.ReplacementMode.WITHOUT_PRORATION
                    else -> return@connected null
                }
                oldToken = old.purchaseToken
                item.setSubscriptionProductReplacementParams(
                    SubscriptionProductReplacementParams.newBuilder()
                        .setOldProductId(handoff.replaceProductId).setReplacementMode(mode).build(),
                )
                flow.setSubscriptionUpdateParams(
                    BillingFlowParams.SubscriptionUpdateParams.newBuilder().setOldPurchaseToken(old.purchaseToken).build(),
                )
            }
            val opened = withContext(Dispatchers.Main.immediate) {
                if (activity.isFinishing || activity.isDestroyed) return@withContext false
                val params = flow.setProductDetailsParamsList(listOf(item.build())).build()
                client.launchBillingFlow(activity, params).responseCode == BillingResponseCode.OK
            }
            if (opened) answer.await() else null
        }
        return sheet ?: PlanStoreAnswer(Sdk.SidecarComputeOutcomeFailed)
    }

    /** What Play's answer to the sheet says, on Play's own thread. */
    private fun answered(handoff: PlanHandoff, response: BillingResult, purchases: List<Purchase>?): PlanStoreAnswer {
        val purchase = purchases.orEmpty().firstOrNull { planBoughtFor(handoff, it.products) }
        return when (response.responseCode) {
            BillingResponseCode.USER_CANCELED -> PlanStoreAnswer(Sdk.SidecarComputeOutcomeCancelled)
            BillingResponseCode.OK -> when (purchase?.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> {
                    PurchaseReporter.persist(app, purchase)
                    PendingPurchaseReconcileWorker.markPendingSeen(app)
                    PlanStoreAnswer(Sdk.SidecarComputeOutcomeDone, proof(purchase.products.first(), purchase.purchaseToken))
                }
                Purchase.PurchaseState.PENDING -> {
                    PendingPurchaseReconcileWorker.markPendingSeen(app)
                    PlanStoreAnswer(Sdk.SidecarComputeOutcomePending)
                }
                else -> PlanStoreAnswer(Sdk.SidecarComputeOutcomeUnknown)
            }
            // refused before anything was charged
            BillingResponseCode.BILLING_UNAVAILABLE, BillingResponseCode.DEVELOPER_ERROR, BillingResponseCode.ITEM_UNAVAILABLE,
            BillingResponseCode.FEATURE_NOT_SUPPORTED, BillingResponseCode.ITEM_ALREADY_OWNED, BillingResponseCode.ITEM_NOT_OWNED,
            -> PlanStoreAnswer(Sdk.SidecarComputeOutcomeFailed)
            // the network or Play itself failed with the sheet open
            else -> PlanStoreAnswer(Sdk.SidecarComputeOutcomeUnknown)
        }
    }

    override fun proofs(): List<PlanProof> = PurchaseReporter.entries(app)
        .filter { it.productId in productIds }
        .map { proof(it.productId, it.purchaseToken) }

    private fun proof(productId: String, purchaseToken: String) = PlanProof(
        id = proofId(purchaseToken),
        market = "google_play",
        productId = productId,
        purchaseJson = JSONObject()
            .put("product_id", productId)
            .put("purchase_token", purchaseToken)
            .put("package_name", app.packageName)
            .toString(),
    )

    // the token opens the purchase, so what names it in a snapshot is its digest
    private fun proofId(purchaseToken: String): String =
        MessageDigest.getInstance("SHA-256").digest(purchaseToken.toByteArray()).take(16).joinToString("") { "%02x".format(it) }

    private fun entry(proofId: String): PurchaseReporter.Entry? =
        PurchaseReporter.entries(app).firstOrNull { proofId(it.purchaseToken) == proofId }

    override suspend fun acknowledge(proofId: String) {
        val entry = entry(proofId) ?: return
        connected { client ->
            owned(client)?.firstOrNull { it.purchaseToken == entry.purchaseToken }?.let { purchase ->
                // the shipped sequence: it asks the server once more and never acknowledges before its answer
                PurchaseReporter.reportAndAcknowledge(app, api(), client, purchase, maxAttempts = 1)
            }
        }
        // one that Play didn't take stays on disk, and the daily worker carries it
    }

    override fun forget(proofId: String) {
        entry(proofId)?.let { PurchaseReporter.clear(app, it.purchaseToken) }
    }

    private class Offer(val token: String, val price: String)

    /** The product's one plan that renews at one price, each month or, for a product of the year, each year. No trial or discount is in it. */
    private fun renewing(details: ProductDetails): Offer? =
        details.subscriptionOfferDetails.orEmpty().singleOrNull { offer ->
            offer.offerId == null && offer.pricingPhases.pricingPhaseList.singleOrNull()?.billingPeriod == planPeriod(details.productId)
        }?.let { Offer(it.offerToken, it.pricingPhases.pricingPhaseList.single().formattedPrice) }

    private suspend fun details(client: BillingClient, productIds: List<String>): List<ProductDetails>? {
        val products = productIds.map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.SUBS).build()
        }
        val answer = client.queryProductDetails(QueryProductDetailsParams.newBuilder().setProductList(products).build())
        return answer.productDetailsList.takeIf { answer.billingResult.responseCode == BillingResponseCode.OK }
    }

    private suspend fun owned(client: BillingClient): List<Purchase>? {
        val answer = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build())
        return answer.purchasesList.takeIf { answer.billingResult.responseCode == BillingResponseCode.OK }
    }

    /** Runs [act] with a client of its own, so its listener hears this purchase alone; null when Play doesn't connect. */
    private suspend fun <T> connected(
        listener: (BillingResult, List<Purchase>?) -> Unit = { _, _ -> },
        lost: () -> Unit = {},
        act: suspend (BillingClient) -> T?,
    ): T? {
        val ready = CompletableDeferred<Boolean>()
        val client = BillingClient.newBuilder(app).setListener(listener).enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().enablePrepaidPlans().build(),
        ).build()
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    ready.complete(result.responseCode == BillingResponseCode.OK)
                }

                override fun onBillingServiceDisconnected() {
                    ready.complete(false)
                    lost()
                }
            })
            return if (withTimeoutOrNull(CONNECT_TIMEOUT) { ready.await() } == true) act(client) else null
        } finally {
            client.endConnection()
        }
    }
}
