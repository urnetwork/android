package com.bringyour.network.ui.shared.viewmodels

import com.bringyour.network.ui.connection_region.CantReachPrompt
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundWorkOwner
import com.bringyour.network.ForegroundPollingResume
import com.bringyour.network.ForegroundPollingSession
import com.bringyour.network.JwtManager
import com.bringyour.network.ui.account.GuestAccount
import com.bringyour.network.ui.account.beta.BetaAccess
import com.bringyour.network.ui.account.beta.SdkBetaSdk
import com.bringyour.network.ui.shared.models.SectionLoad
import com.bringyour.network.ui.upgrade.CRYPTO_PAY_SUPPORTED
import com.bringyour.network.ui.upgrade.OtherPlanSnapshot
import com.bringyour.network.ui.upgrade.PastDueRenewal
import com.bringyour.network.ui.upgrade.PaymentFailedSnapshot
import com.bringyour.network.ui.upgrade.PlanNotes
import com.bringyour.network.ui.upgrade.StripePurchaseRefusal
import com.bringyour.network.ui.upgrade.StripePurchaseReport
import com.bringyour.network.ui.upgrade.SubscriptionStateText
import com.bringyour.network.ui.upgrade.TrialReminderPlanSnapshot
import com.bringyour.network.ui.upgrade.TrialReminderSnapshot
import com.bringyour.network.ui.upgrade.TrialReminders
import com.bringyour.network.ui.upgrade.TrialStatusSnapshot
import com.bringyour.network.ui.upgrade.planStore
import com.bringyour.network.ui.upgrade.solanaPurchaseEventProduct
import com.bringyour.network.TAG
import com.bringyour.sdk.AuthCodeCreateArgs
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.ExperimentAssignment
import com.bringyour.sdk.ExperimentAssignmentList
import com.bringyour.sdk.OnboardingOffer
import com.bringyour.sdk.OnboardingOfferIssueArgs
import com.bringyour.sdk.OtherPlanNotice
import com.bringyour.sdk.PaymentFailedNotice
import com.bringyour.sdk.WinbackOffer
import com.bringyour.sdk.PriceTier
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Api
import com.bringyour.sdk.PurchaseConfirmationListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.SubscriptionBalanceCallback
import com.bringyour.sdk.SubscriptionBalanceResult
import com.bringyour.sdk.SubscriptionStateListener
import com.bringyour.sdk.SubscriptionStateTracker
import com.bringyour.sdk.BuyProOffer
import com.bringyour.network.ui.upgrade.BuyProSnapshot
import com.bringyour.sdk.TrialReminderPlan
import com.bringyour.sdk.TrialStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlinx.coroutines.isActive

// how long a Pro plan's details stay current, and the wait after a failed read
// (the sdk's SubscriptionStateTracker reads the trial's on the same cadence)
private const val PRO_DETAILS_REFRESH_MILLIS = 6L * 60L * 60L * 1000L
private const val PRO_DETAILS_RETRY_MILLIS = 5L * 60L * 1000L

