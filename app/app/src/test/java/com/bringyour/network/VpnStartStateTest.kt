package com.bringyour.network

import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * What the user and Android change about the VPN start outside the app
 * (VpnStartState.kt), through the VPN start queue the way MainApplication
 * uses it: the answer to Android's VPN connection request, asked after
 * VpnService.prepare on the queue (startVpnService, vpnPermissionDeclined),
 * and the system's Always-on VPN, asked of Android on the queue before the
 * app acts on it (confirmSystemAlwaysOnVpn: Always-on's reconnect, the
 * notification's Disconnect).
 *
 * Found by the device checks (android DeviceChecksAcceptanceTest), by reading
 * the code: Cancel on the connection request left the connect requested, and
 * the screen's next start asked again (vpn-consent); with Always-on turned off
 * in Settings, Disconnect connected again, because the app still had
 * Always-on until the service stopped (always-on).
 *
 * The main thread here is one thread ("test-main"), the queue's another
 * ("vpn-start"); every ordering is forced with latches, never with sleeps.
 */
class VpnStartStateTest {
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

    /**
     * MainApplication's start path around the consent: VpnService.prepare
     * asked on the queue, the launch decided on the main thread, and a
     * permission request shown only when the consent requests allow it. A
     * decline clears the connect (vpnPermissionDeclined, as the user's
     * Disconnect).
     */
    private inner class ConsentPath {
        // Android: the app is not the prepared VPN (a consent intent)
        val prepare = VpnPrepareCheck(queue) {
            events += "prepare on ${thread()}"
            Any()
        }
        val consent = VpnConsentRequests()
        var connectRequested = false

        /** startVpnService for a cold start. */
        fun start() = prepare.ask { answer ->
            val decision = decideVpnServiceLaunch(
                serviceActive = false,
                startPending = false,
                vpnPermissionRequired = answer.getOrThrow() != null,
            )
            if (decision == VpnServiceLaunchDecision.REQUEST_VPN_PERMISSION && consent.ask(connectRequested)) {
                events += "request shown on ${thread()}"
            }
        }

        /** The user's answer: Cancel. */
        fun decline() {
            consent.declined(byAndroid = false)
            connectRequested = false
        }
    }

    // Connect asks; Cancel clears the connect; the starts the app makes on
    // its own after that (provide, a reconcile, the screen's next start) do
    // not show the request again; the next Connect does. Before: every start
    // showed the request again
    @Test
    fun aDeclinedRequestIsNotShownAgainUntilTheNextConnect() {
        val path = ConsentPath()
        onMain {
            path.connectRequested = true
            path.start()
        }
        drain()
        assertEquals(listOf("prepare on $QUEUE_THREAD", "request shown on $MAIN_THREAD"), events.toList())

        onMain { path.decline() }
        // the app's own starts, after the decline: the screen's next start
        // and a reconcile for provide
        onMain { path.start() }
        onMain { path.start() }
        drain()
        assertEquals(1, events.count { it.startsWith("request shown") })
        assertFalse(onMain { path.connectRequested })

        // the user's next Connect asks again
        onMain {
            path.connectRequested = true
            path.start()
        }
        drain()
        assertEquals(2, events.count { it.startsWith("request shown") })
    }

    // with no decline, the app's own start asks as it did
    @Test
    fun anUndeclinedRequestIsShownAsBefore() {
        val path = ConsentPath()
        onMain { path.start() }
        drain()
        assertEquals(listOf("prepare on $QUEUE_THREAD", "request shown on $MAIN_THREAD"), events.toList())
    }

    /**
     * MainApplication's Always-on reconnect (ensureAlwaysOnConnected): with
     * the service started as Always-on, a disconnected device is connected
     * again only once Android says Always-on is still this app's.
     */
    private fun alwaysOnReconnect(state: VpnAlwaysOnState, android: () -> Boolean?) = state.confirm(
        askAndroid = {
            events += "asked Android on ${thread()}"
            android()
        },
    ) { alwaysOn ->
        events += if (alwaysOn) "reconnect on ${thread()}" else "no reconnect on ${thread()}"
    }

    // Always-on turned off in Settings while the service runs: the Disconnect
    // that follows is not undone, and the app no longer has Always-on. Asked
    // of Android off the main thread. Before: the app kept Always-on until
    // the service stopped, and connected again
    @Test
    fun alwaysOnTurnedOffInSettingsLetsTheDisconnectStick() {
        val state = VpnAlwaysOnState(queue)
        onMain { state.started(systemAlwaysOn = true) }
        // Settings: Always-on off; then the user's Disconnect, and the
        // reconcile's Always-on reconnect
        onMain { alwaysOnReconnect(state) { false } }
        drain()
        assertEquals(listOf("asked Android on $QUEUE_THREAD", "no reconnect on $MAIN_THREAD"), events.toList())
        assertFalse(state.active)
    }

    // Always-on still this app's: its reconnect is as it was
    @Test
    fun alwaysOnStillOnKeepsItsReconnect() {
        val state = VpnAlwaysOnState(queue)
        onMain { state.started(systemAlwaysOn = true) }
        onMain { alwaysOnReconnect(state) { true } }
        drain()
        assertEquals(listOf("asked Android on $QUEUE_THREAD", "reconnect on $MAIN_THREAD"), events.toList())
        assertTrue(state.active)
    }

    // below API 29 Android does not say: Always-on stays as the service's
    // start set it
    @Test
    fun alwaysOnAndroidCannotAnswerStaysAsItWas() {
        val state = VpnAlwaysOnState(queue)
        onMain { state.started(systemAlwaysOn = true) }
        onMain { alwaysOnReconnect(state) { null } }
        drain()
        assertEquals("reconnect on $MAIN_THREAD", events.last())
        assertTrue(state.active)
    }

    // not started as Always-on: nothing is asked, and nothing reconnects
    @Test
    fun withoutAlwaysOnNothingIsAsked() {
        val state = VpnAlwaysOnState(queue)
        onMain {
            state.started(systemAlwaysOn = false)
            alwaysOnReconnect(state) { true }
        }
        drain()
        assertEquals(listOf("no reconnect on $MAIN_THREAD"), events.toList())
    }

    // the service stops while Android is asked: the answer does not bring
    // Always-on back
    @Test
    fun aStopWhileAndroidIsAskedKeepsAlwaysOnCleared() {
        val state = VpnAlwaysOnState(queue)
        val gate = CountDownLatch(1)
        queueExecutor.execute { awaitLatch(gate) }
        onMain {
            state.started(systemAlwaysOn = true)
            alwaysOnReconnect(state) { true }
            state.stopped()
        }
        gate.countDown()
        drain()
        assertEquals("no reconnect on $MAIN_THREAD", events.last())
        assertFalse(state.active)
    }
}
