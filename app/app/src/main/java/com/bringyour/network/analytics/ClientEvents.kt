package com.bringyour.network.analytics

import android.content.Context
import com.bringyour.network.BuildConfig
import com.bringyour.sdk.ClientEvent
import com.bringyour.sdk.ClientEventQueue
import com.bringyour.sdk.PurchaseAttempt
import com.bringyour.sdk.Sdk
import java.util.Locale

/**
 * The app's product events (mmm/onboarding/PLAN.md "Optimization loop"): one
 * queue per app process, owned by MainApplication, and this facade in front of
 * it so a screen never touches the queue or builds an event by hand. Every
 * event comes from an SDK constructor, which is the only way to make one: the
 * schema is closed on the server, and the constructors are what the server
 * accepts.
 *
 * Nothing here blocks: `send` hands the event to the queue, which batches and
 * persists it (30 s, at most 200 per call, three retries, held while there is
 * no signed-in jwt).
 */
object ClientEvents {

    // onboarding step names, in order (index 0..5)
    const val STEP_WELCOME = "welcome"
    const val STEP_USAGE = "usage"
    const val STEP_PROVIDE = "provide"
    const val STEP_REFERRAL = "referral"
    const val STEP_WIDGETS = "widgets"
    const val STEP_OFFER = "offer"

    // widget kinds
    const val WIDGET_DASHBOARD = "dashboard"
    const val WIDGET_GLOBE = "globe"
    const val WIDGET_CONTRACTS = "contracts"
    /** The overview on the home screen, and the same widget on the lock screen or Samsung's cover screen. */
    const val WIDGET_OVERVIEW = "overview"
    const val WIDGET_COVER = "cover"
    const val WIDGET_QUICK_SETTINGS = "quick_settings"

    // the Play product id (the store's product on a purchase event); a coin's
    // is the sdk's CryptoPaymentEventProduct (pro_yearly_<ticker>)
    const val PRODUCT_PLAY_SUPPORTER = "supporter"
    const val PRODUCT_STRIPE_PRO = "pro"

    private const val PREFS = "client_events"

    /**
     * This build's version, as the queue reports it with every event
     * (MainApplication.updateActiveNetworkSpace), and a product-updates
     * consent with its words (SettingsViewModel): one source, so the two
     * never differ.
     */
    val appVersion: String
        get() = BuildConfig.VERSION_NAME

    /** The app's language now, a BCP 47 tag, reported as [appVersion] is. */
    val locale: String
        get() = Locale.getDefault().toLanguageTag()

    @Volatile
    private var queueProvider: () -> ClientEventQueue? = { null }

    @Volatile
    private var appContext: Context? = null

    /** MainApplication installs the provider once the active network space is known. */
    fun install(context: Context, provider: () -> ClientEventQueue?) {
        appContext = context.applicationContext
        queueProvider = provider
    }

    fun send(event: ClientEvent?) {
        if (event == null) {
            return
        }
        queueProvider()?.add(event)
    }

    // ----- onboarding -----

    fun onboardingStepShown(step: String, index: Int, elapsedMs: Long = 0L) =
        send(Sdk.newOnboardingStepShownEvent(step, index.toLong(), elapsedMs))

    fun onboardingStepCompleted(step: String, index: Int, elapsedMs: Long) =
        send(Sdk.newOnboardingStepCompletedEvent(step, index.toLong(), elapsedMs))

    fun onboardingStepSkipped(step: String, index: Int, elapsedMs: Long) =
        send(Sdk.newOnboardingStepSkippedEvent(step, index.toLong(), elapsedMs))

    // ----- the welcome offer -----

    fun offerScreenShown(
        surface: String,
        experiment: String,
        variant: String,
        tier: String,
        priceShown: Double,
        currency: String,
        expiresInS: Long,
    ) = send(Sdk.newOfferScreenShownEvent(surface, experiment, variant, tier, priceShown, currency, expiresInS))

    fun offerCardTapped(plan: String) = send(Sdk.newOfferCardTappedEvent(plan))

    fun offerCtaTapped(plan: String, store: String) = send(Sdk.newOfferCtaTappedEvent(plan, store))

    fun offerDeclined(control: String, elapsedMs: Long) = send(Sdk.newOfferDeclinedEvent(control, elapsedMs))

    /**
     * `offer.screen.eligible`: the onboarding's welcome offer decision
     * (Sdk.welcomeOfferShows), sent in every arm, the holdout too, so the
     * in-app offer experiments count the networks that reached it. None when
     * the offer cannot be shown here in any arm (`available` false); the
     * server keeps the first per network and surface.
     */
    fun offerScreenEligible(surface: String, experiment: String, variant: String, available: Boolean) =
        send(Sdk.newOfferScreenEligibleEvent(surface, experiment, variant, available))

    // ----- the paywall -----

    /**
     * `paywall.shown`: a surface that sells Pro was presented, opened from
     * [entryPoint] (Sdk.PaywallEntryPoint*), about [feature] for a feature gate
     * (Sdk.PaywallFeature*), with the welcome offer on it or not. Once per
     * presentation: the caller guards it.
     */
    fun paywallShown(entryPoint: String, feature: String, offer: Boolean) =
        send(Sdk.newPaywallShownEvent(entryPoint, feature, offer))

    // ----- out of data, and the data and plan alerts (monetize SPEC, server contract 3) -----