@HiltViewModel
class SubscriptionBalanceViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    private val jwtManager: JwtManager,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    // the trial reminder's switch and notification (TrialReminders)
    private val trialReminders: TrialReminders,
    // the low-data and Pro-ending alerts (owner D4): this view model hands
    // them the details of a Pro plan (proDetailsRead)
    private val dataPlanAlerts: com.bringyour.network.DataPlanAlerts,
    private val betaAccess: BetaAccess,
): ViewModel(), DefaultLifecycleObserver {

    // the store the plan rows describe (planStore): the current subscription's,
    // null when there is none
    private val _currentStore = MutableStateFlow<String?>(null)
    val currentStore: StateFlow<String?> get() = _currentStore

    /**
     * The onboarding plan data the balance response carries (mmm/onboarding/
     * PLAN.md): the caller's price tier, the welcome offer when one was issued,
     * and the experiment variants per surface. Every plan surface renders from
     * these; the store's localized prices only refine the printed figures.
     */
    private val _priceTier = MutableStateFlow<PriceTier?>(null)
    val priceTier: StateFlow<PriceTier?> = _priceTier.asStateFlow()

    private val _onboardingOffer = MutableStateFlow<OnboardingOffer?>(null)
    val onboardingOffer: StateFlow<OnboardingOffer?> = _onboardingOffer.asStateFlow()

    /**
     * A returning subscriber's win-back offer (mmm/reengagement/PLAN.md "THE
     * STORES"): the monthly plan's first month at a discount on one store,
     * until its deadline. Null when there is none, and from an older server.
     */
    private val _winbackOffer = MutableStateFlow<WinbackOffer?>(null)
    val winbackOffer: StateFlow<WinbackOffer?> = _winbackOffer.asStateFlow()

    private val _experiments = MutableStateFlow<ExperimentAssignments?>(null)
    val experiments: StateFlow<ExperimentAssignments?> = _experiments.asStateFlow()

    /**
     * The last balance the server answered, for flavor code that reads fields
     * this shared view model does not (the non-Play flavors' crypto payment
     * methods and crypto term, src/cryptoPay). One [BalanceAnswer] per answer:
     * the sdk's generated equals compares no list contents, so a state holding
     * the result itself would drop an answer whose lists alone changed.
     */
    private val _balanceAnswer = MutableStateFlow<BalanceAnswer?>(null)
    val balanceAnswer: StateFlow<BalanceAnswer?> = _balanceAnswer.asStateFlow()

    // the device the last balance answer was read from
    private var balanceAnswerDevice: DeviceLocal? = null

    // ----- the subscription state (owner 2026-11-30)

    /*
     * The payment failed notice, the other-plan notice and the free trial's
     * status the plan areas show, and the trial reminder: the sdk's SubscriptionStateTracker, one per
     * signed-in device. It is made for the device signed in and closed when
     * that device goes (a sign-out, or another device). Every balance the app
     * reads from the device goes to it: this view model's, and the ones
     * MainApplication reads elsewhere (addBalanceReadListener). It reads the
     * trial's details itself when due. Its changes come back on any thread and
     * are handled on the main thread, where every field below is read and
     * written.
     *
     * The reminder's plan is applied when the tracker is made, on every change,
     * when the switch changes and when the app resumes. Until the trial is
     * known (SubscriptionState.TrialKnown: the details are read, or the balance
     * shows no plan) the plan leaves the reminder as it is, so one applied at
     * launch never cancels a reminder the details have yet to confirm.
     */
    private var stateTracker: SubscriptionStateTracker? = null
    private var stateTrackerDevice: DeviceLocal? = null
    private var stateTrackerSub: Sub? = null

    private var removeDeviceChangeListener: (() -> Unit)? = null
    private var removeBalanceReadListener: (() -> Unit)? = null

    private val _paymentFailed = MutableStateFlow<PaymentFailedSnapshot?>(null)

    /** The payment failed notice (PaymentPastDueNotice), null for none: the sdk's SubscriptionState.PaymentFailed. */
    val paymentFailed: StateFlow<PaymentFailedSnapshot?> = _paymentFailed.asStateFlow()

    private val _otherPlan = MutableStateFlow<OtherPlanSnapshot?>(null)

    /** The other-plan notice (OtherPlanNotice.kt), null for none or once closed: the sdk's SubscriptionState.OtherPlan. */
    val otherPlan: StateFlow<OtherPlanSnapshot?> = _otherPlan.asStateFlow()

    private val _trialStatus = MutableStateFlow<TrialStatusSnapshot?>(null)

    /** The free trial's status line (TrialStatusLine), null for none: the sdk's SubscriptionState.Trial. */
    val trialStatus: StateFlow<TrialStatusSnapshot?> = _trialStatus.asStateFlow()

    // counts the tracker's changes, and the tracker itself coming and going
    private val _stateTrackerRevision = MutableStateFlow(0L)

    /**
     * The Account screen's button that sells Pro beside the plan
     * (BuyProOffer.kt), null for none: the sdk's BuyProOffer for the plan the
     * app shows. Before a device is signed in there is Get Pro alone, which no
     * read can hide.
     */
    val buyPro: StateFlow<BuyProSnapshot?> = combine(jwtManager.plan, _stateTrackerRevision) { plan, _ ->
        val tracker = stateTracker
        when {
            tracker != null -> tracker.getBuyProOffer(plan.sdkPlan)?.let { buyProSnapshot(it) }
            plan == com.bringyour.network.ShownPlan.Pro -> null
            else -> GET_PRO
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * The line under the button that buys a plan, for the yearly and the
     * monthly one, null for none: it starts when the time already paid for ends
     * (the sdk's BuyProPlanNoteFor, which never says it in a Play build).
     */
    val planNotes: StateFlow<PlanNotes> = _stateTrackerRevision.map {
        PlanNotes(
            yearly = SubscriptionStateText.buyProNote(stateTracker?.getPlanNote(true, true) ?: ""),
            // a month is bought by card alone
            monthly = SubscriptionStateText.buyProNote(stateTracker?.getPlanNote(false, true) ?: ""),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PlanNotes())

    /**
     * A sign out would lose what a guest paid for, so the app asks first
     * (GuestPaidSignOut), also once the request below was put off.
     */
    fun asksBeforeSignOut(): Boolean = stateTracker?.asksBeforeSignOut() ?: false

    /**
     * Whether Pro can be bought for this network (the sdk's CanBuyPro): not for
     * a Team, whose own plan takes its place. Null while no device is signed
     * in, which says nothing. Main thread.
     */
    fun canBuyPro(): Boolean? = stateTracker?.canBuyPro()

    /** A payment for Pro was stopped, since the network is a Team: MainNavHost opens the Team's plan from teamPlanSequence. */
    fun openTeamPlan() {
        _teamPlanSequence.update { it + 1L }
    }

    private val _teamPlanSequence = MutableStateFlow(0L)
    val teamPlanSequence: StateFlow<Long> = _teamPlanSequence.asStateFlow()
    private var consumedTeamPlanSequence = 0L

    /** True the first time it sees [sequence], which it then marks handled. */
    fun consumeTeamPlanSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedTeamPlanSequence) {
            return false
        }
        consumedTeamPlanSequence = sequence
        return true
    }

    private val _guestSignInAsked = MutableStateFlow(false)

    /**
     * A guest that has paid is asked to add a sign-in now (GuestPaidSignInAlert):
     * the sdk's SubscriptionState.GuestSignIn, right after the payment and again
     * at every start, until one is added or the user puts it off.
     */
    val guestSignInAsked: StateFlow<Boolean> = _guestSignInAsked.asStateFlow()

    /** The user put off adding a sign-in: the sdk asks again at the next start. */
    fun putOffGuestSignIn() {
        stateTracker?.putOffGuestSignIn()
    }

    /**
     * The email or phone of [user] whose code completes the sign-in, "" for
     * none: added after the payment, its code never entered. The sdk's
     * GuestSignInCodeUserAuth.
     */
    fun guestSignInCodeUserAuth(user: com.bringyour.sdk.NetworkUser?): String =
        user?.let { stateTracker?.getGuestSignInCodeUserAuth(it) } ?: ""

    /** The Settings switch "Trial reminder", on by default. */
    val trialReminderEnabled: StateFlow<Boolean>
        get() = trialReminders.enabled

    /** The Settings switch changed: stored, and the reminder planned again at once. */
    fun setTrialReminderEnabled(enabled: Boolean) {
        trialReminders.setEnabled(enabled)
        applyTrialReminderPlan()
    }

    /** A screen that shows the plan opened (Account, Settings): the trial's details are read again. */
    fun refreshSubscriptionState() {
        stateTracker?.refresh()
    }

    /**
     * The user closed the other-plan notice: the sdk keeps it closed on this
     * device, and its state comes back without it (subscriptionStateChanged).
     * Off the main thread, since the sdk writes it to disk.
     */
    fun closeOtherPlanNotice() {
        val tracker = stateTracker ?: return
        viewModelScope.launch(Dispatchers.IO) {
            tracker.closeOtherPlanNotice()
        }
    }

    /**
     * Follows the signed-in device: closes the tracker of the one before and
     * makes one for [device], fed the balance read from it so far, or a balance
     * read now, and applies the reminder's plan (the app's launch). A device
     * that is no longer the signed-in one (a newer change is on its way) is
     * passed over. Main thread.
     */
    private fun setStateTrackerDevice(device: DeviceLocal?) {
        if (device !== deviceManager.device || device === stateTrackerDevice) {
            return
        }
        closeStateTracker()
        // another sign-in's details say nothing about this one
        resetProDetails()
        val api = device?.api ?: return
        val tracker = Sdk.newSubscriptionStateTracker(api, CRYPTO_PAY_SUPPORTED)
        stateTracker = tracker
        stateTrackerDevice = device
        stateTrackerSub = tracker.addSubscriptionStateListener(SubscriptionStateListener {
            // on the thread of the call that changed it, or a Go thread:
            // always handled later, on the main thread
            viewModelScope.launch(Dispatchers.Main) {
                if (stateTracker === tracker) {
                    subscriptionStateChanged(tracker)
                }
            }
        })
        _stateTrackerRevision.update { it + 1L }
        val answer = _balanceAnswer.value
        if (answer != null && balanceAnswerDevice === device) {
            tracker.updateBalance(answer.result)
        } else {
            fetchSubscriptionBalance()
        }
        applyTrialReminderPlan()
    }

    private fun closeStateTracker() {
        stateTrackerSub?.close()
        stateTrackerSub = null
        stateTracker?.close()
        stateTracker = null
        stateTrackerDevice = null
        _stateTrackerRevision.update { it + 1L }
        _paymentFailed.value = null
        _otherPlan.value = null
        _trialStatus.value = null
        _guestSignInAsked.value = false
    }

    /** A balance read from [device]: to its tracker, when it is the one signed in. Main thread. */
    private fun updateStateTrackerBalance(device: DeviceLocal?, balance: SubscriptionBalanceResult) {
        if (device != null && device === stateTrackerDevice) {
            stateTracker?.updateBalance(balance)
        }
    }

    /** The tracker's state changed: the plan areas follow it, and the reminder is planned again. Main thread. */
    private fun subscriptionStateChanged(tracker: SubscriptionStateTracker) {
        val state = tracker.state
        _paymentFailed.value = state?.paymentFailed?.let { paymentFailedSnapshot(it) }
        _otherPlan.value = state?.otherPlan?.let { otherPlanSnapshot(it) }
        _trialStatus.value = state?.trial?.let { trialStatusSnapshot(it) }
        _guestSignInAsked.value = state?.guestSignIn == Sdk.GuestSignInAfterPayment
        _stateTrackerRevision.update { it + 1L }
        applyTrialReminderPlan()
    }

    /**
     * Applies the sdk's reminder plan for the switch and the reminder scheduled
     * last (TrialReminders). A tracker whose device has gone plans nothing:
     * the sign-out withdraws the reminder (TrialReminders.signedOut). Main
     * thread.
     */
    private fun applyTrialReminderPlan() {
        val tracker = stateTracker ?: return
        if (stateTrackerDevice !== deviceManager.device) {
            return
        }
        val plan = tracker.trialReminderPlan(trialReminders.enabled.value, trialReminders.scheduledReminderId) ?: return
        trialReminders.apply(trialReminderPlanSnapshot(plan))
    }

    private val _isOpeningUpdatePayment = MutableStateFlow(false)

    /** An "Update payment method" tap is waiting for its one-time auth code. */
    val isOpeningUpdatePayment: StateFlow<Boolean> = _isOpeningUpdatePayment.asStateFlow()

    /**
     * "Update payment method" (PastDueRenewal): creates a one-time auth code
     * (one use, five minutes, as Settings' auth code) and hands [open] ur.io's
     * Manage Subscription signed in with it, on the main thread. When no code
     * can be created (an error, a blank code, or no api yet) [open] gets the
     * page without one, where ur.io asks the user to sign in. A tap while a
     * code is being created does nothing.
     */
    fun openUpdatePayment(open: (url: String) -> Unit) {
        if (_isOpeningUpdatePayment.value) {
            return
        }
        _isOpeningUpdatePayment.value = true

        val opened: (String?) -> Unit = { authCode ->
            viewModelScope.launch {
                _isOpeningUpdatePayment.value = false
                open(PastDueRenewal.manageSubscriptionUrl(authCode))
            }
        }

        val api = deviceManager.device?.api
        if (api == null) {
            opened(null)
            return
        }
        val args = AuthCodeCreateArgs()
        args.durationMinutes = 5.0
        args.uses = 1
        api.authCodeCreate(args) { result, err ->
            val authCode = if (err != null) {
                Log.i(TAG, "update payment auth code error: ${err.message}")
                null
            } else if (result?.error != null) {
                Log.i(TAG, "update payment auth code refused: ${result.error.message}")
                null
            } else {
                result?.authCode
            }
            opened(authCode)
        }
    }

    /**
     * The store's storefront country (Play's billing country on the play
     * flavor), sent with the balance request so the server resolves the tier
     * from it instead of the IP estimate. Null where the app has no store.
     */
    @Volatile
    var storefrontCountry: String? = null
        private set

    fun setStorefrontCountry(country: String?) {
        val normalized = country?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        if (normalized != storefrontCountry) {
            storefrontCountry = normalized
            // re-resolve the tier for the store's country
            fetchSubscriptionBalance()
        }
    }

    /** The in-app offer holdout: the regular picker, no offer, no issue call. */
    val isOfferHoldout: Boolean
        get() = _experiments.value?.isHoldout(Sdk.ExperimentSurfaceOfferInApp) == true

    /** The in-app experiment assignment, for the offer events. */
    val offerExperiment: Pair<String, String>
        get() {
            val a = _experiments.value?.forSurface(Sdk.ExperimentSurfaceOfferInApp)
            return Pair(a?.experimentId ?: "", a?.variant ?: "")
        }

    private var issuingOffer = false

    /** A Solana Pay purchase the wallet was opened for; completed when the poll sees Pro. */
    @Volatile
    private var pendingSolanaPurchase: Pair<String, Double>? = null

    fun expectSolanaPurchase(plan: String, amountUsd: Double) {
        pendingSolanaPurchase = Pair(plan, amountUsd)
    }

    /**
     * Issues the welcome offer for a surface (idempotent on the server; the
     * existing record comes back when one exists) and publishes it. Not called
     * for the holdout. [onSettled] runs on the main thread once the call is
     * answered, or at once when none is made, so a screen can say which offer
     * it showed.
     */
    fun issueOnboardingOffer(surface: String, onSettled: (() -> Unit)? = null) {
        if (issuingOffer || isOfferHoldout) {
            onSettled?.invoke()
            return
        }
        val api = deviceManager.device?.api
        if (api == null) {
            onSettled?.invoke()
            return
        }
        issuingOffer = true
        val args = OnboardingOfferIssueArgs()
        args.surface = surface
        args.storefrontCountry = storefrontCountry ?: ""
        api.onboardingOfferIssue(args) { result, err ->
            val offer = result?.offer
            val refusalMessage = result?.error?.message
            viewModelScope.launch {
                issuingOffer = false
                if (err != null) {
                    CantReachPrompt.shared.report(err)
                    Log.i(TAG, "offer issue error: ${err.message}")
                } else {
                    offer?.let { _onboardingOffer.value = it }
                    // an older server refuses the out_of_data surface ("Unknown
                    // surface"), an expired or held-out offer is not issued
                    // again: the screen keeps the regular trial
                    refusalMessage?.let { Log.i(TAG, "offer issue refused: $it") }
                }
                onSettled?.invoke()
            }
        }
    }

    /**
     * A free network ran out of data (owner D2): Pro first, with the welcome
     * offer. A network never issued the offer is issued it now (surface
     * out_of_data); one with an offer shows it while it is redeemable; any
     * other gets the regular trial. [onSettled] runs on the main thread once
     * the offer the screen shows is known.
     */
    fun issueOutOfDataOffer(isPro: Boolean, onSettled: () -> Unit) {
        if (com.bringyour.network.ui.upgrade.shouldIssueOutOfDataOffer(
                isPro = isPro,
                balanceLoaded = _isInitialized.value,
                offerIssued = _onboardingOffer.value != null,
                offerHoldout = isOfferHoldout,
            )
        ) {
            issueOnboardingOffer(com.bringyour.network.ui.upgrade.OFFER_SURFACE_OUT_OF_DATA, onSettled)
        } else {
            onSettled()
        }
    }

    // ----- the Pro-ending alert (DataPlanAlerts, owner D4)

    /*
     * Whether a Pro plan renews, and when it ends, is in GET /subscription
     * /details, which the plan response does not carry. It is read here while
     * the plan is Pro: at the first Pro balance, when the stores billing the
     * network change, and every PRO_DETAILS_REFRESH_MILLIS. The sdk's
     * SubscriptionStateTracker reads the same details for the trial and keeps
     * them to itself. Main thread.
     */
    private val proDetails = MutableStateFlow<List<com.bringyour.network.ProWindow>?>(null)
    internal val computeProWindows = proDetails.asStateFlow()
    private val proWindows get() = proDetails.value
    private var proDetailsStores = ""
    private var proDetailsReadMillis = 0L
    private var proDetailsRetryAtMillis = 0L
    private var proDetailsReading = false

    private fun resetProDetails() {
        proDetails.value = null
        proDetailsStores = ""
        proDetailsReadMillis = 0L
        proDetailsRetryAtMillis = 0L
    }

    /** A balance read from [device]: the Pro-ending alert follows the plan, and the details are read when due. Main thread. */
    private fun updateProEnding(device: DeviceLocal?, serverIsPro: Boolean, stores: List<String>) {
        if (!serverIsPro) {
            resetProDetails()
            dataPlanAlerts.proDetailsRead(null)
            return
        }
        val now = System.currentTimeMillis()
        // the banner's window moves with the clock between reads
        proWindows?.let { dataPlanAlerts.proDetailsRead(it, now) }
        val storesKey = stores.sorted().joinToString(",")
        val due = proWindows == null ||
            storesKey != proDetailsStores ||
            PRO_DETAILS_REFRESH_MILLIS <= now - proDetailsReadMillis
        if (!due || proDetailsReading || now < proDetailsRetryAtMillis) {
            return
        }
        val api = device?.api ?: return
        proDetailsReading = true
        api.subscriptionDetails(com.bringyour.sdk.SubscriptionDetailsCallback { result, err ->
            // read on the answer's thread: each field is a call over JNI
            val read = if (err == null && result != null) com.bringyour.network.proWindows(result) else null
            viewModelScope.launch(Dispatchers.Main) {
                proDetailsReading = false
                if (device !== deviceManager.device) {
                    return@launch
                }
                if (read == null) {
                    // the last details stay; ask again a little later
                    Log.i(TAG, "[data plan alerts]details unread: ${err?.message}")
                    proDetailsRetryAtMillis = System.currentTimeMillis() + PRO_DETAILS_RETRY_MILLIS
                    return@launch
                }
                proDetailsReadMillis = System.currentTimeMillis()
                proDetailsStores = storesKey
                proDetails.value = read
                if (_hasActiveSubscription.value) {
                    dataPlanAlerts.proDetailsRead(read)
                }
            }
        })
    }

    private val _isInitialized = MutableStateFlow<Boolean>(false)
    val isInitialized: StateFlow<Boolean> get() = _isInitialized

    /**
     * When actively polling for plan subscription change
     */
    private var pollingJob: Job? = null
    private var pollingInterval: Long = 5000 // 5 seconds
    private val pollingSession = ForegroundPollingSession()

    /**
     * Background polling for available bytes
     */
    private var backgroundPollingJob: Job? = null
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private val foregroundWork = ForegroundWorkOwner(
        start = {
            if (isPolling) {
                resumePollingJob()
            } else {
                createBackgroundPollingJob()
            }
        },
        stop = {
            stopBackgroundPolling()
            pausePolling()
        },
    )

    /**
     * The SDK confirmation for Stripe sheet / pay page / checkout-return purchases
     * (PurchaseConfirmation). Its state callbacks arrive on a Go thread and are
     * handed to the main thread here.
     */
    private val purchaseConfirmation = PurchaseConfirmation(
        openSource = { onState ->
            deviceManager.device?.api?.let { api ->
                SdkPurchaseConfirmationSource(api) { state ->
                    viewModelScope.launch { onState(state) }
                }
            }
        },
        onConfirmed = { isPro ->
            isConfirmingPurchase = false
            if (isPro) {
                // the overlay's premium copy reads this; the fetch below refreshes the rest
                _hasActiveSubscription.value = true
            }
            // the overlay celebrates now, or once a held celebration is released
            if (celebrationHold.confirmed()) {
                _purchaseConfirmedSequence.update { it + 1L }
            }
            fetchSubscriptionBalance()
            createBackgroundPollingJob()
        },
        onGaveUp = {
            isConfirmingPurchase = false
            _confirmationTimedOutSequence.update { it + 1L }
            fetchSubscriptionBalance()
            createBackgroundPollingJob()
        },
    )

    /** Whether the overlay celebrates a confirmed purchase now, or once what it waits for is put away. */
    private val celebrationHold = PurchaseCelebrationHold()

    /**
     * The purchase about to be confirmed shows something the buyer must read
     * first (a coin payment's refund code, on its paid confirmation): its
     * celebration waits for [releasePurchaseCelebration]. The confirmation
     * and the balance refresh do not wait.
     */
    fun holdPurchaseCelebration() {
        celebrationHold.hold()
    }

    /**
     * What held the celebration was put away: with [celebrate] (Done), a
     * purchase the server confirmed meanwhile celebrates now, and one still to
     * be confirmed celebrates once it is; without it (a sign-out), it does not.
     */
    fun releasePurchaseCelebration(celebrate: Boolean) {
        if (celebrationHold.release(celebrate)) {
            _purchaseConfirmedSequence.update { it + 1L }
        }
    }

    /** The server confirmed a purchase handed to confirmPurchase: the overlay may celebrate. */
    private val _purchaseConfirmedSequence = MutableStateFlow(0L)
    val purchaseConfirmedSequence: StateFlow<Long> = _purchaseConfirmedSequence.asStateFlow()
    private var consumedPurchaseConfirmedSequence = 0L

    fun consumePurchaseConfirmedSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedPurchaseConfirmedSequence) {
            return false
        }
        consumedPurchaseConfirmedSequence = sequence
        return true
    }

    var isConfirmingPurchase by mutableStateOf(false)
        private set

    /** A purchase UI is opening: load the confirmation baseline before the payment. */
    fun preparePurchaseConfirmation() {
        purchaseConfirmation.prepare()
    }

    /** The purchase UI closed without a purchase. */
    fun cancelPurchaseConfirmation() {
        purchaseConfirmation.cancel()
    }

    /**
     * The purchase UI reported success. Polls until the server confirms; the overlay
     * launches from purchaseConfirmedSequence, the delayed notice from
     * confirmationTimedOutSequence. Without an api there is nothing to confirm
     * against, so the plain bounded poll (and its timeout notice) runs instead.
     */
    fun confirmPurchase() {
        if (purchaseConfirmation.confirm()) {
            isConfirmingPurchase = true
            stopBackgroundPolling()
        } else {
            pollSubscriptionBalance()
        }
    }

    // the subscription id of the card purchase reported last (reportCardPurchase)
    private var reportedCardPurchase = ""

    /**
     * Reports a finished card purchase to the server (StripePurchaseReport), after
     * confirmPurchase, so the confirmation's baseline predates the credit. A credit
     * refreshes the balance at once; a refusal ends the confirmation and shows why
     * ([purchaseRefusal]). [onAnswered] runs once, on the main thread, with the
     * refusal, or null for any other end of the report (credited, still pending,
     * no answer, nothing to report), and the store id the purchase's attempt ends
     * with (the invoice the answer names, else the subscription id): the purchaser
     * ends its purchase attempt with them.
     */
    fun reportCardPurchase(
        api: Api?,
        subscriptionId: String?,
        onAnswered: (refusal: StripePurchaseRefusal?, storeId: String) -> Unit,
    ) {
        val id = subscriptionId?.trim().orEmpty()
        reportedCardPurchase = id
        StripePurchaseReport.report(
            api = api,
            subscriptionId = id,
            onCredited = { storeId ->
                fetchSubscriptionBalance()
                onAnswered(null, storeId)
            },
            onRefused = { refusal, storeId ->
                // the refusal shows only for the purchase reported last; it ends
                // its own purchase's attempt either way
                purchaseRefused(id, refusal)
                onAnswered(refusal, storeId)
            },
            onOther = { storeId -> onAnswered(null, storeId) },
        )
    }

    /**
     * A card purchase the server refused when it was reported: a yearly trial whose
     * card failed its CVC check, or whose bank declined the card check (owner
     * 2026-11-30), gets no Pro, and the card was detached, so nothing is charged.
     * MainNavHost shows it with Try again, which opens Get Pro, where the plan
     * button asks for a new payment sheet. Null when there is none to show.
     */
    var purchaseRefusal by mutableStateOf<StripePurchaseRefusal?>(null)
        private set

    /** False for a refusal of a purchase reported before the latest one, which is left alone. */
    private fun purchaseRefused(subscriptionId: String, refusal: StripePurchaseRefusal): Boolean {
        if (subscriptionId != reportedCardPurchase) {
            // a newer card purchase was reported since: its own answer decides
            Log.i(TAG, "card purchase refusal for an earlier purchase: ${refusal.errorClass}")
            return false
        }
        // the balance never shows a refusal (the trial just never turns Pro), so the
        // confirmation ends here instead of running out with "Payment received"
        purchaseConfirmation.refuse()
        isConfirmingPurchase = false
        purchaseRefusal = refusal
        createBackgroundPollingJob()
        return true
    }

    fun dismissPurchaseRefusal() {
        purchaseRefusal = null
    }

    var isPollingSubscriptionBalance by mutableStateOf(false)
        private set

    private val _isCheckingSolanaTransaction = MutableStateFlow<Boolean>(false)
    val isCheckingSolanaTransaction: StateFlow<Boolean> = _isCheckingSolanaTransaction.asStateFlow()

    val isPolling: Boolean
        get() = _isCheckingSolanaTransaction.value || isPollingSubscriptionBalance || isConfirmingPurchase


    // true while a balance read is in flight (balanceReadGate)
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    // the balance read in flight and its deadline (BalanceReadGate): a read
    // whose answer never comes back fails at its deadline, rather than keep
    // every later read out (monitor alert 213)
    private val balanceReadGate = BalanceReadGate()

    private val _availableBalanceByteCount = MutableStateFlow<Long>(0)
    val availableBalanceByteCount: StateFlow<Long> get() = _availableBalanceByteCount

    var pendingBalanceByteCount by mutableLongStateOf(0)
        private set

    var usedBalanceByteCount by mutableLongStateOf(0)
        private set

    private val _startBalanceByteCount = MutableStateFlow<Long>(0)
    val startBalanceByteCount: StateFlow<Long> get() = _startBalanceByteCount

    var isRefreshingSubscriptionBalance by mutableStateOf(false)
        private set

    private val _errorFetchingSubscriptionBalance = MutableStateFlow(false)
    val errorFetchingSubscriptionBalance: StateFlow<Boolean> = _errorFetchingSubscriptionBalance

    /**
     * The balance figures' load (balanceFiguresLoad): Loading until the first
     * balance, Failed once a read failed or ran past its deadline with none
     * loaded, Loaded from the first balance on. Provided to every usage bar
     * as LocalBalanceFiguresLoad.
     */
    val balanceFiguresLoad: StateFlow<SectionLoad> =
        combine(_balanceAnswer, _errorFetchingSubscriptionBalance) { answer, failed ->
            com.bringyour.network.ui.shared.models.balanceFiguresLoad(loaded = answer != null, readFailed = failed)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SectionLoad.Loading)

    /**
     * The plan the plan cards show (JwtManager.plan, the sdk's decision): Pro or
     * Free as the server answered, else Loading, or Unreachable with a retry
     * (refreshSubscriptionBalance) once a read failed. Never Free before the
     * server said so (support inbox 4074).
     */
    val shownPlan: StateFlow<com.bringyour.network.ShownPlan> = jwtManager.plan

    /**
     * True exactly when the server reports an active subscription
     * (`currentSubscription != null`). This -- not payment evidence, not the jwt's
     * baked-in `pro` claim -- is what the post-purchase overlay is allowed to
     * celebrate. Until it flips true the overlay stays processing-shaped.
     */
    private val _hasActiveSubscription = MutableStateFlow(false)
    val hasActiveSubscription: StateFlow<Boolean> = _hasActiveSubscription.asStateFlow()

    // the server's `guest`: the network has no login method (read from the live
    // auth methods, so it survives the token refresh that clears guest_mode)
    private val _serverGuest = MutableStateFlow(false)
    // a balance (and so the server's `guest`) has loaded at least once
    private val _serverGuestLoaded = MutableStateFlow(false)
    private val _guestCanPay = MutableStateFlow(false)

    /**
     * The server takes a guest's payment (`guest_can_pay`): the guest pays
     * first and adds a sign-in after (guestSignInAsked). False until the server
     * says so, as an older one never does: there the sign-in comes first.
     */
    val guestCanPay: StateFlow<Boolean> = _guestCanPay.asStateFlow()

    // re-signs the jwt for the same network (a converted guest's guest_mode clears)
    val refreshJwt: () -> Unit = {
        deviceManager.device?.refreshToken(0)
    }

    /**
     * A legacy guest network (GuestAccount): the jwt's guest_mode claim or the
     * server's `guest`. While the server refuses its payments (guestCanPay) it
     * adds a sign-in method to this network before it buys.
     */
    val isGuestNetwork: StateFlow<Boolean> = combine(jwtManager.jwtFlow, _serverGuest) { jwt, serverGuest ->
        GuestAccount.isGuest(guestModeClaim = jwt?.guestMode == true, serverGuest = serverGuest)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * Whether `isGuestNetwork` is settled (GuestAccount.guestStatusKnown): a
     * refreshed guest has no claim, so it reads as an account until the first
     * balance load. What opens by itself at startup and sells a plan (the intro
     * funnel) waits for this.
     */
    val guestStatusKnown: StateFlow<Boolean> = combine(jwtManager.jwtFlow, _serverGuestLoaded) { jwt, loaded ->
        GuestAccount.guestStatusKnown(guestModeClaim = jwt?.guestMode == true, serverGuestLoaded = loaded)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * The account name shown with the plan (PlanAccountNameLine, support inbox
     * 6546): the sdk's rule (Sdk.planAccountName) over the signed-in network's
     * name in the jwt and `isGuestNetwork`. Empty for a guest, whose name nobody
     * signs in with, and before a jwt is read.
     */
    val planAccountName: StateFlow<String> = combine(jwtManager.jwtFlow, isGuestNetwork) { jwt, guest ->
        Sdk.planAccountName(jwt?.networkName ?: "", guest)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    /**
     * The server refused a payment sheet or a Solana payment intent with
     * `guest_sign_in_required` (GuestAccount.purchaseRefusal): the network is a
     * guest the app did not know about. The refusal reads the same live auth
     * methods as the balance's `guest`, so the network is marked a guest now
     * (the next balance read keeps it so until a sign-in method is added), and
     * MainNavHost opens the add-sign-in sheet from guestSignInRequiredSequence.
     */
    fun guestSignInRequired() {
        _serverGuest.value = true
        _serverGuestLoaded.value = true
        // refused as a guest, whatever the last balance said
        _guestCanPay.value = false
        _guestSignInRequiredSequence.update { it + 1L }
    }

    private val _guestSignInRequiredSequence = MutableStateFlow(0L)
    val guestSignInRequiredSequence: StateFlow<Long> = _guestSignInRequiredSequence.asStateFlow()
    private var consumedGuestSignInRequiredSequence = 0L

    /**
     * True the first time it sees [sequence] of a refusal, which it then marks
     * handled, so the add-sign-in sheet opens once per refusal.
     */
    fun consumeGuestSignInRequiredSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedGuestSignInRequiredSequence) {
            return false
        }
        consumedGuestSignInRequiredSequence = sequence
        return true
    }

    /**
     * The confirmation poll ran out its budget (2 minutes) without the server
     * confirming. This used to die as a single log line ("polling timed out") while
     * the user sat on a "You're premium." overlay backed by nothing. Consumed-sequence
     * pattern, same as PlanViewModel's error/pending sequences: the collector in
     * MainNavHost shows a dialog saying the payment was received and the plan will
     * update by itself.
     *
     * Only bumped for polls started with payment evidence (pollSubscriptionBalance),
     * never for the speculative solana check, where "payment received" would be a lie.
     */
    private val _confirmationTimedOutSequence = MutableStateFlow(0L)
    val confirmationTimedOutSequence: StateFlow<Long> = _confirmationTimedOutSequence.asStateFlow()
    private var consumedConfirmationTimedOutSequence = 0L

    fun consumeConfirmationTimedOutSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedConfirmationTimedOutSequence) {
            return false
        }
        consumedConfirmationTimedOutSequence = sequence
        return true
    }

    /**
     * The Solana return-path check (SolanaPaymentCheck): passed the old 20 s cap
     * without the payment landing, so the user is told it is still checking; and
     * ran out its two minutes, so the user gets the confirmation-delayed notice
     * instead of silence. Consumed-sequence pattern, like the timeout above.
     */
    private val _solanaStillCheckingSequence = MutableStateFlow(0L)
    val solanaStillCheckingSequence: StateFlow<Long> = _solanaStillCheckingSequence.asStateFlow()
    private var consumedSolanaStillCheckingSequence = 0L

    fun consumeSolanaStillCheckingSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedSolanaStillCheckingSequence) {
            return false
        }
        consumedSolanaStillCheckingSequence = sequence
        return true
    }

    private val _solanaCheckTimedOutSequence = MutableStateFlow(0L)
    val solanaCheckTimedOutSequence: StateFlow<Long> = _solanaCheckTimedOutSequence.asStateFlow()
    private var consumedSolanaCheckTimedOutSequence = 0L

    fun consumeSolanaCheckTimedOutSequence(sequence: Long): Boolean {
        if (sequence == 0L || sequence <= consumedSolanaCheckTimedOutSequence) {
            return false
        }
        consumedSolanaCheckTimedOutSequence = sequence
        return true
    }

    private var solanaStillCheckingShown = false

    // ends the persisted pending payment once the check reaches an end
    private var solanaCheckFinished: (() -> Unit)? = null

    val setErrorReachingSubscriptionBalance: (Boolean) -> Unit = {
        _errorFetchingSubscriptionBalance.value = it
    }

    val refreshSubscriptionBalance: () -> Unit = {
        if (!isRefreshingSubscriptionBalance) {
            isRefreshingSubscriptionBalance = true
            fetchSubscriptionBalance()
        }
    }

    val fetchSubscriptionBalance: () -> Unit = fetch@{

        /**
         * If the device or its api is not up yet, the call below dispatches
         * nothing and no callback ever arrives. A read begun then would stay in
         * flight until its deadline, and both poll loops and every refresh with
         * it, so none begins: the caller polls again shortly.
         */
        // the device read from: its answer goes to that device's subscription state alone
        val device = deviceManager.device
        val api = device?.api
        if (api == null) {
            isRefreshingSubscriptionBalance = false
            return@fetch
        }

        // one read in flight: its answer, or its deadline, serves a caller meanwhile
        val read = balanceReadGate.begin()
        if (read == 0L) {
            return@fetch
        }
        _isLoading.value = true

        // 20 s and then a verdict: a read whose answer never comes back fails
        // here, and the next poll or Try again starts another. Ended by the
        // read's answer.
        val deadline = viewModelScope.launch {
            delay(BalanceReadGate.DEADLINE_MILLIS)
            expireBalanceRead(read)
        }

        // Capture the sign-in at dispatch, before the response can be
        // held by the UI and replayed across accounts.
        val betaRead = betaAccess.beginPlanRead()
        api.subscriptionBalanceForStorefront(storefrontCountry ?: "", SubscriptionBalanceCallback { result, err ->

            deadline.cancel()
            // a failure its deadline reported already, or a balance
            // older than the one shown: dropped, here and below
            if (balanceReadGate.answered(read, err == null && result != null) == BalanceReadGate.Answer.Drop) {
                return@SubscriptionBalanceCallback
            }

            // the answer's fields, read here on the callback's thread: each
            // is a call over JNI, some 30 with the lists (factury
            // crash/android A12)
            val answer = if (err == null && result != null) BalanceReading(result) else null

            viewModelScope.launch {
                // a late answer leaves a newer read in flight
                _isLoading.value = balanceReadGate.inFlight
                if (err != null) {
                    CantReachPrompt.shared.report(err)

                    isRefreshingSubscriptionBalance = false
                    _errorFetchingSubscriptionBalance.value = true
                    // the plan stays the server's last answer, or shows the
                    // failure with a retry: never Free (support inbox 4074)
                    jwtManager.balanceFailed()

                } else {

                    if (answer == null) {
                        isRefreshingSubscriptionBalance = false
                        // a failed read, with no error: the figures fail too
                        _errorFetchingSubscriptionBalance.value = true
                        jwtManager.balanceFailed()
                        return@launch
                    }

                    /**
                     * The server is the source of truth for Pro, and
                     * `currentSubscription` is non-null exactly when the network is
                     * Pro. The jwt's `pro` claim is baked in when the token is
                     * issued, so it goes stale on both an upgrade and a lapse. The
                     * sdk decides when to refresh the token (below).
                     *
                     * The downgrade case used to be unreachable: it lived inside
                     * `currentSubscription?.plan?.let`, which does not run precisely
                     * when the user is no longer pro. A lapsed subscriber kept
                     * showing "Supporter", kept Pro behavior, and kept the upgrade
                     * CTA hidden until the app was relaunched.
                     */
                    val serverIsPro = answer.isPro
                    _hasActiveSubscription.value = serverIsPro
                    _serverGuest.value = answer.guest
                    _serverGuestLoaded.value = true
                    _guestCanPay.value = answer.guestCanPay
                    if (serverIsPro) {
                        pendingSolanaPurchase?.let { (plan, amountUsd) ->
                            pendingSolanaPurchase = null
                            // a USDC year: the flavor's product for it (pro_yearly_usdc);
                            // none on Play, which records no Solana purchase
                            solanaPurchaseEventProduct()?.let { product ->
                                com.bringyour.network.analytics.ClientEvents.purchaseCompleted(
                                    Sdk.EventStoreSolana,
                                    product,
                                    plan, false, amountUsd, "USD",
                                )
                            }
                        }
                    }
                    val provideControlMode = deviceManager.provideControlMode
                    val sync = ProStatusSync.plan(provideControlMode)
                    if (sync.provideControlMode != provideControlMode) {
                        deviceManager.provideControlMode = sync.provideControlMode
                    }
                    // The sdk decides the refresh (SubscriptionProTracker): one per
                    // stored jwt. The refresh renews the client token and leaves the
                    // stored jwt, and its stale claim, as it was, so asking whenever
                    // the two disagreed refreshed on every poll (support inbox 8211).
                    // Through JwtManager, so the Pro the screens show follows the
                    // server's answer (support inbox 8259).
                    if (jwtManager.balanceLoaded(serverIsPro)) {
                        deviceManager.device?.refreshToken(0)
                    }

                    // the store the plan rows describe: a gift's year of Pro,
                    // unless a store subscription still charging overlaps it
                    // (planStore), whose manage control then stays
                    val activeStores = answer.activeStores
                    _currentStore.value = planStore(answer.currentStore, activeStores)
                    // a year of Pro that will not renew, ending soon (owner D4)
                    updateProEnding(device, serverIsPro, activeStores)

                    // the onboarding plan data: absent on an older server
                    answer.priceTier?.let { _priceTier.value = it }
                    _onboardingOffer.value = answer.onboardingOffer
                    _winbackOffer.value = answer.winbackOffer
                    answer.experiments?.let { _experiments.value = it }
                    _balanceAnswer.value = BalanceAnswer(answer.result)
                    balanceAnswerDevice = device
                    if (betaRead != null && device === deviceManager.device) {
                        betaRead(SdkBetaSdk.earlyAccessFromPlan(answer.result, deviceManager.jwtFlow.value?.guestMode == true))
                    }

                    // every balance read goes to the subscription state of the
                    // device it was read from (SubscriptionStateTracker.UpdateBalance)
                    updateStateTrackerBalance(device, answer.result)

                    _availableBalanceByteCount.value = answer.balanceByteCount
                    pendingBalanceByteCount = answer.openTransferByteCount
                    _startBalanceByteCount.value = answer.startBalanceByteCount
                    usedBalanceByteCount = answer.usedBalanceByteCount

                    // the Home Screen dashboard's balance bar reads this snapshot; the
                    // widget writer refreshes it on its own slow cadence, the app on every fetch
                    (appContext.applicationContext as? com.bringyour.network.MainApplication)
                        ?.widgetSnapshotWriter
                        ?.publishBalance(
                            com.bringyour.network.widgets.WidgetBalanceSnapshot(
                                updatedAtMillis = System.currentTimeMillis(),
                                startBalanceByteCount = answer.startBalanceByteCount,
                                balanceByteCount = answer.balanceByteCount,
                                openTransferByteCount = answer.openTransferByteCount,
                                isPro = serverIsPro,
                            )
                        )
                    _errorFetchingSubscriptionBalance.value = false
                }

                isRefreshingSubscriptionBalance = false
                if (!_isInitialized.value) {
                    _isInitialized.value = true
                }

            }

            // little data left: the sdk decides and MainApplication shows
            // it, after the balance above. Here on the callback's thread,
            // as the sdk reads and writes its local state
            if (err == null && result != null) {
                val application = appContext.applicationContext as? com.bringyour.network.MainApplication
                application?.showLowDataWarningForBalance(result)
                // and the re-engagement test's arm and "what changed" items
                application?.reengage?.planAnswered(result)
            }

        })

    }

    /**
     * Read [read]'s deadline passed: when it is still the read in flight it is
     * given up as failed, as an error answer is, and the next read may begin.
     * Main thread.
     */
    private fun expireBalanceRead(read: Long) {
        if (!balanceReadGate.expire(read)) {
            return
        }
        Log.i(TAG, "[balance] fetch failed: no answer after ${BalanceReadGate.DEADLINE_MILLIS / 1000}s")
        _isLoading.value = false
        isRefreshingSubscriptionBalance = false
        _errorFetchingSubscriptionBalance.value = true
        // the plan stays the server's last answer, or shows the failure with a
        // retry: never Free (support inbox 4074)
        jwtManager.balanceFailed()
        if (!_isInitialized.value) {
            _isInitialized.value = true
        }
    }

    /** A read started before a request or leave cannot confirm its outcome. */
    val refreshAfterBetaChange: () -> Unit = {
        viewModelScope.launch {
            isLoading.first { !it }
            fetchSubscriptionBalance()
        }
    }

    private val isSupporterWithBalance: () -> Boolean = {
        // the sdk's Pro: the server's answer once a balance loaded. The stored
        // jwt's claim stays stale until that jwt renews, which kept the poll
        // running after an upgrade.
        val currentIsPro = jwtManager.proTracker.isPro

        currentIsPro && _availableBalanceByteCount.value > 0
    }

    /**
     * This is used when we have evidence of a payment (ie Stripe, Apple, Play)
     */
    fun pollSubscriptionBalance(maxDurationMs: Long = 120_000L) {

//        if (isPolling) return
        if (isPollingSubscriptionBalance) return

        isPollingSubscriptionBalance = true
        startPolling(maxDurationMs)
    }

    /**
     * When we regain focus from a wallet, and there is a solana payment reference id (in SolanaPaymentViewModel), start polling
     * This is different than pollSubscriptionBalance, as do not know if the user submitted a transaction or not
     * So we want to display a different pending message. The check runs for up to
     * two minutes (finality plus webhook latency); `onFinished` runs once it is
     * confirmed or timed out, not when it is merely paused.
     */
    fun pollSolanaTransaction(
        maxDurationMs: Long = SolanaPaymentCheck.MAX_DURATION_MILLIS,
        onFinished: () -> Unit = {},
    ) {
        if (isPolling) return

        _isCheckingSolanaTransaction.value = true
        solanaStillCheckingShown = false
        solanaCheckFinished = onFinished
        startPolling(maxDurationMs)
    }

    private fun emitSolanaNotice(expired: Boolean) {
        if (!_isCheckingSolanaTransaction.value) {
            return
        }
        val notice = SolanaPaymentCheck.noticeFor(
            elapsedMillis = pollingSession.elapsedMillis(),
            expired = expired,
            confirmed = _hasActiveSubscription.value || isSupporterWithBalance(),
            stillCheckingShown = solanaStillCheckingShown,
        )
        when (notice) {
            SolanaPaymentCheck.Notice.StillChecking -> {
                solanaStillCheckingShown = true
                _solanaStillCheckingSequence.update { it + 1L }
            }
            SolanaPaymentCheck.Notice.TimedOut -> _solanaCheckTimedOutSequence.update { it + 1L }
            SolanaPaymentCheck.Notice.None -> Unit
        }
    }

    private fun finishSolanaCheck() {
        if (!_isCheckingSolanaTransaction.value) {
            return
        }
        val onFinished = solanaCheckFinished
        solanaCheckFinished = null
        onFinished?.invoke()
    }

    private fun startPolling(maxDurationMs: Long) {
        pollingSession.start(maxDurationMs)
        if (processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            resumePollingJob()
        } else {
            // the time limit counts only time in the foreground
            pollingSession.pause()
        }
    }

    private fun resumePollingJob() {
        pollingJob?.cancel()
        when (pollingSession.resume()) {
            ForegroundPollingResume.INACTIVE -> return
            ForegroundPollingResume.EXPIRED -> {
                // Observe a webhook that landed while backgrounded before
                // ending the bounded confirmation session.
                fetchSubscriptionBalance()
                emitConfirmationTimedOutIfUnconfirmed()
                emitSolanaNotice(expired = true)
                finishSolanaCheck()
                stopPolling()
                return
            }
            ForegroundPollingResume.ACTIVE -> Unit
        }

        pollingJob = viewModelScope.launch {
            fetchSubscriptionBalance()
            if (isSupporterWithBalance()) {
                finishSolanaCheck()
                stopPolling()
                return@launch
            }

            while (isPolling && isActive && !pollingSession.hasExpired()) {

                delay(pollingInterval)
                fetchSubscriptionBalance()
                if (isSupporterWithBalance()) {
                    finishSolanaCheck()
                    stopPolling()
                    break
                }
                emitSolanaNotice(expired = false)
            }

            if (isPolling) {
                Log.i(TAG, "polling timed out")
                emitConfirmationTimedOutIfUnconfirmed()
                emitSolanaNotice(expired = true)
                finishSolanaCheck()
                stopPolling()
            }
        }
    }

    /**
     * The poll gave up. If it was backed by payment evidence and the server still has
     * not confirmed, that must reach the user as more than a log line. (The last
     * fetch may still be in flight -- the dialog copy tolerates the race: "your plan
     * will update automatically".)
     */
    private fun emitConfirmationTimedOutIfUnconfirmed() {
        if (isPollingSubscriptionBalance &&
            !_hasActiveSubscription.value &&
            !isSupporterWithBalance()
        ) {
            _confirmationTimedOutSequence.update { it + 1L }
        }
    }

    fun createBackgroundPollingJob() {
        if (isPolling) {
            return
        }
        backgroundPollingJob?.cancel()
        backgroundPollingJob = viewModelScope.launch {

            fetchSubscriptionBalance()

            while (isActive) {
                delay(60_000) // poll every minute
                fetchSubscriptionBalance()
                if (isSupporterWithBalance()) {

                    stopBackgroundPolling()
                    break
                }
            }
        }
    }

    fun stopBackgroundPolling() {
        backgroundPollingJob?.cancel()
        backgroundPollingJob = null
    }

    private fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
        pollingSession.stop()
        isPollingSubscriptionBalance = false
        _isCheckingSolanaTransaction.value = false
    }

    private fun pausePolling() {
        pollingJob?.cancel()
        pollingJob = null
        pollingSession.pause()
    }

    init {
        processLifecycle.addObserver(this)
        val foreground = processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        foregroundWork.setForeground(foreground)
        purchaseConfirmation.setForeground(foreground)
        // the subscription state follows the signed-in device; the device
        // changes on any thread and is followed on the main thread
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { next ->
            viewModelScope.launch(Dispatchers.Main) { setStateTrackerDevice(next) }
        }
        // and takes the balances the app reads outside this view model: the
        // start connect read and the widgets' (on the main thread)
        removeBalanceReadListener = (appContext.applicationContext as? com.bringyour.network.MainApplication)
            ?.addBalanceReadListener { device, balance -> updateStateTrackerBalance(device, balance) }
    }

    override fun onStart(owner: LifecycleOwner) {
        foregroundWork.setForeground(true)
        purchaseConfirmation.setForeground(true)
    }

    override fun onResume(owner: LifecycleOwner) {
        // back in front, or back from the permission prompt: notifications may
        // have been allowed meanwhile, and a reminder they held back is
        // scheduled now
        applyTrialReminderPlan()
    }

    override fun onStop(owner: LifecycleOwner) {
        foregroundWork.setForeground(false)
        purchaseConfirmation.setForeground(false)
    }

    override fun onCleared() {
        processLifecycle.removeObserver(this)
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        removeBalanceReadListener?.invoke()
        removeBalanceReadListener = null
        closeStateTracker()
        purchaseConfirmation.close()
        foregroundWork.close()
        stopPolling()
        stopBackgroundPolling()
        super.onCleared()
    }

}

