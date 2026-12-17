package com.bringyour.network.ui.stats

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One block action controller's readings, as BlockActionsViewModel makes
 * them off the main thread (BlockActionsReader, factury crash/android A12):
 * the first reading and each burst read the rows, the slow tick only their
 * exits, a report of the counts neither, and a burst or a tick that comes
 * during a reading is read by the next one.
 */
class BlockActionsReaderTest {
    private fun row(id: String) = BlockActionUi(
        id = id, timeMillis = 1, hosts = listOf("a.test"), ips = listOf("192.0.2.1"),
        matchedHosts = emptyList(), matchedIps = emptyList(),
        hostBaseNames = emptyList(), block = false, local = false,
        hasBlockOverride = false, hasRouteOverride = false, overrideId = null, byteCount = 10,
    )

    private class Fixture {
        var rows = listOf<BlockActionUi>()
        var rowReads = 0
        var exitReads = 0
        // runs inside the next row read, as a burst arriving mid-reading
        var duringRowRead: (() -> Unit)? = null
        val reader = BlockActionsReader(
            BlockActionsProjection(
                readRows = {
                    rowReads++
                    val found = rows
                    duringRowRead?.also { duringRowRead = null }?.invoke()
                    found
                },
                readExits = { exitReads++; mapOf("192.0.2.1" to setOf("exit")) },
                collapseHosts = { it },
            )
        )
    }

    @Test
    fun theFirstReadingReadsTheRowsWithTheirExits() {
        val fixture = Fixture()
        fixture.rows = listOf(row("a"))
        assertEquals(listOf("a"), fixture.reader.read().map { it.id })
        assertEquals(1, fixture.rowReads)
        assertEquals(1, fixture.exitReads)
    }

    @Test
    fun theTickReadsOnlyTheExitsAndTheCountsNeither() {
        val fixture = Fixture()
        fixture.rows = listOf(row("a"))
        fixture.reader.read()
        // the counts reported: the rows as last read
        repeat(3) { assertEquals(listOf("a"), fixture.reader.read().map { it.id }) }
        assertEquals(1, fixture.rowReads)
        assertEquals(1, fixture.exitReads)
        // the slow tick: the exits only
        fixture.reader.askExits()
        assertEquals(listOf("a"), fixture.reader.read().map { it.id })
        assertEquals(1, fixture.rowReads)
        assertEquals(2, fixture.exitReads)
    }

    @Test
    fun aBurstReadsTheRowsOnce() {
        val fixture = Fixture()
        fixture.reader.read()
        fixture.rows = listOf(row("b"), row("a"))
        fixture.reader.askRows()
        fixture.reader.askRows()
        fixture.reader.askExits()
        assertEquals(listOf("b", "a"), fixture.reader.read().map { it.id })
        assertEquals(listOf("b", "a"), fixture.reader.read().map { it.id })
        assertEquals(2, fixture.rowReads)
        // the rows' reading read their exits (the first, of no rows, had none
        // to read), so the tick asked with it is spent
        assertEquals(1, fixture.exitReads)
    }

    @Test
    fun aBurstDuringAReadingIsReadByTheNextOne() {
        val fixture = Fixture()
        fixture.rows = listOf(row("a"))
        fixture.duringRowRead = {
            fixture.rows = listOf(row("c"), row("a"))
            fixture.reader.askRows()
        }
        // read while the burst came: the rows as the read found them
        assertEquals(listOf("a"), fixture.reader.read().map { it.id })
        // the burst's rows, not lost to the reading under way
        assertEquals(listOf("c", "a"), fixture.reader.read().map { it.id })
        assertEquals(2, fixture.rowReads)
    }

    @Test
    fun aTickDuringARowsReadingIsReadByTheNextOne() {
        val fixture = Fixture()
        fixture.rows = listOf(row("a"))
        fixture.duringRowRead = { fixture.reader.askExits() }
        fixture.reader.read()
        assertEquals(1, fixture.exitReads)
        fixture.reader.read()
        assertEquals(1, fixture.rowReads)
        assertEquals(2, fixture.exitReads)
    }
}
