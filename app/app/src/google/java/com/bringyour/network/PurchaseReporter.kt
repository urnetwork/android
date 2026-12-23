package com.bringyour.network

import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.acknowledgePurchase
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.VerifyPlayPurchaseArgs
import com.bringyour.sdk.VerifyPlayPurchaseCallback
import com.bringyour.sdk.VerifyStorePurchaseResult
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * The one persist -> report -> acknowledge sequence for Play purchases, shared by the
 * in-app path (PlanViewModel) and the durable backstop (PendingPurchaseReconcileWorker).
 *
 * The contract (sdk/purchase_report.go, closing UPGRADE.md finding N1):
 *
 *  1. Persist the purchase token the moment Play reports PURCHASED, before anything
 *     else, so process death loses nothing.
 *  2. Report it to the server (Api.verifyPlayPurchase), retrying on transport failure
 *     or a `pending` answer with Sdk.purchaseReportBackoffMillis between attempts,
 *     until the server answers a terminal status: credited, already_credited,
 *     wrong_network, or invalid.
 *  3. Only then acknowledge with Play and drop the persisted token.
 *
 * Acknowledging early destroys the safety net: an acknowledged purchase is never
 * redelivered by Play, so if the server never saw the token (lost webhook and lost
 * report), the money is gone. wrong_network and invalid still acknowledge -- the
 * purchase is real and Play must not auto-refund it -- but the caller surfaces the
 * situation to the user.
 *
 * In-session reporting is bounded (MAX_REPORT_ATTEMPTS_PER_SESSION); past that the
 * persisted token stays and the daily PendingPurchaseReconcileWorker carries the
 * report until terminal. Every re-report is idempotent server side.
 */
object PurchaseReporter {

    /**
     * Same prefs file the worker's pending marker lives in, so one durable store
     * backs the whole backstop. Keys:
     *  - report_product.<purchaseToken> -> product id (presence == proof persisted)
     *  - report_attempts.<purchaseToken> -> total report attempts so far
     *  - report_terminal.<purchaseToken> -> the terminal status the server answered.
     *    Kept after the proof is cleared: it is what tells a token the server has
     *    seen from one acknowledged by a pre-report build (PurchaseReportPolicy).
     *  - report_terminal_generation.<purchaseToken> -> the sdk's
     *    PurchaseReportGeneration that answer was given under (none before the
     *    generations: 0). When the server starts crediting what it refused, the
     *    sdk's rule reports such a token once more (Sdk.playPurchaseReportAction).
     */
    private const val PREFS_NAME = "pending_purchase_reconcile"
    private const val KEY_PRODUCT_PREFIX = "report_product."
    private const val KEY_ATTEMPTS_PREFIX = "report_attempts."
    private const val KEY_TERMINAL_PREFIX = "report_terminal."
    private const val KEY_TERMINAL_GENERATION_PREFIX = "report_terminal_generation."

    /**
     * Bounded in-session report attempts (initial + 2 retries at 1 s and 5 s backoff);
     * past that the daily worker owns the retry loop.
     */
    const val MAX_REPORT_ATTEMPTS_PER_SESSION = 3

    /** The only subscription sku this app sells; fallback when Play omits products. */
    private const val DEFAULT_PRODUCT_ID = "supporter"

    data class Entry(
        val purchaseToken: String,
        val productId: String,
        val attempts: Int,
    )

