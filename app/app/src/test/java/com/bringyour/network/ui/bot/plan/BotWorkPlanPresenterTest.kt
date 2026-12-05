package com.bringyour.network.ui.bot.plan

import com.bringyour.network.ui.bot.BotWorkActivity
import com.bringyour.network.ui.bot.BotWorkBusy
import com.bringyour.network.ui.bot.BotWorkEnd
import com.bringyour.network.ui.bot.BotWorkItemStates
import com.bringyour.network.ui.bot.BotWorkItems
import com.bringyour.network.ui.bot.BotWorkKind
import com.bringyour.network.ui.bot.BotWorkMessage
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
        val held = checkNotNull(owner.live.value)
        val later = current.copy(revision = 5uL, work = report.copy(revision = 5uL))
        val differentGoal = current.copy(work = report.copy(goalRevision = 3uL))
        val differentAgent = current.copy(agent = pair.run)
        val differentRun = current.copy(run = pair.agent)
        for (snapshot in listOf(later, differentGoal, differentAgent, differentRun)) {
            assertEquals(BotWorkPlanUi.Unavailable, publish(BotWorkUi.Current(snapshot)))
        }
        val openingLatest = request.copy(reference = ref.copy(reportRevision = 5uL))
        assertEquals(later, (publish(BotWorkUi.Current(later), openingLatest) as BotWorkPlanUi.Ready).snapshot)
        val retained = presentBotWorkPlan(request, owner, retained = held) as BotWorkPlanUi.Ready
        assertEquals(current, retained.snapshot)
    }

    @Test
    fun replacementOwnerCannotPresentOrPublishTheOriginalObservationEvenWithIdenticalIds() {
        val held = BotWorkPlanObservation.capture(owner, BotWorkUi.Closed(current, finalStateAvailable = false))
        val newOwner = BotWorkPlanOwner(pair)
        val newRequest = request.copy(owner = newOwner)
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(request, null, retained = held))
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(request, newOwner, retained = held))
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(newRequest, newOwner, retained = held))
        newOwner.publish(held)
        assertNull(newOwner.live.value)

        val newReport = current.copy(work = report.copy(goal = "The second owner's own report"))
        newOwner.publish(BotWorkPlanObservation.capture(newOwner, BotWorkUi.Current(newReport)))
        assertEquals(
            newReport,
            (presentBotWorkPlan(newRequest, newOwner) as BotWorkPlanUi.Ready).snapshot,
        )
    }

    @Test
    fun withdrawnOwnerRetiresHeldDataAndIgnoresLaterPublications() {
        val held = BotWorkPlanObservation.capture(owner, BotWorkUi.Current(current))
        assertEquals(BotWorkPlanUi.Unavailable, presentBotWorkPlan(request, owner))
        assertEquals(BotWorkPlanUi.Loading, publish(BotWorkUi.Loading))
        assertEquals(BotWorkPlanUi.Unavailable, publish(BotWorkUi.Failed))
        assertEquals(BotWorkPlanUi.Retired, publish(BotWorkUi.Hidden))
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(request, owner, retained = held))
        owner.publish(held)
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(request, owner))
    }

    @Test
    fun onlyTheCurrentAffirmativeNoGoalRetainsTheReportedZero() {
        val noGoal = BotWorkPlanRequest(owner, reference = null)
        val cleared = current.copy(work = null, progress = BotWorkProgress(BotWorkKind.NoGoal, open = 0))
        val observation = BotWorkUi.Current(cleared)
        val view = publish(observation, noGoal) as BotWorkPlanUi.Ready
        assertNull(view.snapshot.work)
        assertEquals(0L, view.snapshot.progress?.open)
        assertEquals(BotWorkPlanUi.Unavailable, presentBotWorkPlan(request, owner))
        assertEquals(BotWorkPlanUi.Unavailable, publish(BotWorkUi.Current(cleared.copy(progress = null)), noGoal))
        assertEquals(BotWorkPlanUi.FinalStateUnavailable, publish(BotWorkUi.Closed(cleared, false), noGoal))
    }

    @Test
    fun retainedNoGoalCannotRepresentTheLiveSelectionOrCrossToAnotherOwner() {
        val noGoal = BotWorkPlanRequest(owner, reference = null)
        val cleared = current.copy(work = null, progress = BotWorkProgress(BotWorkKind.NoGoal, open = 0))
        val oldEmpty = BotWorkPlanObservation.capture(owner, BotWorkUi.Current(cleared.copy(revision = 3uL)))
        owner.publish(oldEmpty)
        assertTrue(presentBotWorkPlan(noGoal, owner) is BotWorkPlanUi.Ready)

        owner.publish(BotWorkPlanObservation.capture(owner, BotWorkUi.Current(current)))
        assertEquals(BotWorkPlanUi.Unavailable, presentBotWorkPlan(noGoal, owner, retained = oldEmpty))

        val newOwner = BotWorkPlanOwner(pair)
        val newRequest = BotWorkPlanRequest(newOwner, reference = null)
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(newRequest, newOwner, retained = oldEmpty))
        val actual = cleared.copy(progress = BotWorkProgress(BotWorkKind.NoGoal, open = 1))
        newOwner.publish(BotWorkPlanObservation.capture(newOwner, BotWorkUi.Current(actual)))
        assertEquals(1L, (presentBotWorkPlan(newRequest, newOwner) as BotWorkPlanUi.Ready).snapshot.progress?.open)
    }

    @Test
    fun anAbsentProgressFieldKeepsTheExactReportAndSteps() {
        val ready = ready(BotWorkUi.Current(current.copy(progress = null)))
        assertEquals(report, ready.snapshot.work)
        assertNull(ready.snapshot.progress)
        assertFalse(ready.finalStateUnavailable)
    }

    @Test
    fun uncertifiedClosureKeepsTheObservedNumbersAndOutcomeAndClearsLiveSignals() {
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
        assertEquals(BotWorkEnd.Stopped, observed.snapshot.progress?.ended)

        val certified = ready(BotWorkUi.Closed(ended, finalStateAvailable = true))
        assertFalse(certified.finalStateUnavailable)
        assertEquals(BotWorkEnd.Stopped, certified.snapshot.progress?.ended)
        assertEquals(
            BotWorkPlanUi.FinalStateUnavailable,
            publish(BotWorkUi.Closed(last = null, finalStateAvailable = false)),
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
    fun nativeNetGrowthRemainsAvailableOnReopenAndAfterClosure() {
        val original = BotWorkPlanObservation.read(owner, wire(stepCount = 28, reportAdded = "8", progressAdded = "8"))
        owner.publish(original)
        val live = presentBotWorkPlan(request, owner) as BotWorkPlanUi.Ready
        assertEquals(28L, live.snapshot.progress?.total)
        assertEquals(8, live.added)

        val later = current.copy(revision = 5uL, work = report.copy(revision = 5uL))
        owner.publish(BotWorkPlanObservation.capture(owner, BotWorkUi.Current(later)))
        val held = presentBotWorkPlan(request, owner, retained = original) as BotWorkPlanUi.Ready
        assertEquals(8, held.added)
        val closed = original.afterClose(BotWorkMessage.Closed(pair, finalStateAvailable = false))
        val ended = presentBotWorkPlan(request, owner, retained = closed) as BotWorkPlanUi.Ready
        assertTrue(ended.finalStateUnavailable)
        assertEquals(8, ended.added)
    }

    @Test
    fun nativeGrowthSupportsOmittedFieldsButDoesNotGuessOrAcceptDisagreement() {
        for (raw in listOf(
            wire(stepCount = 28, reportAdded = "8"),
            wire(stepCount = 28, progressAdded = "8"),
            wire(stepCount = 28, nestedAdded = "8"),
        )) {
            owner.publish(BotWorkPlanObservation.read(owner, raw))
            assertEquals(8, (presentBotWorkPlan(request, owner) as BotWorkPlanUi.Ready).added)
        }
        owner.publish(BotWorkPlanObservation.read(owner, wire(stepCount = 20, revision = 3uL)))
        for (raw in listOf(
            wire(stepCount = 28),
            wire(stepCount = 28, progressAdded = "0", firstId = 2),
            wire(stepCount = 28, reportAdded = "8", progressAdded = "7"),
            wire(stepCount = 28, reportAdded = "\"8\"", progressAdded = "8"),
            wire(stepCount = 28, reportAdded = "-1"),
            wire(stepCount = 28, reportAdded = "29"),
        )) {
            owner.publish(BotWorkPlanObservation.read(owner, raw))
            assertNull((presentBotWorkPlan(request, owner) as BotWorkPlanUi.Ready).added)
        }
    }

    @Test
    fun anIncompleteReportNeverFillsACompleteDetail() {
        for (changed in listOf(
            report.copy(truncated = true), report.copy(steps = listOf(steps[0], steps[0])),
            report.copy(steps = List(101) { step(it, BotWorkStepState.Todo) }),
        )) {
            assertEquals(
                BotWorkPlanUi.Unavailable,
                publish(BotWorkUi.Current(current.copy(work = changed))),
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

    private fun ready(observation: BotWorkUi): BotWorkPlanUi.Ready = publish(observation) as BotWorkPlanUi.Ready

    private fun publish(observation: BotWorkUi, target: BotWorkPlanRequest = request): BotWorkPlanUi {
        owner.publish(BotWorkPlanObservation.capture(owner, observation))
        return presentBotWorkPlan(target, owner)
    }

    private fun wire(
        stepCount: Int,
        reportAdded: String? = null,
        progressAdded: String? = null,
        nestedAdded: String? = null,
        revision: ULong = 4uL,
        firstId: Int = 1,
    ): String {
        val steps = (firstId until firstId + stepCount).joinToString(",") { value ->
            """{"id":"step-$value","title":"Fixture task $value","state":"todo"}"""
        }
        val added = reportAdded?.let { ""","added":$it""" }.orEmpty()
        val projected = progressAdded?.let { ""","added":$it""" }.orEmpty()
        val nested = nestedAdded?.let { ""","progress":{"kind":"steps","added":$it}""" }.orEmpty()
        return """
            {"agent":"${pair.agent}","run":"${pair.run}","revision":$revision,"progress_revision":0,
             "work":{"goal":"Review fixture tasks","goal_revision":1,"revision":$revision,"steps":[$steps]$added$nested},
             "progress":{"kind":"steps","total":$stepCount$projected}}
        """.trimIndent()
    }

    private fun step(number: Int, state: BotWorkStepState) = BotWorkStep(
        id = number.toString(),
        title = "Fixture step $number",
        state = state,
    )
}
