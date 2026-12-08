package com.bringyour.network.ui.bot

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The session's Work in T1: the run's work_update events as T1 reads them,
 * the plan cards they fold into, and the words of the bar and the cards.
 * The events are the shape the core's HarnessWorkUpdate gives the sdk's
 * listener; the agent and run are the UUIDs a Harness names.
 */
class BotRunWorkTest {

    private val settings = BotRunSettings.default()
    private val agent = "6f1d3c2a-8b4e-4f7a-9c1d-2e3f4a5b6c7d"
    private val run = "0a9b8c7d-6e5f-4a3b-8c2d-1e0f9a8b7c6d"
    private val otherRun = "1b2c3d4e-5f60-4718-8a9b-0c1d2e3f4a5b"
    private val pair = BotWorkPair(agent, run)

    private fun step(id: String, state: String, title: String = "Step $id") =
        """{"id":"$id","title":"$title","state":"$state"}"""

    private fun update(
        revision: Int,
        goalRevision: Int,
        vararg steps: String,
        goal: String = "Fix the flaky limiter test",
        inRun: String = run,
        truncated: Boolean = false,
    ) = """{"type":"work_update","agent":"$agent","run":"$inRun","revision":$revision,"progress_revision":1,""" +
        """"work":{"goal":"$goal","goal_revision":$goalRevision,"revision":$revision,"steps":[${steps.joinToString(",")}],""" +
        """"truncated":$truncated}}"""

    private fun cleared(revision: Int) = """{"type":"work_update","agent":"$agent","run":"$run","revision":$revision,"work":null}"""

    private fun fold(vararg lines: String, from: BotTerminal = BotTerminal()): BotTerminal =
        lines.fold(from) { terminal, line ->
            val event = BotEvents.decode(line)
            if (event == null) terminal else terminal.apply(event, settings)
        }

    private fun BotTerminal.cards() = entries.filterIsInstance<BotTerminalEntry.Plan>().map { it.card }

    @Test
    fun aWorkUpdateDecodesOnlyAsAWholeReport() {
        val event = BotEvents.decode(update(2, 1, step("s1", "done", "Repro‮duce"), goal = "Fix‮ it")) as BotEvent.WorkUpdate
        assertEquals(agent, event.agent)
        assertEquals(run, event.run)
        assertEquals(2uL, event.revision)
        // a model wrote the goal and the titles
        val work = event.work!!
        assertEquals("Fix it", work.goal)
        assertEquals("Reproduce", work.steps.single().title)
        assertEquals(BotEvent.WorkUpdate(agent, run, 3uL, null), BotEvents.decode(cleared(3)))
        // withheld from this view, without its plan, or not holding together: no event
        assertNull(BotEvents.decode("""{"type":"work_update","agent":"$agent","run":"$run","revision":2,"withheld":true,"work":null}"""))
        assertNull(BotEvents.decode("""{"type":"work_update","agent":"$agent","run":"$run","revision":2}"""))
        assertNull(BotEvents.decode("""{"type":"work_update","run":"$run","revision":1,"work":null}"""))
        assertNull(BotEvents.decode("""{"type":"work_update","agent":"$agent","revision":1,"work":null}"""))
        assertNull(BotEvents.decode("""{"type":"work_update","agent":"$agent","run":"$run","revision":0,"work":null}"""))
        assertNull(
            BotEvents.decode(
                """{"type":"work_update","agent":"$agent","run":"$run","revision":2,"work":{"goal":"Fix","goal_revision":1,"revision":3,"steps":[]}}""",
            ),
        )
        assertNull(BotEvents.decode(update(2, 0, step("s1", "todo"))))
        assertNull(BotEvents.decode(update(2, 3, step("s1", "todo"))))
        assertNull(BotEvents.decode(update(2, 1, step("s1", "todo"), step("s1", "done"))))
        assertNull(BotEvents.decode(update(2, 1, step("s1", "finished"))))
    }

