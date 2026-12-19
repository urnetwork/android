package com.bringyour.network.ui.bot.balance

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic machine reads and unmodified review responses. No launch can leave these fixtures. */
class ComputeMachineTest {
    private val offer = ComputeMachine("cpu-1", "tee-a", 6_000_000, "AP", "Finland")
    private val price = ComputeSeller(offer.shape, offer.provider, offer.hour, offer.hour * 720)
    private val prices = ComputePrices(enclaves = listOf(price), machines = listOf(offer))

    @Test
    fun evenOneOfferIsNotSelectedUntilTheCustomerPicksIt() {
        val one = prices.offeredMachines(offer.shape)
        assertEquals(price.copy(machine = offer), one.single())
        assertNull(initialEnclaveChoice(one, null))
        val card = ComputeEnclaveCard("a", "studio", "stopped", 1, "agents", price.shape, price.provider)
        assertEquals(price, initialEnclaveChoice(listOf(price), card))
        assertNull(initialEnclaveChoice(one, card.copy(provider = "new")))
    }

    @Test
    fun ratesPrecedeCpuOrderAndTiesKeepTheVerifiedListingOrder() {
        val higher = price.copy(provider = "high", hour = 7_000_000, reserve = 5_040_000_000)
        val other = price.copy(provider = "tee-b")
        val catalog = ComputePrices(
            enclaves = listOf(price, higher, other),
            machines = listOf(offer.copy(provider = higher.provider, hour = higher.hour), offer.copy(provider = other.provider), offer),
        )
        assertEquals(listOf("tee-b", "tee-a", "high"), catalog.offeredMachines(offer.shape).map { it.provider })
    }

    @Test
    fun aLegacyPeerOrConflictingSellerCannotSupplyAnOffer() {
        assertTrue(readComputeMachines { throw IllegalStateException() }.isEmpty())
        assertTrue(runCatching { readComputeMachines { throw CancellationException() } }.exceptionOrNull() is CancellationException)
        val unpriced = readComputeMachines { """[{"provider":"tee-a","shape_id":"cpu-1","label":"AP"}]""" }
        for (rows in listOf(
            unpriced, emptyList(), listOf(offer, offer), listOf(offer.copy(hour = 1)),
            listOf(offer.copy(label = "")), listOf(offer.copy(claim = "Finland\nA2")),
            listOf(offer.copy(claim = "custodian: cloud")), listOf(offer.copy(claim = "Finland\u202e")),
        )) assertTrue(prices.copy(machines = rows).offeredMachines(price.shape).isEmpty())
        assertTrue(prices.copy(enclaves = listOf(price, price)).offeredMachines(price.shape).isEmpty())
        assertTrue(!offer.copy(provider = "cathedral").ready())
    }

    @Test
    fun aChangedClaimOrLabelRequiresAFreshReview() {
        val seller = prices.offeredMachines(price.shape).single()
        val original = """{"review":{"name":"studio","enclave_id":"a","incarnation":1,"shape":"cpu-1","role":"agents",
            "provider":"tee-a","label":"AP","egress":"auto","keeper":false,"hour_nano_usd":6000000,
            "reserve_month":false,"reserve_nano_usd":0,"disclosure_version":1,"needs_disclosure":true,
            "region_claim":"Finland"}}"""
        val review = prices.preview("studio", seller, false, false, null) { original }
        assertTrue(review.terms.needsDisclosure)
        for (changed in listOf(original.replace("Finland", "Norway"), original.replace("AP", "A1"))) {
            assertTrue(runCatching { prices.preview("studio", seller, false, false, null) { changed } }.isFailure)
        }
        var calls = 0
        val fresh = prices.copy(machines = listOf(offer.copy(claim = "Norway")))
        assertTrue(runCatching { fresh.preview("studio", seller, false, false, null) { calls++; original } }.isFailure)
        assertEquals(0, calls)
    }
}
