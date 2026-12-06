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
 * A quick connect surface's consent check (askQuickConnectConsent), the way
 * QuickConnect makes it for the Quick Settings tile, the launcher shortcuts
 * and the widgets' button: VpnService.prepare is asked on the VPN start
 * queue, with the app's own starts (VpnPrepareCheck, as
 * MainApplication.startVpnService asks it), and its answer reaches the
 * surface's callback on the main thread. Before, QuickConnect asked it on the
 * main thread, a binder call that can wait seconds on a busy system server
 * (Play Android vitals: the main thread in IVpnManager.prepareVpn; factury
 * crash/android A7). QuickConnectConsentWiringTest reads QuickConnect's use
 * of it.
 *
 * The main thread here is one thread ("test-main"), as the main looper is;
 * the queue's executor is one thread ("vpn-start"), as the application's is.
 * Every ordering is forced with latches, never with sleeps.
 */
class QuickConnectConsentTest {
    companion object {
        private const val MAIN_THREAD = "test-main"
        private const val QUEUE_THREAD = "vpn-start"

        private fun awaitLatch(latch: CountDownLatch) {
            assertTrue("timed out", latch.await(10, TimeUnit.SECONDS))
        }
    }

    private lateinit var main: ExecutorService
    private lateinit var queueExecutor: ExecutorService
    private lateinit var queue: VpnStartQueue

    // every prepare, answer and result, with its thread, in order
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

    /** Runs [work] on the main thread and waits for it. */
    private fun <T> onMain(work: () -> T): T = main.submit(Callable(work)).get(10, TimeUnit.SECONDS)

    /** Waits until the queue has run everything asked so far, and the main thread every answer. */
    private fun drain() {
        queueExecutor.submit {}.get(10, TimeUnit.SECONDS)
        onMain {}
    }

    private fun thread() = Thread.currentThread().name

    /** QuickConnect's consent check for the surface [name]; Android answers with [answerFromAndroid]. */
    private fun askConsent(name: String, answerFromAndroid: () -> Any?) = askQuickConnectConsent(
        queue = queue,
        prepare = {
            events += "$name prepare on ${thread()}"
            answerFromAndroid()
        },
        onFailure = { e -> events += "$name failure ${e.javaClass.simpleName} on ${thread()}" },
        onResult = { result -> events += "$name $result on ${thread()}" },
    )

    // the tile's or a shortcut's connect: prepare is asked off the main thread
    // and the result is handed to the surface on it, NEEDS_CONSENT with a
    // consent intent and APPLIED without. Before: prepare on the main thread,
    // inside QuickConnect.apply
    @Test
    fun theConsentIsAskedOffTheMainThreadAndAnsweredOnIt() {
        val consentIntent = Any()
        onMain { askConsent("fresh") { consentIntent } }
        drain()
        onMain { askConsent("consented") { null } }
        drain()
        assertEquals(
            listOf(
                "fresh prepare on $QUEUE_THREAD",
                "fresh ${QuickConnect.Result.NEEDS_CONSENT} on $MAIN_THREAD",
                "consented prepare on $QUEUE_THREAD",
                "consented ${QuickConnect.Result.APPLIED} on $MAIN_THREAD",
            ),
            events.toList(),
        )
    }

    // a prepare that waits on a busy system server holds the queue, not the
    // main thread: the main thread runs its next work, and the result comes
    // once Android answers. Before: the tap held the main thread until
    // prepare returned, the ANR
    @Test
    fun theMainThreadRunsWhilePrepareWaits() {
        val prepareStarted = CountDownLatch(1)
        val systemServerAnswers = CountDownLatch(1)
        try {
            main.execute {
                askConsent("tile") {
                    prepareStarted.countDown()
                    awaitLatch(systemServerAnswers)
                    null
                }
            }
            awaitLatch(prepareStarted)
            onMain { events += "next work on ${thread()}" }
            assertEquals(listOf("tile prepare on $QUEUE_THREAD", "next work on $MAIN_THREAD"), events.toList())
        } finally {
            systemServerAnswers.countDown()
        }
        drain()
        assertEquals("tile ${QuickConnect.Result.APPLIED} on $MAIN_THREAD", events.last())
    }

    // in order with the starts: one queue, so a check asked while a start's
    // prepare is in flight waits for it, and a start asked after a check runs
    // after it; the answers come back in the order asked. Before: the check
    // ran at once on the main thread, ahead of the start in flight
    @Test
    fun theCheckRunsInOrderWithTheStarts() {
        val startPrepare = VpnPrepareCheck<Any?>(queue) {
            events += "start prepare on ${thread()}"
            null
        }
        val startAnswered: (Result<Any?>) -> Unit = { events += "start answered on ${thread()}" }
        val gate = CountDownLatch(1)
        queueExecutor.execute { awaitLatch(gate) }
        onMain {
            startPrepare.ask(startAnswered)
            askConsent("shortcut") { null }
            startPrepare.ask(startAnswered)
        }
        gate.countDown()
        drain()
        assertEquals(
            listOf(
                "start prepare on $QUEUE_THREAD",
                "shortcut prepare on $QUEUE_THREAD",
                "start prepare on $QUEUE_THREAD",
            ),
            events.filter { it.contains(" prepare ") },
        )
        assertEquals(
            listOf(
                "start answered on $MAIN_THREAD",
                "shortcut ${QuickConnect.Result.APPLIED} on $MAIN_THREAD",
                "start answered on $MAIN_THREAD",
            ),
            events.filterNot { it.contains(" prepare ") },
        )
    }

    // a prepare that throws answers NEEDS_CONSENT on the main thread, so the
    // surface opens the app, whose own start asks again; the failure is
    // reported. Before: it threw on the main thread, out of the tile's tap or
    // the trampoline's request
    @Test
    fun aFailingPrepareOpensTheApp() {
        onMain { askConsent("widget") { throw SecurityException("refused") } }
        drain()
        assertEquals(
            listOf(
                "widget prepare on $QUEUE_THREAD",
                "widget failure SecurityException on $MAIN_THREAD",
                "widget ${QuickConnect.Result.NEEDS_CONSENT} on $MAIN_THREAD",
            ),
            events.toList(),
        )
    }

    // every check is answered once, in the order asked, also two in a row
    // (the trampoline finishes only on its answer)
    @Test
    fun everyCheckIsAnsweredOnceInOrder() {
        val consentIntent = Any()
        val gate = CountDownLatch(1)
        queueExecutor.execute { awaitLatch(gate) }
        onMain {
            askConsent("first") { consentIntent }
            askConsent("second") { null }
        }
        gate.countDown()
        drain()
        assertEquals(
            listOf(
                "first ${QuickConnect.Result.NEEDS_CONSENT} on $MAIN_THREAD",
                "second ${QuickConnect.Result.APPLIED} on $MAIN_THREAD",
            ),
            events.filterNot { it.contains(" prepare ") },
        )
    }
}
