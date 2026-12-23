package com.bringyour.network.ui.shared.viewmodels

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.network.TAG
import com.bringyour.network.ui.components.LoginMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
    @ApplicationContext private val context: Context,
    private val networkSpaceManagerProvider: NetworkSpaceManagerProvider
): ViewModel() {

    private val _onUpgradeSuccess = MutableSharedFlow<Unit>()
    val onUpgradeSuccess: SharedFlow<Unit> = _onUpgradeSuccess.asSharedFlow()

    private val _upgradeSuccessSequence = MutableStateFlow(0L)
    val upgradeSuccessSequence: StateFlow<Long> = _upgradeSuccessSequence.asStateFlow()
    private var consumedUpgradeSuccessSequence = 0L

    private val _restoredSubscriptionSequence = MutableStateFlow(0L)
    val restoredSubscriptionSequence: StateFlow<Long> = _restoredSubscriptionSequence.asStateFlow()
    private var consumedRestoredSubscriptionSequence = 0L

    /**
     * A purchase the store accepted but has not completed (awaiting approval, or an
     * out-of-band payment). This flavor has no Google Play billing, so it is never
     * emitted here -- the sequence stays 0 and the collector in MainNavHost (which is
     * shared across flavors) simply never fires. It exists so that shared UI can handle
     * the pending case uniformly wherever a store can report it.
     */
    private val _purchasePendingSequence = MutableStateFlow(0L)
    val purchasePendingSequence: StateFlow<Long> = _purchasePendingSequence.asStateFlow()
    private var consumedPurchasePendingSequence = 0L

    /**
     * Play purchase-report outcomes (wrong network / report deferred). Only the Play
     * flavor reports store purchases to the server, so these are never emitted here
     * -- the sequences stay 0 and the shared MainNavHost collectors never fire.
     */
    private val _purchaseWrongNetworkSequence = MutableStateFlow(0L)
    val purchaseWrongNetworkSequence: StateFlow<Long> = _purchaseWrongNetworkSequence.asStateFlow()
    private var consumedPurchaseWrongNetworkSequence = 0L

    private val _purchaseReportDeferredSequence = MutableStateFlow(0L)
    val purchaseReportDeferredSequence: StateFlow<Long> = _purchaseReportDeferredSequence.asStateFlow()
    private var consumedPurchaseReportDeferredSequence = 0L

    val triggerUpgradeSuccess: () -> Unit = {
        _upgradeSuccessSequence.update { it + 1L }
        viewModelScope.launch {
            _onUpgradeSuccess.emit(Unit)
        }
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

    /**
     * Billing errors, surfaced by the shared UI for every flavor. Nothing sets this
     * here today (this flavor has no Google Play billing), but any payment path that
     * fails must be able to put a message in front of the user rather than failing
     * silently — which is what used to happen everywhere.
     */
    var changePlanError by mutableStateOf<String?>(null)
        private set

    val setChangePlanError: (String?) -> Unit = { msg ->
        changePlanError = msg
    }

    /**
     * No Play Billing purchase to re-launch on this flavor, so there is nothing to
     * retry from the error dialog — it offers only Close. A "Try again" button that
     * did nothing would be worse than not offering one.
     */
    val retryUpgrade: (() -> Unit)? = null

    var networkId by mutableStateOf<String?>(null)
        private set

    // fixme: can we pull this from stripe? should we?
    val formattedSubscriptionPrice = "5.00"

    /**
     * The prices the plan picker prints, formatted the way the Play flavor
     * formats its store prices, so every flavor's picker reads the same:
     * yearly is the highlighted default with the free trial, monthly the
     * quiet alternative. They must match the Stripe prices this flavor sells.
     */
    val formattedMonthlySubscriptionPrice = "$5.00"
    val formattedYearlySubscriptionPrice = "$40.00"

    var inProgress by mutableStateOf(false)
        private set

    val setInProgress: (Boolean) -> Unit = { ip ->
        inProgress = ip
    }

    /** The api of the active network space (the purchase requests go through it). */
    val api: com.bringyour.sdk.Api?
        get() = networkSpaceManagerProvider.getNetworkSpace()?.api

    /**
     * This flavor has no store that localizes prices: the picker prints the
     * server's tier figures (PlanPresentation), so these stay null.
     */
    val storeYearlyPrice: com.bringyour.network.ui.upgrade.StorePrice? = null
    val storeMonthlyPrice: com.bringyour.network.ui.upgrade.StorePrice? = null

    /**
     * The store whose win-back offer this flavor shows (mmm/reengagement/
     * PLAN.md "THE STORES"): Stripe, which applies it at checkout, so the
     * picker only prints it. No store offers here: the first month is the
     * tier's monthly price at the offer's discount.
     */
    val winbackStore: String = com.bringyour.sdk.Sdk.WinbackOfferStoreStripe
    val storeMonthlyOfferPrices: Map<String, com.bringyour.network.ui.upgrade.StorePrice> = emptyMap()
    // no store offers here: the welcome offer's first year is the server's (PlanPresentations.build)
    val storeYearlyOfferPrices: Map<String, com.bringyour.network.ui.upgrade.StorePrice> = emptyMap()
    // this flavor does not bill through Google Play: its plans always show (StorePaywallNotice is the Play build's)
    val storePaywall: String = com.bringyour.sdk.Sdk.StorePaywallSell

    /**
     * The yearly plan's free trial on Stripe, in days: the server's, from GET
     * /subscription/stripe/prices as the sdk reads it
     * (Sdk.stripeYearlyTrialDays), the number Checkout and the payment sheet
     * start the subscription with. 0 (no trial and no trial words) until the
     * prices answer, and when they state none (owner 2026-12-08: "Fix now,
     * through the SDK").
     */
    var freeTrialDays by mutableStateOf(0)
        private set

    /**
     * The line about the free trial under the yearly terms, from the same prices
     * (Sdk.stripeTrialNoteKey): the rule beside a trial, or that this account
     * already had its one. "" for no line.
     */
    var trialNoteKey by mutableStateOf("")
        private set

    /** The same prices, for [skipTrialButton]; null until they answer. */
    private var stripePrices by mutableStateOf<com.bringyour.sdk.StripePricesResult?>(null)
    private var freeTrialDaysLoading = false

    /**
     * Reads the trial from the server's prices: at init, and each time a plan
     * picker shows (SubscriptionOptions). A payment since the last read changes
     * the answer: a card year has no trial while time already paid for runs.
     * The app never works the trial out itself. A read that fails keeps the
     * last answer.
     */
    fun refreshFreeTrialDays() {
        if (freeTrialDaysLoading) return
        val signedInApi = api ?: return
        freeTrialDaysLoading = true
        signedInApi.stripePrices("") { result, err ->
            val days = com.bringyour.sdk.Sdk.stripeYearlyTrialDays(if (err == null) result else null).toInt()
            val noteKey = com.bringyour.sdk.Sdk.stripeTrialNoteKey(if (err == null) result else null) ?: ""
            viewModelScope.launch {
                freeTrialDaysLoading = false
                if (err == null) freeTrialDays = days
                if (err == null) trialNoteKey = noteKey
                if (err == null) stripePrices = result
            }
        }
    }

    /**
     * The free trial the plan surfaces promise with the yearly plan, in days,
     * the same call as the Play flavor's: Stripe starts every yearly
     * subscription with the server's trial, whatever the offer.
     */
    @Suppress("UNUSED_PARAMETER")
    fun yearlyTrialDays(preferTag: String?): Int = freeTrialDays

    /** Whether the plans show "Skip the trial and pay now" (Sdk.StripeSkipTrialButton*), for what is chosen on them. */
    fun skipTrialButton(plan: PlanType, byCard: Boolean): String =
        com.bringyour.sdk.Sdk.stripeSkipTrialButton(
            stripePrices,
            if (plan == PlanType.YEARLY) com.bringyour.sdk.Sdk.PlanYearly else com.bringyour.sdk.Sdk.PlanMonthly,
            byCard,
        )

    /**
     * The Stripe payment-link buttons attach `client_reference_id=networkId` -- a
     * payment made without it can never be credited. This used to be derived once at
     * init, so a slow jwt parse or an account switch left the buttons silently
     * no-opping (or worse, crediting the previous account). Re-derived every time the
     * upgrade UI is shown; the buttons stay disabled until it resolves.
     */
    fun refreshNetworkId() {
        val networkSpace = networkSpaceManagerProvider.getNetworkSpace()
        val localState = networkSpace?.asyncLocalState

        localState?.parseByJwt { jwt, success ->
            networkId = if (success) jwt?.networkId?.toString() else null
        }
    }

    init {
        refreshNetworkId()
        refreshFreeTrialDays()
    }
}
