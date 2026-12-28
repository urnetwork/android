package com.bringyour.network.ui.account.team

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.BuildConfig
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.ui.bot.balance.PlanButton
import com.bringyour.network.ui.bot.balance.PlanHandoff
import com.bringyour.network.ui.bot.balance.PlanHandoffApp
import com.bringyour.network.ui.bot.balance.PlanHandoffTarget
import com.bringyour.network.ui.bot.balance.PlanHandoffs
import com.bringyour.network.ui.bot.balance.PlanProof
import com.bringyour.network.ui.bot.balance.PlanPurchase
import com.bringyour.network.ui.bot.balance.PlanStore
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.apiPage
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamPlanSnapshot
import com.bringyour.sdk.SidecarTeamPlanViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** Buying a Team and its seats (A4, and Billing of TM1), as the sdk's controller has them (sidecar_team_plan_view_controller.go). */
@Immutable
internal data class TeamPlanUi(
    val read: PageRead,
    // the network is a Team, and something bills its seats
    val team: Boolean,
    val planOn: Boolean,
    val subscriptions: List<TeamSubscription>,
    // null for a network that is no Team
    val seats: TeamPlanSeats?,
    // what can be bought here, none for nothing
    val terms: List<TeamPlanTerm>,
    // what the plan changes for the person, to read before they pay
    val notes: List<TeamPlanNote>,
    // the seats to buy in all, and between what they can be set
    val buySeats: Long,
    val buySeatsLeast: Long,
    val buySeatsMost: Long,
    val button: PlanButton,
    val purchase: PlanPurchase,
    // the service's own words about that payment
    val purchaseMessage: String,
    val change: TeamSeatChange,
    // of the page where a subscription is ended, Sdk.SidecarComputeAction*
    val manageState: String,
    val handoffs: List<PlanHandoff>,
    // the storage with URnetwork that is included without credit, for each seat and with buySeats together; 0 for none
    val seatStorageByteCount: Long = 0,
    val storageByteCount: Long = 0,
    // the last payment failed
    val paymentDue: Boolean = false,
)

/** A way to pay: the store's own words for its price, or ur.io's prices. */
@Immutable
internal data class TeamPlanTerm(
    // Sdk.SidecarTeamTerm*
    val id: String,
    val chosen: Boolean,
    // the seats the first price is for, together
    val firstSeats: Long,
    val storePrice: String,
    val firstSeatsNanoUsd: Long,
    val seatNanoUsd: Long,
)

/** Sdk.SidecarTeamNote*, its amount, and who bills the UR Pro it is about. */
@Immutable
internal data class TeamPlanNote(val id: String, val nanoUsd: Long, val market: String)

/** What bills the Team: [market] is stripe, apple, google or x402. */
@Immutable
internal data class TeamSubscription(
    val market: String,
    val termId: String,
    val seats: Long,
    // of the next period, 0 when it doesn't renew
    val nextSeats: Long,
    val renews: Boolean,
    val endMillis: Long,
)

@Immutable
internal data class TeamPlanSeats(
    val paid: Long,
    val used: Long,
    // of the next period
    val next: Long,
    val waitingCount: Long,
    // with which everybody who waits has one
    val neededSeats: Long,
    // Sdk.SidecarTeamReason*, "" where they can be added, or removed
    val addReasonId: String,
    val removeReasonId: String,
    val least: Long,
    val most: Long,
    // included now without credit, 0 for none
    val storageByteCount: Long = 0,
)

