package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.ui.bot.BotHarnessAgent
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T9's rows and groups and T2's summary, from Runs' and Agents()' answers. The ids are made up. */
class BotSessionListPresentationTest {

    private val here = "0f5b4a96-8b12-4ecf-9a7b-5c6d7e8f90a1"
    private val elsewhere = "1a6c5b07-9c23-4fd0-8b8c-6d7e8f90a1b2"
    private val zone: ZoneId = ZoneOffset.UTC
    private val today: LocalDate = LocalDate.of(2026, 12, 8)
    private val settings = BotSessionListSettings.default()

    @Test
    fun theDefaultsAreTheDesignsAndNoLimitIsAConstant() {
        assertEquals(
            BotSessionListSettings(
                plainRowCount = 12,
                recentDayCount = 7,
                clockTickMillis = 30_000,
                contextWarnPercent = 90,
                runIdShownCharCount = 8,
            ),
            BotSessionListSettings.default(),
        )
    }

    @Test
    fun eachSessionNamesItsAgentAndWhereItLastRanNewestFirst() {
        val rows = botSessionRows(
            runs = listOf(
                run("r1", label = "limiter-fix", device = here, last = 300),
                run("r2", label = "", device = elsewhere, last = 200),
                run("r3", label = "docs", device = elsewhere, last = 100),
            ),
            agents = listOf(),
            currentAgent = null,
            device = here,
        )
        assertEquals(listOf("r1", "r2", "r3"), rows.map { it.runId })
        assertEquals(listOf("limiter-fix", "", "docs"), rows.map { it.label })
        assertEquals(listOf(true, false, false), rows.map { it.here })
        assertEquals(listOf(300L, 200L, 100L), rows.map { it.lastMillis })
        assertTrue(rows.all { it.action == BotSessionAction.SWITCH && !it.inUseHere && !it.current })
    }

    @Test
    fun noRowIsThisDevicesWhereTheDeviceIsUnknown() {
        val rows = botSessionRows(listOf(run("r1", device = "")), listOf(), null, device = "")
        assertFalse(rows.single().here)
    }

    @Test
    fun aRunThisHarnessHoldsOpensItAndTheCurrentOneCompactsOrWorks() {
        val runs = listOf(run("r1", last = 3), run("r2", last = 2), run("r3", last = 1))
        val agents = listOf(
            agent("a1", run = "r1", running = false, tokens = 900, window = 1000),
            agent("a2", run = "r2", running = true),
        )
        val idle = botSessionRows(runs, agents, currentAgent = "a1", device = here)
        assertEquals(listOf(BotSessionAction.COMPACT, BotSessionAction.OPEN, BotSessionAction.SWITCH), idle.map { it.action })
        assertEquals(listOf("a1", "a2", null), idle.map { it.agentId })
        assertEquals(listOf(true, false, false), idle.map { it.current })
        assertEquals(listOf(true, true, false), idle.map { it.inUseHere })
        // only the current session's meter shows
        assertEquals(90, idle[0].contextPercent)
        assertNull(idle[1].contextPercent)

        val working = botSessionRows(runs, agents, currentAgent = "a2", device = here)
        assertEquals(listOf(BotSessionAction.OPEN, BotSessionAction.WORKING, BotSessionAction.SWITCH), working.map { it.action })
    }

    @Test
    fun aRunWithNoLabelTakesTheNameThisHarnessGivesItsAgent() {
        val rows = botSessionRows(listOf(run("r1", label = "")), listOf(agent("a1", run = "r1", name = "limiter-fix")), null, here)
        assertEquals("limiter-fix", rows.single().label)
    }

    @Test
    fun anAgentWhoseRunTheHistoryDoesNotListYetShowsFirst() {
        val rows = botSessionRows(
            runs = listOf(run("r1", last = 5)),
            agents = listOf(agent("a9", run = "r9", name = "new-one"), agent("a0", run = "")),
            currentAgent = "a9",
            device = here,
        )
        assertEquals(listOf("r9", "r1"), rows.map { it.runId })
        val fresh = rows.first()
        assertEquals("new-one", fresh.label)
        assertTrue(fresh.here)
        assertNull(fresh.lastMillis)
        assertEquals(BotSessionAction.COMPACT, fresh.action)
    }

    @Test
    fun aConversationShowsOnceByItsNewestRunUnlessThisHarnessHoldsAnOlderOne() {
        val runs = listOf(
            run("r3", continues = "r2", last = 30),
            run("r2", continues = "r1", last = 20),
            run("r1", last = 10),
        )
        assertEquals(listOf("r3"), botSessionRows(runs, listOf(), null, here).map { it.runId })
        val held = botSessionRows(runs, listOf(agent("a1", run = "r1")), null, here)
        assertEquals(listOf("r3", "r1"), held.map { it.runId })
        assertEquals(BotSessionAction.OPEN, held[1].action)
    }

    @Test
    fun aRunACardOpensIsInTheSessionOfItsNewestContinuation() {
        val runs = listOf(
            run("r4", last = 40),
            run("r3", continues = "r2", last = 30),
            run("r2", continues = "r1", last = 20),
            run("r1", last = 10),
        )
        val rows = botSessionRows(runs, listOf(), null, here)
        assertEquals(listOf("r4", "r3"), rows.map { it.runId })
        // any run of a conversation is in its newest run's session
        for (id in listOf("r1", "r2", "r3")) assertEquals(id, "r3", botSessionRowFor(rows, runs, id)?.runId)
        assertEquals("r4", botSessionRowFor(rows, runs, "r4")?.runId)
        assertNull(botSessionRowFor(rows, runs, "r9"))
    }

