package com.bringyour.network.ui.connect

import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The connect screen's Optimize line as the app reads it from the sdk's
 * snapshot: the mark of each state, and what a screen reader is told as the
 * line changes. When it shows, when it can be tapped and how long the result
 * stays are the sdk's.
 */
class OptimizeLineReadingTest {

    private fun line(
        state: String,
        result: String = "",
        progress: Double = 0.0,
        automatic: Boolean = false,
    ) = OptimizeLineReading(
        version = 1,
        shown = state != Sdk.OptimizeStateHidden,
        state = state,
        canTap = state == Sdk.OptimizeStateReady,
        progress = progress,
        automatic = automatic,
        result = result,
        removedCount = 0,
        textKey = "",
    )

    private val ready = line(Sdk.OptimizeStateReady)
    private val running = line(Sdk.OptimizeStateRunning, progress = 0.4)
    private val done = line(Sdk.OptimizeStateDone, result = Sdk.OptimizeResultRemoved)

    @Test
    fun eachStateHasItsMark() {
        assertEquals(OptimizeMark.GAUGE, optimizeMark(ready))
        assertEquals(OptimizeMark.RING, optimizeMark(running))
        assertEquals(OptimizeMark.CHECK, optimizeMark(done))
        assertEquals(OptimizeMark.CHECK, optimizeMark(line(Sdk.OptimizeStateDone, result = Sdk.OptimizeResultNone)))
        assertEquals(OptimizeMark.NOTICE, optimizeMark(line(Sdk.OptimizeStateDone, result = Sdk.OptimizeResultFailed)))
    }

    @Test
    fun theStartIsSaidOnlyForATapHere() {
        assertTrue(optimizeLineSpoken(ready, running, tapped = true))
        // the test in the Advanced panel shows as running here too
        assertFalse(optimizeLineSpoken(ready, running, tapped = false))
        // the sdk's own run won over the tap
        assertFalse(optimizeLineSpoken(ready, line(Sdk.OptimizeStateRunning, automatic = true), tapped = true))
        // its progress is never said by itself
        assertFalse(optimizeLineSpoken(running, line(Sdk.OptimizeStateRunning, progress = 0.6), tapped = true))
    }

    @Test
    fun aResultIsSaidOnce() {
        assertTrue(optimizeLineSpoken(running, done, tapped = false))
        assertTrue(optimizeLineSpoken(line(Sdk.OptimizeStateRunning, automatic = true), done, tapped = false))
        assertFalse(optimizeLineSpoken(done, done.copy(version = 2), tapped = false))
        // the screen opened on a result, or the line went away and came back
        assertFalse(optimizeLineSpoken(null, done, tapped = false))
    }

    @Test
    fun nothingElseIsSaid() {
        assertFalse(optimizeLineSpoken(null, ready, tapped = false))
        assertFalse(optimizeLineSpoken(done, ready, tapped = false))
        assertFalse(optimizeLineSpoken(running, null, tapped = false))
        assertFalse(optimizeLineSpoken(running, line(Sdk.OptimizeStateHidden), tapped = false))
    }
}