/** A change of the seats, from the question what it costs to its end. */
@Immutable
internal data class TeamSeatChange(
    // Sdk.SidecarTeamStep*, Edit for none
    val stateId: String = Sdk.SidecarTeamStepEdit,
    // asked for in all, and what the Team pays for from the next period on without it
    val seats: Long = 0,
    val fromSeats: Long = 0,
    val quoteId: String = "",
    // charged at once, in the currency's smallest unit
    val amountNow: Long = 0,
    val currency: String = "",
    val renewMillis: Long = 0,
    val error: TeamRefusal? = null,
    val minSeats: Long = 0,
    // included without credit after the change: at once with more seats, from renewMillis on with fewer; 0 for none
    val storageByteCount: Long = 0,
) {
    val adds: Boolean get() = fromSeats < seats
    val busy: Boolean get() = stateId == Sdk.SidecarTeamStepChecking || stateId == Sdk.SidecarTeamStepSending
}

internal fun teamPlanController(controller: SidecarTeamPlanViewController) = object : KitController<SidecarTeamPlanSnapshot, TeamPlanUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarTeamPlanSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarTeamPlanSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarTeamPlanSnapshot, previous: TeamPlanUi?) = TeamPlanUi(
        read = snapshot.read.toPage(),
        team = snapshot.team,
        planOn = snapshot.planOn,
        paymentDue = snapshot.paymentDue,
        subscriptions = sdkValues(snapshot.subscriptions.len(), snapshot.subscriptions::get) {
            TeamSubscription(it.market, it.termId, it.seats, it.nextSeats, it.renews, it.endMillis)
        },
        seats = snapshot.seats?.let {
            TeamPlanSeats(
                paid = it.paid,
                used = it.used,
                next = it.next,
                waitingCount = it.waitingCount,
                neededSeats = it.neededSeats,
                addReasonId = it.addReasonId,
                removeReasonId = it.removeReasonId,
                least = it.least,
                most = it.most,
                storageByteCount = it.storageByteCount,
            )
        },
        terms = sdkValues(snapshot.terms.len(), snapshot.terms::get) {
            TeamPlanTerm(it.termId, it.chosen, it.firstSeats, it.storePrice, it.firstSeatsNanoUsd, it.seatNanoUsd)
        },
        notes = sdkValues(snapshot.notes.len(), snapshot.notes::get) { TeamPlanNote(it.noteId, it.nanoUsd, it.market) },
        buySeats = snapshot.buySeats,
        buySeatsLeast = snapshot.buySeatsLeast,
        buySeatsMost = snapshot.buySeatsMost,
        button = snapshot.button.let {
            PlanButton(it.act, it.state, it.reason, it.offerId, it.nanoUsd, it.storePrice, it.chargesNow, it.signInFirst)
        },
        purchase = snapshot.purchase.let {
            PlanPurchase(
                state = it.stateId,
                moneyMoved = it.moneyMoved,
                errorId = it.errorId,
                url = it.url,
                // no read shows whether it was charged: only the person can say that they pay a second time
                canPayAgain = it.stateId == Sdk.SidecarComputePurchaseFailed && it.moneyMoved == Sdk.SidecarComputeMoneyUnknown,
                purchaseId = it.purchaseId,
            )
        },
        purchaseMessage = snapshot.purchase.errorMessage,
        change = snapshot.change.let {
            TeamSeatChange(
                stateId = it.stateId,
                seats = it.seats,
                fromSeats = it.fromSeats,
                quoteId = it.quoteId,
                amountNow = it.amountNow,
                currency = it.currency,
                renewMillis = it.renewMillis,
                error = teamRefusal(it.errorId, it.errorMessage),
                minSeats = it.minSeats,
                storageByteCount = it.storageByteCount,
            )
        },
        manageState = snapshot.manageState,
        handoffs = sdkValues(snapshot.handoffs.len(), snapshot.handoffs::get) {
            PlanHandoff(it.handoffId, it.kind, it.productId, it.accountId, it.replaceProductId, it.replaceMode, it.url, it.proofId)
        },
        seatStorageByteCount = snapshot.seatStorageByteCount,
        storageByteCount = snapshot.storageByteCount,
    )
}

/** What only the app's own screens can do for this page: what a payment needs, and the move of the network's storage before it. */
internal interface TeamPlanApp : PlanHandoffApp {
    fun moveStorage()

