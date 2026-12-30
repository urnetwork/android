package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A start that reaches the VPN service while it is stopping: Disconnect, then
 * Connect again at once. The start still owes its promotion, and goes back to
 * the app as long as the app wants it.
 */
class VpnStoppingStartTest {

    /** Android's side of one startForegroundService() call, and the service's calls in order. */
    private class Start(private val promotionError: Exception? = null) {
        val calls = mutableListOf<String>()
        var appEnded = false
            private set
        private var owesPromotion = true

        fun answer(startRequested: Boolean = true): Throwable? = answerStartWhileStopping(
            promote = {
                calls += "promote"
                promotionError?.let { throw it }
                owesPromotion = false
            },
            leaveForeground = { calls += "leave the foreground" },
            stopForThisStart = {
                calls += "stop"
                // a service that stops while it owes the promotion ends the app
                if (owesPromotion) appEnded = true
            },
            startWanted = {
                assertTrue("the promotion waits for the app's answer", "stop" in calls)
                startRequested
            },
            handBack = { calls += "hand back" },
        )
    }

    /**
     * The app's start requests, as MainApplication keeps them on the main
     * thread: a connect starts the service, a disconnect withdraws the start,
     * and a start handed back stays requested for the main screen.
     */
    private class App {
        var startRequested = false
            private set
        private var startPending = false
        var vpnRequired = false

        /** a connect: launchVpnService, [heldByDevice] once the device has its destination */
        fun connect(heldByDevice: Boolean = true) {
            startRequested = false
            startPending = true
            vpnRequired = heldByDevice
        }

        /** a disconnect: stopVpnService */
        fun disconnect() {
            startRequested = false
            startPending = false
            vpnRequired = false
        }

        /** Android delivers a start to the instance that is stopping */
        fun startReachesTheStoppingService(): List<String> {
            val calls = mutableListOf<String>()
            answerStartWhileStopping(
                promote = { calls += "promote" },
                leaveForeground = { calls += "leave the foreground" },
                stopForThisStart = { calls += "stop" },
                startWanted = { vpnStartStillWanted(startPending = startPending, vpnRequired = vpnRequired) },
                handBack = {
                    calls += "hand back"
                    // vpnServiceDidNotStart
                    startPending = false
                    startRequested = true
                },
            )
            return calls
        }
    }

    @Test
    fun aDisconnectAfterTheConnectLeavesNoStartRequestBehind() {
        // the first disconnect stops the service, which waits for Android to
        // let go of it; the connect's start is delivered after the second
        val app = App()
        app.disconnect()
        app.connect()
        app.disconnect()
        assertEquals(listOf("promote", "leave the foreground", "stop"), app.startReachesTheStoppingService())
        assertFalse("a start is requested that nobody wants", app.startRequested)
    }

    @Test
    fun aConnectThatStillHoldsIsHandedBack() {
        // also before the device has its destination, when only the app's own
        // start says so, and also after more taps
        for (heldByDevice in listOf(true, false)) {
            val app = App()
            app.disconnect()
            app.connect(heldByDevice)
            app.startReachesTheStoppingService()
            assertTrue("the connect's start is lost, heldByDevice=$heldByDevice", app.startRequested)

            app.disconnect()
            app.connect(heldByDevice)
            app.startReachesTheStoppingService()
            assertTrue("the last connect's start is lost, heldByDevice=$heldByDevice", app.startRequested)
        }
    }

    @Test
    fun aStartTheSystemMadeIsHandedBackWhileTheVpnIsRequired() {
        val app = App()
        app.vpnRequired = true
        app.startReachesTheStoppingService()
        assertTrue(app.startRequested)
    }

    @Test
    fun theStartIsPromotedBeforeTheServiceStopsAndIsHandedBack() {
        val start = Start()
        assertNull(start.answer())
        assertEquals(listOf("promote", "leave the foreground", "stop", "hand back"), start.calls)
        assertFalse("Android ends the app", start.appEnded)
    }

    @Test
    fun aFailedPromotionStillStopsTheServiceAndHandsTheStartBack() {
        val refused = IllegalStateException("startForeground not allowed")
        val start = Start(promotionError = refused)
        assertSame(refused, start.answer())
        assertEquals(listOf("promote", "leave the foreground", "stop", "hand back"), start.calls)
    }

    @Test
    fun aStopCommandIsPromotedAndNotHandedBack() {
        val start = Start()
        assertNull(start.answer(startRequested = false))
        assertEquals(listOf("promote", "leave the foreground", "stop"), start.calls)
        assertFalse("Android ends the app", start.appEnded)
    }
}
