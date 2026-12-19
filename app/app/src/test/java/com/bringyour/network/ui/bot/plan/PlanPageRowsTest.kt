package com.bringyour.network.ui.bot.plan

import com.bringyour.network.ui.bot.BotWorkGraph
import com.bringyour.network.ui.bot.BotEvents
import com.bringyour.network.ui.bot.BotLineKind
import com.bringyour.network.ui.bot.BotRunSettings
import com.bringyour.network.ui.bot.BotTerminal
import com.bringyour.network.ui.bot.BotTerminalEntry
import com.bringyour.network.ui.bot.BotWorkItemStates
import com.bringyour.network.ui.bot.BotWorkItems
import com.bringyour.network.ui.bot.BotWorkPair
import com.bringyour.network.ui.bot.BotWorkReport
import com.bringyour.network.ui.bot.BotWorkStep
import com.bringyour.network.ui.bot.BotWorkStepState.Blocked
import com.bringyour.network.ui.bot.BotWorkStepState.Doing
import com.bringyour.network.ui.bot.BotWorkStepState.Done
import com.bringyour.network.ui.bot.BotWorkStepState.Failed
import com.bringyour.network.ui.bot.BotWorkTierSettings
import com.bringyour.network.ui.bot.botWorkChangeCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanPageRowsTest {
    private val pair = BotWorkPair(
        "00000000-0000-4000-8000-000000000011",
        "00000000-0000-4000-8000-000000000012",
    )

    @Test
    fun cutEventsKeepTheirReasonAndWithheldUpdatesStayEmpty() {
        val cut = """"type":"plan_cut","agent":"${pair.agent}","cut":{"step":"index","why":"40 min behind"}"""
        assertNull(BotEvents.decode("""{$cut,"withheld":true}"""))
        val received = requireNotNull(BotEvents.decode("""{$cut}"""))
        val terminal = BotTerminal().apply(received, BotRunSettings.default())
        val line = terminal.entries.single() as BotTerminalEntry.Line
        assertEquals(BotLineKind.PLAN_CUT, line.kind)
        assertEquals("index", line.text)
        assertEquals("40 min behind", line.detail)
    }

    @Test
    fun independentChainsRemainActiveWhenOneStepFails() {
        val graph = BotWorkGraph(listOf("build", "test"), mapOf("test" to "build"))
        val steps = listOf(
            BotWorkStep("build", "Build", Failed),
            BotWorkStep("test", "Test", Blocked, after = listOf("build")),
            BotWorkStep("read", "Read", Doing),
            BotWorkStep("paint", "Paint", Doing),
        )
        val report = BotWorkReport("Check the package", 1uL, 1uL, steps, graph = graph)
        val byStep = report.links()
        assertEquals(PlanLinks(listOf(1), true, "Build"), byStep["test"])
        assertFalse(requireNotNull(byStep["read"]).critical)
        assertNull(requireNotNull(byStep["paint"]).blockedBy)
        assertEquals(2, botWorkChangeCard(pair, null, report, BotWorkTierSettings())?.runningTogether)
        val large = report.copy(steps = steps + List(16) { BotWorkStep("ok$it", "Done", Done) })
        val narrowed = compactBotWorkPlanSteps(large.steps, BotWorkTierSettings(), 3)
        assertEquals(listOf("read", "paint", "test"), narrowed.first.map { it.id })
    }

    @Test
    fun compressedCellsAccountForEveryOneOfTenThousandRows() {
        val rows = List(10000) { index ->
            PlanItem("$index", "Item $index", if (index == 4555) Failed else if (index == 9999) Blocked else Done)
        }
        val cells = planCells(rows, 7)
        assertEquals(7, cells.size)
        assertEquals(rows.indices.toList(), cells.flatMap { it.range })
        assertEquals(Failed, cells.single { 4555 in it.range }.state)
        assertEquals(Blocked, cells.last().state)
        val small = planCells(rows.take(3), 17)
        assertEquals(listOf(0..0, 1..1, 2..2), small.map { it.range })
    }

    @Test
    fun noCursorReuseAfterFilterSearchRevisionOrPageMismatch() {
        val step = BotWorkStep("batch", "Batch", Doing, items = BotWorkItems(2, 2, BotWorkItemStates(done = 1, failed = 1)))
        val summary = """"summary":{"known":2,"total":2,"counts":{"done":1,"failed":1}}"""
        val first = """{"id":"a","name":"First","state":"failed","note":"check"}"""
        val last = """{"id":"b","name":"Second","state":"done"}"""
        val filter = PlanFilter(null, "")
        val partial = requireNotNull(PlanList(filter).append(step, """{$summary,"items":[$first],"cursor":"one"}"""))
        assertFalse(partial.complete)
        assertEquals("""{"step":"batch","cursor":"one"}""", filter.query(step.id, partial.next))
        assertNull(partial.append(step, """{$summary,"items":[$first]}"""))
        assertNull(partial.append(step, """{$summary,"items":[$last],"cursor":"one"}"""))
        assertNull(partial.append(step.copy(items = null), """{$summary,"items":[$last]}"""))
        val complete = requireNotNull(partial.append(step, """{$summary,"items":[$last]}"""))
        assertTrue(complete.complete)
        assertEquals(listOf("First", "Second"), complete.rows.map { it.name })
        val other = PlanFilter(Failed, "check")
        assertEquals("""{"step":"batch","state":"failed","search":"check"}""", other.query(step.id, null))
        assertNull(PlanList(other).append(step, """{$summary,"items":[$last]}"""))
    }

    @Test
    fun earlierGoalsAreOrderedSnapshotsAndCannotMoveForward() {
        val first = """{"goal":"Older","goal_revision":3,"closed_at":"2026-11-30T12:00:00Z","counts":{"blocked":1}}"""
        val page = """{"goals":[$first],"next_before":3}"""
        assertNull(EarlierGoals().append(page.replace("before\":3", "before\":4")))
        val goals = requireNotNull(EarlierGoals().append(page))
        assertEquals("3", goals.next)
        assertEquals(1L, goals.goals.single().counts.blocked)
        assertNull(goals.append(page))
        val older = requireNotNull(goals.append("""{"goals":[]}"""))
        assertNull(older.next)
        assertNull(older.append(page))
    }
}
