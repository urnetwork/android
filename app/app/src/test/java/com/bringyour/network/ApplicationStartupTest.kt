package com.bringyour.network

import java.util.Collections
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The application's startup order (ApplicationStartup): the sdk's startup once,
 * off the main thread, waited for only where the state is needed at once, and
 * the completion's callbacks after it. Threads meet at latches; nothing waits
 * on time.
 */
class ApplicationStartupTest {

    /** A startup thread the test runs by hand. */
    private class HeldThread {
        val queued = ArrayDeque<() -> Unit>()

        fun run(work: () -> Unit) {
            queued.addLast(work)
        }

        fun runAll() {
            while (queued.isNotEmpty()) {
                queued.removeFirst()()
            }
        }
    }

    @Test
    fun prepareRunsOnceOnTheStartupThreadAndThenTellsTheMainThread() {
        val thread = HeldThread()
        var prepareCount = 0
        var preparedCount = 0
        val startup = ApplicationStartup(
            prepare = { prepareCount += 1 },
            runOnStartupThread = thread::run,
            onPrepared = { preparedCount += 1 },
        )

        startup.start()
        startup.start()
        // nothing runs on the caller's thread, as Application.onCreate's
        // startup did before
        assertEquals("the sdk's startup ran on the caller's thread", 0, prepareCount)
        assertFalse(startup.isPrepared)
        assertEquals(1, thread.queued.size)

        thread.runAll()
        assertEquals(1, prepareCount)
        assertEquals(1, preparedCount)
        assertTrue(startup.isPrepared)
        // waiting after the end returns at once, and starts nothing again
        startup.awaitPrepared()
        assertEquals(0, thread.queued.size)
    }

    @Test
    fun awaitPreparedStartsPrepareWhenNothingHas() {
        var prepareCount = 0
        val startup = ApplicationStartup(
            prepare = { prepareCount += 1 },
            // a startup thread that runs its work at once, as a caller that
            // waits sees it
            runOnStartupThread = { work -> work() },
            onPrepared = {},
        )

        startup.awaitPrepared()
        assertEquals(1, prepareCount)
        assertTrue(startup.isPrepared)
    }

    @Test
    fun awaitPreparedWaitsForAPrepareThatIsRunning() {
        val events = Collections.synchronizedList(mutableListOf<String>())
        val prepareEntered = CountDownLatch(1)
        val waiting = CountDownLatch(1)
        val prepareRelease = CountDownLatch(1)
        val startup = ApplicationStartup(
            prepare = {
                prepareEntered.countDown()
                prepareRelease.await()
                events.add("prepared")
            },
            runOnStartupThread = { work -> Thread { work() }.start() },
            onPrepared = {},
        )

        startup.start()
        prepareEntered.await()
        // the prepare is released only once this thread is about to wait
        val releaser = Thread {
            waiting.await()
            prepareRelease.countDown()
        }
        releaser.start()
        waiting.countDown()
        startup.awaitPrepared()
        events.add("waited")
        releaser.join()

        assertEquals(listOf("prepared", "waited"), events.toList())
    }

    @Test
    fun aFailedPrepareIsRethrownToEveryWaiter() {
        val failure = IllegalStateException("the sdk's startup failed")
        var preparedCount = 0
        val startup = ApplicationStartup(
            prepare = { throw failure },
            runOnStartupThread = { work -> work() },
            onPrepared = { preparedCount += 1 },
        )

        for (attempt in 1..2) {
            try {
                startup.awaitPrepared()
                fail("a failed prepare was not rethrown")
            } catch (e: IllegalStateException) {
                assertSame(failure, e)
            }
        }
        // the main thread is still told, so the completion rethrows there too
        assertEquals(1, preparedCount)
    }

    @Test
    fun whenReadyRunsInOrderOnceReadyAndAtOnceAfter() {
        val startup = ApplicationStartup(prepare = {}, runOnStartupThread = { it() }, onPrepared = {})
        val ran = mutableListOf<String>()

        startup.whenReady { ran.add("first") }
        startup.whenReady { ran.add("second") }
        assertEquals(emptyList<String>(), ran)
        assertFalse(startup.isReady)

        startup.markReady()
        assertEquals(listOf("first", "second"), ran)
        assertTrue(startup.isReady)

        startup.whenReady { ran.add("after") }
        assertEquals(listOf("first", "second", "after"), ran)
        // a second mark runs nothing again
        startup.markReady()
        assertEquals(listOf("first", "second", "after"), ran)
    }

    @Test
    fun awaitReadyReleasesAWorkerThreadOnceReady() {
        val startup = ApplicationStartup(prepare = {}, runOnStartupThread = { it() }, onPrepared = {})
        assertFalse(startup.awaitReady(0))

        val workerWaiting = CountDownLatch(1)
        var workerSawReady = false
        val worker = Thread {
            workerWaiting.countDown()
            workerSawReady = startup.awaitReady(Long.MAX_VALUE)
        }
        worker.start()
        workerWaiting.await()
        startup.markReady()
        worker.join()

        assertTrue(workerSawReady)
        assertTrue(startup.awaitReady(0))
    }
}