    @Test
    fun aRunsFirstPlanIsANewGoalShownWhole() {
        val terminal = fold(update(1, 1, step("s1", "doing", "Reproduce"), step("s2", "todo", "Fix")))
        val card = terminal.cards().single()
        assertTrue(card.newGoal)
        assertEquals("Fix the flaky limiter test", card.goal)
        assertEquals(BotWorkChangeCounts(), card.counts)
        assertEquals(listOf("s1", "s2"), card.steps.map { it.id })
        assertEquals(BotWorkPlanRef(pair, 1uL, 1uL), card.target)
    }

    @Test
    fun eachNextReportShowsWhatItChanged() {
        val terminal = fold(
            update(1, 1, step("s1", "doing"), step("s2", "todo"), step("s3", "todo")),
            update(2, 1, step("s1", "done"), step("s2", "failed"), step("s4", "todo"), step("s3", "blocked")),
        )
        val card = terminal.cards().last()
        assertFalse(card.newGoal)
        assertEquals("Fix the flaky limiter test", card.goal)
        assertEquals(BotWorkChangeCounts(done = 1, added = 1, failed = 1, blocked = 1), card.counts)
        // a small plan shows whole
        assertEquals(listOf("s1", "s2", "s4", "s3"), card.steps.map { it.id })
        assertEquals(BotWorkPlanRef(pair, 1uL, 2uL), card.target)
        // a new goal in the same run shows whole again
        val goal = fold(update(3, 3, step("t1", "todo"), goal = "Open a PR"), from = terminal).cards().last()
        assertTrue(goal.newGoal)
        assertEquals("Open a PR", goal.goal)
        assertEquals(BotWorkPlanRef(pair, 3uL, 3uL), goal.target)
    }

    @Test
    fun aSampleAGapOrAClearMakesNoCard() {
        val first = fold(update(1, 1, step("s1", "doing")))
        // the same report again, as a progress sample, and an older one
        assertEquals(1, fold(update(1, 1, step("s1", "doing")), from = first).cards().size)
        // a report past a gap: what changed since the last one seen isn't known
        val gap = fold(update(3, 1, step("s1", "done")), from = first)
        assertEquals(1, gap.cards().size)
        assertEquals(1, fold(update(2, 1, step("s1", "done")), from = gap).cards().size)
        // and the one after it is a change again
        val after = fold(update(4, 1, step("s1", "done"), step("s2", "todo")), from = gap)
        assertEquals(BotWorkChangeCounts(added = 1), after.cards().last().counts)
        // a cleared plan makes none, and the plan after it is a new goal
        val clear = fold(cleared(5), from = after)
        assertEquals(2, clear.cards().size)
        assertTrue(fold(update(6, 6, step("t1", "todo")), from = clear).cards().last().newGoal)
        // nothing a card shows changed
        assertEquals(2, fold(update(5, 1, step("s1", "done"), step("s2", "todo")), from = after).cards().size)
    }

    @Test
    fun anotherRunStartsFromItsFirstReport() {
        val first = fold(update(1, 1, step("s1", "doing")), update(2, 1, step("s1", "done")))
        assertEquals(2, first.cards().size)
        // a later report of another run, the first seen of it
        assertEquals(2, fold(update(4, 1, step("s1", "todo"), inRun = otherRun), from = first).cards().size)
        val next = fold(update(1, 1, step("u1", "todo"), inRun = otherRun), from = first).cards().last()
        assertTrue(next.newGoal)
        assertEquals(BotWorkPlanRef(BotWorkPair(agent, otherRun), 1uL, 1uL), next.target)
    }

