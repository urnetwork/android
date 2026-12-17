package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundPollingSessionTest {
    // The balance view model pauses a session it starts with the app in the
    // background, and the foreground runs it.
    @Test
    fun theBalanceViewModelStartsTheClockOnlyInTheForeground() {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/ui/shared/viewmodels/SubscriptionBalanceViewModel.kt") }
            .firstOrNull { it.isFile }
        assertNotNull(file)
        val viewModel = file!!.readText()
        val from = viewModel.indexOf("private fun startPolling(")
        assertTrue(0 <= from)
        val start = viewModel.substring(from, viewModel.indexOf("\n    }\n", from))
        assertTrue(start, start.contains("} else {\n            // the time limit counts only time in the foreground\n            pollingSession.pause()"))
    }

    @Test
    fun inactiveSessionDoesNotResume() {
        val session = ForegroundPollingSession(nowMillis = { 10L })

        assertEquals(ForegroundPollingResume.INACTIVE, session.resume())
        assertFalse(session.active)
    }

    @Test
    fun foregroundSessionResumesBeforeDeadline() {
        var now = 10L
        val session = ForegroundPollingSession(nowMillis = { now })
        session.start(20L)
        now = 29L

        assertEquals(ForegroundPollingResume.ACTIVE, session.resume())
        assertTrue(session.active)
    }

    @Test
    fun backgroundPausePreservesConfirmationState() {
        var now = 10L
        val session = ForegroundPollingSession(nowMillis = { now })
        session.start(20L)

        session.pause()
        now = 15L

        assertEquals(ForegroundPollingResume.ACTIVE, session.resume())
        assertTrue(session.active)
    }

    // Time in the background, paying in a browser or a wallet app, does not use
    // up the budget: back in front, the check goes on. It used to come back
    // expired and say at once that the payment was taking a while.
    @Test
    fun backgroundTimeDoesNotUseTheBudget() {
        var now = 10L
        val session = ForegroundPollingSession(nowMillis = { now })
        session.start(20L)
        now = 15L
        session.pause()
        now = 1_000L

        assertEquals(ForegroundPollingResume.ACTIVE, session.resume())
        assertEquals(5L, session.elapsedMillis())
        assertFalse(session.hasExpired())
        now = 1_014L
        assertFalse(session.hasExpired())
        assertEquals(19L, session.elapsedMillis())
    }

    @Test
    fun foregroundResumeReportsExpiredSession() {
        var now = 10L
        val session = ForegroundPollingSession(nowMillis = { now })
        session.start(20L)
        now = 30L
        session.pause()
        now = 1_000L

        assertEquals(ForegroundPollingResume.EXPIRED, session.resume())
        assertTrue(session.active)
    }

    // The budget runs out across several visits to the foreground.
    @Test
    fun foregroundTimeAddsUpAcrossPauses() {
        var now = 0L
        val session = ForegroundPollingSession(nowMillis = { now })
        session.start(20L)
        now = 8L
        session.pause()
        now = 500L
        assertEquals(ForegroundPollingResume.ACTIVE, session.resume())
        now = 508L
        session.pause()
        now = 900L
        assertEquals(ForegroundPollingResume.ACTIVE, session.resume())
        now = 903L
        assertFalse(session.hasExpired())
        now = 904L
        assertTrue(session.hasExpired())
        assertEquals(ForegroundPollingResume.EXPIRED, session.resume())
    }

    // A session started in the background is paused at once, and its clock
    // starts when the app comes to the front.
    @Test
    fun aSessionStartedInTheBackgroundWaitsForTheForeground() {
        var now = 0L
        val session = ForegroundPollingSession(nowMillis = { now })
        session.start(20L)
        session.pause()
        now = 10_000L
        assertEquals(ForegroundPollingResume.ACTIVE, session.resume())
        assertEquals(0L, session.elapsedMillis())
    }

    @Test
    fun stopClearsLogicalSession() {
        val session = ForegroundPollingSession(nowMillis = { 10L })
        session.start(20L)

        session.stop()

        assertEquals(ForegroundPollingResume.INACTIVE, session.resume())
        assertFalse(session.active)
    }

    @Test
    fun deadlineAdditionSaturatesWithoutOverflow() {
        val session = ForegroundPollingSession(nowMillis = { Long.MAX_VALUE - 1L })
        session.start(10L)

        assertEquals(ForegroundPollingResume.ACTIVE, session.resume())
        assertFalse(session.hasExpired())
    }

    @Test
    fun elapsedTimeCountsFromStartAndResetsOnStop() {
        var now = 10L
        val session = ForegroundPollingSession(nowMillis = { now })
        assertEquals(0L, session.elapsedMillis())

        session.start(100L)
        now = 35L
        assertEquals(25L, session.elapsedMillis())

        session.stop()
        assertEquals(0L, session.elapsedMillis())
    }
}
