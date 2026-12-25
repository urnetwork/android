package com.bringyour.network.ui.account

import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The reset of the extenders held in the sdk (Play Android vitals: an ANR with
 * the main thread in ExtenderViewController.resetExtenders under the tap on
 * the confirmation). The sdk's reset waits for the space's whole extender
 * network to end, so the main thread must not run it.
 *
 * The main thread here is one thread, the scope's dispatcher; every ordering
 * is forced with latches. The second tap is ExtenderResetOnceTest's.
 */
class ExtenderResetOffMainTest {
    private val left = ExtenderSettingsUi(
        dnsName = "extender.network.example",
        dnsNameDefault = true,
        gossipUrl = "wss://gossip.network.example",
        gossipUrlDefault = true,
        hosts = listOf(),
        networkHost = "network.example",
    )

    private lateinit var main: ExecutorService
    private lateinit var mainDispatcher: ExecutorCoroutineDispatcher
    private lateinit var mainThread: Thread
    private lateinit var scope: CoroutineScope

    private val resetStarted = CountDownLatch(1)
    private val resetRelease = CountDownLatch(1)

    @Volatile
    private var resetThread: Thread? = null

    private val source = object : ExtenderFormSource {
        override fun readSettings(): ExtenderSettingsUi? = left

        override fun readPrivateExtender() = ExtenderPrivateUi()

        override fun resetExtenders(): ExtenderSettingsUi? {
            resetThread = Thread.currentThread()
            resetStarted.countDown()
            // held as long as the test wants; on the main thread, where it
            // must not be, it returns so that the test can say so
            if (resetThread !== mainThread) {
                awaitLatch(resetRelease)
            }
            return left
        }
    }

    private fun awaitLatch(latch: CountDownLatch) {
        assertTrue("timed out", latch.await(10, TimeUnit.SECONDS))
    }

    @Before
    fun setUp() {
        main = Executors.newSingleThreadExecutor()
        mainThread = main.submit<Thread> { Thread.currentThread() }.get()
        mainDispatcher = main.asCoroutineDispatcher()
        scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    }

    @After
    fun tearDown() {
        resetRelease.countDown()
        scope.cancel()
        mainDispatcher.close()
    }

    @Test
    fun aResetHeldInTheSdkLeavesTheMainThreadFree() {
        val form = ExtenderFormModel(source)
        val ran = AtomicBoolean()

        val tap = scope.launch { ran.set(form.reset()) }
        awaitLatch(resetStarted)
        assertNotSame("the reset runs on the main thread", mainThread, resetThread)

        // the reset is still held, and the main thread takes the next work
        main.submit { }.get(10, TimeUnit.SECONDS)
        assertEquals(false, ran.get())

        resetRelease.countDown()
        runBlocking { tap.join() }
        assertTrue(ran.get())
        assertEquals(left, form.settings)
    }
}