    @Test
    fun aLargePlansCardShowsTheRowsThatChangedAndAPlanPastACardsMostNone() {
        val steps = (1..13).map { step("s$it", "todo") }
        val first = fold(update(1, 1, *steps.toTypedArray()))
        assertEquals(13, first.cards().single().steps.size)
        val changed = steps.toMutableList().also { it[4] = step("s5", "done") }
        val next = fold(update(2, 1, *changed.toTypedArray()), from = first).cards().last()
        assertEquals(listOf("s5"), next.steps.map { it.id })
        assertEquals(BotWorkChangeCounts(done = 1), next.counts)
        val huge = (1..settings.workTiers.maximumPlanSteps + 1).map { step("s$it", "todo") }
        assertTrue(fold(update(1, 1, *huge.toTypedArray())).cards().isEmpty())
        // a plan the core cut short shows no card
        assertTrue(fold(update(1, 1, step("s1", "todo"), truncated = true)).cards().isEmpty())
    }

    @Test
    fun aMovedOrRemovedStepIsAChangeWithoutCounts() {
        val first = fold(update(1, 1, step("s1", "todo"), step("s2", "todo"), step("s3", "todo")))
        val moved = fold(update(2, 1, step("s2", "todo"), step("s1", "todo"), step("s3", "todo")), from = first).cards().last()
        assertEquals(BotWorkChangeCounts(), moved.counts)
        assertEquals(listOf<BotWorkPart>(BotWorkPart.Updated), botWorkChangeParts(moved.counts))
        val removed = fold(update(2, 1, step("s1", "todo"), step("s3", "todo")), from = first).cards().last()
        assertEquals(BotWorkChangeCounts(removed = 1), removed.counts)
        assertEquals(listOf<BotWorkPart>(BotWorkPart.Updated), botWorkChangeParts(removed.counts))
    }

    @Test
    fun aCardNeedsTheSdksIds() {
        val report = BotWorkReport("Fix", 1uL, 1uL, listOf(BotWorkStep("s1", "Step", BotWorkStepState.Todo)))
        assertNull(botWorkChangeCard(BotWorkPair("a1", "r1"), null, report, settings.workTiers))
        assertTrue(botWorkChangeCard(pair, null, report, settings.workTiers)!!.newGoal)
        assertNull(botWorkChangeCard(pair, report, null, settings.workTiers))
    }

    private fun bar(progress: BotWorkProgress, batch: BotWorkStep? = null) =
        botWorkProgressParts(BotWorkIndicatorText(progress, batch))

    @Test
    fun theBarsWordsSayHowFarAlongAndAboutHowLong() {
        val steps = BotWorkProgress(BotWorkKind.Steps, done = 2, failed = 1, skipped = 0, open = 3, total = 6, timeLeftSeconds = 59)
        assertEquals(listOf(BotWorkPart.Of(3, 6), BotWorkPart.Failed(1), BotWorkPart.MinutesLeft(1)), bar(steps))
        // the terminal renderer's buckets: minutes under an hour, else hours
        assertEquals(BotWorkPart.MinutesLeft(59), bar(steps.copy(timeLeftSeconds = 3599)).last())
        assertEquals(BotWorkPart.HoursLeft(1), bar(steps.copy(timeLeftSeconds = 3600)).last())
        assertEquals(BotWorkPart.HoursLeft(2), bar(steps.copy(timeLeftSeconds = 9000)).last())
        assertEquals(listOf(BotWorkPart.Of(2, 6)), bar(steps.copy(failed = 0, timeLeftSeconds = null)))
        // a tally that isn't whole says nothing
        assertEquals(listOf<BotWorkPart>(), bar(steps.copy(skipped = null)))
        // the step working through a batch
        val batch = BotWorkStep("s2", "Sort mail", BotWorkStepState.Doing, count = BotWorkBatch(34, 120))
        assertEquals(
            listOf(BotWorkPart.Of(2, 6), BotWorkPart.Batch("Sort mail", 34, 120)),
            bar(steps.copy(failed = 0, timeLeftSeconds = null), batch),
        )
        // how it ended
        assertEquals(listOf<BotWorkPart>(BotWorkPart.Done), bar(steps.copy(ended = BotWorkEnd.Done)))
        assertEquals(listOf(BotWorkPart.EndedAt(BotWorkEnd.Stopped, 3, 6)), bar(steps.copy(ended = BotWorkEnd.Stopped)))
        assertEquals(listOf<BotWorkPart>(), bar(steps.copy(ended = BotWorkEnd.Failed, total = null)))
        // a goal with no end, and no goal
        assertEquals(
            listOf(BotWorkPart.Open(4), BotWorkPart.DoneInDay(12)),
            bar(BotWorkProgress(BotWorkKind.OpenEnded, done = 30, failed = 0, skipped = 0, open = 4, total = 34, done24h = 12)),
        )
        assertEquals(
            listOf(BotWorkPart.NoGoal, BotWorkPart.AgentsRunning(2)),
            bar(BotWorkProgress(BotWorkKind.NoGoal, done = 0, failed = 0, skipped = 0, open = 2, total = 2)),
        )
        assertEquals(listOf<BotWorkPart>(BotWorkPart.NoGoal), bar(BotWorkProgress(BotWorkKind.NoGoal, open = 0)))
    }

