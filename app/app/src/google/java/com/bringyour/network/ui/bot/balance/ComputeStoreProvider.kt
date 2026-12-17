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
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.bringyour.network.BuildConfig
import com.bringyour.network.PendingPurchaseReconcileWorker
import com.bringyour.network.PurchaseReporter
import com.bringyour.network.ui.account.GuestAccount
import com.bringyour.network.ui.account.UpgradeEntry
import com.bringyour.network.ui.account.beta.BetaChannel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.sdk.Api
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun rememberComputePlanStore(balance: SubscriptionBalanceViewModel): ComputePlanStore? {
    val context = LocalContext.current
    return remember(context, balance) {
        val activity = generateSequence<Context>(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
        activity?.let { ComputePlayStore(it, balance) }
    }
}

/** Play sells only the three monthly tiers. A checkout never charges for individual credits. */
private class ComputePlayStore(
    private val activity: Activity,
    private val balance: SubscriptionBalanceViewModel,
) : ComputePlanStore {
    override val beta get() = BetaChannel.testChannel

    override suspend fun purchase(
        plans: ComputePlans,
        tier: String,
        network: String,
        api: Api,
        verify: () -> Unit,
        current: () -> Boolean,
    ): ComputeStoreResult {
        val target = checkNotNull(plans.playOffer(tier, BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION, beta))
        val product = target.playProductId
        val app = activity.applicationContext
        val connected = CompletableDeferred<Boolean>()
        val result = CompletableDeferred<Pair<Int, Purchase?>>()
        val client = BillingClient.newBuilder(app).setListener { response, purchases ->
            val item = purchases.orEmpty().singleOrNull { it.products == listOf(product) }
            if (item?.purchaseState == Purchase.PurchaseState.PURCHASED) {
                PurchaseReporter.persist(app, item)
                PendingPurchaseReconcileWorker.markPendingSeen(app)
            } else if (item?.purchaseState == Purchase.PurchaseState.PENDING) {
                PendingPurchaseReconcileWorker.markPendingSeen(app)
            }
            result.complete(response.responseCode to item)
        }.enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().enablePrepaidPlans().build(),
        ).build()
        try {
            verify()
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(answer: BillingResult) {
                    connected.complete(answer.responseCode == BillingResponseCode.OK)
                }

                override fun onBillingServiceDisconnected() {
                    connected.complete(false)
                    result.complete(BillingResponseCode.SERVICE_DISCONNECTED to null)
                }
            })
            check(connected.await())
            val request = QueryProductDetailsParams.Product.newBuilder()
                .setProductId(product)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
            val answer = client.queryProductDetails(QueryProductDetailsParams.newBuilder().setProductList(listOf(request)).build())
            check(answer.billingResult.responseCode == BillingResponseCode.OK)
            val details = checkNotNull(answer.productDetailsList?.singleOrNull { it.productId == product })
            val offer = details.subscriptionOfferDetails.orEmpty().single { option ->
                val price = option.pricingPhases.pricingPhaseList.singleOrNull()
                option.offerId == null && price?.billingPeriod == "P1M" && price.priceCurrencyCode == "USD" &&
                    price.priceAmountMicros == target.monthNanoUsd / 1_000 && target.monthNanoUsd % 1_000 == 0L
            }
            val item = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details)
                .setOfferToken(offer.offerToken)
            val flow = BillingFlowParams.newBuilder().setObfuscatedAccountId(network)
            val owned = ownedSubscriptions(client)
            val old = plans.replacement(network, owned, balance.currentStore.value == "google")
            if (old != null) {
                val mode = if (old.product == "supporter") {
                    SubscriptionProductReplacementParams.ReplacementMode.CHARGE_FULL_PRICE
                } else {
                    SubscriptionProductReplacementParams.ReplacementMode.CHARGE_PRORATED_PRICE
                }
                item.setSubscriptionProductReplacementParams(
                    SubscriptionProductReplacementParams.newBuilder().setOldProductId(old.product).setReplacementMode(mode).build(),
                )
                flow.setSubscriptionUpdateParams(
                    BillingFlowParams.SubscriptionUpdateParams.newBuilder().setOldPurchaseToken(old.token).build(),
                )
            }
            val params = flow.setProductDetailsParamsList(listOf(item.build())).build()
            verify()
            withContext(Dispatchers.Main.immediate) {
                check(current() && !beta && client.isReady && !activity.isFinishing && !activity.isDestroyed)
                when (GuestAccount.upgradeEntry(balance.isGuestNetwork.value, balance.guestStatusKnown.value)) {
                    UpgradeEntry.Checkout -> Unit
                    UpgradeEntry.AddSignInMethod -> {
                        balance.guestSignInRequired()
                        result.complete(BillingResponseCode.USER_CANCELED to null)
                        return@withContext
                    }
                    UpgradeEntry.WaitForGuestStatus -> {
                        balance.refreshSubscriptionBalance()
                        result.complete(BillingResponseCode.USER_CANCELED to null)
                        return@withContext
                    }
                }
                val status = client.launchBillingFlow(activity, params)
                if (status.responseCode != BillingResponseCode.OK) result.complete(status.responseCode to null)
            }
            val (status, purchased) = result.await()
            if (status == BillingResponseCode.USER_CANCELED) return ComputeStoreResult.CANCELLED
            check(status == BillingResponseCode.OK && purchased != null)
            if (purchased.purchaseState == Purchase.PurchaseState.PENDING) return ComputeStoreResult.PENDING
            check(purchased.purchaseState == Purchase.PurchaseState.PURCHASED)
            check(purchased.accountIdentifiers?.obfuscatedAccountId == network)
            verify()
            val report = PurchaseReporter.reportAndAcknowledge(app, api, client, purchased)
            if (report.status == null) return ComputeStoreResult.PENDING
            check(report.credited)
            withContext(Dispatchers.Main.immediate) { balance.refreshSubscriptionBalance() }
            return ComputeStoreResult.CREDITED
        } finally {
            client.endConnection()
        }
    }

    private suspend fun ownedSubscriptions(client: BillingClient): List<ComputeStoreSubscription> {
        val result = CompletableDeferred<List<ComputeStoreSubscription>?>()
        val query = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        client.queryPurchasesAsync(query) { response, purchases ->
            if (response.responseCode != BillingResponseCode.OK) {
                result.complete(null)
            } else {
                result.complete(purchases.flatMap { purchase ->
                    purchase.products.map { id ->
                        ComputeStoreSubscription(
                            id, purchase.accountIdentifiers?.obfuscatedAccountId, purchase.purchaseToken,
                            pending = purchase.purchaseState != Purchase.PurchaseState.PURCHASED,
                        )
                    }
                })
            }
        }
        return checkNotNull(result.await())
    }
}
