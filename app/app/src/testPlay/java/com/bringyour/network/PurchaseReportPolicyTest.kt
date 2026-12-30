package com.bringyour.network

import com.bringyour.sdk.Sdk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UPGRADE.md N1: a purchase acknowledged by a pre-report build (acknowledged on
 * PURCHASED, no server contact) must still be reported to the server once, and a
 * token the server answered terminally must not be reported again under the same
 * rules.
 *
 * Which purchases are reported, and what an answer means, are the sdk's rules
 * (Sdk.playPurchaseReportAction, Sdk.playPurchaseReportOutcome; the sdk's
 * purchase_report_generation_test.go), which a JVM test cannot call: here the app's
 * names for the sdk's answers, and the report loop that records each terminal answer.
 */
class PurchaseReportPolicyTest {

    private val terminalStatuses = setOf("credited", "already_credited", "wrong_network", "invalid")

    private class MemoryStore : PurchaseReportPolicy.Store {
        val proofs = mutableMapOf<String, String>()
        val attempts = mutableMapOf<String, Int>()
        val terminal = mutableMapOf<String, String>()

        override fun persist(productId: String, purchaseToken: String) {
            proofs[purchaseToken] = productId
        }

        override fun bumpAttempts(purchaseToken: String) {
            attempts[purchaseToken] = (attempts[purchaseToken] ?: 0) + 1
        }

        override fun markReportedTerminal(purchaseToken: String, status: String) {
            terminal[purchaseToken] = status
        }
    }

    @Test
    fun theSdksActionsAreTheAppsActions() {
        assertEquals(
            PurchaseReportPolicy.Action.ReportAndAcknowledge,
            PurchaseReportPolicy.actionOf(Sdk.PlayPurchaseReportActionReportAndAcknowledge)
        )
        assertEquals(PurchaseReportPolicy.Action.Report, PurchaseReportPolicy.actionOf(Sdk.PlayPurchaseReportActionReport))
        assertEquals(PurchaseReportPolicy.Action.None, PurchaseReportPolicy.actionOf(Sdk.PlayPurchaseReportActionNone))
        // an action from a newer sdk does nothing here
        assertEquals(PurchaseReportPolicy.Action.None, PurchaseReportPolicy.actionOf("an action from a newer sdk"))
        assertEquals("report_and_acknowledge", Sdk.PlayPurchaseReportActionReportAndAcknowledge)
        assertEquals("report", Sdk.PlayPurchaseReportActionReport)
        assertEquals("none", Sdk.PlayPurchaseReportActionNone)
    }

    /**
     * UPGRADE.md A1 (Play), and owner 2026-12-08 ("Yes, bind via signed-in app"): a
     * purchase without an obfuscated account id (the Play Store's own pages, a promo
     * code) is bound to the reporting network and credited, so `invalid` for one is
     * a purchase the server credits to no network: not this network's, never an
     * error; and wrong_network is one bound to another network.
     */
    @Test
    fun theSdksOutcomesAreTheAppsOutcomes() {
        assertEquals(PurchaseReportPolicy.Outcome.Credited, PurchaseReportPolicy.outcomeOf(Sdk.PurchaseReportOutcomeCredited))
        assertEquals(PurchaseReportPolicy.Outcome.WrongNetwork, PurchaseReportPolicy.outcomeOf(Sdk.PurchaseReportOutcomeWrongNetwork))
        assertEquals(PurchaseReportPolicy.Outcome.Invalid, PurchaseReportPolicy.outcomeOf(Sdk.PurchaseReportOutcomeInvalid))
        assertEquals(PurchaseReportPolicy.Outcome.NotThisNetwork, PurchaseReportPolicy.outcomeOf(Sdk.PurchaseReportOutcomeNotThisNetwork))
        assertEquals(PurchaseReportPolicy.Outcome.Deferred, PurchaseReportPolicy.outcomeOf(Sdk.PurchaseReportOutcomeDeferred))
        assertEquals(PurchaseReportPolicy.Outcome.Deferred, PurchaseReportPolicy.outcomeOf("an outcome from a newer sdk"))
    }

    @Test
    fun aTerminalAnswerIsRecordedOnce() = runBlocking<Unit> {
        val store = MemoryStore()
        val token = "legacy-token"
        var verifyCalls = 0

        val status = PurchaseReportPolicy.reportUntilTerminal(
            store,
            "supporter",
            token,
            maxAttempts = 3,
            verifyOnce = { verifyCalls += 1; "credited" },
            isTerminal = { it in terminalStatuses },
            backoffMillis = { 0L },
        )

        assertEquals("credited", status)
        assertEquals(1, verifyCalls)
        // the record the sdk's rule reads on every later reconcile
        assertEquals("credited", store.terminal[token])
        assertEquals("supporter", store.proofs[token])
    }