    @Test
    fun theBusyDotsWordsSayWhatHappensAndWhenItLastDid() {
        val at = "2026-12-08T10:00:00Z"
        assertEquals(listOf<BotWorkPart>(BotWorkPart.Busy(BotWorkBusy.Waiting)), botWorkActivityParts(BotWorkActivity(BotWorkBusy.Blocked)))
        assertEquals(
            listOf(BotWorkPart.Busy(BotWorkBusy.Working), BotWorkPart.Activity("running go test")),
            botWorkActivityParts(BotWorkActivity(BotWorkBusy.Working, " running go‮ test ", lastActive = at)),
        )
        assertEquals(
            listOf(BotWorkPart.Busy(BotWorkBusy.Idle), BotWorkPart.ActiveAgo(Instant.parse(at))),
            botWorkActivityParts(BotWorkActivity(BotWorkBusy.Idle, lastActive = at)),
        )
        assertEquals(
            listOf(BotWorkPart.Busy(BotWorkBusy.Offline), BotWorkPart.SeenAgo(Instant.parse(at))),
            botWorkActivityParts(BotWorkActivity(BotWorkBusy.Offline, "", lastActive = at)),
        )
        assertEquals(
            listOf<BotWorkPart>(BotWorkPart.Busy(BotWorkBusy.Idle)),
            botWorkActivityParts(BotWorkActivity(BotWorkBusy.Idle, lastActive = "yesterday")),
        )
    }

    @Test
    fun aCardsAndAStepsWordsCountWhatChanged() {
        assertEquals(
            listOf(BotWorkPart.StepsDone(2), BotWorkPart.Added(1), BotWorkPart.Failed(1), BotWorkPart.Skipped(1), BotWorkPart.Blocked(1)),
            botWorkChangeParts(BotWorkChangeCounts(done = 2, added = 1, failed = 1, skipped = 1, blocked = 1, removed = 3)),
        )
        assertEquals(listOf<BotWorkPart>(BotWorkPart.Updated), botWorkChangeParts(BotWorkChangeCounts(done = 0)))
        assertEquals(
            listOf<BotWorkPart>(BotWorkPart.Of(34, 120)),
            botWorkStepParts(BotWorkStep("s1", "Sort mail", BotWorkStepState.Doing, count = BotWorkBatch(34, 120))),
        )
        assertEquals(
            listOf(BotWorkPart.Of(5, 10), BotWorkPart.Failed(1)),
            botWorkStepParts(
                BotWorkStep(
                    "s1", "Label mail", BotWorkStepState.Doing,
                    items = BotWorkItems(known = 10, total = 10, counts = BotWorkItemStates(done = 3, failed = 1, skipped = 1)),
                ),
            ),
        )
        assertEquals(listOf<BotWorkPart>(), botWorkStepParts(BotWorkStep("s1", "Fix", BotWorkStepState.Todo)))
    }
}
