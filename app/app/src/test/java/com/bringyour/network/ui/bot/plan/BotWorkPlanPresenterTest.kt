package com.bringyour.network.ui.bot.plan

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotWorkActivity
import com.bringyour.network.ui.bot.BotWorkBusy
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
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BotWorkPlanPresenterTest {
    private val pair = BotWorkPair(
        agent = "12345678-1234-1234-1234-123456789abc",
        run = "12345678-1234-1234-1234-123456789abd",
    )
    private val feed = PlanFeed(pair)
    private val owner = feed.owner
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
        val working = current.copy(activity = BotWorkActivity(BotWorkBusy.Working, needsYou = 1))
        feed.send(working)
        val held = owner.live.value
        assertEquals(working, (read(retained = held) as BotWorkPlanUi.Ready).snapshot)

        val later = current.copy(revision = 5uL, work = report.copy(revision = 5uL))
        feed.send(later)
        assertEquals(BotWorkPlanUi.Unavailable, read())
        assertEquals(BotWorkPlanUi.Unavailable, read(request.copy(reference = ref.copy(goalRevision = 2uL))))
        assertEquals(
            BotWorkPlanUi.Unavailable,
            read(request.copy(reference = ref.copy(pair = BotWorkPair(pair.run, pair.agent)))),
        )
        val openingLatest = request.copy(reference = ref.copy(reportRevision = 5uL))
        assertEquals(later, (read(openingLatest) as BotWorkPlanUi.Ready).snapshot)

        val retained = read(retained = held) as BotWorkPlanUi.Ready
        assertEquals(report, retained.snapshot.work)
        assertEquals(progress.finished, retained.snapshot.progress?.finished)
        assertNull(retained.snapshot.progress?.timeLeftSeconds)
        assertNull(retained.snapshot.activity)
        assertTrue(retained.lastObserved)
        assertFalse(retained.finalStateUnavailable)
    }

    @Test
    fun replacementOwnerDoesNotAdoptAnOriginalCallbackEvenWithIdenticalIds() {
        feed.send(current)
        val held = owner.live.value
        val second = PlanFeed(pair)
        val newRequest = request.copy(owner = second.owner)
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(request, null, retained = held))
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(request, second.owner, retained = held))
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(newRequest, second.owner, retained = held))

        val newReport = current.copy(work = report.copy(goal = "The second owner's own report"))
        second.send(newReport)
        feed.send(current.copy(work = report.copy(goal = "Delayed first owner report")))
        assertEquals(
            newReport,
            (presentBotWorkPlan(newRequest, second.owner) as BotWorkPlanUi.Ready).snapshot,
        )
    }

    @Test
    fun withdrawnOwnerRetiresHeldDataAndIgnoresLaterPublications() {
        assertEquals(BotWorkPlanUi.Loading, read())
        feed.send(current)
        val held = owner.live.value
        feed.failed()
        assertEquals(BotWorkPlanUi.Unavailable, read())
        feed.withdraw()
        assertEquals(BotWorkPlanUi.Retired, read(retained = held))
        feed.send(current)
        assertEquals(BotWorkPlanUi.Retired, read())
    }

    @Test
    fun onlyTheCurrentAffirmativeNoGoalRetainsTheReportedZero() {
        val noGoal = BotWorkPlanRequest(owner, reference = null)
        val cleared = current.copy(work = null, progress = BotWorkProgress(BotWorkKind.NoGoal, open = 0))
        feed.send(cleared)
        val view = read(noGoal) as BotWorkPlanUi.Ready
        assertNull(view.snapshot.work)
        assertEquals(0L, view.snapshot.progress?.open)
        assertEquals(BotWorkPlanUi.Unavailable, read())
        feed.send(cleared.copy(progress = null))
        assertEquals(BotWorkPlanUi.Unavailable, read(noGoal))
        feed.close(finalStateAvailable = false)
        assertEquals(BotWorkPlanUi.FinalStateUnavailable, read(noGoal))
    }

    @Test
    fun aRetainedOrReorderedNoGoalCannotRepresentTheLiveSelectionOrCrossOwners() {
        val noGoal = BotWorkPlanRequest(owner, reference = null)
        val cleared = current.copy(revision = 3uL, work = null, progress = BotWorkProgress(BotWorkKind.NoGoal, open = 0))
        feed.send(cleared)
        val oldEmpty = owner.live.value
        assertTrue(read(noGoal) is BotWorkPlanUi.Ready)

        feed.send(current)
        val live = owner.live.value
        feed.send(cleared)
        assertSame(live, owner.live.value)
        assertEquals(BotWorkPlanUi.Unavailable, read(noGoal, retained = oldEmpty))

        val newFeed = PlanFeed(pair)
        val newRequest = BotWorkPlanRequest(newFeed.owner, reference = null)
        assertEquals(BotWorkPlanUi.Retired, presentBotWorkPlan(newRequest, newFeed.owner, retained = oldEmpty))
        newFeed.send(cleared.copy(progress = BotWorkProgress(BotWorkKind.NoGoal, open = 1)))
        assertEquals(1L, (presentBotWorkPlan(newRequest, newFeed.owner) as BotWorkPlanUi.Ready).snapshot.progress?.open)
    }

    @Test
    fun anAbsentProgressFieldKeepsTheExactReportAndSteps() {
        feed.send(current.copy(progress = null))
        val ready = read() as BotWorkPlanUi.Ready
        assertEquals(report, ready.snapshot.work)
        assertNull(ready.snapshot.progress)
        assertFalse(ready.finalStateUnavailable)
    }

    @Test
    fun liveUncertifiedClosurePreservesHeldOutcomeAndIgnoresLaterSnapshots() {
        val stopped = current.copy(
            progress = progress.copy(ended = BotWorkEnd.Stopped),
            activity = BotWorkActivity(BotWorkBusy.Working),
        )
        feed.send(stopped)
        val original = owner.live.value
        feed.close(finalStateAvailable = false)
        val uncertain = read(retained = original) as BotWorkPlanUi.Ready
        assertTrue(uncertain.finalStateUnavailable)
        assertTrue(uncertain.lastObserved)
        assertEquals(2L, uncertain.snapshot.progress?.finished)
        assertEquals(progress.fraction, uncertain.snapshot.progress?.fraction)
        assertEquals(BotWorkEnd.Stopped, uncertain.snapshot.progress?.ended)
        assertNull(uncertain.snapshot.activity)
        assertNull(uncertain.snapshot.progress?.timeLeftSeconds)

        val closed = owner.live.value
        feed.send(current.copy(revision = 5uL, work = null, progress = BotWorkProgress(BotWorkKind.NoGoal)))
        assertSame(closed, owner.live.value)
        assertEquals(BotWorkPlanUi.FinalStateUnavailable, read(BotWorkPlanRequest(owner, reference = null)))

        val certified = PlanFeed(pair)
        certified.send(stopped)
        certified.close(finalStateAvailable = true)
        val final = presentBotWorkPlan(request.copy(owner = certified.owner), certified.owner) as BotWorkPlanUi.Ready
        assertFalse(final.finalStateUnavailable)
        assertEquals(BotWorkEnd.Stopped, final.snapshot.progress?.ended)
    }

    @Test
    fun newerStreamClosureDoesNotSupplyItsOutcomeToTheOlderReport() {
        val stopped = current.copy(progress = progress.copy(ended = BotWorkEnd.Stopped))
        feed.send(stopped)
        val original = owner.live.value
        feed.send(stopped.copy(
            revision = 5uL,
            work = report.copy(revision = 5uL),
            progress = progress.copy(ended = BotWorkEnd.Failed, fraction = 1.0),
        ))
        feed.close(finalStateAvailable = false)
        val held = read(retained = original) as BotWorkPlanUi.Ready
        assertTrue(held.finalStateUnavailable)
        assertEquals(4uL, held.snapshot.revision)
        assertEquals(BotWorkEnd.Stopped, held.snapshot.progress?.ended)
        assertEquals(progress.fraction, held.snapshot.progress?.fraction)
    }

    @Test
    fun etaDoesNotRunDuringHumanWaitOrAnOpenEndedReport() {
        feed.send(current)
        assertEquals(180L, (read() as BotWorkPlanUi.Ready).snapshot.progress?.timeLeftSeconds)
        feed.send(current.copy(activity = BotWorkActivity(BotWorkBusy.Waiting, needsYou = 2)))
        val waiting = read() as BotWorkPlanUi.Ready
        assertNull(waiting.snapshot.progress?.timeLeftSeconds)
        assertEquals(2, waiting.snapshot.activity?.needsYou)
        feed.send(current.copy(progress = progress.copy(kind = BotWorkKind.OpenEnded, done24h = 31)))
        val indefinite = read() as BotWorkPlanUi.Ready
        assertNull(indefinite.snapshot.progress?.timeLeftSeconds)
        assertEquals(31L, indefinite.snapshot.progress?.done24h)
    }

    @Test
    fun olderTimedSamplesCannotRestoreAnEarlierEta() {
        val measured = current.copy(progress = progress.copy(sampledAt = "2026-12-04T12:04:00Z"))
        feed.send(measured)
        val live = owner.live.value
        feed.send(measured.copy(progress = progress.copy(sampledAt = "2026-12-04T12:03:00Z", timeLeftSeconds = 240)))
        assertSame(live, owner.live.value)
        assertEquals(180L, (read() as BotWorkPlanUi.Ready).snapshot.progress?.timeLeftSeconds)
        feed.send(measured.copy(progress = null))
        assertNull((read() as BotWorkPlanUi.Ready).snapshot.progress)
        feed.send(measured.copy(progress = progress.copy(sampledAt = "2026-12-04T12:03:00Z")))
        assertNull((read() as BotWorkPlanUi.Ready).snapshot.progress)
    }

    @Test
    fun nativeNetGrowthRemainsAvailableOnReopenAndAfterClosure() {
        feed.raw(wire(stepCount = 28, reportAdded = "8", progressAdded = "8"))
        val live = read() as BotWorkPlanUi.Ready
        val original = owner.live.value
        assertEquals(28L, live.snapshot.progress?.total)
        assertEquals(8, live.added)

        feed.send(current.copy(revision = 5uL, work = report.copy(revision = 5uL)))
        assertEquals(8, (read(retained = original) as BotWorkPlanUi.Ready).added)
        feed.close(finalStateAvailable = false)
        val ended = read(retained = original) as BotWorkPlanUi.Ready
        assertTrue(ended.finalStateUnavailable)
        assertEquals(8, ended.added)
    }

    @Test
    fun nativeGrowthSupportsOlderFieldsAndUsesOnlyValidDeterminateProgress() {
        for (raw in listOf(
            wire(stepCount = 28, reportAdded = "8"),
            wire(stepCount = 28, progressAdded = "8"),
            wire(stepCount = 28, nestedAdded = "8"),
            wire(stepCount = 28, reportAdded = "8", progressAdded = "99", kind = "none"),
        )) {
            feed.raw(raw)
            assertEquals(8, (read() as BotWorkPlanUi.Ready).added)
        }
        for (raw in listOf(
            wire(stepCount = 28),
            wire(stepCount = 28, progressAdded = "0", firstId = 2),
            wire(stepCount = 28, reportAdded = "8", progressAdded = "7"),
            wire(stepCount = 28, reportAdded = "\"8\"", progressAdded = "8"),
            wire(stepCount = 28, reportAdded = "-1"),
            wire(stepCount = 28, reportAdded = "29"),
            wire(stepCount = 28, progressAdded = "8", kind = "none"),
            wire(stepCount = 28, nestedAdded = "8", nestedKind = null),
            wire(stepCount = 28, reportAdded = "8", kind = "open_ended"),
        )) {
            feed.raw(raw)
            assertNull((read() as BotWorkPlanUi.Ready).added)
        }
    }

    @Test
    fun anIncompleteReportNeverFillsACompleteDetail() {
        for (changed in listOf(
            report.copy(truncated = true), report.copy(steps = listOf(steps[0], steps[0])),
            report.copy(steps = List(101) { step(it, BotWorkStepState.Todo) }),
        )) {
            val fromSource = PlanFeed(pair)
            fromSource.send(current.copy(work = changed))
            assertEquals(BotWorkPlanUi.Unavailable, presentBotWorkPlan(request.copy(owner = fromSource.owner), fromSource.owner))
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
        feed.send(current.copy(work = items, progress = null))
        val rows = (read() as BotWorkPlanUi.Ready).snapshot.work?.steps.orEmpty()
        assertEquals(3, rows.size)
        assertEquals(8L, rows[0].items?.counts?.finished)
        assertEquals(10_000L, rows[0].items?.total)
        assertNull(rows[1].items)
    }

    private fun read(target: BotWorkPlanRequest = request, retained: BotWorkPlanObservation? = null): BotWorkPlanUi =
        presentBotWorkPlan(target, owner, retained)

    private fun wire(
        stepCount: Int,
        reportAdded: String? = null,
        progressAdded: String? = null,
        nestedAdded: String? = null,
        firstId: Int = 1,
        kind: String = "steps",
        nestedKind: String? = "steps",
    ): String {
        val steps = (firstId until firstId + stepCount).joinToString(",") { value ->
            """{"id":"step-$value","title":"Fixture task $value","state":"todo"}"""
        }
        val added = reportAdded?.let { ""","added":$it""" }.orEmpty()
        val projected = progressAdded?.let { ""","added":$it""" }.orEmpty()
        val nestedPrefix = nestedKind?.let { """"kind":"$it",""" }.orEmpty()
        val nested = nestedAdded?.let { ""","progress":{${nestedPrefix}"added":$it}""" }.orEmpty()
        return """
            {"agent":"${pair.agent}","run":"${pair.run}","revision":4,"progress_revision":0,
             "work":{"goal":"Review fixture tasks","goal_revision":1,"revision":4,"steps":[$steps]$added$nested},
             "progress":{"kind":"$kind","total":$stepCount$projected}}
        """.trimIndent()
    }

    private fun step(number: Int, state: BotWorkStepState) = BotWorkStep(
        id = number.toString(),
        title = "Fixture step $number",
        state = state,
    )

    private class PlanFeed(private val pair: BotWorkPair) {
        private lateinit var onState: (String) -> Unit
        private lateinit var onWithdraw: () -> Unit
        val owner = BotWorkPlanOwner.bind(pair) { state, withdraw ->
            onState = state
            onWithdraw = withdraw
        }

        fun send(snapshot: BotWorkSnapshot) {
            val json = SidecarJson.encodeToJsonElement(BotWorkSnapshot.serializer(), snapshot) as JsonObject
            raw(JsonObject(json + ("work" to (json["work"] ?: JsonNull))).toString())
        }

        fun raw(json: String) = onState(json)
        fun failed() = raw("null")
        fun withdraw() = onWithdraw()

        fun close(finalStateAvailable: Boolean) = raw(
            """{"agent":"${pair.agent}","run":"${pair.run}","closed":true,"final_state_available":$finalStateAvailable}""",
        )
    }
}