    // a Team's plan is bought by the sign-in that this page runs with
    override fun signInAgain() = Unit
}

/** The controller, and the Api of the network that it buys for: a purchase is reported with that one, whoever is signed in by then. */
internal class TeamPlanOpened(val api: Api, val controller: SidecarTeamPlanViewController)

/**
 * The page's controller, which needs no Sidecar: a payment in the browser or
 * in the store's sheet goes on being followed while the phone closes that.
 */
@HiltViewModel
internal class TeamPlanViewModel @Inject constructor(
    deviceManager: DeviceManager,
    gate: SidecarAppGate,
) : ViewModel() {
    val page = apiPage(
        deviceManager,
        { api ->
            TeamPlanOpened(api, api.openSidecarTeamPlanViewController()).also {
                it.controller.setBuild(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION, gate.testChannel)
            }
        },
        { teamPlanController(it.controller) },
    )

    val controller: SidecarTeamPlanViewController? get() = page.controller?.controller

    /** The Api that a purchase of this page is reported with. */
    fun api(): Api? = page.controller?.api

    private var store: PlanStore? = null
    private var app: TeamPlanApp? = null
    private var guest = Sdk.SidecarComputeGuestUnknown

    init {
        viewModelScope.launch {
            snapshotFlow { page.controller }.collectLatest { opened ->
                opened ?: return@collectLatest
                opened.controller.setGuest(guest)
                reportKept()
                snapshotFlow { page.holder?.snapshot }.filterNotNull().collect { runHandoffs() }
            }
        }
    }

    /** The page is on the screen: what the controller asks for has a window to open in from now until [detach]. */
    fun attach(store: PlanStore?, app: TeamPlanApp) {
        this.store = store
        this.app = app
        reportKept()
        runHandoffs()
    }

    fun detach() {
        store = null
        app = null
    }

    fun setGuest(known: Boolean, guest: Boolean) {
        this.guest = when {
            !known -> Sdk.SidecarComputeGuestUnknown
            guest -> Sdk.SidecarComputeGuestYes
            else -> Sdk.SidecarComputeGuestNo
        }
        controller?.setGuest(this.guest)
    }

    /** Tells the purchases that the server hasn't settled, after each start: the controller forgets them as it stops. */
    fun reportKept() {
        val handoffs = handoffs() ?: return
        viewModelScope.launch(Dispatchers.IO) { handoffs.reportKept() }
    }

    private fun handoffs(): PlanHandoffs? {
        val opened = page.controller ?: return null
        return PlanHandoffs(TeamPlanHandoffTarget(opened), store, app ?: return null)
    }

    private fun runHandoffs() {
        val app = app ?: return
        val handoffs = handoffs() ?: return
        page.holder?.snapshot?.handoffs?.forEach { handoff ->
            if (handoff.kind == Sdk.SidecarTeamHandoffOpenMove) {
                if (controller?.takeHandoff(handoff.id) == true) app.moveStorage()
            } else {
                // each on its own: the store's sheet may stay open for long
                viewModelScope.launch { handoffs.run(handoff) }
            }
        }
    }
}

private class TeamPlanHandoffTarget(private val opened: TeamPlanOpened) : PlanHandoffTarget {
    private val controller get() = opened.controller

    override fun take(handoffId: Long): Boolean = controller.takeHandoff(handoffId)
    override fun done(handoffId: Long, kind: String, outcome: String) = controller.handoffDone(handoffId, kind, outcome)
    override fun product(handoffId: Long, productId: String, price: String) = controller.storeProduct(handoffId, productId, price)

    // a store sells a Team's first seats alone, so nothing of what else the account has counts here
    override fun subscription(handoffId: Long, productId: String, accountId: String, pending: Boolean) = Unit
    override fun report(proof: PlanProof) = controller.reportPurchase(opened.api, proof.market, proof.id, proof.productId, proof.purchaseJson)
}
