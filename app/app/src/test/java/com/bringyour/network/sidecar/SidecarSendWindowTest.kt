package com.bringyour.network.sidecar

import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A mail that is being sent goes on after the person left the app, and nothing else does (owner decision 1345). */
class SidecarSendWindowTest {

    private val calls = mutableListOf<String>()
    private val granted = "window ${Sdk.SidecarAppSendWindowMillis}"
    private val window = SidecarSendWindow(
        askTime = { calls.add("ask") },
        dropTime = { calls.add("drop") },
        setWindow = { calls.add("window $it") },
    )

    @Test
    fun withNoMailOnItsWayLeavingTheAppAsksForNothing() {
        window.left(asksTime = false)
        window.follow(sending = false)
        assertFalse(window.jobStarted { calls.add("finish") })
        window.end()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun aMailOnItsWayGoesOnUntilItIsSent() {
        window.left(asksTime = true)
        window.left(asksTime = true)
        assertTrue(window.jobStarted { calls.add("finish") })
        window.follow(sending = true)
        assertEquals(listOf("ask", granted), calls)
        // the sdk ends its window itself
        window.follow(sending = false)
        // the job's end and the app's return come after it, and end nothing twice
        window.end()
        window.stopped()
        assertEquals(listOf("ask", granted, "finish"), calls)
        assertFalse(window.jobStarted { calls.add("finish") })
    }

    @Test
    fun theAppInFrontAgainLetsGoOfAJobThatHasNotStarted() {
        window.left(asksTime = true)
        window.end()
        assertEquals(listOf("ask", granted, "drop"), calls)
        // and it can be left again
        window.left(asksTime = true)
        assertEquals(granted, calls.last())
    }

    /** Only the app hears that the OS took the time back, and the mail starts over the next time. */
    @Test
    fun aJobThatTheOsStopsEndsTheSdksWindow() {
        window.left(asksTime = true)
        assertTrue(window.jobStarted { calls.add("finish") })
        window.stopped()
        assertEquals(listOf("ask", granted, "finish", "window 0"), calls)
    }

    @Test
    fun theSdkAnswersWhileTheWindowOpensAndEnds() {
        // the sdk's host tells its state at each call, within the call
        lateinit var reentrant: SidecarSendWindow
        val told = mutableListOf<Long>()
        reentrant = SidecarSendWindow(askTime = {}, dropTime = { calls.add("drop") }, setWindow = {
            told.add(it)
            reentrant.follow(sending = false)
        })
        reentrant.left(asksTime = true)
        reentrant.end()
        assertEquals(listOf(Sdk.SidecarAppSendWindowMillis), told)
        assertEquals(listOf("drop"), calls)
    }
}
