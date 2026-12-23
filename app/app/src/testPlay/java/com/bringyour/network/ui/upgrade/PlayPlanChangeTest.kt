package com.bringyour.network.ui.upgrade

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A monthly Play plan changes to yearly: the purchase names the monthly plan it
 * replaces, else Play refuses it as already owned.
 */
class PlayPlanChangeTest {

    private val monthly = PlayOwnedPlan(
        purchaseToken = "monthly-token",
        products = listOf("supporter"),
        purchased = true,
        autoRenewing = true,
        networkId = "network-a",
    )

    private fun replaced(vararg owned: PlayOwnedPlan, changeToYearly: Boolean = true): String? =
        playPlanToReplace(owned.toList(), "supporter", "network-a", changeToYearly)

    @Test
    fun theMonthlyPlanIsReplaced() {
        assertEquals("monthly-token", replaced(monthly))
        assertEquals("monthly-token", replaced(monthly.copy(purchaseToken = "other", products = listOf("other")), monthly))
    }

    @Test
    fun aPurchaseThatChangesNothingReplacesNothing() {
        assertNull(replaced(monthly, changeToYearly = false))
        assertNull(replaced())
    }

    /** Another network's plan stays: its Pro would end. */
    @Test
    fun anotherNetworksPlanIsNeverReplaced() {
        assertNull(replaced(monthly.copy(networkId = "network-b")))
        assertNull(replaced(monthly.copy(networkId = null)))
    }

    @Test
    fun aPlanThatWasTurnedOffOrIsStillPendingIsNotReplaced() {
        assertNull(replaced(monthly.copy(autoRenewing = false)))
        assertNull(replaced(monthly.copy(purchased = false)))
        assertNull(replaced(monthly.copy(purchaseToken = "")))
    }

    /** The year is paid at once and what is left of the month is added: no free wait, no lost days. */
    @Test
    fun theLaunchPaysTheYearNow() {
        val activity = File("src/google/java/com/bringyour/network/MainActivity.kt").readText()
        val change = activity.substringAfter("val changeToYearly = ").substringBefore("launchBillingFlow(")
        assertTrue(change.contains("buyPro.value?.kind == Sdk.BuyProKindChangeToYearly"))
        assertTrue(change.contains(".setOldPurchaseToken(oldPurchaseToken)"))
        assertTrue(change.contains("ReplacementMode.CHARGE_FULL_PRICE"))
    }
}
