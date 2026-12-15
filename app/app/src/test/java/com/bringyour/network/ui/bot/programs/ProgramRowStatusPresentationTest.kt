package com.bringyour.network.ui.bot.programs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramRowStatusPresentationTest {
    @Test
    fun availabilityAndNoHistoryAreExplicitTransitionsWithoutRetainedFields() {
        val former = summary(ordinaryProgramStatus("Former fixture member goal"))
        assertEquals("Former fixture member goal", (former.progress as ProgramProgressPresentation.Finite).goal)
        assertEquals(ProgramRowStatusPresentation.Loading, presentProgramRowStatus(ProgramRowStatusInput.Loading))
        assertEquals(ProgramRowStatusPresentation.Unavailable, presentProgramRowStatus(ProgramRowStatusInput.Unavailable))

        val replacement = summary(ProgramRowStatusInput.Active(activity = ProgramRunActivity.Waiting))
        assertNull(replacement.progress)
        assertEquals(ProgramRunActivity.Waiting, replacement.activity)
        assertNull(replacement.needsYou)
        assertNull(replacement.additionalRuns)
        assertNull(replacement.outcome)
        assertEquals(ProgramRowStatusPresentation.NoRuns, presentProgramRowStatus(ProgramRowStatusInput.NoRuns))
    }

    @Test
    fun entryProgressAggregateWorkAndAttentionAreIndependentParts() {
        val selected = summary(ordinaryProgramStatus())
        val progress = selected.progress as ProgramProgressPresentation.Finite
        assertEquals(PROGRAM_FIXTURE_GOAL, progress.goal)
        assertEquals(12L, progress.finished)
        assertEquals(20L, progress.total)
        assertEquals(1L, progress.failed)
        assertEquals(.6, progress.fraction, 0.0)
        assertEquals(600L, progress.timeLeftSeconds)
        assertEquals(ProgramRunActivity.Working, selected.activity)
        assertEquals(2, selected.needsYou)
        assertEquals(1, selected.additionalRuns)
        assertEquals(2, summary(ordinaryProgramStatus().copy(runsRunning = 3)).additionalRuns)
    }

    @Test
    fun countedBatchesRemainAggregatesAndPlanGrowthMayMoveTheBarBack() {
        val batch = ProgramRunProgress.Finite(
            goal = "Synthetic counted batch",
            counts = ProgramProgressCounts(done = 340, failed = 0, skipped = 0, open = 160, total = 500),
            fraction = .68,
            units = ProgramProgressUnits.Count("files"),
        )
        val shown = finite(batch)
        assertEquals(340L, shown.finished)
        assertEquals(500L, shown.total)
        assertEquals("files", shown.unit)
        assertNull(shown.ordered)
        val unnamedBatch = finite(batch.copy(units = ProgramProgressUnits.Count()))
        assertNull(unnamedBatch.unit)
        assertTrue(!unnamedBatch.countsSteps)

        val before = ordinaryProgramProgress().copy(fraction = .625)
        val after = before.copy(
            counts = before.counts.copy(open = 13, total = 25),
            fraction = .5,
        )
        assertEquals(finite(before).finished, finite(after).finished)
        assertTrue(finite(after).fraction < finite(before).fraction)
    }

    @Test
    fun segmentTierUsesOnlyReconciledOrderedStepEvidence() {
        val first = listOf(
            ProgramStepProgress(ProgramStepState.Done),
            ProgramStepProgress(ProgramStepState.Failed),
            ProgramStepProgress(ProgramStepState.Unknown),
            ProgramStepProgress(ProgramStepState.Doing, fraction = .5),
        )
        val twelve = ProgramRunProgress.Finite(
            goal = "Synthetic step plan",
            counts = ProgramProgressCounts(done = 1, failed = 1, skipped = 0, open = 10, total = 12),
            fraction = 2.5 / 12,
            units = ProgramProgressUnits.Steps(first + List(8) { ProgramStepProgress(ProgramStepState.Todo) }),
        )
        val ordered = requireNotNull(finite(twelve).ordered)
        assertEquals(12, ordered.size)
        assertEquals(ProgramStepState.Unknown, ordered[2].state)
        assertEquals(.5, ordered[3].fill, 0.0)
        assertNull(finite(twelve.copy(units = ProgramProgressUnits.Steps())).ordered)
        assertNull(finite(twelve.copy(fraction = .25)).ordered)
        val thirteen = twelve.copy(
            counts = twelve.counts.copy(open = 11, total = 13),
            fraction = 2.5 / 13,
            units = ProgramProgressUnits.Steps(ordered + ProgramStepProgress(ProgramStepState.Blocked)),
        )
        assertNull(finite(thirteen).ordered)
    }

    @Test
    fun orderedTodoAndBlockedStepsCanKeepTheirVerifiedBatchFill() {
        for (state in listOf(ProgramStepState.Todo, ProgramStepState.Blocked)) {
            val second = ProgramStepProgress(state, fraction = 0.5)
            val progress = ProgramRunProgress.Finite(
                goal = "Synthetic two-step plan",
                counts = ProgramProgressCounts(done = 1, failed = 0, skipped = 0, open = 1, total = 2),
                fraction = 0.75,
                units = ProgramProgressUnits.Steps(listOf(ProgramStepProgress(ProgramStepState.Done), second)),
            )
            val shown = finite(progress)
            val ordered = requireNotNull(shown.ordered)
            assertEquals(0.75, shown.fraction, 0.0)
            assertEquals(second, ordered.last())
            assertEquals(0.5, ordered.last().fill, 0.0)
        }
    }

    @Test
    fun openEndedAndConfirmedNoGoalKeepTheirOptionalCountsSeparate() {
        val open = ProgramRunProgress.OpenEnded("Synthetic open goal", open = 5, doneIn24Hours = 31)
        val waiting = summary(ProgramRowStatusInput.Active(open, activity = ProgramRunActivity.Waiting))
        assertEquals(ProgramProgressPresentation.OpenEnded("Synthetic open goal", 5, 31), waiting.progress)
        val noRecentCount = summary(ProgramRowStatusInput.Active(open.copy(doneIn24Hours = null)))
        assertEquals(ProgramProgressPresentation.OpenEnded("Synthetic open goal", 5, null), noRecentCount.progress)

        val idle = summary(
            ProgramRowStatusInput.Active(
                entryProgress = ProgramRunProgress.NoGoal(agentsRunning = 2),
                activity = ProgramRunActivity.Idle(),
                runsRunning = 3,
            ),
        )
        assertEquals(ProgramProgressPresentation.NoGoal(2), idle.progress)
        assertEquals(ProgramProgressPresentation.NoGoal(null), summary(
            ProgramRowStatusInput.Active(ProgramRunProgress.NoGoal(), runsRunning = 3),
        ).progress)
        assertEquals(ProgramProgressPresentation.NoGoal(0), summary(
            ProgramRowStatusInput.Active(ProgramRunProgress.NoGoal(0)),
        ).progress)
    }

    @Test
    fun activityIsReportedAndWaitingForThisRunSuppressesOnlyItsEta() {
        val offline = summary(ProgramRowStatusInput.Active(activity = ProgramRunActivity.Offline(1200)))
        assertEquals(ProgramRunActivity.Offline(1200), offline.activity)
        assertNull(offline.progress)
        assertNull(summary(ProgramRowStatusInput.Active()).activity)
        assertEquals(ProgramRunActivity.Idle(), summary(
            ProgramRowStatusInput.Active(activity = ProgramRunActivity.Idle(-1)),
        ).activity)

        val waiting = summary(ordinaryProgramStatus().copy(waitingForPerson = true))
        val progress = waiting.progress as ProgramProgressPresentation.Finite
        assertNull(progress.timeLeftSeconds)
        assertEquals(PROGRAM_FIXTURE_GOAL, progress.goal)
        assertEquals(ProgramRunActivity.Working, waiting.activity)
        assertEquals(2, waiting.needsYou)
    }

    @Test
    fun terminalReasonsFreezeTheBarAndNeverSuggestCurrentActivity() {
        for (outcome in ProgramRunOutcome.entries) {
            val finished = summary(ProgramRowStatusInput.BetweenRuns(outcome, ordinaryProgramProgress()))
            assertEquals(outcome, finished.outcome)
            val progress = finished.progress as ProgramProgressPresentation.Finite
            assertEquals(.6, progress.fraction, 0.0)
            assertEquals(12L, progress.finished)
            assertNull(progress.timeLeftSeconds)
            assertNull(finished.activity)
            assertNull(finished.needsYou)
        }
        val ended = summary(ProgramRowStatusInput.BetweenRuns(
            ProgramRunOutcome.Ended,
            ProgramRunProgress.OpenEnded("Synthetic previous goal", 5, 31),
        ))
        assertTrue(ended.progress is ProgramProgressPresentation.OpenEnded)
        assertEquals(ProgramRunOutcome.Ended, ended.outcome)
        assertNull(summary(ProgramRowStatusInput.BetweenRuns(ProgramRunOutcome.Stopped)).progress)
        assertNull(summary(ProgramRowStatusInput.Active(activity = ProgramRunActivity.Offline())).outcome)
    }

    @Test
    fun contradictoryProgressDoesNotConvertUnavailabilityIntoNoGoalOrZero() {
        val base = ordinaryProgramProgress()
        val invalid = listOf(
            base.copy(fraction = Double.NaN),
            base.copy(fraction = Double.POSITIVE_INFINITY),
            base.copy(fraction = .5),
            base.copy(counts = base.counts.copy(open = 7)),
            base.copy(counts = ProgramProgressCounts(Long.MAX_VALUE, 1, 0, 0, Long.MAX_VALUE)),
            base.copy(goal = " "),
        )
        for (report in invalid) {
            val projected = summary(ordinaryProgramStatus().copy(entryProgress = report))
            assertNull(projected.progress)
            assertNull(projected.outcome)
            assertEquals(ProgramRunActivity.Working, projected.activity)
            assertEquals(2, projected.needsYou)
        }
    }

    private fun summary(input: ProgramRowStatusInput) =
        presentProgramRowStatus(input) as ProgramRowStatusPresentation.Summary

    private fun finite(input: ProgramRunProgress.Finite) =
        summary(ProgramRowStatusInput.Active(entryProgress = input)).progress as ProgramProgressPresentation.Finite
}
