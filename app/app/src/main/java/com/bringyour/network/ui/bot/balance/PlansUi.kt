package com.bringyour.network.ui.bot.balance

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarComputeLaunch
import com.bringyour.sdk.SidecarComputeOtherPlan
import com.bringyour.sdk.SidecarComputePaygo
import com.bringyour.sdk.SidecarComputePlanRowList
import com.bringyour.sdk.SidecarComputePlansSnapshot
import com.bringyour.sdk.SidecarReadState
import com.bringyour.sdk.StringList

/*
 * The plan sheets (DESIGN-UI T63 to T68) as the sdk's controller has them, in
 * plain values: a snapshot's every field is a call over JNI, so it is read once,
 * off the main thread. Ids stay ids here. PlanWords gives them their words.
 */

@Immutable
internal data class PlansUi(
    val read: KitShown = kitShown("loading", "", false),
    // a Sdk.SidecarComputeSheet* value, "" for none
    val sheet: String = "",
    val action: String = "",
    val raiseCap: Boolean = false,
    val currentPlan: String = "",
    val mayBuy: Boolean = false,
    val paidMarket: String = "",
    // the device whose store account pays for it, "" where none can be named
    val paidDeviceName: String = "",
    val paidEndMillis: Long = 0,
    // its renewal is off: it ends then
    val paidEnding: Boolean = false,
    val proRenewals: List<ProRenewal> = emptyList(),
    // the plan another store bills: the one a plan bought here takes over from, and, once that is paid, the one left there
    val takesOver: OtherPlan? = null,
    val otherPlan: OtherPlan? = null,
    // of the page where one is ended, a Sdk.SidecarComputeAction* value
    val manageState: String = "",
    val plans: List<PlanRow> = emptyList(),
    // those to choose from: they renew compute credits
    val choices: List<PlanRow> = emptyList(),
    val chosenPlan: String = "",
    val changeNanoUsd: Long = 0,
    val enclaveMonthNanoUsd: Long = 0,
    val storageGbMonthNanoUsd: Long = 0,
    val searchNanoUsd: Long = 0,
    val button: PlanButton = PlanButton(),
    val purchase: PlanPurchase = PlanPurchase(),
    val credits: PlanCredits = PlanCredits(),
    val invoice: PlanInvoice? = null,
    // the sheet tells of the payment alone: nothing to choose, to compare or to go on to until it closes
    val paymentOnly: Boolean = false,
    // a payment page that was left for another choice can still be paid
    val pageLeft: Boolean = false,
    val requestState: String = "",
    val requestErrorId: String = "",
    // the enclave a request is for, as the person named it, "" where the action says it all
    val requestName: String = "",
    val requests: List<PlanRequest> = emptyList(),
    val launch: EnclaveLaunch? = null,
    val storage: PlanStorage? = null,
    val suggestion: String = "",
    val paygo: PaygoPageUi = PaygoPageUi(),
    val change: PlanChangeUi = PlanChangeUi(),
    val handoffs: List<PlanHandoff> = emptyList(),
) {
    fun plan(id: String): PlanRow? = plans.firstOrNull { it.plan == id }

    val current: PlanRow? get() = plan(currentPlan)
}

/** UR Pro goes on renewing in another store, beside the compute plan that includes it. */
@Immutable
internal data class ProRenewal(val market: String, val renewMillis: Long)

/** A compute plan that another store bills, and what becomes of its renewal, a Sdk.SidecarComputeRenewal* value. */
@Immutable
internal data class OtherPlan(val name: String, val market: String, val renewal: String, val endMillis: Long)

@Immutable
internal data class PlanRow(
    val plan: String,
    val name: String,
    // one of the three that renew credits each month
    val compute: Boolean,
    val monthNanoUsd: Long,
    val credits: Long,
    val current: Boolean = false,
    val chosen: Boolean = false,
    // why it can't be bought here, "" when it can
    val reason: String = "",
    // the store's own price, "" where no store sells it
    val storePrice: String = "",
    // a Sdk.SidecarComputePrice* value: there is a price for a month, none since it is free, or none that was said
    val priceState: String = Sdk.SidecarComputePriceMonth,
    // the storage with URnetwork that it includes, a Team's for each seat; 0 for none, or none that was said
    val storageByteCount: Long = 0,
)

