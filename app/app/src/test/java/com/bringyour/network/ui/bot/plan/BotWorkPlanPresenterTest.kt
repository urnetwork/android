package com.bringyour.network.ui.bot.plan

import com.bringyour.network.ui.bot.BotWorkAcceptedChange
import com.bringyour.network.ui.bot.BotWorkActivity
import com.bringyour.network.ui.bot.BotWorkBusy
import com.bringyour.network.ui.bot.BotWorkChangeCounts
import com.bringyour.network.ui.bot.BotWorkEnd
import com.bringyour.network.ui.bot.BotWorkItemStates
import com.bringyour.network.ui.bot.BotWorkItems
import com.bringyour.network.ui.bot.BotWorkKind
import com.bringyour.network.ui.bot.BotWorkPair
import com.bringyour.network.ui.bot.BotWorkPlanRef
import com.bringyour.network.ui.bot.BotWorkProgress
import com.bringyour.network.ui.bot.BotWorkReport
import com.bringyour.network.ui.bot.BotWorkSnapshot
import com.bringyour.network.ui.bot.BotWorkStep
import com.bringyour.network.ui.bot.BotWorkStepState
import com.bringyour.network.ui.bot.BotWorkTierSettings
import com.bringyour.network.ui.bot.BotWorkUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotWorkPlanPresenterTest {
    private val pair = BotWorkPair(
        agent = "12345678-1234-1234-1234-123456789abc",
        run = "12345678-1234-1234-1234-123456789abd",
    )
    private val owner = BotWorkPlanOwner(pair)
    private val ref = BotWorkPlanRef(pair, goalRevision = 1uL, reportRevision = 4uL)
    private val request = BotWorkPlanRequest(owner, ref)
    private val steps = listOf(
        step(1, BotWorkStepState.Done), step(2, BotWorkStepState.Failed), step(3, BotWorkStepState.Blocked),
    )
    private val progress = BotWorkProgress(
        kind = BotWorkKind.Steps, done = 1, failed = 1, skipped = 0, open = 1, total = 3,
        fraction = 2.0 / 3, timeLeftSeconds = 180,
    )
    private val report = BotWorkReport("Review fixture tasks", 1uL, 4uL, steps)
    private val current = BotWorkSnapshot(pair.agent, pair.run, 4uL, 0uL, report, progress)

    @Test
    fun reportAndRetainedCardResolveOnlyTheirExactPairGoalAndReport() {
        assertEquals(current, ready(BotWorkUi.Current(current)).snapshot)

        val later = current.copy(revision = 5uL, work = report.copy(revision = 5uL))
        val differentGoal = current.copy(work = report.copy(goalRevision = 3uL))
        val differentAgent = current.copy(agent = pair.run)
        val differentRun = current.copy(run = pair.agent)
        for (snapshot in listOf(later, differentGoal, differentAgent, differentRun)) {
            assertEquals(BotWorkPlanUi.Unavailable, presentBotWorkPlan(request, owner, BotWorkUi.Current(snapshot)))
        }

        val retained = presentBotWorkPlan(request, owner, BotWorkUi.Current(current))
        assertEquals(current, (retained as BotWorkPlanUi.Ready).snapshot)
        val openingLatest = request.copy(reference = ref.copy(reportRevision = 5uL))
        assertEquals(later, (presentBotWorkPlan(openingLatest, owner, BotWorkUi.Current(later)) as BotWorkPlanUi.Ready).snapshot)
    }

    @Test
    fun aReplacementOwnerWithTheSamePairCannotReadTheHeldReport() {
        val retained = BotWorkUi.Closed(current, finalStateAvailable = false)
        for (currentOwner in listOf(null, BotWorkPlanOwner(pair))) {
            assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(request, currentOwner, retained))
        }
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(request, owner, BotWorkUi.Hidden))
        assertEquals(BotWorkPlanUi.Loading, presentBotWorkPlan(request, owner, BotWorkUi.Loading))
        assertEquals(BotWorkPlanUi.Unavailable, presentBotWorkPlan(request, owner, BotWorkUi.Failed))
    }

    @Test
    fun onlyTheCurrentAffirmativeNoGoalRetainsTheReportedZero() {
        val noGoal = BotWorkPlanRequest(owner, reference = null)
        val cleared = current.copy(
            work = null,
            progress = BotWorkProgress(BotWorkKind.NoGoal, open = 0),
        )
        val observation = BotWorkUi.Current(cleared)
        val view = presentBotWorkPlan(noGoal, owner, observation) as BotWorkPlanUi.Ready
        assertNull(view.snapshot.work)
        assertEquals(0L, view.snapshot.progress?.open)
        assertEquals(BotWorkPlanUi.Unavailable, presentBotWorkPlan(request, owner, observation))
        assertEquals(
            BotWorkPlanUi.Unavailable,
            presentBotWorkPlan(noGoal, owner, BotWorkUi.Current(cleared.copy(progress = null))),
        )
        assertEquals(
            BotWorkPlanUi.FinalStateUnavailable,
            presentBotWorkPlan(noGoal, owner, BotWorkUi.Closed(cleared, finalStateAvailable = false)),
        )
    }

    @Test
    fun anAbsentProgressFieldKeepsTheExactReportAndSteps() {
        val ready = ready(BotWorkUi.Current(current.copy(progress = null)))
        assertEquals(report, ready.snapshot.work)
        assertNull(ready.snapshot.progress)
        assertFalse(ready.finalStateUnavailable)
    }

    @Test
    fun uncertifiedClosureKeepsLastObservedNumbersAndClearsActivityEtaAndOutcome() {
        val ended = current.copy(
            progress = progress.copy(ended = BotWorkEnd.Stopped),
            activity = BotWorkActivity(BotWorkBusy.Working),
        )
        val observed = ready(BotWorkUi.Closed(ended, finalStateAvailable = false))
        assertTrue(observed.finalStateUnavailable)
        assertEquals(2L, observed.snapshot.progress?.finished)
        assertEquals(progress.fraction, observed.snapshot.progress?.fraction)
        assertNull(observed.snapshot.activity)
        assertNull(observed.snapshot.progress?.timeLeftSeconds)
        assertNull(observed.snapshot.progress?.ended)

        val certified = ready(BotWorkUi.Closed(ended, finalStateAvailable = true))
        assertFalse(certified.finalStateUnavailable)
        assertEquals(BotWorkEnd.Stopped, certified.snapshot.progress?.ended)
        assertEquals(
            BotWorkPlanUi.FinalStateUnavailable,
            presentBotWorkPlan(request, owner, BotWorkUi.Closed(last = null, finalStateAvailable = false)),
        )
    }

    @Test
    fun etaDoesNotRunDuringHumanWaitOrAnOpenEndedReport() {
        val wait = current.copy(activity = BotWorkActivity(BotWorkBusy.Waiting, needsYou = 2))
        assertNull(ready(BotWorkUi.Current(wait)).snapshot.progress?.timeLeftSeconds)
        assertEquals(2, ready(BotWorkUi.Current(wait)).snapshot.activity?.needsYou)
        val open = current.copy(progress = progress.copy(kind = BotWorkKind.OpenEnded, done24h = 31))
        assertNull(ready(BotWorkUi.Current(open)).snapshot.progress?.timeLeftSeconds)
        assertEquals(31L, ready(BotWorkUi.Current(open)).snapshot.progress?.done24h)
        assertEquals(180L, ready(BotWorkUi.Current(current)).snapshot.progress?.timeLeftSeconds)
    }

    @Test
    fun additionsAreDrawnOnlyFromAnAcceptedChangeForThisReport() {
        val accepted = BotWorkAcceptedChange(ref, ref, setOf(steps[0].id), BotWorkChangeCounts(added = 1))
        assertEquals(1, ready(BotWorkUi.Current(current), accepted).added)
        assertNull(ready(BotWorkUi.Current(current)).added)
        assertNull(ready(BotWorkUi.Current(current), accepted.copy(target = ref.copy(goalRevision = 2uL))).added)
        assertNull(ready(BotWorkUi.Current(current), accepted.copy(changedStepIds = setOf("unknown step"))).added)
    }

    @Test
    fun anIncompleteReportNeverFillsACompleteDetail() {
        for (changed in listOf(
            report.copy(truncated = true), report.copy(steps = listOf(steps[0], steps[0])),
            report.copy(steps = List(101) { step(it, BotWorkStepState.Todo) }),
        )) {
            assertEquals(
                BotWorkPlanUi.Unavailable,
                presentBotWorkPlan(request, owner, BotWorkUi.Current(current.copy(work = changed))),
            )
        }
    }

    @Test
    fun throughTwelveRowsStayWholeAndLargerCompactPlansPrioritizeThenGroup() {
        val tiers = BotWorkTierSettings()
        val mixed = listOf(
            step(1, BotWorkStepState.Done), step(2, BotWorkStepState.Todo), step(3, BotWorkStepState.Failed),
            step(4, BotWorkStepState.Blocked), step(5, BotWorkStepState.Skipped), step(6, BotWorkStepState.Todo),
            step(7, BotWorkStepState.Doing), step(8, BotWorkStepState.Todo), step(9, BotWorkStepState.Todo),
            step(10, BotWorkStepState.Done), step(11, BotWorkStepState.Todo), step(12, BotWorkStepState.Failed),
            step(13, BotWorkStepState.Done),
        )
        val small = mixed.take(12)
        assertEquals(BotWorkPlanSteps(small, emptyList()), compactBotWorkPlanSteps(small, tiers, todoLimit = 3))

        val compact = compactBotWorkPlanSteps(mixed, tiers, todoLimit = 3)
        assertEquals(listOf("7", "4", "2", "6", "8"), compact.first.map { it.id })
        assertEquals(
            listOf(
                BotWorkStepState.Todo to listOf("9", "11"),
                BotWorkStepState.Done to listOf("1", "10", "13"),
                BotWorkStepState.Failed to listOf("3", "12"),
                BotWorkStepState.Skipped to listOf("5"),
            ),
            compact.groups.map { it.state to it.steps.map { step -> step.id } },
        )
        assertEquals(mixed.toSet(), (compact.first + compact.groups.flatMap { it.steps }).toSet())
    }

    @Test
    fun stepItemNumbersRemainReportedWithoutCreatingItemRows() {
        val tally = BotWorkItems(total = 10_000, counts = BotWorkItemStates(done = 7, failed = 1))
        val items = report.copy(steps = listOf(steps[0].copy(state = BotWorkStepState.Doing, items = tally)) + steps.drop(1))
        val rows = ready(BotWorkUi.Current(current.copy(work = items, progress = null))).snapshot.work?.steps.orEmpty()
        assertEquals(3, rows.size)
        assertEquals(8L, rows[0].items?.counts?.finished)
        assertEquals(10_000L, rows[0].items?.total)
        assertNull(rows[1].items)
    }

    private fun ready(observation: BotWorkUi, change: BotWorkAcceptedChange? = null): BotWorkPlanUi.Ready =
        presentBotWorkPlan(request, owner, observation, change) as BotWorkPlanUi.Ready

    private fun step(number: Int, state: BotWorkStepState) = BotWorkStep(
        id = number.toString(),
        title = "Fixture step $number",
        state = state,
    )
}
