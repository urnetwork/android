package com.bringyour.network

import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Binder calls the app made on its own on the main thread, which waited
 * seconds on a busy system server (Play Android vitals, 60 days to 12-05,
 * factury crash/android): the startup's physical network snapshot
 * (hasPhysicalInternetNetwork under addOfflineCallback, A16), now asked on a
 * queue off the main thread with the offline callback registered on the main
 * thread with its answer (PhysicalNetworkRegistration). The tile's listening
 * request (A17) is SystemCallsOffMainWiringTest's: it needs the tile service.
 *
 * The main thread here is one thread ("test-main"), the queue's another
 * ("system-call"); every ordering is forced with latches, never with sleeps.
 */
class SystemCallsOffMainTest {
    companion object {
        private const val MAIN_THREAD = "test-main"
        private const val QUEUE_THREAD = "system-call"

        private fun awaitLatch(latch: CountDownLatch) {
            assertTrue("timed out", latch.await(10, TimeUnit.SECONDS))
        }
    }

    private lateinit var main: ExecutorService
    private lateinit var queueExecutor: ExecutorService
    private lateinit var queue: VpnStartQueue

    // what ran, with its thread, in order
    private val events = Collections.synchronizedList(mutableListOf<String>())

    @Before
    fun startThreads() {
        main = Executors.newSingleThreadExecutor { Thread(it, MAIN_THREAD) }
        queueExecutor = Executors.newSingleThreadExecutor { Thread(it, QUEUE_THREAD) }
        queue = VpnStartQueue(executor = queueExecutor, postToMain = { main.execute(it) })
    }

    @After
    fun stopThreads() {
        queueExecutor.shutdownNow()
        main.shutdownNow()
    }

    private fun <T> onMain(work: () -> T): T = main.submit(Callable(work)).get(10, TimeUnit.SECONDS)

    private fun drain() {
        queueExecutor.submit {}.get(10, TimeUnit.SECONDS)
        onMain {}
    }

    private fun thread() = Thread.currentThread().name

    /** addOfflineCallback's start: the snapshot answers [hasNetwork], the registration is recorded. */
    private fun startRegistration(registration: PhysicalNetworkRegistration, name: String, hasNetwork: () -> Boolean) =
        registration.start(
            snapshot = {
                events += "snapshot $name on ${thread()}"
                hasNetwork()
            },
        ) { answer ->
            events += "register $name ($answer) on ${thread()}"
        }

    // the snapshot (getAllNetworks, each network's capabilities) is taken off
    // the main thread, and the callback is registered on it after, with its
    // answer. Before: both on the main thread
    @Test
    fun theSnapshotIsTakenOffTheMainThreadAndTheCallbackRegisteredOnIt() {
        val registration = PhysicalNetworkRegistration(queue)
        onMain { startRegistration(registration, "startup") { false } }
        drain()
        assertEquals(
            listOf("snapshot startup on $QUEUE_THREAD", "register startup (false) on $MAIN_THREAD"),
            events.toList(),
        )
    }

    // the device goes away before the snapshot answers (removeOfflineCallback):
    // nothing is registered for it
    @Test
    fun aRemovalBeforeTheSnapshotAnswersRegistersNothing() {
        val registration = PhysicalNetworkRegistration(queue)
        val gate = CountDownLatch(1)
        queueExecutor.execute { awaitLatch(gate) }
        onMain {
            startRegistration(registration, "removed") { true }
            registration.cancel()
        }
        gate.countDown()
        drain()
        assertTrue(events.toString(), events.none { it.startsWith("register") })
    }

    // two devices in a row: only the newest registers
    @Test
    fun onlyTheNewestStartRegisters() {
        val registration = PhysicalNetworkRegistration(queue)
        val gate = CountDownLatch(1)
        queueExecutor.execute { awaitLatch(gate) }
        onMain {
            startRegistration(registration, "old") { true }
            startRegistration(registration, "new") { true }
        }
        gate.countDown()
        drain()
        assertEquals(listOf("register new (true) on $MAIN_THREAD"), events.filter { it.startsWith("register") })
    }

    // a snapshot the platform refuses registers as a network being there, as
    // hasPhysicalInternetNetwork answers it
    @Test
    fun aRefusedSnapshotRegistersAsBefore() {
        val registration = PhysicalNetworkRegistration(queue)
        onMain { startRegistration(registration, "refused") { throw SecurityException("refused") } }
        drain()
        assertEquals("register refused (true) on $MAIN_THREAD", events.last())
    }
}
