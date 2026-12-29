package com.bringyour.network.ui.shared.viewmodels

import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.network.ui.upgrade.FALLBACK_MONTHLY_PRICE
import com.bringyour.network.ui.upgrade.FALLBACK_YEARLY_PRICE
import com.bringyour.network.ui.upgrade.FREE_TRIAL_DAYS
import com.bringyour.network.ui.upgrade.PlanOffer
import com.bringyour.network.ui.upgrade.PlanOffers
import com.bringyour.network.ui.upgrade.playPurchaseErrorLine
import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.GetBillingConfigParams
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.bringyour.network.MainApplication
import com.bringyour.network.PendingPurchaseReconcileWorker
import com.bringyour.network.PurchaseReportPolicy
import com.bringyour.network.PurchaseReporter
import com.bringyour.network.PurchaseRestorer
import com.bringyour.network.R
import com.bringyour.network.TAG
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlanViewModel @Inject constructor(
    @ApplicationContext private val context: Context
): ViewModel() {

    private val _requestPlanUpgrade = MutableStateFlow(false)
    val requestPlanUpgrade: StateFlow<Boolean> = _requestPlanUpgrade.asStateFlow()

    private val _onUpgradeSuccess = MutableSharedFlow<Unit>()
    val onUpgradeSuccess: SharedFlow<Unit> = _onUpgradeSuccess.asSharedFlow()

    private val _upgradeSuccessSequence = MutableStateFlow(0L)
    val upgradeSuccessSequence: StateFlow<Long> = _upgradeSuccessSequence.asStateFlow()
    private var consumedUpgradeSuccessSequence = 0L

    private val _restoredSubscriptionSequence = MutableStateFlow(0L)
    val restoredSubscriptionSequence: StateFlow<Long> = _restoredSubscriptionSequence.asStateFlow()
    private var consumedRestoredSubscriptionSequence = 0L

    /**
     * A purchase that Google Play accepted but has not completed: it is awaiting
     * approval (a child needing a parent's OK) or an out-of-band payment. The PURCHASED
     * state does not arrive now -- it lands later, and `reconcileExistingSubscriptions`
     * picks it up on the next billing connection.
     *
     * This used to be swallowed entirely: `acknowledgePurchases` filters to PURCHASED,
     * found nothing, stopped the spinner and returned. No success, no error, no
     * message. The user's only reasonable conclusion is that the purchase failed -- so
     * they try to buy again.
     */
    private val _purchasePendingSequence = MutableStateFlow(0L)
    val purchasePendingSequence: StateFlow<Long> = _purchasePendingSequence.asStateFlow()
    private var consumedPurchasePendingSequence = 0L

    /**
     * The server verified the Play purchase but it is linked to a different network
     * than this session (terminal `wrong_network` report). The purchase is real --
     * it is still acknowledged so Play does not auto-refund it -- but this session
     * gets no credit, so the user is told it was purchased under a different
     * account instead of being shown a success overlay backed by nothing.
     */
    private val _purchaseWrongNetworkSequence = MutableStateFlow(0L)
    val purchaseWrongNetworkSequence: StateFlow<Long> = _purchaseWrongNetworkSequence.asStateFlow()
    private var consumedPurchaseWrongNetworkSequence = 0L

    /**
     * The purchase is persisted but the server could not be reached (or kept
     * answering `pending`) within the bounded in-session report attempts. Play has
     * the money; the daily PendingPurchaseReconcileWorker carries the report until
     * the server answers. The user sees "payment received, confirmation delayed" --
     * not a failure (they must not buy again) and not a success (the server has not
     * credited anything yet).
     */
    private val _purchaseReportDeferredSequence = MutableStateFlow(0L)
    val purchaseReportDeferredSequence: StateFlow<Long> = _purchaseReportDeferredSequence.asStateFlow()
    private var consumedPurchaseReportDeferredSequence = 0L

    var inProgress by mutableStateOf(false)
        private set

    /**
     * Bounded retry for the reconcile query within one billing-connection lifecycle
     * (1 s, 2 s, 4 s). The daily PendingPurchaseReconcileWorker is the durable
     * backstop beyond it.
     */
    private val reconcileMaxAttempts = 3
    private val reconcileRetryBackoffMs = 1_000L

    var formattedMonthlySubscriptionPrice by mutableStateOf(FALLBACK_MONTHLY_PRICE)

    /**
     * The yearly plan's price as Play formats it once its offers have loaded;
     * the shared fallback until then, and for good when the store never
     * answers. On Play the yearly plan is always shown: the store only refines
     * the printed price.
     */
    var formattedYearlySubscriptionPrice by mutableStateOf(FALLBACK_YEARLY_PRICE)

    /**
     * The store's localized amounts (major units + ISO currency) once its
     * offers have loaded; null until then. PlanPresentation prints from these
     * so the per-month equivalent and the offer card use the store's figure.
     */
    var storeYearlyPrice by mutableStateOf<com.bringyour.network.ui.upgrade.StorePrice?>(null)
        private set
    var storeMonthlyPrice by mutableStateOf<com.bringyour.network.ui.upgrade.StorePrice?>(null)
        private set

    /**
     * The store whose win-back offer this flavor sells (mmm/reengagement/
     * PLAN.md "THE STORES"): Play, through the monthly base plan's offer the
     * server names by tag (`winback_offer.play_offer_tag`).
     */
    val winbackStore: String = com.bringyour.sdk.Sdk.WinbackOfferStorePlay

    /**
     * Play's price for the first paid period of each monthly offer that has
     * tags of its own, by tag (the win-back offer's discounted first month);
     * empty until the offers load. A tag Play does not list has no price, and
     * the picker then shows no win-back: the purchase would buy the base plan.
     */
    var storeMonthlyOfferPrices by mutableStateOf<Map<String, com.bringyour.network.ui.upgrade.StorePrice>>(emptyMap())
        private set

    /**
     * Play's price for the first paid year of each yearly offer that has tags
     * of its own, by tag (the welcome offer's discounted first year, after its
     * free phase); empty until the offers load. A tag Play does not list has no
     * price, and the picker then shows no welcome offer: the purchase would buy
     * the plain yearly plan at the regular price.
     */
    var storeYearlyOfferPrices by mutableStateOf<Map<String, com.bringyour.network.ui.upgrade.StorePrice>>(emptyMap())
        private set

    /**
     * Play's billing country for this account (the storefront), from
     * `getBillingConfigAsync`; null until it answers. The balance request
     * carries it so the server resolves the price tier from the storefront.
     */
    var billingCountry by mutableStateOf<String?>(null)
        private set

    /**
     * Play answered a billing setup with BILLING_UNAVAILABLE: it cannot bill
     * this device or account (an old Play Store, a country Play does not sell
     * in). A setup that succeeds clears it.
     */
    var billingUnavailable by mutableStateOf(false)
        private set

    /**
     * Play answered the offers query and listed no Pro subscription for this
     * account: it does not sell Pro here. A query that failed leaves it as it was.
     */
    var storeProductUnavailable by mutableStateOf(false)
        private set

    /**
     * What the plan surfaces show (StorePaywallNotice): the plans, the Russia
     * actions, or the info line. Decided by the sdk (Sdk.storePaywallFor) from
     * Play's own answers and its billing country for the account, never the IP
     * address. Google waived the Play billing requirement for payments from
     * users in Russia from 2022-08-02
     * (https://support.google.com/googleplay/android-developer/answer/11950272).
     */
    val storePaywall: String
        get() = com.bringyour.sdk.Sdk.storePaywallFor(billingUnavailable, storeProductUnavailable, billingCountry ?: "")

    /**
     * The Play tag of the offer the server names for the plan being bought
     * (set by the purchaser from the balance): the welcome offer's for yearly,
     * the win-back offer's for monthly. The purchase prefers the offer carrying
     * it and otherwise never buys a tagged offer.
     */
    @Volatile
    var preferredOfferTag: String? = null

    /**
     * Ends the purchase attempt in flight (ClientEvents.startPurchase, from the
     * purchaser) with the one outcome [end] builds: complete with the purchase
     * token (sent as its hash, the store_ref that joins the ledger), cancel, or
     * fail with a short error class. Every way the Play flow ends calls this,
     * here and in MainActivity.upgradePlan; an attempt already ended builds
     * nothing, so a second end is harmless.
     */
    fun endPurchase(end: (com.bringyour.sdk.PurchaseAttempt) -> com.bringyour.sdk.ClientEvent?) {
        com.bringyour.network.analytics.ClientEvents.endPurchase(
            com.bringyour.network.analytics.ClientEvents.currentPurchase(),
            end,
        )
    }

    /** The plan the next purchase buys: yearly is the highlighted default, monthly the quiet alternative. */
    var selectedPlan by mutableStateOf(PlanType.YEARLY)

    /**
     * The offers Play listed for this account, reduced to the picker's decision
     * data; null until they have loaded. Play lists the trial offer only to an
     * account eligible for it.
     */
    private var storePlanOffers by mutableStateOf<List<PlanOffer>?>(null)

    /**
     * The free trial the plan surfaces promise with the yearly plan, in days:
     * the free phase of the offer the yearly purchase buys, with `preferTag`
     * (the welcome offer's Play tag while it is active), once Play has listed
     * this account's offers (PlanOffers.promisedYearlyTrialDays). An account
     * that already had a trial gets 0: no trial line, and the yearly price
     * billed today. The picker printed the trial-14d offer's 14 days whatever
     * Play listed, so such an account bought the year as a free trial and was
     * charged at once (on iOS, support inbox 790, 837 and 858). Until Play
     * answers the yearly plan and its trial are assumed. Only the yearly plan
     * has a trial.
     */
    fun yearlyTrialDays(preferTag: String?): Int =
        PlanOffers.promisedYearlyTrialDays(storePlanOffers, preferTag?.takeIf { it.isNotEmpty() }, FREE_TRIAL_DAYS)

    // no line about the trial: Play's trials follow the store's own rule
    val trialNoteKey: String = ""

    /** Play sells its own offers: no button to pay without the trial. */
    @Suppress("UNUSED_PARAMETER")
    fun skipTrialButton(plan: PlanType, byCard: Boolean): String = com.bringyour.sdk.Sdk.StripeSkipTrialButtonNone

    val setSelectedPlan: (PlanType) -> Unit = { plan ->
        selectedPlan = plan
    }


    private val _billingClient = MutableStateFlow<BillingClient?>(null)
    val billingClient: StateFlow<BillingClient?> = _billingClient.asStateFlow()

    // whether Play's purchase sheet has opened for the purchase in progress: a
    // failure before it certainly charged nothing (playPurchaseErrorLine). True
    // until a purchase starts, so a result that comes without one is unknown
    private var playSheetOpen = true

    /** Play opened its purchase sheet (MainActivity, after launchBillingFlow). */
    fun playSheetOpened() {
        playSheetOpen = true
    }

    val upgrade: () -> Unit = {
        if (!inProgress) {
            setInProgress(true)
            setChangePlanError(null)
            playSheetOpen = false

            createBillingClientConnection(
                continueAfterRecoveredPurchase = false,
                closeUpgradeUiForRecoveredPurchase = true,
                purchaseRequested = true,
            ) {
                _requestPlanUpgrade.value = true
            }
        }
    }

    /**
     * Connects a new billing client. `purchaseRequested`: the user tapped a plan
     * (upgrade), so a failed setup, or a disconnect while that purchase is in
     * progress, is theirs to see, with Try again. The other connections run in
     * the background (at launch, and when the picker reloads the store offers):
     * they fail quietly, leave the purchase state alone, and the picker keeps
     * its fallback prices. They used to raise "Payment problem" at app start
     * wherever Play cannot bill (BILLING_UNAVAILABLE: an old Play Store, a
     * country Play does not sell in), and its Try again started a purchase
     * nobody asked for.
     */
    private fun createBillingClientConnection(
        continueAfterRecoveredPurchase: Boolean = true,
        closeUpgradeUiForRecoveredPurchase: Boolean = false,
        purchaseRequested: Boolean = false,
        onConnection: () -> Unit
    ) {
        val pul = initPurchasesUpdatedListener()

        _billingClient.value?.endConnection()

        val client = BillingClient.newBuilder(context)
            .setListener(pul)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .enablePrepaidPlans()
                    .build()
            )
            .build()

        _billingClient.value = client

        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {

                Log.i("Upgrade", "billing result ${billingResult.responseCode}")

                if (billingResult.responseCode == BillingResponseCode.OK) {
                    billingUnavailable = false
                    loadBillingCountry(client)
                    reconcileExistingSubscriptions(client, closeUpgradeUiForRecoveredPurchase) { recoveredPurchase ->
                        if (recoveredPurchase && !continueAfterRecoveredPurchase) {
                            setInProgress(false)
                        } else {
                            onConnection()
                        }
                    }
                } else {
                    // Play says it cannot bill here: the plan surfaces show the
                    // store paywall's line instead of the plans (storePaywall)
                    if (billingResult.responseCode == BillingResponseCode.BILLING_UNAVAILABLE) {
                        billingUnavailable = true
                    }
                    if (purchaseRequested) {
                        endPurchase { it.fail("play_setup_${billingResult.responseCode}", "") }
                        Log.i("PlanViewModel", "billing setup failed: ${billingResult.responseCode} ${billingResult.debugMessage}")
                        setChangePlanError(context.getString(playPurchaseErrorLine(billingResult.responseCode, sheetOpened = false)))
                        setInProgress(false)
                    } else {
                        Log.i("PlanViewModel", "background billing setup failed: ${billingResult.responseCode} ${billingResult.debugMessage}")
                    }
                }
            }

            override fun onBillingServiceDisconnected() {
                if (purchaseRequested && inProgress) {
                    endPurchase { it.fail("play_disconnected", "") }
                    setChangePlanError(context.getString(playPurchaseErrorLine(BillingResponseCode.SERVICE_DISCONNECTED, playSheetOpen)))
                    setInProgress(false)
                } else {
                    Log.i("PlanViewModel", "billing service disconnected (no purchase in progress)")
                }
                client.endConnection()
            }
        })
    }

    var changePlanError by mutableStateOf<String?>(null)
        private set

    /**
     * The remedy offered alongside a billing error. On this flavor the purchase runs
     * through Google Play, so we can re-launch it directly. The relaunch passes the
     * same guest gate as a purchase, right before billing opens (MainActivity).
     */
    val retryUpgrade: (() -> Unit)? = { upgrade() }

    val initPurchasesUpdatedListener: () -> PurchasesUpdatedListener = {
        PurchasesUpdatedListener { billingResult, purchases ->
            setChangePlanError(null)

            if (billingResult.responseCode == BillingResponseCode.OK && purchases != null) {

                Log.i(TAG, "PurchasesUpdatedListener billing response ok")

                reportAndAcknowledgePurchases(purchases, emitSuccess = true, updateProgress = true)

            } else if (billingResult.responseCode == BillingResponseCode.USER_CANCELED) {
                // Handle an error caused by a user cancelling the purchase flow.
                endPurchase { it.cancel() }
                setInProgress(false)
                Log.i("PlanViewModel", "purchases updated listener USER CANCELED")
            } else {
                Log.i("PlanViewModel", "purchase failed: ${billingResult.responseCode} ${billingResult.debugMessage}")
                endPurchase { it.fail("play_${billingResult.responseCode}", "") }

                setChangePlanError(context.getString(playPurchaseErrorLine(billingResult.responseCode, playSheetOpen)))
                setInProgress(false)

            }
        }
    }

    fun resetPlanUpgradeRequest() {
        _requestPlanUpgrade.value = false
    }

    fun consumeUpgradeSuccessSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedUpgradeSuccessSequence) {
            return false
        }
        consumedUpgradeSuccessSequence = sequence
        return true
    }

    fun consumePurchasePendingSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedPurchasePendingSequence) {
            return false
        }
        consumedPurchasePendingSequence = sequence
        return true
    }

    fun consumePurchaseWrongNetworkSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedPurchaseWrongNetworkSequence) {
            return false
        }
        consumedPurchaseWrongNetworkSequence = sequence
        return true
    }

    fun consumePurchaseReportDeferredSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedPurchaseReportDeferredSequence) {
            return false
        }
        consumedPurchaseReportDeferredSequence = sequence
        return true
    }

    fun consumeRestoredSubscriptionSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedRestoredSubscriptionSequence) {
            return false
        }
        consumedRestoredSubscriptionSequence = sequence
        return true
    }

    private fun reconcileExistingSubscriptions(
        client: BillingClient,
        closeUpgradeUiForRecoveredPurchase: Boolean,
        attempt: Int = 0,
        onComplete: (Boolean) -> Unit
    ) {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingResponseCode.OK) {
                val recoveredPurchases = purchases.filter {
                    PurchaseReporter.actionFor(context, it) == PurchaseReportPolicy.Action.ReportAndAcknowledge
                }
                /**
                 * Acknowledged purchases the server never answered terminally: the
                 * ones a pre-report build acknowledged on PURCHASED with no server
                 * contact (UPGRADE.md N1). Filtering on `!isAcknowledged` alone made
                 * an acknowledged-but-uncredited purchase invisible to every later
                 * reconcile; each is now reported once, quietly.
                 */
                val unreportedPurchases = purchases.filter {
                    PurchaseReporter.actionFor(context, it) == PurchaseReportPolicy.Action.Report
                }
                if (unreportedPurchases.isNotEmpty()) {
                    reportAcknowledgedPurchases(unreportedPurchases)
                }
                if (recoveredPurchases.isNotEmpty()) {
                    /**
                     * Report-before-acknowledge (UPGRADE.md N1): success UI and the
                     * confirmation poll now fire from inside the sequence, only once
                     * the server answers credited/already_credited -- never at
                     * observation time.
                     */
                    reportAndAcknowledgePurchases(
                        recoveredPurchases,
                        emitSuccess = closeUpgradeUiForRecoveredPurchase,
                        updateProgress = false,
                        emitRestored = !closeUpgradeUiForRecoveredPurchase
                    )
                }

                /**
                 * Keep the durable backstop in sync with what this reconcile just
                 * observed. A PENDING purchase can flip to PURCHASED days from now,
                 * while the app is closed -- the daily worker reports and
                 * acknowledges it before Play's 3-day auto-refund. Once nothing is
                 * pending, nothing is unacknowledged, and no persisted purchase
                 * proof is awaiting a terminal server answer, the backstop stands
                 * down.
                 */
                val hasPending = purchases.any {
                    it.purchaseState == Purchase.PurchaseState.PENDING
                }
                if (hasPending) {
                    PendingPurchaseReconcileWorker.markPendingSeen(context)
                } else if (
                    recoveredPurchases.isEmpty() &&
                    unreportedPurchases.isEmpty() &&
                    !PurchaseReporter.hasEntries(context)
                ) {
                    PendingPurchaseReconcileWorker.markSettled(context)
                }

                onComplete(recoveredPurchases.isNotEmpty())
            } else {
                Log.i(
                    "PlanViewModel",
                    "queryPurchasesAsync error (attempt ${attempt + 1}): ${billingResult.responseCode} ${billingResult.debugMessage}"
                )

                /**
                 * This used to be logged-and-dropped: the next reconcile attempt was
                 * the next Activity recreation, and reconcile-on-start is the whole
                 * restore story. Retry with backoff while this billing connection is
                 * still the live one; the daily PendingPurchaseReconcileWorker is the
                 * durable backstop past that.
                 */
                if (attempt + 1 < reconcileMaxAttempts) {
                    viewModelScope.launch {
                        delay(reconcileRetryBackoffMs shl attempt)
                        if (client === _billingClient.value && client.isReady) {
                            reconcileExistingSubscriptions(
                                client,
                                closeUpgradeUiForRecoveredPurchase,
                                attempt + 1,
                                onComplete
                            )
                        } else {
                            onComplete(false)
                        }
                    }
                } else {
                    onComplete(false)
                }
            }
        }
    }

    /**
     * The wave-2 reorder closing UPGRADE.md finding N1. For every PURCHASED
     * purchase, in order (the shared sequence lives in PurchaseReporter; the
     * PendingPurchaseReconcileWorker runs the same one):
     *
     *  1. Persist the purchase token durably, before anything else.
     *  2. Report it to the server and retry (bounded in-session) until a terminal
     *     answer.
     *  3. Only then acknowledge with Play and drop the persisted token.
     *
     * The success overlay and the confirmation poll fire only on a server credit
     * (credited/already_credited) -- this replaces the old optimistic emit at
     * acknowledge time, where "You're premium." could be backed by nothing.
     * wrong_network and invalid still acknowledge (the purchase is real; Play must
     * not auto-refund it) but surface honestly instead of celebrating. An invalid
     * answer for a purchase without an account link (a Play Store promo code
     * redemption) is not this network's and stays quiet (PurchaseReportPolicy.Outcome).
     */
    private fun reportAndAcknowledgePurchases(
        purchases: List<Purchase>,
        emitSuccess: Boolean,
        updateProgress: Boolean,
        emitRestored: Boolean = false
    ) {
        val purchasedSubscriptions = purchases.filter {
            it.purchaseState == Purchase.PurchaseState.PURCHASED
        }

        if (purchasedSubscriptions.isEmpty()) {

            /**
             * Play fires PurchasesUpdatedListener with OK for a PENDING purchase too
             * (pending purchases are enabled -- see enablePendingPurchases above). It is
             * not complete and no PURCHASED state arrives now, so there is nothing to
             * report or acknowledge -- but the user must be told, or the spinner just
             * stops and they are left staring at the plan screen assuming it failed.
             */
            val hasPending = purchases.any {
                it.purchaseState == Purchase.PurchaseState.PENDING
            }
            if (emitSuccess) {
                // the purchase the user just made is awaiting approval or payment:
                // its attempt ends here, naming the token, which joins the ledger
                // if the purchase completes later
                purchases.firstOrNull { it.purchaseState == Purchase.PurchaseState.PENDING }?.let { pending ->
                    endPurchase { it.fail("pending", pending.purchaseToken) }
                }
            }
            if (hasPending) {
                _purchasePendingSequence.update { it + 1L }
                // the PENDING -> PURCHASED flip can land days later, with the app
                // closed -- hand off to the durable daily reconcile so Play's 3-day
                // auto-refund clock never wins
                PendingPurchaseReconcileWorker.markPendingSeen(context)
            }

            if (updateProgress) {
                setInProgress(false)
            }
            return
        }

        // unacknowledged purchases, and acknowledged ones the server never answered
        // terminally (PurchaseReportPolicy)
        val unacknowledgedPurchases = purchasedSubscriptions.filter {
            PurchaseReporter.actionFor(context, it) != PurchaseReportPolicy.Action.None
        }

        /**
         * Step 1, before any network or billing call: persist the proof and arm the
         * durable backstop. From this moment process death loses nothing -- the
         * worker finds the persisted token (or the still-unacknowledged purchase),
         * reports, then acknowledges.
         */
        if (unacknowledgedPurchases.isNotEmpty()) {
            unacknowledgedPurchases.forEach { PurchaseReporter.persist(context, it) }
            PendingPurchaseReconcileWorker.markPendingSeen(context)
        }

        if (unacknowledgedPurchases.isEmpty()) {
            // every purchase reached a terminal answer in an earlier session:
            // celebrate only what the server credited then
            val creditedPurchase = purchasedSubscriptions.firstOrNull {
                PurchaseReporter.Result(
                    PurchaseReporter.reportedTerminalStatus(context, it.purchaseToken),
                    acknowledged = true
                ).credited
            }
            val credited = creditedPurchase != null
            if (emitSuccess) {
                if (creditedPurchase != null) {
                    endPurchase { it.complete(creditedPurchase.purchaseToken) }
                } else {
                    endPurchase { it.fail("not_credited", purchasedSubscriptions.first().purchaseToken) }
                }
            }
            if (credited) {
                emitSuccessOrRestored(emitSuccess, emitRestored)
            }
            if (updateProgress) {
                setInProgress(false)
            }
            return
        }

        val billingClient = _billingClient.value
        if (billingClient == null) {
            // the proof is persisted and the worker is armed; nothing is lost.
            // Play took the purchase: its attempt completed, and the user is told
            // that it was paid and the plan follows, not that it failed
            if (emitSuccess) {
                endPurchase { it.complete(unacknowledgedPurchases.first().purchaseToken) }
                _purchaseReportDeferredSequence.update { it + 1L }
            }
            if (updateProgress) {
                setInProgress(false)
            }
            return
        }

        val api = (context.applicationContext as? MainApplication)?.api

        viewModelScope.launch {
            var credited = false
            var wrongNetwork = false
            var invalid = false
            var deferred = false
            // the token of the purchase behind each outcome, for the attempt's end
            var creditedToken: String? = null
            var wrongNetworkToken: String? = null
            var invalidToken: String? = null
            var deferredToken: String? = null

            for (purchase in unacknowledgedPurchases) {
                val result = PurchaseReporter.reportAndAcknowledge(
                    context,
                    api,
                    billingClient,
                    purchase
                )
                when (result.outcome) {
                    PurchaseReportPolicy.Outcome.Credited -> {
                        credited = true
                        creditedToken = creditedToken ?: purchase.purchaseToken
                    }
                    PurchaseReportPolicy.Outcome.WrongNetwork -> {
                        wrongNetwork = true
                        wrongNetworkToken = wrongNetworkToken ?: purchase.purchaseToken
                    }
                    PurchaseReportPolicy.Outcome.Invalid -> {
                        invalid = true
                        invalidToken = invalidToken ?: purchase.purchaseToken
                    }
                    PurchaseReportPolicy.Outcome.NotThisNetwork -> Log.i(
                        TAG,
                        "PurchaseReporter: a purchase without an account link is not this network's"
                    )
                    PurchaseReportPolicy.Outcome.Deferred -> {
                        deferred = true
                        deferredToken = deferredToken ?: purchase.purchaseToken
                    }
                }
            }

            // the purchase the user just made ends its attempt: Play took it
            // (credited, or paid with the credit still on its way) or the server
            // refused it. A purchase without an account link is not this
            // network's and leaves the attempt open
            if (emitSuccess) {
                val completedToken = creditedToken ?: deferredToken
                val wrongNetworkRef = wrongNetworkToken
                val invalidRef = invalidToken
                when {
                    completedToken != null -> endPurchase { it.complete(completedToken) }
                    wrongNetworkRef != null -> endPurchase { it.fail("wrong_network", wrongNetworkRef) }
                    invalidRef != null -> endPurchase { it.fail("invalid", invalidRef) }
                }
            }

            if (credited) {
                emitSuccessOrRestored(emitSuccess, emitRestored)
            }
            if (wrongNetwork) {
                _purchaseWrongNetworkSequence.update { it + 1L }
            }
            if (invalid) {
                setChangePlanError(context.getString(R.string.purchase_could_not_be_verified))
            }
            if (deferred && emitSuccess) {
                // only for the interactive purchase path: the user just paid and is
                // watching -- tell them the payment landed and confirmation is on
                // its way. Reconcile-on-start stays quiet; the worker carries it.
                _purchaseReportDeferredSequence.update { it + 1L }
            }

            if (updateProgress) {
                setInProgress(false)
            }
        }
    }

    /**
     * The quiet legacy sweep: report acknowledged purchases the server never
     * answered terminally. Play keeps no record of whether our server saw them, so
     * this is the only path that can still credit a purchase a pre-report build
     * acknowledged while its webhook was lost. Only a fresh credit is news to the
     * user (the restored overlay); already_credited, wrong_network and invalid just
     * set the token's reported-terminal flag so it is never reported again.
     */
    private fun reportAcknowledgedPurchases(purchases: List<Purchase>) {
        purchases.forEach { PurchaseReporter.persist(context, it) }
        PendingPurchaseReconcileWorker.markPendingSeen(context)

        // the proofs are persisted and the worker is armed; nothing is lost
        val billingClient = _billingClient.value ?: return
        val api = (context.applicationContext as? MainApplication)?.api

        viewModelScope.launch {
            var credited = false
            for (purchase in purchases) {
                val result = PurchaseReporter.reportAndAcknowledge(
                    context,
                    api,
                    billingClient,
                    purchase
                )
                if (result.status == com.bringyour.sdk.Sdk.PurchaseReportStatusCredited) {
                    credited = true
                }
            }
            if (credited) {
                _restoredSubscriptionSequence.update { it + 1L }
            }
        }
    }

    /** "Restore purchases" is running: its row shows a spinner and takes no tap. */
    var isRestoringPurchases by mutableStateOf(false)
        private set

    /**
     * Restores the purchases (PurchaseRestorer) on a billing client of its own, so
     * a purchase in progress keeps its. It goes on when the user leaves Settings.
     */
    internal fun restorePurchases(onOutcome: (PurchaseReportPolicy.RestoreOutcome) -> Unit) {
        if (isRestoringPurchases) {
            return
        }
        isRestoringPurchases = true
        viewModelScope.launch {
            val outcome = try {
                PurchaseRestorer.restore(context)
            } finally {
                isRestoringPurchases = false
            }
            onOutcome(outcome)
        }
    }

    private fun emitSuccessOrRestored(emitSuccess: Boolean, emitRestored: Boolean) {
        if (emitSuccess) {
            emitUpgradeSuccessIfNeeded(true)
        } else if (emitRestored) {
            _restoredSubscriptionSequence.update { it + 1L }
        }
    }

    private fun emitUpgradeSuccessIfNeeded(emitSuccess: Boolean) {
        if (emitSuccess) {
            _upgradeSuccessSequence.update { it + 1L }
            viewModelScope.launch {
                _onUpgradeSuccess.emit(Unit)
            }
        }
    }

    /**
     * Backoff before each retry of the store offers query. Play answers
     * SERVICE_UNAVAILABLE (2) for a query it could not complete, which the
     * billing docs call transient and ask to retry with exponential backoff:
     * on a device this happens while the app's own tunnel is coming up at
     * launch (the default network flips under Play's request), and a query
     * that failed once used to leave the picker without a yearly plan for the
     * whole session.
     */
    private val storeOffersRetryBackoffMs = listOf(0L, 1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L)
    private var storeOffersLoaded = false
    private var storeOffersJob: Job? = null

    private val fetchSubscriptionPriceInfo: () -> Unit = {
        loadStoreOffers()
    }

    /**
     * Loads the store offers if they are not loaded yet: the plan picker calls
     * this when it opens, so a query that failed at launch is repeated when the
     * user actually looks at the plans. Reconnects the billing client first when
     * the launch-time connection is gone.
     */
    fun ensureStoreOffersLoaded() {
        if (storeOffersLoaded || storeOffersJob?.isActive == true) {
            return
        }
        val client = _billingClient.value
        if (client == null || !client.isReady) {
            createBillingClientConnection {
                loadStoreOffers()
            }
        } else {
            loadStoreOffers()
        }
    }

    private fun loadStoreOffers() {
        storeOffersJob?.cancel()
        storeOffersJob = viewModelScope.launch {
            val params = QueryProductDetailsParams.newBuilder()
            val productList = listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId("supporter")
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build(),
            )
            params.setProductList(productList)
            var lastResult: BillingResult? = null
            for (backoffMs in storeOffersRetryBackoffMs) {
                delay(backoffMs)
                val client = _billingClient.value
                if (client == null || !client.isReady) {
                    Log.i("PlanViewModel", "play offers query skipped: billing client not connected")
                    return@launch
                }
                val productDetailsResult = client.queryProductDetails(params.build())
                val productDetails = productDetailsResult.productDetailsList?.find { productDetails: ProductDetails ->
                    productDetails.productId == "supporter"
                }
                if (productDetails != null) {
                    storeProductUnavailable = false
                    applyStoreOffers(productDetails)
                    storeOffersLoaded = true
                    return@launch
                }
                if (productDetailsResult.billingResult.responseCode == BillingResponseCode.OK) {
                    // Play answered and lists no Pro subscription for this
                    // account: it does not sell it here (storePaywall). Asking
                    // again would get the same answer.
                    storeProductUnavailable = true
                    Log.i("PlanViewModel", "play lists no supporter subscription for this account")
                    return@launch
                }
                lastResult = productDetailsResult.billingResult
            }
            // one line with what Play answered last, so a device log tells a
            // store-side refusal (response code, e.g. 2 = SERVICE_UNAVAILABLE for a
            // build the store does not recognise) from a missing plan. The picker
            // keeps both plans at the fallback prices and promises no trial.
            Log.i(
                "PlanViewModel",
                "play offers unavailable after ${storeOffersRetryBackoffMs.size} attempts: " +
                    "code=${lastResult?.responseCode} ${lastResult?.debugMessage}",
            )
        }
    }

    private fun applyStoreOffers(productDetails: ProductDetails) {
        val offers = productDetails.subscriptionOfferDetails ?: emptyList()
        storeYearlyPrice = null
        storeMonthlyPrice = null
        storeMonthlyOfferPrices = emptyMap()
        storeYearlyOfferPrices = emptyMap()
        // what Play actually returned for this device and account, so a missing
        // plan can be told apart from a classification bug from a log alone
        Log.i(
            "PlanViewModel",
            "play offers for ${productDetails.productId}: " + offers.joinToString("; ") { offer ->
                "${offer.basePlanId}/${offer.offerId ?: "-"} period=${offerPeriodDays(offer)}d phases=" +
                    offer.pricingPhases.pricingPhaseList.joinToString(",") { "${it.billingPeriod}:${it.formattedPrice}" }
            }.ifEmpty { "none" },
        )
        val planOffers = offers.toPlanOffers()
        // the trial promised from here on is the one Play listed for this account
        storePlanOffers = planOffers
        val monthly = PlanOffers.monthly(planOffers)?.let { offers[it.index] }
            ?: offers.firstOrNull()
        // the yearly offer with the trial when Play returns one; the plain
        // yearly base plan otherwise (the same choice the purchase makes)
        val yearly = PlanOffers.yearly(planOffers)?.let { offers[it.index] }
        // the price is the first paid phase: a free trial phase comes first
        // in the list and reads "Free"
        val monthlyPaid = monthly?.pricingPhases?.pricingPhaseList?.firstOrNull { 0L < it.priceAmountMicros }
        formattedMonthlySubscriptionPrice = monthlyPaid?.formattedPrice ?: FALLBACK_MONTHLY_PRICE
        monthlyPaid?.let {
            storeMonthlyPrice = com.bringyour.network.ui.upgrade.StorePrice(it.priceAmountMicros / 1_000_000.0, it.priceCurrencyCode)
        }
        // a Play answer without a yearly base plan keeps the fallback price: the
        // yearly plan is assumed to exist, and a tap then surfaces the store's
        // error rather than a hidden plan
        // the regular yearly price is the last paid phase: the welcome offer's
        // discounted first year sits in front of it
        val yearlyPaid = yearly?.pricingPhases?.pricingPhaseList?.lastOrNull { 0L < it.priceAmountMicros }
        formattedYearlySubscriptionPrice = yearlyPaid?.formattedPrice ?: FALLBACK_YEARLY_PRICE
        yearlyPaid?.let {
            storeYearlyPrice = com.bringyour.network.ui.upgrade.StorePrice(it.priceAmountMicros / 1_000_000.0, it.priceCurrencyCode)
        }
        // each tagged monthly offer's first paid period: the win-back offer's
        // discounted first month sits in front of the base price
        val tagged = mutableMapOf<String, com.bringyour.network.ui.upgrade.StorePrice>()
        planOffers.filter { it.periodDays in 28..31 && !it.basePlan }.forEach { planOffer ->
            val paid = offers[planOffer.index].pricingPhases.pricingPhaseList.firstOrNull { 0L < it.priceAmountMicros }
                ?: return@forEach
            for (tag in planOffer.tags) {
                tagged.putIfAbsent(tag, com.bringyour.network.ui.upgrade.StorePrice(paid.priceAmountMicros / 1_000_000.0, paid.priceCurrencyCode))
            }
        }
        storeMonthlyOfferPrices = tagged
        // each tagged yearly offer's first paid year: the welcome offer's
        // discounted first year sits between its free phase and the regular
        // price, and it is what the purchase of that offer charges
        val taggedYearly = mutableMapOf<String, com.bringyour.network.ui.upgrade.StorePrice>()
        planOffers.filter { 360 <= it.periodDays && !it.basePlan }.forEach { planOffer ->
            val paid = offers[planOffer.index].pricingPhases.pricingPhaseList.firstOrNull { 0L < it.priceAmountMicros }
                ?: return@forEach
            for (tag in planOffer.tags) {
                taggedYearly.putIfAbsent(tag, com.bringyour.network.ui.upgrade.StorePrice(paid.priceAmountMicros / 1_000_000.0, paid.priceCurrencyCode))
            }
        }
        storeYearlyOfferPrices = taggedYearly
    }

    /** Asks Play for the account's billing country once per connection; the app sends it as the storefront. */
    private fun loadBillingCountry(client: BillingClient) {
        if (billingCountry != null) {
            return
        }
        runCatching {
            client.getBillingConfigAsync(GetBillingConfigParams.newBuilder().build()) { result, config ->
                if (result.responseCode == BillingResponseCode.OK && config != null) {
                    val country = config.countryCode
                    if (!country.isNullOrBlank()) {
                        billingCountry = country.uppercase()
                    }
                } else {
                    Log.i("PlanViewModel", "billing config unavailable: ${result.responseCode} ${result.debugMessage}")
                }
            }
        }.onFailure { Log.i("PlanViewModel", "billing config query failed: ${it.message}") }
    }

    val setInProgress: (Boolean) -> Unit = { ip ->
        inProgress = ip
    }

    val setChangePlanError: (String?) -> Unit = { msg ->
        Log.i("PlanViewModel", "setChangePlanError: $msg")
        changePlanError = msg
    }

    override fun onCleared() {
        _billingClient.value?.endConnection()
        // the app is closing with a purchase still open: no outcome is coming
        endPurchase { it.abandon() }
        super.onCleared()
    }

    init {
        // WorkManager persists the daily reconcile job on its own; this only repairs
        // the case where the job was dropped (e.g. across an app update) while the
        // pending marker survived
        PendingPurchaseReconcileWorker.ensureScheduledIfPendingSeen(context)

        createBillingClientConnection {
            fetchSubscriptionPriceInfo()
        }
    }

}