    @Test
    fun transportFailureKeepsTheProofAndLeavesTheTokenUnflagged() = runBlocking<Unit> {
        val store = MemoryStore()
        val token = "legacy-token"

        val status = PurchaseReportPolicy.reportUntilTerminal(
            store,
            "supporter",
            token,
            maxAttempts = 3,
            verifyOnce = { null },
            isTerminal = { it in terminalStatuses },
            backoffMillis = { 0L },
        )

        assertNull(status)
        assertEquals("supporter", store.proofs[token])
        assertEquals(3, store.attempts[token])
        // no terminal answer recorded: the next reconcile (or the worker) reports it again
        assertTrue(token !in store.terminal)
    }

    @Test
    fun pendingAnswerIsRetriedUntilTerminal() = runBlocking<Unit> {
        val store = MemoryStore()
        val answers = ArrayDeque(listOf("pending", null, "already_credited"))

        val status = PurchaseReportPolicy.reportUntilTerminal(
            store,
            "supporter",
            "token",
            maxAttempts = 3,
            verifyOnce = { answers.removeFirst() },
            isTerminal = { it in terminalStatuses },
            backoffMillis = { 0L },
        )

        assertEquals("already_credited", status)
        assertEquals(2, store.attempts["token"])
        assertEquals("already_credited", store.terminal["token"])
    }

    /** "Restore purchases" says one line for all the purchases it reported. */
    @Test
    fun aRestoreNamesTheBestNews() {
        val credited = PurchaseReportPolicy.Outcome.Credited
        val wrongNetwork = PurchaseReportPolicy.Outcome.WrongNetwork
        val deferred = PurchaseReportPolicy.Outcome.Deferred
        val invalid = PurchaseReportPolicy.Outcome.Invalid
        val notThisNetwork = PurchaseReportPolicy.Outcome.NotThisNetwork

        fun restored(vararg outcomes: PurchaseReportPolicy.Outcome, hasPending: Boolean = false) =
            PurchaseReportPolicy.restoreOutcomeOf(outcomes.toList(), hasPending)

        assertEquals(PurchaseReportPolicy.RestoreOutcome.Restored, restored(invalid, deferred, wrongNetwork, credited, hasPending = true))
        assertEquals(PurchaseReportPolicy.RestoreOutcome.WrongNetwork, restored(invalid, deferred, wrongNetwork))
        // no answer yet: a new try can still find it, so it is not "none found"
        assertEquals(PurchaseReportPolicy.RestoreOutcome.Failed, restored(notThisNetwork, invalid, deferred))
        assertEquals(PurchaseReportPolicy.RestoreOutcome.Unverified, restored(notThisNetwork, invalid, hasPending = true))
        assertEquals(PurchaseReportPolicy.RestoreOutcome.AwaitingApproval, restored(notThisNetwork, hasPending = true))
        assertEquals(PurchaseReportPolicy.RestoreOutcome.NoneFound, restored(notThisNetwork))
        assertEquals(PurchaseReportPolicy.RestoreOutcome.NoneFound, restored())
    }

    /** Play that never answers ends the restore: the row takes taps again. */
    @Test
    fun aRestoreDoesNotWaitForPlayWithoutEnd() = runBlocking<Unit> {
        assertNull(PurchaseReportPolicy.restorePlayAnswer<Boolean>(timeoutMillis = 1L) { awaitCancellation() })
        assertEquals(true, PurchaseReportPolicy.restorePlayAnswer { true })
    }

    /**
     * A purchase refused for now names its day in place of the line about a different
     * account, also beside one that stays there, and a credited one still comes first.
     */
    @Test
    fun aRestoreThatCanSucceedLaterSaysSo() {
        val credited = PurchaseReportPolicy.Outcome.Credited
        val wrongNetwork = PurchaseReportPolicy.Outcome.WrongNetwork
        val deferred = PurchaseReportPolicy.Outcome.Deferred
        val dayMillis = 1_900_000_000_000L

        assertEquals(
            PurchaseReportPolicy.RestoreOutcome.UsedLately,
            PurchaseReportPolicy.restoreOutcomeOf(listOf(wrongNetwork, wrongNetwork, deferred), hasPending = true, dayMillis)
        )
        assertEquals(
            PurchaseReportPolicy.RestoreOutcome.Restored,
            PurchaseReportPolicy.restoreOutcomeOf(listOf(wrongNetwork, credited), hasPending = false, dayMillis)
        )
        assertEquals(
            PurchaseReportPolicy.RestoreOutcome.WrongNetwork,
            PurchaseReportPolicy.restoreOutcomeOf(listOf(wrongNetwork), hasPending = false, retryDayMillis = 0L)
        )
    }
}