    /**
     * Outcome of one persist -> report -> acknowledge pass.
     * `status` is a terminal PurchaseReportStatus* wire value, or null when this
     * session gave up without a terminal answer (token stays persisted, purchase
     * stays unacknowledged, the worker carries it).
     */
    data class Result(
        val status: String?,
        val acknowledged: Boolean,
        /** The purchase carries an obfuscated account id (isLinkedToAccount). */
        val linkedToAccount: Boolean = true,
        /**
         * The day a refused restore can succeed (Sdk.purchaseRestoreRetryDayMillis), 0
         * when the answer names none.
         */
        val retryDayMillis: Long = 0L,
    ) {
        /** The server actually credited this network -- the only success signal. */
        val credited: Boolean
            get() = status == Sdk.PurchaseReportStatusCredited ||
                    status == Sdk.PurchaseReportStatusAlreadyCredited

        val wrongNetwork: Boolean get() = status == Sdk.PurchaseReportStatusWrongNetwork

        val invalid: Boolean get() = status == Sdk.PurchaseReportStatusInvalid

        /** What the answer means for the screen: the sdk's classification. */
        internal val outcome: PurchaseReportPolicy.Outcome
            get() = PurchaseReportPolicy.outcomeOf(Sdk.playPurchaseReportOutcome(status ?: "", linkedToAccount))
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Whether the purchase was made through this app's billing flow, which sets the
     * network as the obfuscated account id. A purchase made outside it (a Play Store
     * promo code redemption) carries none.
     */
    fun isLinkedToAccount(purchase: Purchase): Boolean =
        !purchase.accountIdentifiers?.obfuscatedAccountId.isNullOrEmpty()

    private fun productIdOf(purchase: Purchase): String =
        purchase.products.firstOrNull() ?: DEFAULT_PRODUCT_ID

    /**
     * Step 1 of the contract: durably persist the proof of purchase. Idempotent;
     * never resets an existing attempt count.
     */
    fun persist(context: Context, purchase: Purchase) =
        persist(context, productIdOf(purchase), purchase.purchaseToken)

    fun persist(context: Context, productId: String, purchaseToken: String) {
        prefs(context)
            .edit()
            .putString(KEY_PRODUCT_PREFIX + purchaseToken, productId)
            .apply()
    }

    fun hasEntries(context: Context): Boolean =
        prefs(context).all.keys.any { it.startsWith(KEY_PRODUCT_PREFIX) }

    fun hasEntry(context: Context, purchaseToken: String): Boolean =
        prefs(context).contains(KEY_PRODUCT_PREFIX + purchaseToken)

    fun entries(context: Context): List<Entry> {
        val all = prefs(context).all
        return all.keys
            .filter { it.startsWith(KEY_PRODUCT_PREFIX) }
            .map { key ->
                val token = key.removePrefix(KEY_PRODUCT_PREFIX)
                Entry(
                    purchaseToken = token,
                    productId = all[key] as? String ?: DEFAULT_PRODUCT_ID,
                    attempts = all[KEY_ATTEMPTS_PREFIX + token] as? Int ?: 0,
                )
            }
    }

    /** The terminal status the server last answered for this token, if any. */
    fun reportedTerminalStatus(context: Context, purchaseToken: String): String? =
        prefs(context).getString(KEY_TERMINAL_PREFIX + purchaseToken, null)

    /** The sdk generation that answer was given under, 0 when none was recorded. */
    fun reportedTerminalGeneration(context: Context, purchaseToken: String): Int =
        prefs(context).getInt(KEY_TERMINAL_GENERATION_PREFIX + purchaseToken, 0)

    /**
     * What a reconcile must do with a purchase Play returned: the sdk's rule
     * (Sdk.playPurchaseReportAction). Besides the report path's cases, a purchase
     * without an account id that the server answered invalid under an older
     * generation is reported once more: the server now binds such a purchase (the
     * Play Store's own pages, a promo code) to the network whose signed-in app
     * reports it and credits it (owner 2026-12-08, "Yes, bind via signed-in app").
     */
    internal fun actionFor(context: Context, purchase: Purchase): PurchaseReportPolicy.Action =
        PurchaseReportPolicy.actionOf(
            Sdk.playPurchaseReportAction(
                purchase.purchaseState == Purchase.PurchaseState.PURCHASED,
                purchase.isAcknowledged,
                isLinkedToAccount(purchase),
                hasEntry(context, purchase.purchaseToken),
                reportedTerminalStatus(context, purchase.purchaseToken) ?: "",
                reportedTerminalGeneration(context, purchase.purchaseToken),
            )
        )

    /**
     * Step 3's tail: the proof reached a terminal answer and Play acknowledged. The
     * reported-terminal flag stays.
     */
    fun clear(context: Context, purchaseToken: String) {
        prefs(context)
            .edit()
            .remove(KEY_PRODUCT_PREFIX + purchaseToken)
            .remove(KEY_ATTEMPTS_PREFIX + purchaseToken)
            .apply()
    }

    private fun store(context: Context) = object : PurchaseReportPolicy.Store {
        override fun persist(productId: String, purchaseToken: String) =
            persist(context, productId, purchaseToken)

        override fun bumpAttempts(purchaseToken: String) {
            val p = prefs(context)
            p.edit()
                .putInt(
                    KEY_ATTEMPTS_PREFIX + purchaseToken,
                    p.getInt(KEY_ATTEMPTS_PREFIX + purchaseToken, 0) + 1
                )
                .apply()
        }

        override fun markReportedTerminal(purchaseToken: String, status: String) {
            prefs(context)
                .edit()
                .putString(KEY_TERMINAL_PREFIX + purchaseToken, status)
                .putInt(KEY_TERMINAL_GENERATION_PREFIX + purchaseToken, Sdk.PurchaseReportGeneration)
                .apply()
        }
    }

    /**
     * Step 2 of the contract: report the persisted proof until the server answers a
     * terminal status, bounded to `maxAttempts` reports this session. Returns the
     * terminal status, or null when the session gave up (transport failure or
     * `pending` every time) -- the proof stays persisted either way; it is only
     * dropped after a successful acknowledge (clear).
     *
     * A null `api` (network space not up, e.g. a worker run before login state
     * loads) counts as a transport failure: not terminal, retry later. A terminal
     * answer sets the token's reported-terminal flag. `onAnswer` gets each answer the
     * server gives, the terminal one last.
     */
    suspend fun report(
        context: Context,
        api: Api?,
        productId: String,
        purchaseToken: String,
        maxAttempts: Int = MAX_REPORT_ATTEMPTS_PER_SESSION,
        onAnswer: (VerifyStorePurchaseResult) -> Unit = {},
    ): String? {
        val status = PurchaseReportPolicy.reportUntilTerminal(
            store(context),
            productId,
            purchaseToken,
            maxAttempts,
            verifyOnce = { if (api == null) null else verifyOnce(api, productId, purchaseToken)?.also(onAnswer)?.status },
            isTerminal = { Sdk.isPurchaseReportTerminal(it) },
            backoffMillis = { Sdk.purchaseReportBackoffMillis(it) },
        )
        if (status == null) {
            Log.i(
                TAG,
                "PurchaseReporter: no terminal answer after $maxAttempts attempts; " +
                        "the daily reconcile carries it"
            )
        }
        return status
    }

    /**
     * The full persist -> report -> acknowledge sequence for one purchase.
     *
     * Never acknowledges before a terminal status. On terminal -- including
     * wrong_network and invalid, where the purchase is real and Play must not
     * auto-refund it -- acknowledges and drops the persisted proof. An acknowledge
     * failure keeps the proof persisted and re-arms the daily worker (re-reporting
     * is idempotent; the worker retries the acknowledge before Play's 3-day
     * auto-refund clock wins).
     */
    suspend fun reportAndAcknowledge(
        context: Context,
        api: Api?,
        billingClient: BillingClient,
        purchase: Purchase,
        maxAttempts: Int = MAX_REPORT_ATTEMPTS_PER_SESSION,
    ): Result {
        var retryDayMillis = 0L
        val status = report(
            context,
            api,
            productIdOf(purchase),
            purchase.purchaseToken,
            maxAttempts,
            onAnswer = { retryDayMillis = Sdk.purchaseRestoreRetryDayMillis(it) },
        ) ?: return Result(
            status = null,
            acknowledged = false,
            linkedToAccount = isLinkedToAccount(purchase)
        )

        if (purchase.isAcknowledged) {
            // a legacy purchase acknowledged before the report path existed, or a
            // proof whose acknowledge landed but whose clear was lost to process death
            clear(context, purchase.purchaseToken)
            return Result(status, acknowledged = true, linkedToAccount = isLinkedToAccount(purchase), retryDayMillis = retryDayMillis)
        }

        val ackParams = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        val ackResult = billingClient.acknowledgePurchase(ackParams)
        return if (ackResult.responseCode == BillingResponseCode.OK) {
            clear(context, purchase.purchaseToken)
            Result(status, acknowledged = true, linkedToAccount = isLinkedToAccount(purchase), retryDayMillis = retryDayMillis)
        } else {
            Log.i(
                TAG,
                "PurchaseReporter: acknowledge error after terminal status $status: " +
                        "${ackResult.responseCode} ${ackResult.debugMessage}"
            )
            PendingPurchaseReconcileWorker.markPendingSeen(context)
            Result(status, acknowledged = false, linkedToAccount = isLinkedToAccount(purchase), retryDayMillis = retryDayMillis)
        }
    }

    private suspend fun verifyOnce(
        api: Api,
        productId: String,
        purchaseToken: String,
    ): VerifyStorePurchaseResult? = suspendCancellableCoroutine { continuation ->
        val args = VerifyPlayPurchaseArgs()
        args.productId = productId
        args.purchaseToken = purchaseToken

        // defensive: resume exactly once even if the callback misbehaves
        val resumed = AtomicBoolean(false)
        api.verifyPlayPurchase(args, VerifyPlayPurchaseCallback { result, err ->
            if (resumed.compareAndSet(false, true)) {
                if (err != null || result == null) {
                    // transport failure: no answer, never terminal
                    continuation.resume(null)
                } else {
                    continuation.resume(result)
                }
            }
        })
    }
}
