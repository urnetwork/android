package com.bringyour.network.ui.bot.balance

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The SDK fixtures also exercise the Android decoders on both app distributions. */
class ComputeGoldensTest {
    private fun golden(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/compute/$name.json"))
            .bufferedReader().use { it.readText() }

    @Test
    fun teamMemberCanRequestButCannotBuy() {
        val plans = ComputePlans.decode(golden("tiers-member"))
        assertEquals("team", plans.current)
        assertFalse(plans.mayBuy)
        assertTrue(plans.amounts("android_direct", "card").isEmpty())
        assertNull(plans.playOffer("pro", "play", beta = false))
        val prompt = SidecarJson.decodeFromString<ComputePrompt>(golden("ask-admin"))
        assertEquals(ComputePrompt("request", "pro"), prompt)
    }

    @Test
    fun ownerHasAStoreUpgradeAndASeparateWebCap() {
        val plans = ComputePlans.decode(golden("tiers-owner"))
        assertEquals("mini", plans.current)
        assertFalse(plans.subscribe("android_direct", "pro"))
        assertEquals("compute.pro.monthly", plans.playOffer("pro", "play", beta = false)?.playProductId)
        assertNull(plans.playOffer("pro", "play", beta = true))
        assertEquals(15_000_000_000L, plans.paygo?.charged)
        assertEquals(plans.paygo?.cap, plans.paygo?.charged)
        assertEquals(4_380_000_000L, plans.prices.summary?.single()?.month)
        assertEquals(listOf(4_320_000_000L, 5_760_000_000L), plans.prices.sellers("cpu-1").map { it.reserve })
        val prompt = SidecarJson.decodeFromString<ComputePrompt>(golden("upgrade-cap"))
        assertEquals(ComputePrompt("upgrade", "pro", raiseCap = true), prompt)
    }

    @Test
    fun reservesExpiryAndTheStorageEstimateKeepTheirUnits() {
        val balance = SidecarJson.decodeFromString<ComputeReservations>(golden("balance"))
        assertEquals("2027-12-16T00:00:00Z", balance.expiry)
        assertEquals(100_000_000_000L, balance.storage?.bytes)
        assertTrue(balance.storage?.funded == true)
        val month = checkNotNull(balance.reserves).single()
        assertTrue(month.open && month.renew)
        assertEquals(4_320_000_000L, month.left)
        val estimate = SidecarJson.decodeFromString<ComputeStorageEstimate>(golden("storage-estimate"))
        assertEquals(ComputeStorageEstimate(1_972_602_740, 2_000_000_000), estimate)
    }

    @Test
    fun cacheWritesCountLongWritesOnlyOnce() {
        val result = ComputeJson.spend(golden("spend-by-member")) as ComputeRead.Ok
        val line = result.value.lines.first().total
        assertEquals(2_000L, line.cached)
        assertEquals(400L, line.writes)
    }
}
