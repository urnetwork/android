package com.bringyour.network.ui.bot.balance

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.BuildConfig
import com.bringyour.network.DeviceManager
import com.bringyour.network.ProWindow
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.apiPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarComputePlansListener
import com.bringyour.sdk.SidecarComputePlansSnapshot
import com.bringyour.sdk.SidecarComputePlansViewController
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What a screen asks of the plan sheets. */
internal interface PlanSheets : PaygoActions {
    val ui: PlansUi

    /** Opens a sheet (Sdk.SidecarComputeSheet*), or with "" the one [action] needs. */
    fun open(sheet: String, action: String)
    fun openEnclave(indexer: Boolean, why: Int = 0)
    fun openRequest(key: String)
    fun advanceSuggestion(suggestion: String, used: Boolean)

    /** Opens the page where a renewal is ended ([ProRenewal.market]). It ends nothing by itself. */
    fun manageRenewal(market: String)

    /** A page that says something of the plans shows: they are read also where this phone runs no Sidecar. */
    fun need()
}

/** What the account's own sign-in is for. */
internal enum class AccountAsk(val words: Int) { Buy(R.string.compute_buy_sign_in), Paygo(R.string.compute_paygo_sign_in) }

/** What a person does on a plan sheet. Each is the controller's own action. */
internal interface PlanSheetActions {
    /** The sheet's one button, with the offer it was drawn with. */
    fun next(offerId: String)

    /** The person says to pay a second time: the sheet then sells again, and nothing is bought by this. */
    fun payAgain(purchaseId: Long)
    fun openSupport()
    fun dismiss()
    fun cancelStart()
    fun refresh()
    fun open(sheet: String, action: String)
    fun choose(plan: String)
    fun setCredits(credits: Long)
    fun setMethod(method: String)
    fun openPage(url: String)

    fun setName(name: String)
    fun setShape(shape: String)
    fun chooseSeller(provider: String)
    fun setReserve(reserve: Boolean)
    fun chooseEnclave(enclaveId: String)
    fun searchSellers(search: String)
    fun moreSellers()
    fun openCloud(indexer: Boolean)
    fun manageRenewal(market: String)
}

/**
 * The page of the plan sheets over the signed-in shell. A phone closes the
 * Sidecar while a browser, a wallet or a mail app is in front, so what the
 * controller keeps over that is written at each change and given back at the
 * next opening. Main thread.
 */
