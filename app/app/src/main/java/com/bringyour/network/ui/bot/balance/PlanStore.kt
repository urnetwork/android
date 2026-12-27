package com.bringyour.network.ui.bot.balance

import com.bringyour.sdk.Sdk

/**
 * The store of a build that sells through one. It opens the store's own sheet
 * and carries its answers; what may be bought, for whom, and what is said of it
 * is the sdk's controller's. A fake stands for it in tests, and no test pays.
 */
internal interface PlanStore {
    /** Every plan's product and the account's subscriptions; null when the store didn't answer. */
    suspend fun read(): PlanStoreRead?

    /** Opens the store's sheet and waits for its answer. A purchase is on disk before this returns. */
    suspend fun buy(handoff: PlanHandoff): PlanStoreAnswer

    /** The proofs kept on disk that the server hasn't settled, of this and of earlier starts. */
    fun proofs(): List<PlanProof>

    /** The server is done with the proof: the store is told, then it is forgotten. */
    suspend fun acknowledge(proofId: String)

    fun forget(proofId: String)
}

internal class PlanStoreRead(val products: List<Product>, val subscriptions: List<Subscription>) {
    /** A product sold by the month or the year at one price, in the store's own words. */
    class Product(val productId: String, val price: String)

    class Subscription(val productId: String, val accountId: String, val pending: Boolean)
}

/** How often a product is billed, as a store writes it. What it is called and what it charges have to agree, or it isn't sold here. */
internal fun planPeriod(productId: String): String = if (productId.endsWith(".yearly")) "P1Y" else "P1M"

/**
 * Whether a purchase of [products] is the one that the sheet was opened for. A
 * plan that starts at the renewal is a new purchase at once, which Google Play
 * gives with the plan in force until then.
 */
internal fun planBoughtFor(handoff: PlanHandoff, products: List<String>): Boolean =
    handoff.productId in products || handoff.replaceMode == Sdk.SidecarComputeReplaceAtRenewal && handoff.replaceProductId in products

/** How the store's sheet ended: a Sdk.SidecarComputeOutcome* value, with the proof of a purchase it finished. */
internal class PlanStoreAnswer(val outcome: String, val proof: PlanProof? = null)

/** A purchase's proof. [id] says nothing of the token, which is in [purchaseJson] alone. */
internal class PlanProof(val id: String, val market: String, val productId: String, val purchaseJson: String)

/** What the handoffs need of the sdk's controller, apart so a test can stand for it. */
internal interface PlanHandoffTarget {
    fun take(handoffId: Long): Boolean
    fun done(handoffId: Long, kind: String, outcome: String)
    fun product(handoffId: Long, productId: String, price: String)
    fun subscription(handoffId: Long, productId: String, accountId: String, pending: Boolean)
    fun report(proof: PlanProof)
}

/** What only the app's own screens can do for a payment. */
internal interface PlanHandoffApp {
    /** Opens the page in a browser: whether one opened. */
    fun openPage(url: String): Boolean

    /** Opens the sign-in step, which tells how it ended by itself (PlansViewModel.signInEnded). */
    fun addSignIn()
    fun checkGuest()

    /** Opens the account's own sign-in, which tells how it ended by itself (PlansViewModel.accountAnswered). */
    fun signInAgain()
}

/**
 * Does what the controller asks: each handoff once, and each answered. A store
 * that is gone or fails is an answer too, so no press waits for nothing.
 */
internal class PlanHandoffs(private val target: PlanHandoffTarget, private val store: PlanStore?, private val app: PlanHandoffApp) {

    /** The proofs of earlier starts, once the controller runs. */
    fun reportKept() {
        store?.proofs()?.forEach(target::report)
    }

    suspend fun run(handoff: PlanHandoff) {
        if (!target.take(handoff.id)) return
        when (handoff.kind) {
            Sdk.SidecarComputeHandoffReadStore -> read(handoff)
            Sdk.SidecarComputeHandoffBuyInStore -> buy(handoff)
            Sdk.SidecarComputeHandoffOpenUrl -> target.done(
                handoff.id, handoff.kind,
                if (app.openPage(handoff.url)) Sdk.SidecarComputeOutcomeDone else Sdk.SidecarComputeOutcomeFailed,
            )
            // these are answered later, by the step's end or the guest state
            Sdk.SidecarComputeHandoffAddSignIn -> app.addSignIn()
            Sdk.SidecarComputeHandoffCheckGuest -> app.checkGuest()
            Sdk.SidecarComputeHandoffAccountSignIn -> app.signInAgain()
            Sdk.SidecarComputeHandoffAcknowledge -> store?.acknowledge(handoff.proofId)
            Sdk.SidecarComputeHandoffFinish, Sdk.SidecarComputeHandoffForget -> store?.forget(handoff.proofId)
        }
    }

    private suspend fun read(handoff: PlanHandoff) {
        val read = store?.read()
        read?.products?.forEach { target.product(handoff.id, it.productId, it.price) }
        read?.subscriptions?.forEach { target.subscription(handoff.id, it.productId, it.accountId, it.pending) }
        target.done(handoff.id, handoff.kind, if (read != null) Sdk.SidecarComputeOutcomeDone else Sdk.SidecarComputeOutcomeFailed)
    }

    private suspend fun buy(handoff: PlanHandoff) {
        val answer = store?.buy(handoff) ?: PlanStoreAnswer(Sdk.SidecarComputeOutcomeFailed)
        // the purchase first: how the sheet ended means nothing once it is paid
        answer.proof?.let(target::report)
        target.done(handoff.id, handoff.kind, answer.outcome)
    }
}