/**
 * The fields of a balance answer the view model shows, copied on the answer's
 * thread. The offers and the price tier stay the sdk's objects: the plan
 * screens hand them back to it.
 */
private class BalanceReading(val result: SubscriptionBalanceResult) {
    val isPro: Boolean
    val currentStore: String?
    val guest = result.guest
    val guestCanPay = result.guestCanPay
    val activeStores: List<String> = result.subscriptions?.let { subscriptions ->
        (0 until subscriptions.len()).mapNotNull { i -> subscriptions.get(i)?.store }
    } ?: emptyList()
    val priceTier: PriceTier? = result.priceTier
    val onboardingOffer = result.onboardingOffer
    val winbackOffer = result.winbackOffer
    val experiments: ExperimentAssignments? = result.experiments?.let { ExperimentAssignments(it) }
    val balanceByteCount = result.balanceByteCount
    val openTransferByteCount = result.openTransferByteCount
    val startBalanceByteCount = result.startBalanceByteCount

    // the sdk's rule, never below 0
    val usedBalanceByteCount = Sdk.usedBalanceByteCount(result)

    init {
        val currentSubscription = result.currentSubscription
        isPro = currentSubscription != null
        currentStore = currentSubscription?.store
    }
}

/**
 * One balance answer (SubscriptionBalanceViewModel.balanceAnswer). Deliberately
 * not a data class: each answer is a new value, whatever the generated equals
 * of the result says.
 */