    @Test
    fun aRunThisHarnessHoldsIsItsOwnSessionThoughANewerRunContinuesIt() {
        val runs = listOf(run("r2", continues = "r1", last = 20), run("r1", last = 10))
        val rows = botSessionRows(runs, listOf(agent("a1", run = "r1")), null, here)
        assertEquals("a1", botSessionRowFor(rows, runs, "r1")?.agentId)
        assertNull(botSessionRowFor(rows, runs, "r2")?.agentId)
    }

    @Test
    fun aBranchedConversationOpensItsNewestBranch() {
        val runs = listOf(
            run("r3", continues = "r1", last = 30),
            run("r2", continues = "r1", last = 20),
            run("r1", last = 10),
        )
        val rows = botSessionRows(runs, listOf(), null, here)
        assertEquals(listOf("r3", "r2"), rows.map { it.runId })
        assertEquals("r3", botSessionRowFor(rows, runs, "r1")?.runId)
    }

    @Test
    fun aLoopInWhatTheRecordSaysEndsTheWalk() {
        val runs = listOf(run("r2", continues = "r1", last = 20), run("r1", continues = "r2", last = 10), run("r5", last = 5))
        val rows = botSessionRows(runs, listOf(), null, here)
        // each continues the other, so neither is listed, and the walk from a listed run ends
        assertEquals(listOf("r5"), rows.map { it.runId })
        assertNull(botSessionRowFor(rows, runs, "r1"))
        val looped = listOf(row("r2", 20)) + rows
        assertEquals("r2", botSessionRowFor(looped, runs, "r1")?.runId)
        assertNull(botSessionRowFor(looped, runs, "r9"))
    }

    @Test
    fun aShortListIsOneGroupWithNoHeading() {
        val rows = (1..settings.plainRowCount).map { row("r$it", millisOf(today.minusDays(it.toLong()))) }
        val groups = botSessionGroups(rows, today, zone, settings)
        assertEquals(1, groups.size)
        assertNull(groups.single().period)
        assertEquals(rows, groups.single().rows)
        assertEquals(listOf<BotSessionGroup>(), botSessionGroups(listOf(), today, zone, settings))
    }

    @Test
    fun aLongListIsGroupedByWhenEachRanInItsOrder() {
        val small = settings.copy(plainRowCount = 2)
        val rows = listOf(
            row("t0", null),
            row("t1", millisOf(today)),
            row("y1", millisOf(today.minusDays(1))),
            row("w1", millisOf(today.minusDays(2))),
            row("w2", millisOf(today.minusDays(6))),
            row("e1", millisOf(today.minusDays(7))),
            row("e2", millisOf(today.minusDays(400))),
        )
        val groups = botSessionGroups(rows, today, zone, small)
        assertEquals(
            listOf(BotSessionsPeriod.Today, BotSessionsPeriod.Yesterday, BotSessionsPeriod.PastWeek, BotSessionsPeriod.Earlier),
            groups.map { it.period },
        )
        assertEquals(
            listOf(listOf("t0", "t1"), listOf("y1"), listOf("w1", "w2"), listOf("e1", "e2")),
            groups.map { group -> group.rows.map { it.runId } },
        )
        assertEquals(listOf("group:t0", "group:y1", "group:w1", "group:e1"), groups.map { it.key })
    }

    @Test
    fun groupsFollowTheRowsOrderEvenWhereAPeriodComesBack() {
        val small = settings.copy(plainRowCount = 1)
        val rows = listOf(row("a", millisOf(today)), row("b", millisOf(today.minusDays(30))), row("c", millisOf(today)))
        val groups = botSessionGroups(rows, today, zone, small)
        assertEquals(listOf(BotSessionsPeriod.Today, BotSessionsPeriod.Earlier, BotSessionsPeriod.Today), groups.map { it.period })
        assertEquals(rows.size, groups.sumOf { it.rows.size })
    }

    @Test
    fun theHarnessSummaryCountsItsAgentsAndShowsWhetherOneWorks() {
        assertEquals(BotHarnessSummary(open = false, agentCount = 0, working = false), botHarnessSummary(null))
        assertEquals(BotHarnessSummary(open = true, agentCount = 0, working = false), botHarnessSummary(listOf()))
        assertEquals(
            BotHarnessSummary(open = true, agentCount = 2, working = true),
            botHarnessSummary(listOf(agent("a1", run = "r1"), agent("a2", run = "r2", running = true))),
        )
    }

    @Test
    fun aRowKeepsItsIdsOutOfLogs() {
        val row = botSessionRows(listOf(run("r1", label = "limiter-fix")), listOf(), null, here).single()
        assertFalse(row.toString().contains("r1"))
        assertFalse(row.toString().contains("limiter-fix"))
    }

    private fun millisOf(date: LocalDate): Long = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun run(id: String, label: String = "", device: String = elsewhere, continues: String? = null, last: Long = 0) =
        BotSessionRun(
            runId = id,
            agentId = null,
            agentLabel = label,
            model = "gemma-4-12b",
            device = device,
            continues = continues,
            firstMillis = 0,
            lastMillis = last,
            open = false,
            claim = BotSessionClaim.Free,
        )

    private fun agent(
        id: String,
        run: String,
        name: String = "agent-$id",
        running: Boolean = false,
        tokens: Long = 0,
        window: Long = 0,
    ) = BotHarnessAgent(
        agent = id,
        name = name,
        model = "gemma-4-12b",
        run = run,
        running = running,
        tainted = false,
        contextTokens = tokens,
        contextWindow = window,
    )

    private fun row(id: String, last: Long?) = BotSessionRow(
        runId = id,
        label = "",
        here = false,
        lastMillis = last,
        agentId = null,
        current = false,
        contextPercent = null,
        contextTokens = 0,
        contextWindow = 0,
        action = BotSessionAction.SWITCH,
    )
}