@HiltViewModel
internal class PlansViewModel @Inject constructor(
    @ApplicationContext private val app: Context,
    private val gate: SidecarAppGate,
    host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val devices: DeviceManager,
) : ViewModel(), PlanSheets, PlanSheetActions {

    /** What a controller was opened with, and for whom what it keeps is written. */
    internal class Opened(val memberKey: String, val controller: SidecarComputePlansViewController, val api: () -> Api?) {
        var savedState = ""
        var savedSuggestion = ""
    }

    private val onSidecar = sidecarPage(host, access, ::open, { PlansController(it.controller) })

    // a plan is the account's: it is bought where this phone runs no Sidecar as well, and read there once somebody asks
    private val needed = MutableStateFlow(false)
    private val onAccount = apiPage(
        devices,
        ::openForAccount,
        { PlansController(it.controller) },
        wanted = combine(host.state, needed) { state, needed -> needed && !sidecarSurfaceShows(state) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false),
    )

    internal val page get() = if (onAccount.controller != null) onAccount else onSidecar

    /** Stays through a background, so the sheet a person left is there when they come back. */
    override val ui: PlansUi get() = page.snapshot ?: PlansUi()

    /** The sign-in step of a guest's payment is on the screen, in the sheet's place. */
    internal var signingIn by mutableStateOf(false)
        private set

    private var handoffs: PlanHandoffs? = null
    private var store: PlanStore? = null
    private var handoffApp: PlanHandoffApp? = null
    private var cloud: (Boolean) -> Unit = {}
    private var support: () -> Unit = {}
    private var guest = Sdk.SidecarComputeGuestUnknown
    private var proStore = ""
    private var proRenewals = emptyMap<String, Long>()

    /** Whose sign-in step ended while no controller was open, and how: a mail app with the code closes the Sidecar. */
    private var signInOutcome: String? = null
    private var signInMember = ""

    /** Who was asked for the account's own sign-in. */
    private var accountMember = ""

    private val asked = PlanAsked<SidecarComputePlansViewController>(SystemClock::elapsedRealtime)

    init {
        viewModelScope.launch {
            snapshotFlow { page.controller }.collectLatest { opened ->
                handoffs = null
                opened ?: return@collectLatest
                begin(opened)
                snapshotFlow { page.holder?.snapshot }.filterNotNull().collect { keep(opened, it) }
            }
        }
    }

    /** The signed-in network's Api, to report a purchase with. */
    internal fun api(): Api? = onAccount.controller?.api?.invoke() ?: access.sidecar.value?.let { access.teamSignIn(it)?.api() }

    // off the main thread
    private fun open(sidecar: Sidecar, api: Api): Opened? {
        val enrollment = access.memberEnrollment(sidecar) ?: return null
        // the language of a disclosure (T67)
        sidecar.setDisclosureLocale(Locale.getDefault().toLanguageTag())
        return opened(memberKey(enrollment.expectedMemberId), sidecar.openComputePlansViewController(api)) {
            access.teamSignIn(sidecar)?.api()
        }
    }

    // off the main thread
    private fun openForAccount(api: Api): Opened? {
        val signIn = runCatching { devices.asyncLocalState?.localState?.parseByJwt() }.getOrNull() ?: return null
        val network = signIn.networkId?.idStr ?: return null
        val user = signIn.userId?.idStr ?: return null
        return opened(memberKey("$network/$user"), api.openSidecarComputePlansViewController()) { api }
    }

    private fun opened(memberKey: String, controller: SidecarComputePlansViewController, api: () -> Api?): Opened {
        val opened = Opened(memberKey, controller, api)
        opened.savedState = states().getString(memberKey, null).orEmpty()
        opened.savedSuggestion = SUGGESTIONS.getOrNull(suggestions().getInt(memberKey, 0)).orEmpty()
        opened.controller.setBuild(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION, gate.testChannel)
        opened.controller.setSuggestion(opened.savedSuggestion)
        if (opened.savedState.isNotEmpty()) opened.controller.restoreState(opened.savedState)
        return opened
    }

    // what the app knows by now, before the sheets first show
    private fun begin(opened: Opened) {
        val controller = opened.controller
        controller.setGuest(guest)
        controller.setProStore(proStore)
        proRenewals.forEach(controller::setProRenewal)
        if (signInMember.isNotEmpty() && signInMember != opened.memberKey) signingIn = false
        signInOutcome?.takeIf { signInMember == opened.memberKey }?.let { controller.handoffDone(0, Sdk.SidecarComputeHandoffAddSignIn, it) }
        signInOutcome = null
        if (!signingIn) signInMember = ""
        // another person is signed in, whom nobody asked
        if (accountMember != opened.memberKey) asksAccount = null
        attachHandoffs()
        asked.take()?.invoke(controller)
    }

    // both are written in the background, and on disk before the process may end
    private fun keep(opened: Opened, values: PlansUi) {
        if (values.saved != opened.savedState) {
            opened.savedState = values.saved
            states().edit().putString(opened.memberKey, values.saved).apply()
        }
        if (values.suggestion != opened.savedSuggestion && values.suggestion in SUGGESTIONS) {
            opened.savedSuggestion = values.suggestion
            suggestions().edit().putInt(opened.memberKey, SUGGESTIONS.indexOf(values.suggestion)).apply()
        }
        runHandoffs()
    }

    /** The shell is on the screen: a handoff has a window to open in from now until [detach]. */
    internal fun attach(store: PlanStore?, handoffApp: PlanHandoffApp, openCloud: (Boolean) -> Unit, openSupport: () -> Unit) {
        this.store = store
        this.handoffApp = handoffApp
        cloud = openCloud
        support = openSupport
        attachHandoffs()
        runHandoffs()
    }

    internal fun detach() {
        store = null
        handoffApp = null
        handoffs = null
        cloud = {}
        support = {}
    }

    private fun attachHandoffs() {
        val app = handoffApp ?: return
        val opened = page.controller ?: return
        val next = PlanHandoffs(PlansHandoffTarget(opened.controller, opened.api), store, app)
        handoffs = next
        viewModelScope.launch(Dispatchers.IO) { next.reportKept() }
    }

    private fun runHandoffs() {
        val running = handoffs ?: return
        val now = page.holder?.snapshot ?: return
        // each on its own: the store's sheet may stay open for long, and what else is asked meanwhile is done
        now.handoffs.forEach { handoff -> viewModelScope.launch { running.run(handoff) } }
    }

    internal fun setGuest(known: Boolean, guest: Boolean) {
        val value = when {
            !known -> Sdk.SidecarComputeGuestUnknown
            guest -> Sdk.SidecarComputeGuestYes
            else -> Sdk.SidecarComputeGuestNo
        }
        if (value == this.guest) return
        this.guest = value
        act { setGuest(value) }
    }

    internal fun signIn() {
        signInMember = page.controller?.memberKey ?: return
        signingIn = true
    }

    /** The payment goes on by itself once a sign-in is [added], and is dropped when the person left the step. */
    internal fun signInEnded(added: Boolean) {
        if (!signingIn) return
        signingIn = false
        val outcome = if (added) Sdk.SidecarComputeOutcomeDone else Sdk.SidecarComputeOutcomeCancelled
        if (page.controller == null) signInOutcome = outcome else act { handoffDone(0, Sdk.SidecarComputeHandoffAddSignIn, outcome) }
    }

    /** The question before the account's own sign-in, which the person's press asked for. Null for none. */
    internal var asksAccount by mutableStateOf<AccountAsk?>(null)
        private set

    internal fun signInAgain() {
        accountMember = page.controller?.memberKey ?: return
        asksAccount = if (ui.purchase.state == Sdk.SidecarComputePurchaseAccountSignIn) AccountAsk.Buy else AccountAsk.Paygo
    }

    /**
     * The question was answered. This app signs in anew only once it is signed out, which ends the payment here
     * either way: nothing was bought, and nothing goes on by itself in the next sign-in.
     */
    internal fun accountAnswered() {
        if (asksAccount == null) return
        asksAccount = null
        act { handoffDone(0, Sdk.SidecarComputeHandoffAccountSignIn, Sdk.SidecarComputeOutcomeCancelled) }
    }

    internal fun setProStore(store: String?) {
        if (store.orEmpty() == proStore) return
        proStore = store.orEmpty()
        act { setProStore(proStore) }
    }

    /** Where UR Pro renews, null while that is not read. */
    internal fun setProWindows(windows: List<ProWindow>?) {
        val renewals = windows?.filter { it.renews }?.associate { it.store to it.endTimeMillis } ?: return
        if (renewals == proRenewals) return
        val ended = proRenewals.keys - renewals.keys
        proRenewals = renewals
        act {
            ended.forEach { setProRenewal(it, 0) }
            renewals.forEach(::setProRenewal)
        }
    }

    private inline fun act(action: SidecarComputePlansViewController.() -> Unit) {
        page.controller?.controller?.action()
    }

    // a press that asks for a sheet while the sidecar is still opening is not lost
    private fun ask(open: SidecarComputePlansViewController.() -> Unit) {
        val controller = page.controller?.controller
        if (controller != null) {
            controller.open()
            return
        }
        asked.ask(open)
        need()
    }

    override fun need() {
        needed.value = true
    }

    override fun open(sheet: String, action: String) = ask { open(sheet, action) }
    /** A string resource that says why the form of a new enclave opened by itself, 0 for a person who opened it. */
    var enclaveWhy by mutableIntStateOf(0)
        private set

    override fun openEnclave(indexer: Boolean, why: Int) {
        enclaveWhy = why
        ask { openEnclave(if (indexer) Sdk.SidecarComputeSheetIndexer else Sdk.SidecarComputeSheetTask) }
    }
    override fun openRequest(key: String) = ask { openRequest(key) }
    override fun refresh() = act { refresh() }
    override fun advanceSuggestion(suggestion: String, used: Boolean) = act { advanceSuggestion(suggestion, used) }

    override fun manageRenewal(market: String) = act { manageRenewal(market) }

    override fun openPaygo() = ask { openPaygo() }
    override fun closePaygo() = act { closePaygo() }
    override fun askPaygo(kind: String) = act { askPaygo(kind) }
    override fun setPaygoLimit(limitId: String, text: String) = act { setPaygoLimit(limitId, text) }
    override fun sendPaygo(revision: String) = act { sendPaygo(revision) }
    override fun openPaygoWeb() = act { openPaygoWeb() }
    override fun openBilling() = act { openBilling() }

    override fun next(offerId: String) = act { proceed(offerId) }
    override fun payAgain(purchaseId: Long) = act { payAgain(purchaseId) }
    override fun openSupport() {
        dismiss()
        support()
    }
    override fun dismiss() = act { dismiss() }
    override fun cancelStart() = act { cancelStart() }
    override fun choose(plan: String) = act { choose(plan) }
    override fun setCredits(credits: Long) = act { setCredits(credits) }
    override fun setMethod(method: String) = act { setMethod(method) }
    override fun openPage(url: String) {
        handoffApp?.openPage(url)
    }

    override fun setName(name: String) = act { setEnclaveName(name) }
    override fun setShape(shape: String) = act { setEnclaveShape(shape) }
    override fun chooseSeller(provider: String) = act { chooseSeller(provider) }
    override fun setReserve(reserve: Boolean) = act { setReserve(reserve) }
    override fun chooseEnclave(enclaveId: String) = act { chooseEnclave(enclaveId) }
    override fun searchSellers(search: String) = act { searchSellers(search) }
    override fun moreSellers() = act { moreSellers() }
    override fun openCloud(indexer: Boolean) {
        dismiss()
        cloud(indexer)
    }

    // The device's own storage, left out of every backup, by a digest that names no one.
    private fun states(): SharedPreferences = app.getSharedPreferences("compute_plans", Context.MODE_PRIVATE)
    private fun suggestions(): SharedPreferences = app.getSharedPreferences("first_suggestions", Context.MODE_PRIVATE)
    private fun memberKey(memberId: String): String =
        Base64.getUrlEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(memberId.toByteArray()))

    private companion object {
        // in the order that "first_suggestions" counts them
        val SUGGESTIONS = listOf(
            Sdk.SidecarComputeSuggestionBurner, Sdk.SidecarComputeSuggestionBot,
            Sdk.SidecarComputeSuggestionCompute, Sdk.SidecarComputeSuggestionDone,
        )
    }
}