class BalanceAnswer(val result: SubscriptionBalanceResult)

/**
 * The plan response's experiment assignments (SubscriptionBalanceViewModel.experiments),
 * equal when their assignments are. The sdk's list is a gomobile list, whose
 * generated equals compares no contents, so a state flow holding the list itself
 * kept the first answer's assignments. The lookups read the sdk's list.
 */
class ExperimentAssignments(private val list: ExperimentAssignmentList) {
    // each assignment's surface, experiment and variant, in the list's order
    private val assignments: List<List<String>> =
        (0 until list.len()).mapNotNull { list.get(it) }.map { listOf(it.surface, it.experimentId, it.variant) }

    fun forSurface(surface: String): ExperimentAssignment? = list.forSurface(surface)

    fun variantForSurface(surface: String): String = list.variantForSurface(surface)

    fun isHoldout(surface: String): Boolean = list.isHoldout(surface)

    override fun equals(other: Any?): Boolean =
        other is ExperimentAssignments && other.assignments == assignments

    override fun hashCode(): Int = assignments.hashCode()
}

/** The sdk's payment failed notice as plain values. */
private fun paymentFailedSnapshot(notice: PaymentFailedNotice): PaymentFailedSnapshot = PaymentFailedSnapshot(
    messageKey = notice.messageKey ?: "",
    retryUrl = notice.retryUrl ?: "",
    cryptoOffered = notice.cryptoOffered,
)

