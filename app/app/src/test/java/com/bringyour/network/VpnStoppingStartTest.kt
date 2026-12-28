package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * A start that reaches the VPN service while it is stopping: Disconnect, then
 * Connect again at once. Nothing promoted the service for that start, and
 * Android ended the app (ForegroundServiceDidNotStartInTimeException).
 */
class VpnStoppingStartTest {

    /** Android's side of one startForegroundService() call, and the service's calls in order. */
    private class Start(private val promotionError: Exception? = null) {
        val calls = mutableListOf<String>()
        var appEnded = false
            private set
        private var owesPromotion = true

        fun answer(startRequested: Boolean = true): Throwable? = answerStartWhileStopping(
            startRequested = startRequested,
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
            handBack = { calls += "hand back" },
        )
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