/**
 * Days in an ISO-8601 period as Play reports billing periods ("P15D", "P2W",
 * "P1M"); null when it cannot be read.
 */
internal fun parseIsoPeriodDays(period: String?): Int? {
    val match = Regex("^P(?:(\\d+)Y)?(?:(\\d+)M)?(?:(\\d+)W)?(?:(\\d+)D)?$").find(period ?: return null) ?: return null
    val (years, months, weeks, days) = match.destructured
    val total = (years.toIntOrNull() ?: 0) * 365 +
        (months.toIntOrNull() ?: 0) * 30 +
        (weeks.toIntOrNull() ?: 0) * 7 +
        (days.toIntOrNull() ?: 0)
    return if (0 < total) total else null
}

/**
 * The billing period of an offer's recurring (paid) phase, in days: the base
 * plan's period, which tells a yearly offer from a monthly one. 0 when unknown.
 */
internal fun offerPeriodDays(offer: com.android.billingclient.api.ProductDetails.SubscriptionOfferDetails): Int {
    val paid = offer.pricingPhases.pricingPhaseList.lastOrNull { 0L < it.priceAmountMicros }
        ?: return 0
    return parseIsoPeriodDays(paid.billingPeriod) ?: 0
}

/** Days of the free phase in front of an offer's paid phases; 0 when it has none. */
internal fun offerFreeDays(offer: com.android.billingclient.api.ProductDetails.SubscriptionOfferDetails): Int {
    val free = offer.pricingPhases.pricingPhaseList.firstOrNull { it.priceAmountMicros == 0L }
        ?: return 0
    return parseIsoPeriodDays(free.billingPeriod) ?: 0
}