/** The sdk's other-plan notice as plain values. */
private fun otherPlanSnapshot(notice: OtherPlanNotice): OtherPlanSnapshot = OtherPlanSnapshot(
    messageKey = notice.messageKey ?: "",
    renewalOff = notice.renewalOff,
    cancelUrl = notice.cancelUrl ?: "",
    cancelOnUrIo = notice.cancelOnUrIo,
)

// the button of a network without Pro, before the sdk's tracker is there
private val GET_PRO = BuyProSnapshot(
    kind = Sdk.BuyProKindGetPro,
    labelKey = Sdk.BuyProLabelGetPro,
    noteKey = "",
    cryptoOnly = false,
)

/** The sdk's button that sells Pro as plain values. */
private fun buyProSnapshot(offer: BuyProOffer): BuyProSnapshot = BuyProSnapshot(
    kind = offer.kind ?: "",
    labelKey = offer.labelKey ?: "",
    noteKey = offer.noteKey ?: "",
    cryptoOnly = offer.cryptoOnly,
)

/** The sdk's trial status as plain values. */
private fun trialStatusSnapshot(trial: TrialStatus): TrialStatusSnapshot = TrialStatusSnapshot(
    endTimeMillis = trial.endTimeMillis,
    hasPrice = trial.hasPrice,
    priceAmountMicros = trial.priceAmountMicros,
    priceCurrency = trial.priceCurrency ?: "",
    messageKey = trial.messageKey ?: "",
)

