package com.bringyour.network.sidecar

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The service that a sign-in in the browser holds: started once, and ended only after it began. */
class SidecarSignInWindowTest {
    private val done = mutableListOf<String>()

    private fun start(starts: Boolean = true): Boolean {
        done += "start"
        return starts
    }

    private fun end() {
        done += "end"
        SidecarSignInWindow.ended()
    }

    @Before
    @After
    fun nothingRuns() = SidecarSignInWindow.ended()

    @Test
    fun itEndsWithTheSignIn() {
        SidecarSignInWindow.hold { start() }
        SidecarSignInWindow.started(::end)
        assertEquals(listOf("start"), done)
        SidecarSignInWindow.letGo()
        assertEquals(listOf("start", "end"), done)
    }

    @Test
    fun oneThatIsOverBeforeItBeganEndsOnceItBegins() {
        SidecarSignInWindow.hold { start() }
        SidecarSignInWindow.letGo()
        assertEquals(listOf("start"), done)
        SidecarSignInWindow.started(::end)
        assertEquals(listOf("start", "end"), done)
    }

    @Test
    fun aSecondSignInKeepsTheOneThatRuns() {
        SidecarSignInWindow.hold { start() }
        SidecarSignInWindow.hold { start() }
        SidecarSignInWindow.started(::end)
        SidecarSignInWindow.letGo()
        assertEquals(listOf("start"), done)
        SidecarSignInWindow.letGo()
        assertEquals(listOf("start", "end"), done)
    }

    @Test
    fun theSystemsEndOrItsNoLeavesTheSignInAlone() {
        SidecarSignInWindow.hold { start() }
        SidecarSignInWindow.started(::end)
        // its few minutes are over
        end()
        SidecarSignInWindow.letGo()
        SidecarSignInWindow.hold { start(starts = false) }
        SidecarSignInWindow.letGo()
        assertEquals(listOf("start", "end", "start"), done)
    }
}