@Immutable
internal data class PlanButton(
    // a Sdk.SidecarComputeAct* value, "" for no button
    val act: String = "",
    val state: String = "",
    val reason: String = "",
    // what a press agrees to, handed back with it
    val offerId: String = "",
    val nanoUsd: Long = 0,
    val storePrice: String = "",
    val chargesNow: Boolean = false,
    val signInFirst: Boolean = false,
    // a press asks for the account's own sign-in: no device's token buys for this network
    val accountSignInFirst: Boolean = false,
) {
    val ready: Boolean get() = state == Sdk.SidecarComputeButtonReady
    val busy: Boolean get() = state == Sdk.SidecarComputeButtonBusy
}

@Immutable
internal data class PlanPurchase(
    val state: String = "",
    val moneyMoved: String = "",
    val errorId: String = "",
    val plan: String = "",
    val credits: Long = 0,
    val url: String = "",
    // past a limit, the most dollars that work now, or when something works again
    val limitCredits: Long = 0,
    val limitMillis: Long = 0,
    // why the last check of it did not answer
    val checkErrorId: String = "",
    // from when one that no one can tell of may be paid again, and whether the person may say so now
    val againMillis: Long = 0,
    val canPayAgain: Boolean = false,
    val purchaseId: Long = 0,
    // the balance now, once credits came, and where only the person can tell whether theirs did
    val balanceNanoUsd: Long? = null,
    // it is done, and another payment's page may still be open, where paying is a charge of its own
    val pageOpen: Boolean = false,
    // whether its page or its invoice can be left for another choice: a Sdk.SidecarComputeButton* value, "" for no
    val chooseAnother: String = "",
)

@Immutable
internal data class PlanCredits(
    val amount: Long = 0,
    val min: Long = 0,
    val max: Long = 0,
    val step: Long = 0,
    val lowered: Boolean = false,
    val method: String = "",
    val methods: List<String> = emptyList(),
) {
    /** Whether this device can buy credits by themselves. */
    val sold: Boolean get() = methods.isNotEmpty()
}

@Immutable
internal data class PlanInvoice(
    val credits: Long,
    val asset: String,
    val network: String,
    val networkWarning: String,
    val amount: String,
    val address: String,
    val memo: String,
    val walletUri: String,
    val qrText: String,
    val expiresMillis: Long,
    val expired: Boolean,
)

@Immutable
internal data class PlanRequest(val key: String, val memberName: String, val action: String, val plan: String)

@Immutable
internal data class PlanStorage(val byteCount: Long, val retentionNanoUsd: Long, val monthNanoUsd: Long)

/** T67 as it stands. */
@Immutable
internal data class EnclaveLaunch(
    val read: KitShown,
    val indexer: Boolean,
    val state: String = "",
    val errorId: String = "",
    val name: String = "",
    val shape: String = "",
    // the saved enclave that is started again, "" for a new one
    val restartId: String = "",
    val provider: String = "",
    val reserve: Boolean = false,
    val reserveNanoUsd: Long = 0,
    val shapeMoreNanoUsd: Long = 0,
    val layout: String = "",
    val search: String = "",
    val sellerCount: Long = 0,
    // why the shape has no seller at all, "" while it has one or none was read yet
    val sellersReason: String = "",
    val enclaves: List<EnclaveRow> = emptyList(),
    val shapes: List<String> = emptyList(),
    val sellers: List<SellerRow> = emptyList(),
    val terms: EnclaveTerms? = null,
    // how many devices the plan allows at once, with that refusal; 0 where it isn't known
    val deviceLimit: Long = 0,
    // the page of who can read the work comes first
    val needsTiers: Boolean = false,
)

@Immutable
internal data class EnclaveRow(
    val id: String,
    val name: String,
    val running: Boolean,
    val chosen: Boolean,
    val reservedUntilMillis: Long = 0,
    val reserveLeftNanoUsd: Long = 0,
    // a Sdk.SidecarModelTier* value, and that it is switched off, so that the enclave gets no new work
    val tierId: String = "",
    val tierOff: Boolean = false,
)

@Immutable
internal data class SellerRow(
    val key: String,
    val provider: String,
    val name: String,
    val label: String,
    val regionClaim: String,
    val hourNanoUsd: Long,
    val moreNanoUsd: Long,
    val chosen: Boolean = false,
    // aws or gcp for a cloud of the person's own, "" for a seller
    val cloud: String = "",
    val cloudHolder: String = "",
    val cloudLine: String = "",
    val tierId: String = "",
    // the person or the network turned its tier off: nothing can be started there
    val tierOff: Boolean = false,
)

