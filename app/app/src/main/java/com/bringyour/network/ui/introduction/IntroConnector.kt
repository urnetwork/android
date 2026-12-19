package com.bringyour.network.ui.introduction

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import com.bringyour.network.R
import com.bringyour.network.ui.components.referral.rememberReducedMotion
import kotlin.math.roundToInt
import com.bringyour.network.ui.theme.PageBackground

/**
 * The connector mark of the onboarding flow: large in page 1's route line,
 * small next to the step bubbles on every later page, so the pages after the
 * first give the icon's vertical room back to their content. The two slots
 * report their bounds here. At rest the slot that holds the mark draws it, so
 * it moves with its page; the host draws it only while it flies between the
 * slots (IntroConnectorFlight.kt).
 */
class IntroConnectorState {
    /** page 1's route slot, in window coordinates */
    var heroBounds by mutableStateOf<Rect?>(null)
    /** the top bar's slot on later pages, in window coordinates */
    var headerBounds by mutableStateOf<Rect?>(null)
    /** true once the flow has left page 1 */
    var inHeader by mutableStateOf(false)
    /** what draws the mark: the route slot, the header slot, or the host while it flies between them */
    var flight by mutableStateOf(IntroConnectorFlight())
}

val LocalIntroConnector = compositionLocalOf<IntroConnectorState?> { null }

/** Page 1's route slot: reports its bounds to the host. */
fun Modifier.introConnectorHero(state: IntroConnectorState?): Modifier =
    if (state == null) this else onGloballyPositioned { state.heroBounds = it.boundsInWindow() }

/** The top bar's slot next to the step bubbles: reports its bounds to the host. */
fun Modifier.introConnectorHeaderSlot(state: IntroConnectorState?): Modifier =
    if (state == null) this else onGloballyPositioned { state.headerBounds = it.boundsInWindow() }

/** The connector mark on a black ground, which also masks the route line behind it. */
@Composable
fun IntroConnectorMark(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(id = R.drawable.ic_launcher_foreground),
        contentDescription = null,
        modifier = modifier.background(PageBackground)
    )
}

/** How long the mark flies between page 1's route and the header. */
private const val FLIGHT_MILLIS = 520

/**
 * The flying mark, drawn over the intro pages by the host only while it
 * flies: from page 1's route up into the header on leaving page 1, and back
 * down on returning to it. At rest the slots draw the mark.
 */
@Composable
fun FloatingIntroConnector(state: IntroConnectorState) {
    val reducedMotion = rememberReducedMotion()
    val animate by rememberUpdatedState(!reducedMotion)
    var originInWindow by remember { mutableStateOf(Offset.Zero) }
    // the progress the mark is drawn at between the slots, which a flight
    // animates: 0 on the route slot, 1 on the header slot
    val progress = remember { Animatable(state.flight.progress) }

    // who draws the mark changes at once; a slot that moves at rest changes
    // nothing here, since its own mark moves with it
    val routeKnown = state.heroBounds != null
    val headerKnown = state.headerBounds != null
    LaunchedEffect(state.inHeader, routeKnown, headerKnown) {
        val next = state.flight.show(
            next = state.inHeader,
            routeKnown = routeKnown,
            headerKnown = headerKnown,
            animate = animate,
        )
        if (next != state.flight) {
            state.flight = next
        }
    }

    // one run per flight or snap: only a newer one cancels it, and that one lands itself
    LaunchedEffect(state.flight.flight) {
        val started = state.flight
        if (started.flying) {
            progress.animateTo(started.progress, tween(FLIGHT_MILLIS, easing = FastOutSlowInEasing))
            // landed: the slot draws the mark again
            state.flight = state.flight.land(started.flight)
        } else {
            progress.snapTo(started.progress)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { originInWindow = it.positionInWindow() }
    ) {
        if (state.flight.holder == IntroConnectorHolder.HOST) {
            IntroConnectorMark(
                // placed at layout time from the slots' latest bounds, so each
                // frame of the flight is drawn where the slots are then
                modifier = Modifier.layout { measurable, _ ->
                    val bounds = introConnectorFlightBounds(
                        route = state.heroBounds ?: Rect.Zero,
                        header = state.headerBounds ?: Rect.Zero,
                        progress = progress.value,
                    )
                    val width = bounds.width.roundToInt().coerceAtLeast(0)
                    val height = bounds.height.roundToInt().coerceAtLeast(0)
                    val placeable = measurable.measure(Constraints.fixed(width, height))
                    layout(width, height) {
                        placeable.place(
                            (bounds.left - originInWindow.x).roundToInt(),
                            (bounds.top - originInWindow.y).roundToInt()
                        )
                    }
                }
            )
        }
    }
}
