package com.bringyour.network.ui.introduction

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp

/*
 * Who draws the onboarding's connector mark, and where the host draws it
 * while it flies. No composables here, so the rules run in a plain JVM test
 * (IntroConnectorFlightTest).
 *
 * At rest the slot that holds the mark draws it, so the mark is part of that
 * slot's page: page 1's route line, and after page 1 the top bar, beside the
 * step bubbles. There it moves with the bar, frame for frame. The host draws
 * the mark only while it flies between the two slots, at one animated
 * progress between the slots' latest bounds, so it lands where the slot is
 * and hands the mark back to it.
 */

/** What draws the connector mark: one of the two slots, or the host while the mark flies between them. */
enum class IntroConnectorHolder {
    /** page 1's route line */
    ROUTE,
    /** the top bar of the pages after page 1 */
    HEADER,
    /** the host's overlay, during a flight */
    HOST,
}

data class IntroConnectorFlight(
    /** true once the mark belongs to the header: the flow has left page 1 */
    val inHeader: Boolean = false,
    /** true while the host draws the mark between the two slots */
    val flying: Boolean = false,
    /** counts flights and snaps, so the landing of a flight a newer one replaced changes nothing */
    val flight: Int = 0,
) {

    val holder: IntroConnectorHolder
        get() = when {
            flying -> IntroConnectorHolder.HOST
            inHeader -> IntroConnectorHolder.HEADER
            else -> IntroConnectorHolder.ROUTE
        }

    /** The progress the host's mark rests at or flies to: 0 on the route slot, 1 on the header slot. */
    val progress: Float
        get() = if (inHeader) 1f else 0f

    /**
     * The flow is past page 1 ([next]) or on it, with each slot's bounds
     * known or not yet. A slot that moves at rest changes nothing here: the
     * slot draws the mark, so the mark moves with it. Leaving page 1 waits
     * for the header slot's first bounds, with the route still drawing the
     * mark. Without motion, or without the other slot's bounds, the mark
     * changes slots without a flight.
     */
    fun show(next: Boolean, routeKnown: Boolean, headerKnown: Boolean, animate: Boolean): IntroConnectorFlight {
        if (next == inHeader) {
            return this
        }
        if (next && !headerKnown) {
            return this
        }
        return IntroConnectorFlight(
            inHeader = next,
            flying = animate && routeKnown && headerKnown,
            flight = flight + 1,
        )
    }

    /** The host's flight [landed]: the slot it flew to draws the mark again. A replaced flight's landing does nothing. */
    fun land(landed: Int): IntroConnectorFlight =
        if (landed == flight) copy(flying = false) else this
}

/**
 * The host's mark at [progress] of the flight (0 the route slot, 1 the header
 * slot): between the two slots' latest bounds, so a slot that moves during
 * the flight is still where the mark lands.
 */
fun introConnectorFlightBounds(route: Rect, header: Rect, progress: Float): Rect =
    lerp(route, header, progress)
