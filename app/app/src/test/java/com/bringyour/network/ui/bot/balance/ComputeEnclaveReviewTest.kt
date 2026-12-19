package com.bringyour.network.ui.bot.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComputeEnclaveReviewTest {
    private val machine = ComputeMachine("cpu-1", "cathedral", hour = 6_000_000)
    private val base = ComputeSeller("cpu-1", "cathedral", 6_000_000, 4_320_000_000)
    private val seller = base.copy(machine = machine)
    private val prices = ComputePrices(enclaves = listOf(base), machines = listOf(machine))
    private val original = """{
        "spec":{"name":"mail-indexer","provider":"cathedral","reserve_month":true},
        "review":{"name":"mail-indexer","enclave_id":"a","incarnation":1,"shape":"cpu-1","role":"indexer",
        "provider":"cathedral","label":"","egress":"auto","keeper":false,"hour_nano_usd":6000000,
        "reserve_month":true,"reserve_nano_usd":4320000000,"disclosure_version":2,"needs_disclosure":false},
        "unknown_member":"kept"
    }""".trimIndent()

    @Test
    fun reservedUntilUsesOnlyTheRunningEnclavesOwnOpenMonth() {
        val card = ComputeEnclaveCard("a", "mail-indexer", "running", 2, "indexer", "cpu-1", "cathedral")
        val open = ComputeReserveRow("a", 1_798_156_800_000L, 4_320_000_000L, renew = false, open = true)
        val other = open.copy(enclave = "b")
        val closed = open.copy(open = false)
        val balance = ComputeReservations(reserves = listOf(other, closed, open))
        assertEquals(open, card.reservedMonth(balance))
        assertFalse(card.restartable)
        assertEquals(null, card.copy(state = "stopped").reservedMonth(balance))
        assertEquals(null, card.copy(state = "unavailable").reservedMonth(balance))
        assertEquals(null, card.reservedMonth(balance.copy(reserves = listOf(other, closed))))
        assertEquals(null, card.reservedMonth(balance.copy(reserves = listOf(open, open))))
    }

    @Test
    fun createConfirmsTheEntireUnmodifiedPreviewIncludingTheReserve() {
        val review = prices.preview("mail-indexer", seller, indexer = true, reserve = true, card = null, indexerShape = "cpu-1") { spec ->
            assertTrue(spec.contains(""""provider":"cathedral""""))
            assertTrue(spec.contains(""""reserve_month":true"""))
            assertFalse(spec.contains("start_id"))
            original
        }
        assertEquals(4_320_000_000L, review.terms.amount)
        var calls = 0
        review.submit(create = {
            calls++
            assertEquals(original, it)
            """{"enclave_id":"a"}"""
        }, restart = { error("unexpected restart") })
        assertEquals(1, calls)
    }

    @Test
    fun newIndexerUsesTheReviewedRoomAndRefusesAMissingOrChangedShape() {
        val largerRoom = machine.copy(shape = "cpu-2s", hour = 12_000_000)
        val largerPrice = base.copy(shape = "cpu-2s", hour = 12_000_000, reserve = 8_640_000_000)
        val larger = largerPrice.copy(machine = largerRoom)
        val catalog = ComputePrices(enclaves = listOf(base, largerPrice), machines = listOf(machine, largerRoom))
        val offer = original.replace("cpu-1", "cpu-2s").replace("6000000", "12000000").replace("4320000000", "8640000000")
        val review = catalog.preview("mail-indexer", larger, true, true, null, "cpu-2s") { spec ->
            assertTrue(spec.contains(""""shape":"cpu-2s""""))
            offer
        }
        assertEquals(larger.reserve, review.terms.amount)
        var calls = 0
        for (shape in listOf(null, "", "cpu-1")) {
            assertTrue(runCatching {
                catalog.preview("mail-indexer", larger, true, true, null, shape) { calls++; offer }
            }.isFailure)
        }
        assertEquals(0, calls)
    }

    @Test
    fun aRestartLeavesTheSellerToTheSavedSettingsAndMayTurnOffTheMonth() {
        val card = ComputeEnclaveCard("a", "mail-indexer", "stopped", 1, "indexer", "cpu-1", "cathedral", keeper = "k")
        val reply = original.replace(""""incarnation":1""", """"incarnation":2""")
            .replace(""""keeper":false""", """"keeper":true""").replace(""""reserve_month":true""", """"reserve_month":false""")
            .replace("4320000000", "0")
        val review = prices.preview(card.name, base, true, false, card) {
            assertTrue(it.contains(""""start_id":"a""""))
            assertFalse(it.contains("provider"))
            assertFalse(it.contains("shape"))
            reply
        }
        assertEquals(0L, review.terms.amount)
        review.submit(create = { error("unexpected create") }, restart = {
            assertEquals(reply, it)
            """{"enclave_id":"a"}"""
        })
        for (changed in listOf(card.copy(state = "running"), card.copy(incarnation = 2), card.copy(provider = "other"))) {
            assertTrue(runCatching { prices.preview(changed.name, base, true, false, changed) { reply } }.isFailure)
        }
    }

    @Test
    fun aChangedQuoteOrStaleDisclosureNeverReachesConfirmation() {
        for (reply in listOf(
            original.replace("cathedral", "other"),
            original.replace("6000000", "6000001"),
            original.replace("4320000000", "4320000001"),
            original.replace("cpu-1", "cpu-2"),
            original.replace(""""reserve_month":true""", """"reserve_month":false"""),
            original.replace(""""disclosure_version":2""", """"disclosure_version":1"""),
            original.replace(""""label":"""", """"label":"AP"""),
            original.replace("indexer", "agents"),
        )) {
            assertTrue(runCatching { prices.preview("mail-indexer", seller, true, true, null, "cpu-1") { reply } }.isFailure)
        }
        var calls = 0
        val changed = seller.copy(hour = 7_000_000)
        assertTrue(runCatching { prices.preview("a", changed, false, false, null) { calls++; original } }.isFailure)
        assertEquals(0, calls)
    }
}
