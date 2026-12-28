package com.bringyour.network.ui.kit

import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Test

/** A controller's snapshot as state: when it runs, what is read, and on which thread it is published. */
class KitHolderTest {

    private class Snapshot(val version: Long, val text: String)

    // a controller of the test's own: its calls in order, and its one listener
    private inner class Controller : KitController<Snapshot, String> {
        val calls = mutableListOf<String>()
        var held = Snapshot(1, "one")
        var reads = 0
        val since = mutableListOf<Long>()
        var changed: (() -> Unit)? = null

        override val viewController = object : ViewController {
            override fun start() { calls += "start" }
            override fun stop() { calls += "stop" }
            override fun close() { calls += "controller closed" }
        }

        override fun listen(changed: () -> Unit) = Sub { this.changed = null }.also { this.changed = changed }
        override fun snapshotSince(version: Long) = held.also { since += version }
        override fun version(snapshot: Snapshot) = snapshot.version
        override fun read(snapshot: Snapshot, previous: String?): String {
            reads += 1
            return snapshot.text
        }

        override fun close() { calls += "close" }

        fun change(version: Long, text: String) {
            held = Snapshot(version, text)
            changed?.invoke()
        }
    }

    private val mainScheduler = TestCoroutineScheduler()
    private val readScheduler = TestCoroutineScheduler()
    private val controller = Controller()
    private val holder = KitHolder(
        CoroutineScope(StandardTestDispatcher(mainScheduler)), controller, StandardTestDispatcher(readScheduler),
    )

    private fun settle() = repeat(4) {
        mainScheduler.runCurrent()
        readScheduler.runCurrent()
    }

    @Test
    fun theSnapshotIsReadOffTheMainThreadAndPublishedOnIt() {
        holder.start()
        mainScheduler.runCurrent()
        assertEquals(0, controller.reads)
        readScheduler.runCurrent()
        assertEquals(1, controller.reads)
        assertEquals(null, holder.snapshot)
        mainScheduler.runCurrent()
        assertEquals("one", holder.snapshot)
    }

    @Test
    fun aBurstIsOneReadAndAVersionAlreadyHeldIsNone() {
        holder.start()
        settle()
        controller.reads = 0
        (2L..200L).forEach { controller.change(it, "change $it") }
        settle()
        assertEquals("change 200", holder.snapshot)
        assertEquals(1, controller.reads)
        controller.changed?.invoke()
        settle()
        assertEquals(1, controller.reads)
        // each from the version the last one gave; what came during the read is asked for once more
        assertEquals(listOf(0L, 1L, 200L, 200L), controller.since)
    }

    @Test
    fun theControllerRunsWhileAnythingShowsItAndKeepsItsLastSnapshot() {
        holder.start()
        holder.start()
        settle()
        holder.stop()
        assertEquals(listOf("start"), controller.calls)
        holder.stop()
        holder.stop()
        assertEquals(listOf("start", "stop"), controller.calls)
        assertEquals("one", holder.snapshot)
        // what stopping cleared is published too: a secret doesn't stay on a hidden screen
        controller.change(2, "")
        settle()
        assertEquals("", holder.snapshot)
        holder.start()
        assertEquals(listOf("start", "stop", "start"), controller.calls)
    }

    @Test
    fun closingStopsItOnceAndNothingIsKeptOrPublishedAfter() {
        holder.start()
        settle()
        val late = controller.changed
        holder.close()
        holder.close()
        assertEquals(listOf("start", "stop", "close"), controller.calls)
        assertEquals(null, controller.changed)
        controller.held = Snapshot(2, "late")
        late?.invoke()
        settle()
        // and what was shown, a secret perhaps, is not kept
        assertEquals(null, holder.snapshot)
        holder.start()
        assertEquals(listOf("start", "stop", "close"), controller.calls)
    }
}
