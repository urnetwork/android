package com.bringyour.network.ui.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One sdk controller for the signed-in device (DeviceSnapshots): opened once a
 * device, closed when the device goes, its snapshots shown only while it is
 * the current one and never an older one over a newer.
 */
class DeviceSnapshotsTest {

    private data class State(val version: Long, val of: String)

    private class FakeController(val device: String, val onChange: (State) -> Unit) : SnapshotController<State> {
        var now = State(1, device)
        var closes = 0
        override fun read(): State = now
        override fun close() {
            closes += 1
        }
    }

    private val empty = State(0, "")
    private val opened = mutableListOf<FakeController>()
    private val reads = mutableListOf<() -> Unit>()
    // runs inside an open, before it returns
    private var duringOpen: (() -> Unit)? = null

    private val snapshots = DeviceSnapshots<String, FakeController, State>(
        empty = empty,
        versionOf = { it.version },
        open = { device, onChange ->
            FakeController(device, onChange).also { controller ->
                opened.add(controller)
                duringOpen?.let {
                    duringOpen = null
                    it()
                }
            }
        },
        inBackground = { reads.add(it) },
    )

    private fun runReads() {
        while (reads.isNotEmpty()) {
            reads.removeAt(0)()
        }
    }

    @Test
    fun aDeviceHasOneControllerUntilItGoes() {
        assertNull(snapshots.controller)
        snapshots.setDevice("a")
        snapshots.setDevice("a")
        assertEquals(1, opened.size)
        assertSame(opened[0], snapshots.controller)
        runReads()
        assertEquals(State(1, "a"), snapshots.state.value)
        assertEquals(0, opened[0].closes)

        snapshots.setDevice(null)
        assertEquals(1, opened[0].closes)
        assertNull(snapshots.controller)
        // nothing of the network that left is shown
        assertEquals(empty, snapshots.state.value)
        snapshots.setDevice(null)
        assertEquals(1, opened[0].closes)
    }

    @Test
    fun aNewSignInHasItsOwnControllerAndTheFormersSnapshotsAreDropped() {
        snapshots.setDevice("a")
        snapshots.setDevice("b")
        assertEquals(1, opened[0].closes)
        // under way as the former one closed
        opened[0].onChange(State(9, "a"))
        runReads()
        assertEquals(State(1, "b"), snapshots.state.value)
        opened[1].onChange(State(2, "b"))
        assertEquals(State(2, "b"), snapshots.state.value)
    }

    @Test
    fun anOlderSnapshotNeverReplacesANewerOne() {
        snapshots.setDevice("a")
        // the listener is ahead of the first read
        opened[0].onChange(State(3, "a"))
        runReads()
        assertEquals(State(3, "a"), snapshots.state.value)
        opened[0].onChange(State(2, "a"))
        assertEquals(State(3, "a"), snapshots.state.value)
    }

    @Test
    fun aDeviceThatLeftWhileItsControllerOpenedLeavesNoneOpen() {
        duringOpen = { snapshots.setDevice(null) }
        snapshots.setDevice("a")
        assertEquals(1, opened.single().closes)
        assertNull(snapshots.controller)

        duringOpen = { snapshots.setDevice("c") }
        snapshots.setDevice("b")
        assertEquals(listOf(1, 1, 0), opened.map { it.closes })
        assertEquals("c", snapshots.controller?.device)
        runReads()
        assertEquals(State(1, "c"), snapshots.state.value)
        assertTrue(reads.isEmpty())
    }
}