@Immutable
internal data class EnclaveTerms(
    val name: String,
    val indexer: Boolean,
    val shape: String,
    val provider: String,
    val providerName: String,
    val label: String,
    val regionClaim: String,
    val egress: String,
    val hourNanoUsd: Long,
    val reserve: Boolean,
    val reserveNanoUsd: Long,
    val restart: Boolean,
    val tierId: String = "",
    // an Sdk.SidecarMailReaders*: who beside the network can read the mail that it receives
    val mailReaders: String = "",
)

/** What the controller asks the app to do. */
@Immutable
internal data class PlanHandoff(
    val id: Long,
    // a Sdk.SidecarComputeHandoff* value
    val kind: String,
    val productId: String = "",
    val accountId: String = "",
    val replaceProductId: String = "",
    val replaceMode: String = "",
    val url: String = "",
    val proofId: String = "",
)

/** The [snapshot] as plain values, in the reading thread. */
internal fun plansUi(snapshot: SidecarComputePlansSnapshot): PlansUi = PlansUi(
    read = shown(snapshot.read),
    sheet = snapshot.sheet,
    action = snapshot.action,
    raiseCap = snapshot.raiseCap,
    currentPlan = snapshot.currentPlan,
    mayBuy = snapshot.mayBuy,
    paidMarket = snapshot.paidMarket,
    paidDeviceName = snapshot.paidDeviceName,
    paidEndMillis = snapshot.paidEndMillis,
    paidEnding = snapshot.paidEnding,
    proRenewals = List(snapshot.proRenewals.len().toInt()) { i ->
        snapshot.proRenewals.get(i.toLong()).let { ProRenewal(it.market, it.renewMillis) }
    },
    takesOver = snapshot.takesOver?.let(::otherPlan),
    otherPlan = snapshot.otherPlan?.let(::otherPlan),
    manageState = snapshot.manageState,
    plans = planRows(snapshot.plans),
    choices = planRows(snapshot.choices),
    chosenPlan = snapshot.chosenPlan,
    changeNanoUsd = snapshot.changeNanoUsd,
    enclaveMonthNanoUsd = snapshot.enclaveMonthNanoUsd,
    storageGbMonthNanoUsd = snapshot.storageGbMonthNanoUsd,
    searchNanoUsd = snapshot.searchNanoUsd,
    button = snapshot.button.let {
        PlanButton(it.act, it.state, it.reason, it.offerId, it.nanoUsd, it.storePrice, it.chargesNow, it.signInFirst, it.accountSignInFirst)
    },
    purchase = snapshot.purchase.let {
        PlanPurchase(
            it.state, it.moneyMoved, it.errorId, it.plan, it.credits, it.url, it.limitCredits, it.limitMillis, it.checkErrorId,
            it.againMillis, it.canPayAgain, it.purchaseId, it.balanceNanoUsd.takeIf { _ -> it.hasBalance }, it.pageOpen, it.chooseAnother,
        )
    },
    credits = PlanCredits(
        amount = snapshot.credits, min = snapshot.creditsMin, max = snapshot.creditsMax, step = snapshot.creditsStep,
        lowered = snapshot.creditsLowered, method = snapshot.creditsMethod, methods = strings(snapshot.methods),
    ),
    invoice = snapshot.invoice?.let {
        PlanInvoice(
            credits = it.credits, asset = it.asset, network = it.network, networkWarning = it.networkWarning, amount = it.amount,
            address = it.address, memo = it.memo, walletUri = it.walletUri, qrText = it.qrText, expiresMillis = it.expiresMillis,
            expired = it.expired,
        )
    },
    paymentOnly = snapshot.paymentOnly,
    pageLeft = snapshot.pageLeft,
    requestState = snapshot.requestState,
    requestErrorId = snapshot.requestErrorId,
    requestName = snapshot.requestName,
    requests = List(snapshot.requests.len().toInt()) { i ->
        snapshot.requests.get(i.toLong()).let { PlanRequest(it.key, it.memberName, it.action, it.plan) }
    },
    launch = snapshot.launch?.let { launch(snapshot, it) },
    storage = if (snapshot.storageByteCount == 0L) null else {
        PlanStorage(snapshot.storageByteCount, snapshot.storageRetentionNanoUsd, snapshot.storageMonthNanoUsd)
    },
    suggestion = snapshot.suggestion,
    paygo = paygoPage(snapshot.paygo),
    change = planChange(snapshot.change, shown(snapshot.read), snapshot.manageState),
    handoffs = List(snapshot.handoffs.len().toInt()) { i ->
        snapshot.handoffs.get(i.toLong()).let {
            PlanHandoff(it.handoffId, it.kind, it.productId, it.accountId, it.replaceProductId, it.replaceMode, it.url, it.proofId)
        }
    },
)

