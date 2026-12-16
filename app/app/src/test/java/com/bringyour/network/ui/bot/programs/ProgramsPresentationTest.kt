package com.bringyour.network.ui.bot.programs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A row's status from its program's v1 status object (programRowStatusInput):
 * every field is taken only where the object states it, another version or a
 * run left out is unavailable, and nothing absent turns into a zero, Idle,
 * Offline, No goal or an outcome. The ids are made up.
 */
class ProgramsPresentationTest {
    private val program = "00000000-0000-4000-8000-000000000101"
    private val run = "00000000-0000-4000-8000-000000000401"
    private val now = 1_800_000_000_000L

    private fun steps(
        done: Long? = 10,
        failed: Long? = 1,
        skipped: Long? = 1,
        open: Long? = 8,
        total: Long? = 20,
        fraction: Double? = 0.6,
        ended: String? = null,
        goal: String? = "Answer this week's support mail",
        timeLeft: Long? = 600,
    ) = ProgramStatusProgressReport(
        kind = "steps", goal = goal, done = done, failed = failed, skipped = skipped, open = open, total = total,
        fraction = fraction, unit = null, done24h = null, timeLeftSeconds = timeLeft, ended = ended,
    )

    private fun report(
        version: Int? = PROGRAM_STATUS_VERSION,
        run: String? = this.run,
        runStated: Boolean = true,
        runsRunning: Int? = 2,
        busy: String? = "working",
        lastActive: Long? = now,
        needsYou: Int? = 2,
        progress: ProgramStatusProgressReport? = steps(),
    ) = ProgramStatusRead.Known(
        ProgramStatusReport(
            programId = program, version = version, run = run, runStated = runStated, runsRunning = runsRunning,
            busy = busy, lastActiveMillis = lastActive, needsYou = needsYou, progress = progress,
        ),
    )

    @Test
    fun aReadNotYetAnsweredIsLoadingAndOneWithoutTheObjectIsUnavailable() {
        assertEquals(ProgramRowStatusInput.Loading, programRowStatusInput(null, now))
        assertEquals(ProgramRowStatusInput.Unavailable, programRowStatusInput(ProgramStatusRead.Unavailable, now))
    }

    @Test
    fun anotherVersionOrARunLeftOutIsUnavailable() {
        assertEquals(ProgramRowStatusInput.Unavailable, programRowStatusInput(report(version = 2), now))
        assertEquals(ProgramRowStatusInput.Unavailable, programRowStatusInput(report(version = null), now))
        assertEquals(ProgramRowStatusInput.Unavailable, programRowStatusInput(report(run = null, runStated = false), now))
    }

    @Test
    fun aRunStatedAsNoneIsNoRunsYet() {
        assertEquals(ProgramRowStatusInput.NoRuns, programRowStatusInput(report(run = null, needsYou = 0), now))
    }

    @Test
    fun anActiveRunCarriesItsProgressActivityNeedsYouAndRuns() {
        val input = programRowStatusInput(report(), now) as ProgramRowStatusInput.Active
        val progress = input.entryProgress as ProgramRunProgress.Finite
        assertEquals("Answer this week's support mail", progress.goal)
        assertEquals(ProgramProgressCounts(done = 10, failed = 1, skipped = 1, open = 8, total = 20), progress.counts)
        assertEquals(0.6, progress.fraction, 0.0)
        assertEquals(ProgramProgressUnits.Steps(), progress.units)
        assertEquals(600L, progress.timeLeftSeconds)
        assertEquals(ProgramRunActivity.Working, input.activity)
        assertEquals(2, input.needsYou)
        assertEquals(2, input.runsRunning)
        // the row's own presenter reads it as the design's example
        val shown = presentProgramRowStatus(input) as ProgramRowStatusPresentation.Summary
        val finite = shown.progress as ProgramProgressPresentation.Finite
        assertEquals(12L, finite.finished)
        assertEquals(1, shown.additionalRuns)
    }

    @Test
    fun aCountTakesItsUnit() {
        val count = ProgramStatusProgressReport(
            kind = "count", goal = "Sort the mail", done = 340, failed = 0, skipped = 0, open = 160, total = 500,
            fraction = 0.68, unit = "messages", done24h = null, timeLeftSeconds = null, ended = null,
        )
        val input = programRowStatusInput(report(progress = count), now) as ProgramRowStatusInput.Active
        val progress = input.entryProgress as ProgramRunProgress.Finite
        assertEquals(ProgramProgressUnits.Count("messages"), progress.units)
    }

