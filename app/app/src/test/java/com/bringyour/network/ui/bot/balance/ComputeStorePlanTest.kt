package com.bringyour.network.ui.bot.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComputeStorePlanTest {
    private val mini = ComputePlan("mini", "Compute Mini", 14_990_000_000L, 5, "compute.mini.monthly", "mini")
    private val pro = ComputePlan("pro", "Compute Pro", 29_990_000_000L, 15, "compute.pro.monthly", "pro")
    private val plans = ComputePlans(listOf(mini, pro), "community", ComputePrices(), salesOpen = true, mayBuy = true, networkId = "n")
    private val active = ComputePaidPeriod("mini", "active", "google_play", 1)
    private val upgrade = plans.copy(period = active)

    @Test
    fun playOnlyOffersMatchingMonthlyProductsToTheCurrentPayerOutsideBeta() {
        assertEquals(mini, plans.playOffer("mini", "play", false))
        assertEquals(pro, upgrade.playOffer("pro", "play", false))
        assertNull(upgrade.playOffer("mini", "play", false))
        assertNull(plans.playOffer("mini", "play", true))
        assertNull(plans.playOffer("mini", "android_direct", false))
        assertNull(plans.copy(mayBuy = false).playOffer("mini", "play", false))
        assertNull(plans.copy(salesOpen = false).playOffer("mini", "play", false))
        assertNull(plans.copy(period = active.copy(market = "app_store")).playOffer("pro", "play", false))
        assertTrue(plans.amounts("play", "card").isEmpty())
        for (value in listOf("compute.credits_10", "team", "supporter", "compute.mini.yearly", pro.playProductId, "")) {
            val changed = plans.copy(plans = listOf(mini.copy(playProductId = value), pro))
            assertNull(changed.playOffer("mini", "play", false))
        }
    }

    @Test
    fun replacingAComputeOrProSubscriptionNeedsOnePurchaseLinkedToThisNetwork() {
        val old = ComputeStoreSubscription(mini.playProductId, "n", "proof", false)
        val supporter = ComputeStoreSubscription("supporter", "n", "old", false)
        val team = ComputeStoreSubscription("team", "n", "other", false)
        assertEquals(old, upgrade.replacement("n", listOf(old, team), false))
        assertEquals(supporter, plans.replacement("n", listOf(supporter, team), true))
        assertNull(plans.replacement("n", listOf(team), false))
        for (id in listOf(null, "", "other")) {
            val stale = plans.copy(networkId = id)
            assertTrue(runCatching { stale.replacement("n", emptyList(), false) }.isFailure)
            assertTrue(runCatching { stale.replacement("n", listOf(supporter), true) }.isFailure)
        }
        assertTrue(runCatching { plans.replacement("n", listOf(team), true) }.isFailure)
        for (proofs in listOf(
            emptyList(), listOf(old, supporter), listOf(supporter), listOf(ComputeStoreSubscription(mini.playProductId, "other", "proof", false)),
            listOf(ComputeStoreSubscription(mini.playProductId, "n", "pending", true)),
            listOf(ComputeStoreSubscription(mini.playProductId, null, "proof", false)),
        )) {
            assertTrue(runCatching { upgrade.replacement("n", proofs, false) }.isFailure)
        }
    }
}
