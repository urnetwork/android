package com.bringyour.network.ui.bot.agents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T5's feed, T6's mentions and who a message goes to (Q-UI-12, Q-UI-14), with no clock and no sdk. */
class BotAgentsPresentationTest {

    private val settings = BotAgentsSettings.default()

    @Test
    fun activeIsAStateTheCoreWroteUnderOfflineAfterAndNeverRetired() {
        for (state in listOf(BotAgentState.WORKING, BotAgentState.WAITING, BotAgentState.IDLE, BotAgentState.BLOCKED)) {
            assertTrue(state.name, botAgentActive(agent("a", state)))
        }
        assertFalse(botAgentActive(agent("a", BotAgentState.OFFLINE)))
        assertFalse(botAgentActive(agent("a", BotAgentState.UNKNOWN)))
        assertFalse(botAgentActive(agent("a", BotAgentState.WORKING).copy(retired = true)))
    }

    @Test
    fun theStripShowsTheActiveNewestFirstAndTheRestOnlyWhenAsked() {
        val roster = listOf(
            agent("old", BotAgentState.WORKING, updated = 10),
            agent("new", BotAgentState.IDLE, updated = 30),
            agent("gone", BotAgentState.OFFLINE, updated = 20),
        )
        val retired = listOf(agent("done", BotAgentState.UNKNOWN).copy(retired = true), agent("new", BotAgentState.UNKNOWN).copy(retired = true))
        assertEquals(listOf("new", "old"), botAgentsStrip(roster, retired, all = false).map { it.name })
        // a retired card with a live name shows once, as the live agent
        assertEquals(listOf("new", "old", "gone", "done"), botAgentsStrip(roster, retired, all = true).map { it.name })
    }

    @Test
    fun anAgentIsHeardAsItsStatusSummaryAndLaunchByAnotherAgent() {
        val a = agent("reviewer", BotAgentState.WORKING, updated = 100).copy(
            activity = "Reading", summary = "Half done.", summaryAtMillis = 90, parent = "builder", startedMillis = 50, task = "review it",
        )
        val items = botAgentsHeard(a, all = false, me = "me")
        assertEquals(listOf("status:reviewer:100:WORKING", "summary:reviewer:${"Half done.".hashCode()}", "launch:reviewer"), items.map { it.key })
        val launch = items.last() as BotAgentsFeedItem.Launch
        assertEquals("builder", launch.parent)
        assertEquals(50L, launch.atMillis)
        // the person's own launch is no news to them; an offline status shows only with all
        assertEquals(2, botAgentsHeard(a.copy(parent = "me"), all = false, me = "me").size)
        val offline = a.copy(state = BotAgentState.OFFLINE)
        assertTrue(botAgentsHeard(offline, all = false, me = "me").none { it is BotAgentsFeedItem.Status })
        assertTrue(botAgentsHeard(offline, all = true, me = "me").any { it is BotAgentsFeedItem.Status })
        assertTrue(botAgentsHeard(a.copy(state = BotAgentState.UNKNOWN), all = true, me = "me").none { it is BotAgentsFeedItem.Status })
    }

    @Test
    fun aThreadKeepsEachMessageOnceInOrder() {
        val first = message("t1", "m1", seq = 1, at = 10, fromPerson = true, to = "a")
        val reply = message("t1", "m2", seq = 2, at = 20, from = "a")
        var thread = botAgentsWith(null, reply)
        thread = botAgentsWith(thread, first)
        thread = botAgentsWith(thread, reply)
        assertEquals(listOf("m1", "m2"), thread.messages.map { it.id })
        assertFalse(thread.closed)
        assertTrue(botAgentsWith(thread, message("t1", "m3", seq = 3, at = 30, from = "a", kind = "close")).closed)
    }

    @Test
    fun thePersonsMessageToSeveralAgentsShowsOnce() {
        // Q-UI-14: one message to each agent named, each its own thread, one item in the feed
        val threads = listOf(
            thread("t1", message("t1", "m1", seq = 1, at = 1_000, fromPerson = true, to = "a", body = "Hold pushes."),
                message("t1", "m2", seq = 2, at = 5_000, from = "a", body = "Holding.")),
            thread("t2", message("t2", "m3", seq = 1, at = 1_200, fromPerson = true, to = "b", body = "Hold pushes.")),
            // the same words, but much later: another message
            thread("t3", message("t3", "m4", seq = 1, at = 1_300 + settings.sentTogetherMillis + 1, fromPerson = true, to = "c", body = "Hold pushes.")),
            // the same words to an agent already in the group: another message
            thread("t4", message("t4", "m5", seq = 1, at = 1_300, fromPerson = true, to = "a", body = "Hold pushes.")),
        )
        val items = botAgentsConversations(threads, settings)
        assertEquals(3, items.size)
        val merged = items.single { it.threads.size == 2 }
        assertEquals("thread:t1", merged.key)
        assertEquals(listOf("a", "b"), merged.to)
        assertEquals(listOf("Holding."), merged.replies.map { it.body })
        assertEquals(5_000L, merged.atMillis)
        assertTrue(merged.fromPerson)
    }