/**
 * Play's offers reduced to the picker's decision data, in Play's order. The
 * base plan is the entry without an offer id; an offer's tags are its own,
 * its base plan's left out (Play reports them together).
 */
internal fun List<com.android.billingclient.api.ProductDetails.SubscriptionOfferDetails>.toPlanOffers(): List<PlanOffer> {
    val baseTags = filter { it.offerId == null }.associate { it.basePlanId to it.offerTags.toSet() }
    return mapIndexed { index, offer ->
        val basePlan = offer.offerId == null
        PlanOffer(
            index = index,
            periodDays = offerPeriodDays(offer),
            freeDays = offerFreeDays(offer),
            tags = if (basePlan) offer.offerTags else PlanOffers.ownTags(offer.offerTags, baseTags[offer.basePlanId].orEmpty()),
            basePlan = basePlan,
        )
    }
}

/**
 * Picks the offer to buy for a plan (see [PlanOffers.forPlan]): for the yearly
 * plan the offer with the free trial when Play returns one, so the purchase
 * carries the trial the picker promised; for either plan the offer tagged
 * `preferTag` when Play lists it, and never another tagged offer.
 */
internal fun offerForPlan(
    offers: List<com.android.billingclient.api.ProductDetails.SubscriptionOfferDetails>,
    plan: PlanType,
    preferTag: String? = null,
): com.android.billingclient.api.ProductDetails.SubscriptionOfferDetails? {
    return PlanOffers.forPlan(offers.toPlanOffers(), plan, preferTag)?.let { offers[it.index] }
}
