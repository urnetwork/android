package com.bringyour.network.ui.account.team

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TeamAdminStandingTest {
    @Test
    fun `fresh tap survives a poll and a failed next read withdraws the chooser and its nested queue`() = runTest {
        val overview = TeamOverviewModel<Unit> { true }
        overview.bind(Unit, TeamOverviewAccount.Member("Work"))
        var proof: String? = null
        var pending = CompletableDeferred<String?>()
        var reads = 0
        val monitor = TeamAdminStanding(backgroundScope, read = {
            reads++
            pending.await()
        }, publish = {
            proof = it
            if (it == null) overview.leaveAdmin()
        }, settings = TeamAdminStandingSettings(refreshMillis = 10, validityMillis = 40))
        runCurrent()
        pending.complete("signed")
        runCurrent()
        assertTrue(overview.openAdmin(TeamSection.Add, verified = proof != null))
        pending = CompletableDeferred()
        var opened = false
        monitor.refresh { opened = overview.openAdmin(TeamSection.Waiting, verified = proof != null) }
        runCurrent()
        advanceTimeBy(11)
        runCurrent()
        assertFalse(opened)
        assertEquals(2, reads)
        pending.complete("still-signed")
        runCurrent()
        assertTrue(opened)
        assertEquals(TeamSection.Add, overview.ui.parent)
        pending = CompletableDeferred()
        advanceTimeBy(10)
        runCurrent()
        pending.complete(null)
        runCurrent()
        assertEquals(TeamSection.Overview, overview.ui.section)
        monitor.close()
    }

    @Test
    fun `a timed out check cannot reopen the admin page with a late positive reply`() = runTest {
        val replies = mutableListOf<CompletableDeferred<String?>>()
        val seen = mutableListOf<String?>()
        val monitor = TeamAdminStanding(backgroundScope, read = {
            val reply = CompletableDeferred<String?>()
            replies += reply
            reply.await()
        }, publish = { seen += it }, settings = TeamAdminStandingSettings(refreshMillis = 50, validityMillis = 10))
        runCurrent()
        val delayed = replies.single()
        advanceTimeBy(11)
        runCurrent()
        delayed.complete("obsolete")
        runCurrent()
        assertEquals(listOf<String?>(null), seen)
        advanceTimeBy(40)
        runCurrent()
        replies.last().complete("fresh")
        runCurrent()
        assertEquals(listOf(null, "fresh"), seen)
        monitor.close()
    }

    @Test
    fun `a stalled role check expires and closing an entry discards its late completion`() = runTest {
        var pending = CompletableDeferred<String?>()
        val seen = mutableListOf<String?>()
        val monitor = TeamAdminStanding(backgroundScope, read = { pending.await() }, publish = { seen += it },
            settings = TeamAdminStandingSettings(refreshMillis = 10, validityMillis = 20))
        runCurrent()
        pending.complete("first")
        runCurrent()
        pending = CompletableDeferred()
        advanceTimeBy(21)
        runCurrent()
        assertEquals(listOf("first", null), seen)
        monitor.close()
        pending.complete("late")
        advanceTimeBy(30)
        runCurrent()
        assertEquals(listOf("first", null), seen)
    }
}
