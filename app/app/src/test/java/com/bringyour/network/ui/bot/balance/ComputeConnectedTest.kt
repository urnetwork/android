package com.bringyour.network.ui.bot.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The comparison is display only. Cloud prices never become a brokered seller or a reserve. */
class ComputeConnectedTest {
    private val shape = "cpu-2"
    private val row = """{"cloud":"gcp","region_claim":"us-central1","shape_id":"cpu-2","label":"A1","holder":"Google Cloud","disclosure":"Your devices check everything it boots","hour_nano_usd":8500000}"""

    @Test
    fun anonymousAndConnectedOffersKeepTheirPriceAndIndependentChoices() {
        val machine = ComputeMachine(shape, "hippius", 6_000_000, "AP", "Finland")
        val seller = ComputeSeller(shape, machine.provider, machine.hour, machine.hour * 720)
        val connected = connectedPrices("[$row]", shape)
        assertEquals("Google Cloud", connected.single().holder)
        val prices = ComputePrices(enclaves = listOf(seller), machines = listOf(machine), connected = connected)
        val rows = prices.comparison(shape, null)
        assertEquals(listOf(6_000_000L, 8_500_000L), rows.map { it.hour })
        assertTrue(rows[0] is ComputeEnclavePrice.Broker)
        assertTrue(rows[1] is ComputeEnclavePrice.Cloud)
        assertNull(initialEnclaveChoice(prices.offeredMachines(shape), null))
        val cheaper = connected.single().copy(hour = 5_000_000)
        assertTrue(prices.copy(connected = listOf(cheaper)).comparison(shape, null).first() is ComputeEnclavePrice.Cloud)
        assertTrue(prices.comparison("cpu-4", null).isEmpty())
        assertTrue(prices.copy(machines = emptyList()).offeredMachines(shape).isEmpty())
    }

    @Test
    fun unknownPrivateFieldsUnpricedAndAmbiguousRowsAreUnavailable() {
        for (text in listOf(
            null, "", "{}", "[$row,$row]",
            "[" + row.replaceFirst("{", """{"project":"other",""") + "]",
            "[" + row.replace("Google Cloud", "other") + "]",
            "[" + row.replace("A1", "AP") + "]",
            "[" + row.replace("8500000", "0") + "]",
            "[" + row.replace("8500000", Long.MAX_VALUE.toString()) + "]",
            "[" + row.replace("us-central1", "us/central") + "]",
            "[" + row.replace("cpu-2", "cpu-8") + "]",
            "[" + row.replace("everything", "nothing") + "]",
        )) {
            assertTrue(connectedPrices(text, shape).isEmpty())
        }
    }
}
