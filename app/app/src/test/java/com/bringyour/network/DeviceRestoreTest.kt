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
 * The saved session's device restore (DeviceRestore): built and configured on
 * the device thread, never on the main thread, and published back on the main
 * thread only for the session it was built for (Play Android vitals, 60 days
 * to 12-04, A3c: the device's creation and its preference setters ran on the
 * main thread at the startup). The threads are queues the test runs by hand,
 * or meet at latches; nothing waits on time.
 */
class DeviceRestoreTest {

    /** A thread the test runs by hand: what it ran, by name. */
    private class HeldThread(val name: String, val ran: MutableList<String>) {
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

    private class Threads {
        val ran = mutableListOf<String>()
        val main = HeldThread("main", ran)
        val device = HeldThread("device", ran)
        // the thread whose queued work is running, as the test runs them
        var current = "main"

        fun runDevice() {
            current = "device"
            device.runAll()
            current = "main"
        }

        fun restore() = DeviceRestore(
            runOnDeviceThread = device::run,
            runOnMainThread = main::run,
        )
    }

    @Test
    fun theDeviceIsBuiltOnTheDeviceThreadAndPublishedOnTheMainThread() {
        val threads = Threads()
        val restore = threads.restore()

        restore.start(
            build = { threads.ran.add("build on ${threads.current}"); "device" },
            isCurrent = { true },
            publish = { built -> threads.ran.add("publish $built on ${threads.current}"); true },
            discard = { fail("a published device was discarded") },
            done = { threads.ran.add("done on ${threads.current}") },
        )
        // the main thread's part returns at once: the device's creation and
        // configuration ran on the caller's thread before (the startup's
        // completion, on the main thread)
        assertEquals("the device was built on the caller's thread", emptyList<String>(), threads.ran)
        assertEquals(1, threads.device.queued.size)
        assertEquals(0, threads.main.queued.size)
        assertFalse(restore.isIdle)

        threads.runDevice()
        assertEquals(listOf("build on device"), threads.ran)
        threads.main.runAll()
        assertEquals(listOf("build on device", "publish device on main", "done on main"), threads.ran)
        assertTrue(restore.isIdle)
    }

    @Test
    fun theMainThreadRunsOtherWorkWhileTheDeviceIsBuilt() {
        val mainQueue = Collections.synchronizedList(mutableListOf<() -> Unit>())
        val buildEntered = CountDownLatch(1)
        val buildRelease = CountDownLatch(1)
        val events = Collections.synchronizedList(mutableListOf<String>())
        val mainThread = Thread.currentThread()
        var deviceThread: Thread? = null
        val restore = DeviceRestore(
            runOnDeviceThread = { work -> Thread(work, "device-restore").also { deviceThread = it }.start() },
            runOnMainThread = { work -> mainQueue.add(work) },
        )

        restore.start(
            build = {
                // a device factory that blocks, as the sdk's creation and the
                // configuration's preference writes do on a slow phone
                assertFalse("the device was built on the main thread", Thread.currentThread() === mainThread)
                buildEntered.countDown()
                buildRelease.await()
                events.add("built")
                "device"
            },
            isCurrent = { true },
            publish = { events.add("published on main ${Thread.currentThread() === mainThread}"); true },
            discard = {},
            done = { events.add("done") },
        )
        buildEntered.await()
        // the build is under way and the main thread is free: an input event,
        // a service's start or a broadcast runs now, not after the build
        events.add("main thread work")
        buildRelease.countDown()
        deviceThread!!.join()
        // the publication is the main thread's, queued behind its other work
        assertEquals(1, mainQueue.size)
        mainQueue.removeAt(0)()

        assertEquals(listOf("main thread work", "built", "published on main true", "done"), events.toList())
    }

    @Test
    fun aRestoreForASessionThatEndedIsDiscardedOnTheDeviceThread() {
        val threads = Threads()
        val restore = threads.restore()
        var current = true

        restore.start(
            build = { "device" },
            isCurrent = { current },
            publish = { fail("a device of an ended session was published"); true },
            discard = { built -> threads.ran.add("discard $built on ${threads.current}") },
            done = { threads.ran.add("done on ${threads.current}") },
        )
        threads.runDevice()
        // a sign-out, a sign-in or another network space, while it was built
        current = false
        threads.main.runAll()
        assertEquals(listOf("done on main"), threads.ran)
        // its close is slow too: on the device thread
        threads.runDevice()
        assertEquals(listOf("done on main", "discard device on device"), threads.ran)
    }

    @Test
    fun aBuildThePublicationDeclinesIsDiscardedOnTheDeviceThread() {
        val threads = Threads()
        val restore = threads.restore()

        restore.start(
            build = { "device" },
            isCurrent = { true },
            // the device's own generation passed (DeviceManager.publishDevice)
            publish = { false },
            discard = { built -> threads.ran.add("discard $built on ${threads.current}") },
            done = {},
        )
        threads.runDevice()
        threads.main.runAll()
        threads.runDevice()
        assertEquals(listOf("discard device on device"), threads.ran)
    }

    @Test
    fun restoresRunOneAtATimeInTheOrderTheyBegan() {
        val threads = Threads()
        val restore = threads.restore()

        for (name in listOf("first", "second")) {
            restore.start(
                build = { threads.ran.add("build $name"); name },
                isCurrent = { true },
                publish = { threads.ran.add("publish $it"); true },
                discard = {},
                done = { threads.ran.add("done $name") },
            )
        }
        threads.runDevice()
        threads.main.runAll()
        assertEquals(
            listOf("build first", "build second", "publish first", "done first", "publish second", "done second"),
            threads.ran,
        )
    }

    @Test
    fun whenIdleWaitsForTheDeviceInItsRestoreToBePublished() {
        val threads = Threads()
        val restore = threads.restore()

        // idle: at once
        restore.whenIdle { threads.ran.add("idle before") }
        assertEquals(listOf("idle before"), threads.ran)

        restore.start(
            build = { "device" },
            isCurrent = { true },
            publish = { threads.ran.add("publish"); true },
            discard = {},
            done = { threads.ran.add("done") },
        )
        // the sdk signed the device out while it was built: its sign-out
        // waits for the publication, which it acts on
        threads.runDevice()
        restore.whenIdle { threads.ran.add("sign-out") }
        assertEquals(listOf("idle before"), threads.ran)

        threads.main.runAll()
        assertEquals(listOf("idle before", "publish", "done", "sign-out"), threads.ran)
        restore.whenIdle { threads.ran.add("after") }
        assertEquals("after", threads.ran.last())
    }

    @Test
    fun aBuildThatThrowsIsRethrownOnTheMainThreadAfterDone() {
        val threads = Threads()
        val restore = threads.restore()
        val failure = IllegalStateException("the build failed")
        var doneCount = 0

        restore.start(
            build = { throw failure },
            isCurrent = { true },
            publish = { fail("a failed build was published"); true },
            discard = { fail("a failed build was discarded") },
            done = { doneCount += 1 },
        )
        // the device thread keeps going
        threads.runDevice()
        try {
            threads.main.runAll()
            fail("the build's failure was not rethrown")
        } catch (e: IllegalStateException) {
            assertSame(failure, e)
        }
        assertEquals(1, doneCount)
        assertTrue(restore.isIdle)
    }
}