    @Test
    fun aThreadShowsItsNewestRepliesAndCountsTheRest() {
        val opener = message("t1", "m0", seq = 0, at = 0, from = "a", toAll = true, body = "Started.")
        val replies = (1..5).map { message("t1", "m$it", seq = it.toLong(), at = it * 10L, from = "b", body = "r$it") }
        val item = botAgentsConversations(listOf(thread("t1", opener, *replies.toTypedArray())), settings).single()
        assertTrue(item.toAll)
        assertTrue(item.to.isEmpty())
        assertEquals(listOf("r4", "r5"), item.replies.map { it.body })
        assertEquals(3, item.moreReplies)
    }

    @Test
    fun theFeedIsNewestFirstAndCapped() {
        val heard = listOf(
            BotAgentsFeedItem.Summary("s", 30, "a", "", "x"),
            BotAgentsFeedItem.Status("st", 10, "a", "", BotAgentState.WORKING, ""),
        )
        val approvals = listOf(BotAgentsFeedItem.Approval("approval:p", 20, BotAgentsApproval("p", "push", "", 20, setOf("approve"))))
        val threads = listOf(thread("t1", message("t1", "m1", seq = 1, at = 40, from = "a", toAll = true)))
        assertEquals(listOf("thread:t1", "s", "approval:p", "st"), botAgentsFeed(heard, threads, approvals, settings).map { it.key })
        assertEquals(2, botAgentsFeed(heard, threads, approvals, settings.copy(feedMaxCount = 2)).size)
    }

    @Test
    fun theMentionQueryIsTheAtWordAtTheCursor() {
        assertEquals(BotMentionQuery(0, 3, "li"), botMentionQuery("@li", 3))
        assertEquals(BotMentionQuery(6, 14, "lim"), botMentionQuery("hello @limiter now", 10))
        assertNull(botMentionQuery("mail@limiter", 12))
        assertNull(botMentionQuery("no mention", 5))
        assertEquals(BotMentionQuery(0, 1, ""), botMentionQuery("@", 1))
    }

    @Test
    fun thePickerListsMatchingAgentsActiveFirstThenAll() {
        val agents = listOf(
            agent("limiter-fix", BotAgentState.OFFLINE),
            agent("lint", BotAgentState.WORKING),
            agent("docs", BotAgentState.IDLE),
            agent("legacy", BotAgentState.IDLE).copy(retired = true),
        )
        val choices = botMentionChoices(agents, "l", settings)
        assertEquals(listOf("lint", "limiter-fix"), choices.map { (it as BotMentionChoice.Agent).agent.name })
        assertEquals(BotMentionChoice.Everyone, botMentionChoices(agents, "a", settings).single())
        assertEquals(4, botMentionChoices(agents, "", settings).size)
        assertEquals(1, botMentionChoices(agents, "", settings.copy(pickerMaxCount = 0)).size)
    }

    @Test
    fun choosingAMentionReplacesTheAtWord() {
        val query = requireNotNull(botMentionQuery("hey @li rest", 7))
        assertEquals("hey @limiter-fix rest" to 17, botMentionApply("hey @li rest", query, "limiter-fix"))
        val end = requireNotNull(botMentionQuery("@d", 2))
        assertEquals("@docs " to 6, botMentionApply("@d", end, "docs"))
    }

    @Test
    fun theLabelAlwaysSaysWhoReceivesTheMessage() {
        val names = setOf("limiter-fix", "docs")
        assertEquals(BotAgentsRecipients.All, botAgentsRecipients("Hold pushes.", names))
        assertEquals(BotAgentsRecipients.All, botAgentsRecipients("@all hold @docs", names))
        assertEquals(BotAgentsRecipients.Named(listOf("docs", "limiter-fix")), botAgentsRecipients("@docs and @limiter-fix @docs", names))
        assertEquals(BotAgentsRecipients.Unknown(listOf("nobody")), botAgentsRecipients("@docs @nobody", names))
        assertEquals(BotAgentsRecipients.All, botAgentsRecipients("mail me@docs", names))
    }

    @Test
    fun initialsComeFromTheNamesParts() {
        assertEquals("LF", botAgentInitials("limiter-fix"))
        assertEquals("DO", botAgentInitials("docs"))
        assertEquals("", botAgentInitials("-"))
    }

    private fun agent(name: String, state: BotAgentState, updated: Long? = null) = BotAgent(
        name = name, host = "", harness = "", model = "", parent = "", startedMillis = null, retired = false, state = state,
        updatedMillis = updated, activity = "", task = "", summary = "", summaryAtMillis = null, trusted = true,
    )

    private fun message(
        thread: String,
        id: String,
        seq: Long,
        at: Long,
        from: String = "",
        fromPerson: Boolean = false,
        to: String = "",
        toAll: Boolean = false,
        body: String = "",
        kind: String = "message",
    ) = BotAgentsMessage(
        thread = thread, id = id, seq = seq, kind = kind, from = from, fromPerson = fromPerson, fromVerified = true, toAll = toAll,
        to = to, subject = "", body = body, withheld = false, trust = BotAgentsTrust.MEMBER_RUN, createdMillis = at,
    )

    private fun thread(id: String, vararg messages: BotAgentsMessage) =
        BotAgentsThread(id, toAll = messages.first().toAll, closed = false, messages = messages.toList())
}
