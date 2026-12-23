package com.bringyour.network.ui.settings

import com.bringyour.network.PurchaseReportPolicy.RestoreOutcome
import com.bringyour.network.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * "Restore purchases" in Settings: its place under the balance codes as on apple,
 * a line of its own for every outcome, and a report of every purchase Play has.
 */
class RestorePurchasesRowTest {

    private fun code(path: String) = File("src/$path").readText()

    @Test
    fun everyOutcomeHasItsOwnLine() {
        assertEquals(R.string.purchase_found_confirming_your_plan, restoreOutcomeLine(RestoreOutcome.Restored))
        assertEquals(R.string.subscription_purchased_under_different_account, restoreOutcomeLine(RestoreOutcome.WrongNetwork))
        assertEquals(R.string.purchase_could_not_be_verified, restoreOutcomeLine(RestoreOutcome.Unverified))
        assertEquals(R.string.purchase_pending_body, restoreOutcomeLine(RestoreOutcome.AwaitingApproval))
        assertEquals(R.string.couldn_t_restore_purchases, restoreOutcomeLine(RestoreOutcome.Failed))
        assertEquals(R.string.no_previous_purchases_were_found, restoreOutcomeLine(RestoreOutcome.NoneFound))
    }

    @Test
    fun theRowStandsUnderTheBalanceCodes() {
        val screen = code("main/java/com/bringyour/network/ui/settings/SettingsScreen.kt")
        val afterCodes = screen.substringAfter("stringResource(id = R.string.balance_codes_link)")
        val row = afterCodes.indexOf("restorePurchasesRow()")
        assertTrue(row in 0 until afterCodes.indexOf("Spacer("))
        // and the plan is followed until it shows
        assertTrue(code("main/java/com/bringyour/network/ui/MainNavHost.kt").contains("pollSubscriptionBalance = { subscriptionBalanceViewModel.pollSubscriptionBalance() }"))
    }

    /**
     * The quiet reconciles skip a purchase the server once answered terminally
     * (PurchaseReporter.actionFor). A restore that did so too would say nothing new.
     */
    @Test
    fun aRestoreAsksAgainWhateverWasAnswered() {
        val restorer = code("google/java/com/bringyour/network/PurchaseRestorer.kt")
        assertFalse(restorer.contains("actionFor("))
        assertFalse(restorer.contains("reportedTerminalStatus("))
        assertTrue(restorer.indexOf("PurchaseReporter.persist(") in 0 until restorer.indexOf("PurchaseReporter.reportAndAcknowledge("))
    }
}
