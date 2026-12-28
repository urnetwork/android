package com.bringyour.network.ui.bot.balance

import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The controller's handoffs, against a store and a browser that are not there: no test pays. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanHandoffsTest {

    /** What was called, in order. */
    private val calls = mutableListOf<String>()
    private val taken = mutableSetOf<Long>()

    private val target = object : PlanHandoffTarget {
        override fun take(handoffId: Long): Boolean = taken.add(handoffId)
        override fun done(handoffId: Long, kind: String, outcome: String) {
            calls += "done $kind $outcome"
        }

        override fun product(handoffId: Long, productId: String, price: String) {
            calls += "product $productId $price"
        }

        override fun subscription(handoffId: Long, productId: String, accountId: String, pending: Boolean) {
            calls += "subscription $productId $accountId $pending"
        }

        override fun report(proof: PlanProof) {
            calls += "report ${proof.id} ${proof.productId}"
        }
    }

    private var browser = true
    private val app = object : PlanHandoffApp {
        override fun openPage(url: String): Boolean = browser.also { calls += "open $url" }
        override fun addSignIn() {
            calls += "sign in"
        }

        override fun checkGuest() {
            calls += "check guest"
        }

        override fun signInAgain() {
            calls += "sign in again"
        }
    }

    private class FakeStore(
        private val calls: MutableList<String>,
        private val reads: PlanStoreRead? = null,
        private val kept: List<PlanProof> = emptyList(),
        private val answer: suspend () -> PlanStoreAnswer = { PlanStoreAnswer(Sdk.SidecarComputeOutcomeCancelled) },
    ) : PlanStore {
        override suspend fun read(): PlanStoreRead? = reads
        override suspend fun buy(handoff: PlanHandoff): PlanStoreAnswer {
            calls += "buy ${handoff.productId} for ${handoff.accountId} in place of ${handoff.replaceProductId}"
            return answer()
        }

        override fun proofs(): List<PlanProof> = kept
        override suspend fun acknowledge(proofId: String) {
            calls += "acknowledge $proofId"
        }

        override fun forget(proofId: String) {
            calls += "forget $proofId"
        }
    }

    private fun proof(id: String) = PlanProof(id, "google_play", "compute.mini.monthly", "{}")

    private fun buy(id: Long = 1) = PlanHandoff(
        id, Sdk.SidecarComputeHandoffBuyInStore, productId = "compute.mini.monthly", accountId = "account-a", replaceProductId = "ur.pro",
    )

    /** Google Play gives a change at the renewal as a new purchase with the plan in force: it counts, and no purchase of anything else does. */
    @Test
    fun aPurchaseIsKnownByWhatItsSheetWasFor() {
        val today = PlanHandoff(1, Sdk.SidecarComputeHandoffBuyInStore, "compute.pro.monthly", "account-a", "compute.mini.monthly", Sdk.SidecarComputeReplaceProrated)
        assertTrue(planBoughtFor(today, listOf("compute.pro.monthly")))
        assertFalse(planBoughtFor(today, listOf("compute.mini.monthly")))
        val later = today.copy(replaceMode = Sdk.SidecarComputeReplaceAtRenewal)
        assertTrue(planBoughtFor(later, listOf("compute.mini.monthly")))
        assertTrue(planBoughtFor(later, listOf("compute.mini.monthly", "compute.pro.monthly")))
        assertFalse(planBoughtFor(later, listOf("ur.pro")))
        assertFalse(planBoughtFor(later, emptyList()))
    }

    @Test
    fun aHandoffRunsOnce() = runTest {
        val handoffs = PlanHandoffs(target, FakeStore(calls), app)
        repeat(3) { handoffs.run(buy()) }
        assertEquals(
            listOf("buy compute.mini.monthly for account-a in place of ur.pro", "done buy_in_store cancelled"),
            calls,
        )
    }

    /** The proof goes first: how the sheet ended says nothing of a purchase that was made. */
    @Test
    fun aPurchaseIsReportedBeforeItsSheetIsAnswered() = runTest {
        val store = FakeStore(calls) { PlanStoreAnswer(Sdk.SidecarComputeOutcomeDone, proof("proof-a")) }
        PlanHandoffs(target, store, app).run(buy())
        assertEquals(listOf("report proof-a compute.mini.monthly", "done buy_in_store done"), calls.drop(1))
    }

    /** While a sheet is open nothing answers for it, and what else is asked is done. */
    @Test
    fun anOpenSheetHoldsNothingElse() = runTest {
        val sheet = CompletableDeferred<PlanStoreAnswer>()
        val handoffs = PlanHandoffs(target, FakeStore(calls) { sheet.await() }, app)
        launch { handoffs.run(buy()) }
        runCurrent()
        handoffs.run(PlanHandoff(2, Sdk.SidecarComputeHandoffAcknowledge, proofId = "proof-b"))
        assertEquals(listOf("acknowledge proof-b"), calls.drop(1))
        sheet.complete(PlanStoreAnswer(Sdk.SidecarComputeOutcomeUnknown))
        runCurrent()
        assertEquals("done buy_in_store unknown", calls.last())
    }

    @Test
    fun aStoreAnswersOrIsSaidToHaveFailed() = runTest {
        val read = PlanStoreRead(
            products = listOf(PlanStoreRead.Product("compute.mini.monthly", "€9.99")),
            subscriptions = listOf(PlanStoreRead.Subscription("ur.pro", "account-a", pending = false)),
        )
        val asked = PlanHandoff(1, Sdk.SidecarComputeHandoffReadStore)
        PlanHandoffs(target, FakeStore(calls, read), app).run(asked)
        assertEquals(
            listOf("product compute.mini.monthly €9.99", "subscription ur.pro account-a false", "done read_store done"),
            calls,
        )
        calls.clear()
        // Play that is gone, and a build without a store
        for (store in listOf(FakeStore(calls), null)) {
            taken.clear()
            PlanHandoffs(target, store, app).run(asked)
        }
        assertEquals(List(2) { "done read_store failed" }, calls)
        calls.clear()
        taken.clear()
        PlanHandoffs(target, null, app).run(buy())
        assertEquals(listOf("done buy_in_store failed"), calls)
    }

    @Test
    fun aPageThatDidNotOpenIsSaid() = runTest {
        val handoffs = PlanHandoffs(target, null, app)
        handoffs.run(PlanHandoff(1, Sdk.SidecarComputeHandoffOpenUrl, url = "https://pay.example/a"))
        browser = false
        handoffs.run(PlanHandoff(2, Sdk.SidecarComputeHandoffOpenUrl, url = "https://pay.example/b"))
        assertEquals(
            listOf("open https://pay.example/a", "done open_url done", "open https://pay.example/b", "done open_url failed"),
            calls,
        )
    }

    @Test
    fun theRestAreTheAppsAndTheProofs() = runTest {
        val handoffs = PlanHandoffs(target, FakeStore(calls, kept = listOf(proof("proof-a"), proof("proof-b"))), app)
        handoffs.reportKept()
        handoffs.run(PlanHandoff(1, Sdk.SidecarComputeHandoffAddSignIn))
        handoffs.run(PlanHandoff(2, Sdk.SidecarComputeHandoffCheckGuest))
        handoffs.run(PlanHandoff(3, Sdk.SidecarComputeHandoffForget, proofId = "proof-a"))
        assertEquals(
            listOf("report proof-a compute.mini.monthly", "report proof-b compute.mini.monthly", "sign in", "check guest", "forget proof-a"),
            calls,
        )
    }

    /** The account's own sign-in is opened once, and answered by the person alone. */
    @Test
    fun theAccountsSignInIsAskedForOnce() = runTest {
        val handoffs = PlanHandoffs(target, FakeStore(calls), app)
        repeat(2) { handoffs.run(PlanHandoff(9, Sdk.SidecarComputeHandoffAccountSignIn)) }
        assertEquals(listOf("sign in again"), calls)
    }
}
