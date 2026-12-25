package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A mail that is being sent goes on after the person left the app, and nothing else does (owner decision 1345). */
class SidecarSendWindowTest {

    private val calls = mutableListOf<String>()
    private val window = SidecarSendWindow(
        askTime = { calls.add("ask") },
        dropTime = { calls.add("drop") },
        setWindow = { calls.add("window $it") },
    )

    @Test
    fun withNoMailOnItsWayLeavingTheAppAsksForNothing() {
        window.left(sending = false)
        window.follow(sending = false)
        assertFalse(window.jobStarted { calls.add("finish") })
        window.end()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun aMailOnItsWayGoesOnUntilItIsSent() {
        window.left(sending = true)
        window.left(sending = true)
        assertTrue(window.jobStarted { calls.add("finish") })
        window.follow(sending = true)
        assertEquals(listOf("ask", "window 170000"), calls)
        window.follow(sending = false)
        // the job's end and the app's return come after it, and end nothing twice
        window.end()
        assertEquals(listOf("ask", "window 170000", "window 0", "finish"), calls)
        assertFalse(window.jobStarted { calls.add("finish") })
    }

    @Test
    fun theAppInFrontAgainLetsGoOfAJobThatHasNotStarted() {
        window.left(sending = true)
        window.end()
        assertEquals(listOf("ask", "window 170000", "window 0", "drop"), calls)
        // and it can be left again
        window.left(sending = true)
        assertEquals("window 170000", calls.last())
    }

    @Test
    fun theSdkAnswersWhileTheWindowOpensAndEnds() {
        // the sdk's host tells its state at each call, within the call
        lateinit var reentrant: SidecarSendWindow
        val told = mutableListOf<Long>()
        reentrant = SidecarSendWindow(askTime = {}, dropTime = { calls.add("drop") }, setWindow = {
            told.add(it)
            reentrant.follow(sending = it != 0L)
        })
        reentrant.left(sending = true)
        reentrant.end()
        assertEquals(listOf(SIDECAR_SEND_BUDGET_MILLIS, 0L), told)
        assertEquals(listOf("drop"), calls)
    }
}