/** The sheet a person asked for before there was a controller to open it: the last one, and for a moment only, since later they are elsewhere. */
internal class PlanAsked<C>(private val nowMillis: () -> Long) {
    private var open: (C.() -> Unit)? = null
    private var askedMillis = 0L

    fun ask(open: C.() -> Unit) {
        this.open = open
        askedMillis = nowMillis()
    }

    /** Gives it once. */
    fun take(): (C.() -> Unit)? {
        val asked = open.takeIf { nowMillis() - askedMillis <= KEPT_MILLIS }
        open = null
        return asked
    }

    companion object {
        const val KEPT_MILLIS = 5_000L
    }
}

private class PlansController(private val controller: SidecarComputePlansViewController) :
    KitController<SidecarComputePlansSnapshot, PlansUi> {

    override val viewController: ViewController get() = controller

    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarComputePlansListener { changed() })

    override fun snapshotSince(version: Long): SidecarComputePlansSnapshot? = controller.getSnapshotSince(version)

    override fun version(snapshot: SidecarComputePlansSnapshot): Long = snapshot.version

    override fun read(snapshot: SidecarComputePlansSnapshot, previous: PlansUi?): PlansUi = plansUi(snapshot, controller.savedState())

    override fun close() = controller.close()
}

private class PlansHandoffTarget(private val controller: SidecarComputePlansViewController, private val api: () -> Api?) : PlanHandoffTarget {
    override fun take(handoffId: Long): Boolean = controller.takeHandoff(handoffId)
    override fun done(handoffId: Long, kind: String, outcome: String) = controller.handoffDone(handoffId, kind, outcome)
    override fun product(handoffId: Long, productId: String, price: String) = controller.storeProduct(handoffId, productId, price)
    override fun subscription(handoffId: Long, productId: String, accountId: String, pending: Boolean) =
        controller.storeSubscription(handoffId, productId, accountId, pending)
    override fun report(proof: PlanProof) = controller.reportPurchase(api(), proof.market, proof.id, proof.productId, proof.purchaseJson)
}