    /** `upsell.out_of_data.*` plan: the plan the network was on when it ran out. */
    const val UPSELL_PLAN_FREE = "free"
    const val UPSELL_PLAN_PRO = "pro"

    /** `upsell.out_of_data.*` offer: what the moment offered. */
    const val UPSELL_OFFER_WELCOME = "welcome"
    const val UPSELL_OFFER_TRIAL = "trial"
    const val UPSELL_OFFER_DATA = "data"

    /*
     * The sdk's closed schema has no constructors for these four yet
     * (client_events.go), and an app never builds an event itself. Each is
     * looked up by the name the sdk is asked to give it
     * (NewAlertDataLowShownEvent, NewAlertProEndingShownEvent,
     * NewUpsellOutOfDataShownEvent(plan, offer),
     * NewUpsellOutOfDataTappedEvent(plan, offer); REPORT-android.md), so a
     * build whose sdk has them sends them, and an older one sends nothing.
     * Best effort either way: nothing waits on them.
     */

    /** `alert.data_low.shown`: the low-data banner showed (DataPlanAlerts, at most once a day). */
    fun alertDataLowShown() = send(sdkEvent("newAlertDataLowShownEvent"))

    /** `alert.pro_ending.shown`: the Pro-ending banner showed (DataPlanAlerts, at most once a day). */
    fun alertProEndingShown() = send(sdkEvent("newAlertProEndingShownEvent"))

    /** `upsell.out_of_data.shown`: what running out offered ([plan] UPSELL_PLAN_*, [offer] UPSELL_OFFER_*). */
    fun upsellOutOfDataShown(plan: String, offer: String) =
        send(sdkEvent("newUpsellOutOfDataShownEvent", plan, offer))

    /** `upsell.out_of_data.tapped`: its action was tapped, with the same props. */
    fun upsellOutOfDataTapped(plan: String, offer: String) =
        send(sdkEvent("newUpsellOutOfDataTappedEvent", plan, offer))

    // the sdk's constructor [name] (all String parameters), or null while the
    // sdk has none by that name
    private fun sdkEvent(name: String, vararg args: String): ClientEvent? = runCatching {
        Sdk::class.java
            .getMethod(name, *Array(args.size) { String::class.java })
            .invoke(null, *args) as? ClientEvent
    }.getOrNull()

    // ----- purchases -----

    /**
     * The purchase attempt in flight, one at a time in the app: started by
     * [startPurchase], ended by [endPurchase]. It lives as long as the process,
     * so a screen recreated mid-purchase (a fold, a rotation) still ends it.
     */
    @Volatile
    private var purchaseAttempt: PurchaseAttempt? = null

    /**
     * A purchase attempt (the sdk's PurchaseAttempt) for the purchase the user
     * just committed to: sends its purchase.started, with the attempt's
     * purchase_id, and first abandons an attempt an earlier purchase left open,
     * so every start gets exactly one end. The flow keeps the attempt and ends
     * it with [endPurchase] on every way out.
     */
    fun startPurchase(store: String, product: String, plan: String, trial: Boolean, price: Double, currency: String): PurchaseAttempt {
        val attempt = Sdk.newPurchaseAttempt(store, product, plan, trial, price, currency)
        val previous = synchronized(this) {
            val open = purchaseAttempt
            purchaseAttempt = attempt
            open
        }
        previous?.let { send(it.abandon()) }
        send(attempt.start())
        return attempt
    }

    /** The attempt in flight, for an end observed away from its start; null when none is. */
    fun currentPurchase(): PurchaseAttempt? = purchaseAttempt

    /**
     * Sends [attempt]'s end, the one event [end] builds from it (complete,
     * cancel, fail or abandon; the sdk builds nothing for an attempt already
     * ended), and forgets the attempt.
     */
    fun endPurchase(attempt: PurchaseAttempt?, end: (PurchaseAttempt) -> ClientEvent?) {
        if (attempt == null) {
            return
        }
        synchronized(this) {
            if (purchaseAttempt === attempt) {
                purchaseAttempt = null
            }
        }
        send(end(attempt))
    }

    /**
     * A purchase that completed with no attempt in this process: the Solana Pay
     * wallet an earlier version opened (MainNavHost), and a crypto invoice an
     * earlier session started (CryptoPayViewModel). Every purchase this process
     * starts goes through [startPurchase].
     */
    fun purchaseCompleted(store: String, product: String, plan: String, trial: Boolean, price: Double, currency: String) =
        send(Sdk.newPurchaseCompletedEvent(store, product, plan, trial, price, currency))

    // ----- activation -----

    /**
     * `connect.first`, once per network: the first successful connection this
     * install has seen for the signed-in network. The mark is per network id so
     * a second account on the same phone gets its own first connection.
     */
    fun connectFirst(networkId: String?) {
        val context = appContext ?: return
        if (networkId.isNullOrEmpty()) {
            return
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "connect_first:$networkId"
        if (prefs.getBoolean(key, false)) {
            return
        }
        prefs.edit().putBoolean(key, true).apply()
        send(Sdk.newConnectFirstEvent())
    }

    fun widgetAdded(kind: String) = send(Sdk.newWidgetAddedEvent(kind))

    fun feedbackSubmitted(rating: Int, reason: String, text: String) =
        send(Sdk.newFeedbackSubmittedEvent(rating.toLong(), reason, text))

    fun signupOptoutChanged(productUpdates: Boolean) = send(Sdk.newSignupOptoutChangedEvent(productUpdates))
}
