package com.bringyour.network

import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The throughput screen's opening reading off the main thread (Play Android
 * vitals, factury crash/android A12: anr-cf75e2bc, the main thread in
 * ThroughputViewModel.openLiveUpdates reading the device's provide state;
 * anr-a2dff037, in its mapPoints over JNI). openLiveReadings asks it as a
 * report's is: read on a thread of its own and published on the main thread
 * unless the screen closed first, while the screen keeps what it showed. The
 * view model's use of it, and its charts' key, are
 * ThroughputOpenWiringTest's.
 *
 * The main thread here is one thread ("test-main", the scope's dispatcher),
 * the reading's another ("test-read"); every ordering is forced with latches,
 * never with sleeps.
 */
class ThroughputOpenOffMainTest {
    companion object {
        private const val MAIN_THREAD = "test-main"
        private const val READ_THREAD = "test-read"

        private fun awaitLatch(latch: CountDownLatch) {
            assertTrue("timed out", latch.await(10, TimeUnit.SECONDS))
        }
    }

    private lateinit var main: ExecutorService
    private lateinit var mainDispatcher: ExecutorCoroutineDispatcher
    private lateinit var readExecutor: ExecutorService
    private lateinit var readDispatcher: ExecutorCoroutineDispatcher
    private lateinit var scope: CoroutineScope

    // what ran, with its thread, in order
    private val events = Collections.synchronizedList(mutableListOf<String>())

    // what the screen shows: the last reading published, main thread only
    private var shown = "the last reading"

    // while set, the reading waits on it after counting down readStarted
    @Volatile
    private var readGate: CountDownLatch? = null
    private val readStarted = CountDownLatch(1)
    private val published = CountDownLatch(1)

    @Before
    fun startThreads() {
        main = Executors.newSingleThreadExecutor { Thread(it, MAIN_THREAD) }
        mainDispatcher = main.asCoroutineDispatcher()
        readExecutor = Executors.newSingleThreadExecutor { Thread(it, READ_THREAD) }
        readDispatcher = readExecutor.asCoroutineDispatcher()
        scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    }

    @After
    fun stopThreads() {
        readGate?.countDown()
        scope.cancel()
        readDispatcher.close()
        mainDispatcher.close()
    }

    private fun <T> onMain(work: () -> T): T = main.submit(Callable(work)).get(10, TimeUnit.SECONDS)

    // without the " @coroutine#N" kotlinx's debug mode (on under -ea, as Gradle runs tests) adds in a coroutine
    private fun thread() = Thread.currentThread().name.substringBefore(" @coroutine#")

    /** openLiveUpdates' open: the reports subscribed, the controller started, the opening reading asked. */
    private fun open(): ConflatedSnapshot<String> = openLiveReadings(
        scope = scope,
        readContext = readDispatcher,
        read = {
            events += "read on ${thread()}"
            readGate?.let {
                readStarted.countDown()
                awaitLatch(it)
            }
            "the opening reading"
        },
        publish = { reading ->
            shown = reading
            events += "publish on ${thread()}"
            published.countDown()
        },
        subscribe = { events += "subscribe on ${thread()}" },
        start = { events += "start on ${thread()}" },
    )

    // the open returns with no reading made: the reading is made on its own
    // thread and published on the main thread. Before: read and published on
    // the main thread inside the open
    @Test
    fun theOpeningReadingIsReadOffTheMainThreadAndPublishedOnIt() {
        onMain {
            open()
            events += "opened, showing $shown"
        }
        awaitLatch(published)
        assertEquals(
            listOf(
                "subscribe on $MAIN_THREAD",
                "start on $MAIN_THREAD",
                "opened, showing the last reading",
                "read on $READ_THREAD",
                "publish on $MAIN_THREAD",
            ),
            events.toList(),
        )
        assertEquals("the opening reading", onMain { shown })
    }

    // the reading waits (the sdk busy, the JNI calls slow): the main thread
    // runs meanwhile, the screen showing what it showed, and the reading
    // lands once it is made. Before: the main thread waited in the open
    @Test
    fun theMainThreadRunsWhileTheOpeningReadingWaits() {
        val gate = CountDownLatch(1)
        readGate = gate
        onMain { open() }
        awaitLatch(readStarted)
        onMain { events += "main ran, showing $shown" }
        gate.countDown()
        awaitLatch(published)
        assertEquals(
            listOf(
                "subscribe on $MAIN_THREAD",
                "start on $MAIN_THREAD",
                "read on $READ_THREAD",
                "main ran, showing the last reading",
                "publish on $MAIN_THREAD",
            ),
            events.toList(),
        )
        assertEquals("the opening reading", onMain { shown })
    }

    // the screen closes (closeLiveUpdates) while the opening reading is made:
    // nothing is published, and the screen keeps what it showed. Before: the
    // main thread waited in the open, and published before any close
    @Test
    fun aScreenClosedBeforeTheOpeningReadingLandsPublishesNothing() {
        val gate = CountDownLatch(1)
        readGate = gate
        val snapshot = onMain { open() }
        awaitLatch(readStarted)
        onMain { snapshot.close() }
        gate.countDown()
        // the reading thread finishes, then whatever it handed the main thread
        readExecutor.submit {}.get(10, TimeUnit.SECONDS)
        onMain {}
        assertEquals(1L, published.count)
        assertEquals("the last reading", onMain { shown })
    }
}