/** The sdk's reminder plan as plain values; a reminder without its trial has nothing to say, so none. */
private fun trialReminderPlanSnapshot(plan: TrialReminderPlan): TrialReminderPlanSnapshot = TrialReminderPlanSnapshot(
    action = plan.action ?: "",
    reminder = plan.reminder?.let { reminder ->
        reminder.trial?.let { trial ->
            TrialReminderSnapshot(
                id = reminder.id ?: "",
                fireTimeMillis = reminder.fireTimeMillis,
                trial = trialStatusSnapshot(trial),
                titleKey = reminder.titleKey ?: "",
                bodyKey = reminder.bodyKey ?: "",
            )
        }
    },
    cancelId = plan.cancelId ?: "",
)

/** PurchaseConfirmation.Source over the SDK's SubscriptionBalanceViewController. */
private class SdkPurchaseConfirmationSource(
    api: Api,
    onState: (String) -> Unit,
) : PurchaseConfirmation.Source {
    private val controller = Sdk.newSubscriptionBalanceViewController(api)
    private val listenerSub = controller.addPurchaseConfirmationListener(
        PurchaseConfirmationListener { state -> onState(state) }
    )

    override fun start() = controller.start()

    override fun setForeground(foreground: Boolean) = controller.setForeground(foreground)

    override fun startPurchaseConfirmation() = controller.startPurchaseConfirmation()

    override fun clearPurchaseConfirmation() = controller.clearPurchaseConfirmation()

    override fun isPro(): Boolean = controller.isPro

    override fun close() {
        listenerSub.close()
        controller.stop()
        controller.close()
    }
}
