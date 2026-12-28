package com.bringyour.network.ui.introduction

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The onboarding's connector mark rests in the slot that holds it and flies
 * only between page 1's route and the top bar (owner 2026-12-18: "the
 * movement of the connector icon on the progress bar is messed up. it isn't a
 * smooth movement."). Before, the host drew the mark at rest too and restarted
 * a tween toward the header slot on every bounds change.
 */
class IntroConnectorFlightTest {

    @Test
    fun theBarHoldsTheMarkAtRestAndTheHostOnlyDuringAFlight() {
        var flight = IntroConnectorFlight()
        assertEquals(IntroConnectorHolder.ROUTE, flight.holder)
        assertEquals(0f, flight.progress)

        // leaving page 1 waits for the header slot's first bounds
        assertSame(flight, flight.show(next = true, routeKnown = true, headerKnown = false, animate = true))

        flight = flight.show(next = true, routeKnown = true, headerKnown = true, animate = true)
        assertEquals(IntroConnectorFlight(inHeader = true, flying = true, flight = 1), flight)
        assertEquals(IntroConnectorHolder.HOST, flight.holder)
        assertEquals(1f, flight.progress)

        flight = flight.land(1)
        assertEquals(IntroConnectorHolder.HEADER, flight.holder)

        // the bar moves at rest (pages after page 1, a window change): nothing starts
        assertSame(flight, flight.show(next = true, routeKnown = true, headerKnown = true, animate = true))
    }

    @Test
    fun aReplacedFlightDoesNotEndTheNewerOne() {
        var flight = IntroConnectorFlight()
            .show(next = true, routeKnown = true, headerKnown = true, animate = true)
            .land(1)

        flight = flight.show(next = false, routeKnown = true, headerKnown = true, animate = true)
        assertEquals(IntroConnectorFlight(inHeader = false, flying = true, flight = 2), flight)
        assertEquals(0f, flight.progress)

        flight = flight.show(next = true, routeKnown = true, headerKnown = true, animate = true)
        assertEquals(3, flight.flight)

        flight = flight.land(2)
        assertEquals(IntroConnectorHolder.HOST, flight.holder)
        flight = flight.land(3)
        assertEquals(IntroConnectorHolder.HEADER, flight.holder)
    }

    @Test
    fun withoutMotionTheMarkChangesSlotsWithNoFlight() {
        var flight = IntroConnectorFlight()
        flight = flight.show(next = true, routeKnown = true, headerKnown = true, animate = false)
        assertEquals(IntroConnectorHolder.HEADER, flight.holder)
        flight = flight.show(next = false, routeKnown = true, headerKnown = true, animate = false)
        assertEquals(IntroConnectorHolder.ROUTE, flight.holder)
    }

    @Test
    fun theFlightIsDrawnBetweenTheSlotsLatestBounds() {
        val route = Rect(left = 16f, top = 200f, right = 88f, bottom = 272f)
        val header = Rect(left = 150f, top = 60f, right = 184f, bottom = 94f)
        assertEquals(route, introConnectorFlightBounds(route, header, 0f))
        assertEquals(Rect(left = 83f, top = 130f, right = 136f, bottom = 183f), introConnectorFlightBounds(route, header, 0.5f))
        assertEquals(header, introConnectorFlightBounds(route, header, 1f))
        // the header slot still sliding in: the mark heads for where it is now
        assertEquals(
            Rect(left = 147f, top = 165f, right = 209.5f, bottom = 227.5f),
            introConnectorFlightBounds(route, header.translate(390f, 0f), 0.25f)
        )
    }
}