private fun paygoPage(paygo: SidecarComputePaygo) = PaygoPageUi(
    showsOff = paygo.showsOff,
    showsTerms = paygo.showsTerms,
    open = paygo.open,
    read = shown(paygo.read),
    state = paygo.state,
    blockNanoUsd = paygo.blockNanoUsd,
    addedNanoUsd = paygo.addedNanoUsd,
    thresholdNanoUsd = paygo.thresholdNanoUsd,
    billAtNanoUsd = paygo.billAtNanoUsd,
    capNanoUsd = paygo.capNanoUsd,
    canTurnOn = paygo.canTurnOn,
    canTurnOff = paygo.canTurnOff,
    webId = paygo.webId,
    reasonId = paygo.reasonId,
    setupRefusedId = paygo.setupRefusedId,
    accountSignInFirst = paygo.accountSignInFirst,
    canOpenBilling = paygo.canOpenBilling,
    pageState = paygo.pageState,
    pageErrorId = paygo.pageErrorId,
    ask = paygo.ask.let {
        PaygoAskUi(
            kind = it.kind, revision = it.revision, thresholdText = it.thresholdText, billAtText = it.billAtText, capText = it.capText,
            limitId = it.limitId, limitReasonId = it.limitReasonId, limitNanoUsd = it.limitNanoUsd, state = it.state, errorId = it.errorId,
        )
    },
)

private fun launch(snapshot: SidecarComputePlansSnapshot, launch: SidecarComputeLaunch) = EnclaveLaunch(
    read = shown(launch.read),
    indexer = launch.role == INDEXER,
    state = launch.state,
    errorId = launch.errorId,
    name = launch.name,
    shape = launch.shape,
    restartId = launch.restartId,
    provider = launch.provider,
    reserve = launch.reserve,
    reserveNanoUsd = launch.reserveNanoUsd,
    shapeMoreNanoUsd = launch.shapeMoreNanoUsd,
    layout = launch.layout,
    search = launch.search,
    sellerCount = launch.sellerCount,
    sellersReason = launch.sellersReason,
    enclaves = List(snapshot.enclaves.len().toInt()) { i ->
        snapshot.enclaves.get(i.toLong()).let {
            EnclaveRow(it.enclaveId, it.name, it.running, it.chosen, it.reservedUntilMillis, it.reserveLeftNanoUsd, it.tierId, it.tierOff)
        }
    },
    shapes = strings(snapshot.shapes),
    sellers = List(snapshot.sellers.len().toInt()) { i ->
        snapshot.sellers.get(i.toLong()).let {
            SellerRow(
                key = it.key, provider = it.provider, name = it.providerName, label = it.label, regionClaim = it.regionClaim,
                hourNanoUsd = it.hourNanoUsd, moreNanoUsd = it.moreNanoUsd, chosen = it.chosen, cloud = it.cloud, cloudHolder = it.cloudHolder, cloudLine = it.cloudLine,
                tierId = it.tierId, tierOff = it.tierOff,
            )
        }
    },
    terms = launch.terms?.let {
        EnclaveTerms(
            name = it.name, indexer = it.role == INDEXER, shape = it.shape, provider = it.provider, providerName = it.providerName,
            label = it.label, regionClaim = it.regionClaim, egress = it.egress, hourNanoUsd = it.hourNanoUsd, reserve = it.reserve,
            reserveNanoUsd = it.reserveNanoUsd, restart = it.restart, tierId = it.tierId,
            mailReaders = it.mailReaders,
        )
    },
    deviceLimit = launch.deviceLimit,
    needsTiers = launch.needsTiers,
)

private fun planRows(rows: SidecarComputePlanRowList): List<PlanRow> = List(rows.len().toInt()) { i ->
    val row = rows.get(i.toLong())
    PlanRow(
        plan = row.plan, name = row.name, compute = row.compute, monthNanoUsd = row.monthNanoUsd, credits = row.computeCredits,
        current = row.current, chosen = row.chosen, reason = row.reason, storePrice = row.storePrice, priceState = row.priceState,
        storageByteCount = row.storageByteCount,
    )
}

private fun otherPlan(plan: SidecarComputeOtherPlan) = OtherPlan(plan.name, plan.market, plan.renewal, plan.endMillis)

private fun shown(read: SidecarReadState): KitShown = kitShown(read.state, read.stale, read.canRetry)

private fun strings(list: StringList): List<String> = List(list.len().toInt()) { list.get(it.toLong()) }

private const val INDEXER = "indexer"