    @Test
    fun aFieldTheKindNeedsLeftOutDropsOnlyTheProgress() {
        for (progress in listOf(steps(done = null), steps(total = null), steps(fraction = null), steps(goal = null))) {
            val input = programRowStatusInput(report(progress = progress), now) as ProgramRowStatusInput.Active
            assertNull(input.entryProgress)
            assertEquals(ProgramRunActivity.Working, input.activity)
        }
        val unknown = steps().copy(kind = "percent")
        assertNull((programRowStatusInput(report(progress = unknown), now) as ProgramRowStatusInput.Active).entryProgress)
        // a goal beside kind none contradicts it
        val none = ProgramStatusProgressReport(
            kind = "none", goal = "A goal", done = 0, failed = 0, skipped = 0, open = 2, total = 0, fraction = null,
            unit = null, done24h = null, timeLeftSeconds = null, ended = null,
        )
        assertNull((programRowStatusInput(report(progress = none), now) as ProgramRowStatusInput.Active).entryProgress)
    }

    @Test
    fun indefiniteProgressKeepsOnlyWhatIsStated() {
        val openEnded = ProgramStatusProgressReport(
            kind = "open_ended", goal = "Answer support mail as it comes in", done = 31, failed = 0, skipped = 0, open = 5,
            total = 36, fraction = null, unit = null, done24h = 31, timeLeftSeconds = null, ended = null,
        )
        val input = programRowStatusInput(report(progress = openEnded, busy = "waiting"), now) as ProgramRowStatusInput.Active
        assertEquals(ProgramRunProgress.OpenEnded("Answer support mail as it comes in", open = 5, doneIn24Hours = 31), input.entryProgress)
        assertEquals(ProgramRunActivity.Waiting, input.activity)
        val noGoal = ProgramStatusProgressReport(
            kind = "none", goal = null, done = 0, failed = 0, skipped = 0, open = 2, total = 0, fraction = null,
            unit = null, done24h = null, timeLeftSeconds = null, ended = null,
        )
        val none = programRowStatusInput(report(progress = noGoal), now) as ProgramRowStatusInput.Active
        assertEquals(ProgramRunProgress.NoGoal(agentsRunning = 2), none.entryProgress)
        val unstated = programRowStatusInput(report(progress = noGoal.copy(open = null)), now) as ProgramRowStatusInput.Active
        assertEquals(ProgramRunProgress.NoGoal(agentsRunning = null), unstated.entryProgress)
    }

    @Test
    fun activityIsOnlyWhatTheObjectSays() {
        val idle = programRowStatusInput(report(busy = "idle", lastActive = now - 300_000), now) as ProgramRowStatusInput.Active
        assertEquals(ProgramRunActivity.Idle(activeSecondsAgo = 300), idle.activity)
        val offline = programRowStatusInput(report(busy = "offline", lastActive = null), now) as ProgramRowStatusInput.Active
        assertEquals(ProgramRunActivity.Offline(seenSecondsAgo = null), offline.activity)
        // a time ahead of this device's clock says no "ago"
        val ahead = programRowStatusInput(report(busy = "idle", lastActive = now + 60_000), now) as ProgramRowStatusInput.Active
        assertEquals(ProgramRunActivity.Idle(activeSecondsAgo = null), ahead.activity)
        for (busy in listOf(null, "blocked", "busy")) {
            assertNull((programRowStatusInput(report(busy = busy), now) as ProgramRowStatusInput.Active).activity)
        }
        val unstated = programRowStatusInput(report(needsYou = null, runsRunning = null), now) as ProgramRowStatusInput.Active
        assertNull(unstated.needsYou)
        assertNull(unstated.runsRunning)
    }

    @Test
    fun anEndedRunIsBetweenRunsOnlyWhereNoneRuns() {
        for ((word, outcome) in listOf(
            "done" to ProgramRunOutcome.Done,
            "stopped" to ProgramRunOutcome.Stopped,
            "failed" to ProgramRunOutcome.Failed,
            "ended" to ProgramRunOutcome.Ended,
        )) {
            val input = programRowStatusInput(report(runsRunning = 0, progress = steps(ended = word, timeLeft = null)), now)
            input as ProgramRowStatusInput.BetweenRuns
            assertEquals(outcome, input.outcome)
            assertEquals(20L, (input.previousProgress as ProgramRunProgress.Finite).counts.total)
        }
        // the entry's plan ended while the run's other agents work on: the run goes on, with no outcome
        val going = programRowStatusInput(report(runsRunning = 1, progress = steps(ended = "ended", timeLeft = null)), now)
        going as ProgramRowStatusInput.Active
        assertEquals(ProgramRunActivity.Working, going.activity)
        // an outcome this app doesn't know, or one with no count of runs running, is no outcome at all
        assertEquals(
            ProgramRowStatusInput.Unavailable,
            programRowStatusInput(report(runsRunning = 0, progress = steps(ended = "cancelled")), now),
        )
        assertEquals(
            ProgramRowStatusInput.Unavailable,
            programRowStatusInput(report(runsRunning = null, progress = steps(ended = "stopped")), now),
        )
    }
}
