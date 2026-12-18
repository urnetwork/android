package com.bringyour.network.ui.bot

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BotWorkPresenterTest {

    @Test
    fun parallelRowsKeepEveryHoldWithoutDisclosingJobOutput() {
        val json = """{"agent":"${pair.agent}","run":"${pair.run}","revision":1,"progress_revision":2,
            "work":null,"activity":{"busy":"working","running_count":1,"needs_you":1,"waits":[
            {"on":"approval","holds":"call","call":"write","duration_ms":240000},
            {"on":"child","holds":"agent","duration_ms":1200},
            {"on":"future","holds":"unsupported","duration_ms":0}]},
            "parked":[{"parked":"a","tool":"send","call":"c","waiting_on":"approval","outcome":"changed"},
            {"parked":"b","tool":"send","call":"d","waiting_on":"gone","outcome":"withdrawn"}],
            "jobs":[{"job":"j1","call":"e","tool":"build","output":"private"}]}"""
        val snapshot = (decodeBotWorkMessage(json) as BotWorkMessage.Snapshot).value
        assertEquals(BotWorkBusy.Working, snapshot.activity?.displayBusy)
        assertEquals(1, snapshot.activity?.needsYou)
        assertEquals(
            listOf(
                BotWaitRow("call", "approval · write", 240000),
                BotWaitRow("agent", "child", 1200),
                BotWaitRow("parked", "send · c · approval"),
                BotWaitRow("job", "build · e · j1"),
            ),
            botWaitRows(snapshot),
        )
        assertTrue(botWaitRows(snapshot.copy(activity = null, parked = emptyList(), jobs = emptyList())).isEmpty())
    }
    private val pair = BotWorkPair(
        agent = "12345678-1234-1234-1234-123456789abc",
        run = "12345678-1234-1234-1234-123456789abd",
    )
    private val helper = pair.copy(agent = "12345678-1234-1234-1234-123456789abe")
    private val posts = ArrayDeque<() -> Unit>()
    private val presenter = BotWorkPresenter(posts::addLast)

    @Test
    fun recoveredSnapshotIsTheCurrentBaselineWithNativeItemCounts() {
        val source = begin()
        val decoded = decodeBotWorkMessage(
            """
            {
              "agent":"${pair.agent}","run":"${pair.run}","revision":17,"progress_revision":3,
              "work":{
                "goal":"Review private items","revision":17,"goal_revision":9,
                "steps":[{"id":"review","title":"Review repos","state":"doing",
                  "items":{"known":3,"total":5,"counts":{"done":1,"failed":1,"blocked":1},
                    "problem_items":[{"name":"Private detail left below this surface"}]} }]
              },
              "progress":{"kind":"count","done":1,"failed":1,"skipped":0,"open":3,"total":5,"fraction":0.4},
              "activity":{"busy":"working","needs_you":1}
            }
            """.trimIndent(),
        )
        source.send(decoded)
        assertSame(BotWorkUi.Loading, presenter.state)
        drain()

        val current = current()
        assertEquals(17uL, current.revision)
        assertEquals("Review private items", current.work?.goal)
        assertEquals(3L, current.work?.steps?.single()?.items?.known)
        assertEquals(2L, current.progress?.finished)
        assertEquals(1L, current.progress?.failed)
        assertEquals(BotWorkBusy.Working, current.activity?.displayBusy)
        assertEquals(1, current.activity?.needsYou)
        assertEquals(1, source.subscriptions)
    }

    @Test
    fun sparseNativeItemTalliesFillTheActualPartialShareAndKeepAbsentCountsUnknown() {
        val parsed = decodeBotWorkMessage(
            """
            {"agent":"${pair.agent}","run":"${pair.run}","revision":4,"progress_revision":7,
              "work":{"goal":"Synthetic batch","revision":4,"goal_revision":1,"steps":[
                {"id":"batch","title":"Synthetic active batch","state":"doing",
                  "items":{"known":8,"total":10,"counts":{"done":7,"failed":1}}},
                {"id":"later","title":"Synthetic later batch","state":"todo","items":{"total":10}}
              ]},"progress":{"kind":"steps","done":0,"failed":0,"skipped":0,"open":2,"total":2,"fraction":0.4}}
            """.trimIndent(),
        ) as BotWorkMessage.Snapshot
        val work = requireNotNull(parsed.value.work)
        val active = requireNotNull(parsed.value.activeBatch())
        assertEquals("batch", active.id)
        assertEquals(8L, active.items?.counts?.finished)
        assertEquals(0L, active.items?.counts?.skipped)
        assertEquals(0.8f, active.filledShare, 0.0001f)
        assertNull(work.steps[1].items?.counts)
        assertNull(parsed.value.progress?.unit)
    }

    @Test
    fun coalescedReportsAndClearReplaceCurrentStateWithoutInventingHistory() {
        val source = begin()
        source.snapshot(snapshot(revision = 4uL, goal = "Previous synthetic goal"))
        drain()
        source.snapshot(snapshot(revision = 7uL, goal = "Current synthetic goal"))
        source.snapshot(snapshot(revision = 5uL, goal = "Late intervening goal"))
        drain()
        assertEquals("Current synthetic goal", current().work?.goal)
        assertEquals(7uL, current().revision)

        val clear = snapshot(revision = 8uL).copy(work = null, progress = BotWorkProgress(BotWorkKind.NoGoal, open = 0), activity = null)
        source.snapshot(clear)
        drain()
        assertNull(current().work)
        assertNull(current().activity)
        assertEquals(BotWorkKind.NoGoal, current().progress?.kind)
        assertEquals(0L, current().progress?.open)
    }

    @Test
    fun progressRevisionThenSampleTimeOrderUpdatesWhileActivityCanChangeAtTheSameVersion() {
        val source = begin()
        val first = snapshot(progressRevision = 2uL, sample = "2026-11-30T12:01:00Z", eta = 600)
        source.snapshot(first)
        source.snapshot(first.copy(progressRevision = 1uL, progress = first.progress?.copy(timeLeftSeconds = 1)))
        source.snapshot(first.copy(progress = first.progress?.copy(sampledAt = "2026-11-30T12:00:00Z", timeLeftSeconds = 1)))
        drain()
        assertEquals(600L, current().progress?.timeLeftSeconds)

        val newer = first.copy(progress = first.progress?.copy(sampledAt = "2026-11-30T12:02:00Z", timeLeftSeconds = 300))
        source.snapshot(newer)
        val waiting = newer.copy(activity = BotWorkActivity(BotWorkBusy.Waiting, needsYou = 1))
        source.snapshot(waiting)
        source.snapshot(waiting)
        drain()
        assertEquals(300L, current().progress?.timeLeftSeconds)
        assertEquals(BotWorkBusy.Waiting, current().activity?.displayBusy)
        assertEquals(1, current().activity?.needsYou)

        val withoutActivity = waiting.copy(activity = null)
        source.snapshot(withoutActivity)
        drain()
        assertNull(current().activity)
    }

    @Test
    fun equalCursorOptionalSampleLossClearsItsOldCountsWithoutAdmittingOlderTimedData() {
        val source = begin()
        val old = noWorkWire(4, """{"kind":"none","open":3,"sampled_at":"2026-11-30T12:01:00Z"}""",
            """{"busy":"working","needs_you":1}""")
        val absent = noWorkWire(4)
        val older = noWorkWire(4, """{"kind":"none","open":9,"sampled_at":"2026-11-30T12:00:00Z"}""")
        source.send(decodeBotWorkMessage(old))
        drain()
        assertEquals(3L, current().progress?.open)
        assertEquals(1, current().activity?.needsYou)

        source.send(decodeBotWorkMessage(absent))
        source.send(decodeBotWorkMessage(older))
        drain()
        assertNull(current().progress)
        assertNull(current().activity)

        val newer = noWorkWire(4, """{"kind":"none","open":0,"sampled_at":"2026-11-30T12:02:00Z"}""")
        source.send(decodeBotWorkMessage(newer))
        source.send(decodeBotWorkMessage(absent))
        assertEquals(1, posts.size)
        posts.removeLast().invoke()
        drain()
        assertNull(current().progress)
    }

    @Test
    fun mailboxDeliversNewestPendingSnapshotBeforeTheWireCloseWhileTheDrainIsStalled() {
        val inbox = BotWorkInbox(pair)
        inbox.offer(noWorkWire(4, """{"kind":"none","open":3}"""))
        inbox.offer(noWorkWire(7, """{"kind":"none","open":1}"""))
        inbox.offer(noWorkWire(6, """{"kind":"none","open":9}"""))
        inbox.offer(closedWire())
        inbox.offer(noWorkWire(8, """{"kind":"none","open":9}"""))

        val messages = inbox.drain()
        assertEquals(2, messages.size)
        assertEquals(7uL, (messages[0] as BotWorkMessage.Snapshot).value.revision)
        assertEquals(1L, (messages[0] as BotWorkMessage.Snapshot).value.progress?.open)
        assertEquals(BotWorkMessage.Closed(pair, false), messages[1])
        assertTrue(inbox.drain().isEmpty())
        inbox.close()
    }

    @Test
    fun newestAndTerminalUseOneMainDrainEvenWhenTheLastPostedTaskRunsFirst() {
        val source = begin()
        source.snapshot(snapshot(revision = 4uL, goal = "Earlier displayed plan"))
        drain()
        source.snapshot(snapshot(revision = 6uL, goal = "Intermediate plan"))
        source.snapshot(snapshot(revision = 7uL, goal = "Latest pending plan"))
        source.send(decodeBotWorkMessage(closedWire()))

        assertEquals(1, posts.size)
        posts.removeLast().invoke()
        val closed = presenter.state as BotWorkUi.Closed
        assertEquals(7uL, closed.last?.revision)
        assertEquals("Latest pending plan", closed.last?.work?.goal)
        assertNull(closed.last?.activity)
        assertTrue(posts.isEmpty())
    }

    @Test
    fun itemCountOnlyRevisionRefreshesTheExistingStepWithoutChangingItsReport() {
        val source = begin()
        val first = snapshot(progressRevision = 2uL)
        val step = BotWorkStep("review", "Review synthetic items", BotWorkStepState.Doing,
            items = BotWorkItems(known = 3, total = 5, counts = BotWorkItemStates(done = 1, failed = 1, skipped = 0)))
        val report = requireNotNull(first.work).copy(steps = listOf(step))
        source.snapshot(first.copy(work = report))
        val counted = step.copy(items = BotWorkItems(known = 4, total = 5, counts = BotWorkItemStates(done = 2, failed = 1, skipped = 0)))
        source.snapshot(first.copy(progressRevision = 3uL, work = report.copy(steps = listOf(counted))))
        drain()
        assertEquals(first.revision, current().revision)
        assertEquals(3uL, current().progressRevision)
        assertEquals(3L, current().work?.steps?.single()?.items?.counts?.finished)
    }

    @Test
    fun exactPairFiltersAnotherAgentAndAnotherRun() {
        val source = begin()
        source.snapshot(snapshot())
        drain()
        source.snapshot(snapshot(revision = 99uL, goal = "Helper report").copy(agent = helper.agent))
        source.snapshot(snapshot(revision = 100uL, goal = "Other run").copy(run = helper.agent))
        source.send(BotWorkMessage.Closed(helper, finalStateAvailable = false))
        drain()
        assertEquals("Synthetic goal", current().work?.goal)
        assertEquals(pair, current().pair)
        assertEquals(0, source.closes)
    }

    @Test
    fun unsignedOrDeniedSelectionNeverLeavesAWorkPlaceholderOrPrivateData() {
        val denied = FakeSource(pair).apply { authorized = false }
        presenter.bind(denied)
        assertSame(BotWorkUi.Hidden, presenter.state)
        assertEquals(0, denied.subscriptions)

        val source = begin()
        source.snapshot(snapshot())
        drain()
        source.send(BotWorkMessage.Refused)
        drain()
        assertSame(BotWorkUi.Hidden, presenter.state)
        assertEquals(1, source.closes)
    }

    @Test
    fun queuedPublicationRechecksOriginalLifetimeAndIgnoresLateCallbacksAfterReopen() {
        val first = begin()
        first.snapshot(snapshot())
        drain()
        first.snapshot(snapshot(revision = 8uL, goal = "Queued before retirement"))
        first.authorized = false
        drain()
        assertSame(BotWorkUi.Hidden, presenter.state)
        assertEquals(1, first.closes)

        val replacement = begin()
        first.snapshot(snapshot(revision = 20uL, goal = "Retired run reply"))
        replacement.snapshot(snapshot(revision = 1uL, goal = "Fresh observer baseline"))
        drain()
        assertEquals("Fresh observer baseline", current().work?.goal)
        assertEquals(1uL, current().revision)
        presenter.close()
        replacement.snapshot(snapshot(revision = 30uL))
        drain()
        assertSame(BotWorkUi.Hidden, presenter.state)
        assertEquals(1, replacement.closes)
    }

    @Test
    fun aSynchronousRefusalReleasesTheSubscriptionWhenItReturns() {
        val immediate = BotWorkPresenter { it() }
        var closes = 0
        val source = object : BotWorkSource {
            override val pair = this@BotWorkPresenterTest.pair
            override fun current(): Boolean = true
            override fun subscribe(deliver: (BotWorkMessage) -> Unit): AutoCloseable {
                deliver(BotWorkMessage.Refused)
                return AutoCloseable { closes++ }
            }
        }
        immediate.bind(source)
        assertSame(BotWorkUi.Hidden, immediate.state)
        assertEquals(1, closes)
    }

    @Test
    fun closeWithoutFinalResultRetiresActivityAndRetainsOnlyTheObservedProgress() {
        val source = begin()
        val reported = snapshot()
        source.snapshot(reported)
        source.send(decodeBotWorkMessage(closedWire()))
        drain()
        val closed = presenter.state as BotWorkUi.Closed
        assertFalse(closed.finalStateAvailable)
        assertNull(closed.last?.activity)
        assertNull(closed.last?.progress?.ended)
        assertEquals(reported.progress, closed.last?.progress)
        assertEquals(0, source.closes)
        presenter.close()
        assertEquals(1, source.closes)
    }

    @Test
    fun closedPrivateViewStillClearsOnSignOutMemberForegroundAndSelectionWithdrawal() {
        val withdrawals: List<(FakeSource) -> Unit> = listOf(
            { it.credentialEpoch++ },
            { it.memberGeneration++ },
            { it.foreground = false },
            { it.selectedPair = helper },
        )
        for (withdraw in withdrawals) {
            val source = begin()
            source.snapshot(snapshot())
            source.send(decodeBotWorkMessage(closedWire()))
            drain()
            assertEquals("Synthetic goal", (presenter.state as BotWorkUi.Closed).last?.work?.goal)
            assertEquals(0, source.closes)

            withdraw(source)
            source.signalAuthorityChange()
            drain()
            assertSame(BotWorkUi.Hidden, presenter.state)
            assertEquals(1, source.closes)
        }
    }

    @Test
    fun ownerScopeCancellationClearsLiveAndClosedViewsWithoutAnotherWorkOrHostCallback() = runTest {
        for (closed in listOf(false, true)) {
            val source = begin()
            val owner = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
            val invalidation = watchBotWorkOwnerCancellation(owner) {
                source.authorized = false
                source.signalAuthorityChange()
            }
            source.snapshot(snapshot())
            if (closed) source.send(decodeBotWorkMessage(closedWire()))
            drain()
            assertEquals(closed, presenter.state is BotWorkUi.Closed)
            assertEquals(0, source.closes)

            owner.cancel()
            testScheduler.runCurrent()
            drain()
            assertSame(BotWorkUi.Hidden, presenter.state)
            assertEquals(1, source.closes)
            invalidation.close()
        }
    }

    @Test
    fun sidecarAndHarnessAreNeverMixedAcrossOwnerSnapshotsWithTheSamePair() {
        data class Held(val pair: BotWorkPair, val sidecar: Any, val harness: Any)
        val first = Held(pair, Any(), Any())
        val differentHarness = first.copy(harness = Any())
        val differentSidecar = first.copy(sidecar = Any())
        assertTrue(botWorkOwnerMatches(first, first, first.sidecar, first.sidecar))
        assertFalse(botWorkOwnerMatches(first, differentHarness, first.sidecar, first.sidecar))
        assertFalse(botWorkOwnerMatches(first, first, first.sidecar, differentSidecar.sidecar))
    }

    @Test
    fun missingProgressAndActualZeroStayDistinctAndMalformedSnapshotStopsLoading() {
        val missing = decodeBotWorkMessage(
            """{"agent":"${pair.agent}","run":"${pair.run}","revision":0,"progress_revision":0,"work":null}""",
        ) as BotWorkMessage.Snapshot
        val zero = decodeBotWorkMessage(
            """{"agent":"${pair.agent}","run":"${pair.run}","revision":0,"progress_revision":0,"work":null,"progress":{"kind":"none","open":0,"total":0}}""",
        ) as BotWorkMessage.Snapshot
        assertNull(missing.value.progress)
        assertEquals(0L, zero.value.progress?.open)
        assertEquals(0L, zero.value.progress?.total)
        assertNull(zero.value.progress?.finished)

        val source = begin()
        source.send(decodeBotWorkMessage("""{"agent":"${pair.agent}","run":"${pair.run}","revision":1,"progress_revision":0}"""))
        drain()
        assertSame(BotWorkUi.Failed, presenter.state)
        assertEquals(1, source.closes)
    }

    @Test
    fun authoritativeChangesUseWholeSmallPlanOrOnlyNamedLargePlanRowsAndExactTarget() {
        val view = snapshot()
        val ref = BotWorkPlanRef(pair, goalRevision = 1uL, reportRevision = view.revision)
        val delta = BotWorkAcceptedChange(ref, ref, setOf("step-2", "step-4"), BotWorkChangeCounts(done = 2, added = 1))
        fun plan(size: Int): BotWorkSnapshot {
            val steps = List(size) { index -> BotWorkStep("step-$index", "Step $index", BotWorkStepState.Todo) }
            return view.copy(work = view.work?.copy(steps = steps))
        }
        val checklist = requireNotNull(projectBotWorkChange(plan(12), delta))
        val changed = requireNotNull(projectBotWorkChange(plan(13), delta))
        assertEquals(12, checklist.steps.size)
        assertEquals(listOf("step-2", "step-4"), changed.steps.map { it.id })
        assertEquals(ref, changed.target)
        assertEquals(delta.counts, changed.counts)
        assertNull(projectBotWorkChange(plan(13), delta.copy(target = ref.copy(reportRevision = 1uL))))
        assertNull(projectBotWorkChange(plan(13), delta.copy(target = ref.copy(pair = helper))))
        assertNull(projectBotWorkChange(plan(13), delta.copy(changedStepIds = setOf("unstated"))))
        assertNull(projectBotWorkChange(plan(101), delta))
        val partial = plan(13).let { it.copy(work = it.work?.copy(truncated = true)) }
        assertNull(projectBotWorkChange(partial, delta))
    }

    @Test
    fun selectedGoalKeepsItsAuthoritativeTerminalResultWithoutASyntheticFinishOnClose() {
        val source = begin()
        val view = snapshot().let { it.copy(progress = it.progress?.copy(ended = BotWorkEnd.Stopped, fraction = 0.25)) }
        source.snapshot(view)
        source.send(BotWorkMessage.Closed(pair, finalStateAvailable = false))
        drain()
        val closed = presenter.state as BotWorkUi.Closed
        assertFalse(closed.finalStateAvailable)
        assertEquals(BotWorkEnd.Stopped, closed.last?.progress?.ended)
        assertEquals(0.25, closed.last?.progress?.fraction)
        assertTrue(closed.last?.activity == null)
    }

    private fun begin(): FakeSource = FakeSource(pair).also(presenter::bind)

    private fun drain() {
        while (posts.isNotEmpty()) posts.removeFirst().invoke()
    }

    private fun current(): BotWorkSnapshot = (presenter.state as BotWorkUi.Current).snapshot

    private fun closedWire(): String =
        """{"agent":"${pair.agent}","run":"${pair.run}","closed":true,"final_state_available":false}"""

    private fun noWorkWire(revision: Int, progress: String? = null, activity: String? = null): String {
        val numbers = progress?.let { ",\"progress\":$it" }.orEmpty()
        val busy = activity?.let { ",\"activity\":$it" }.orEmpty()
        return """{"agent":"${pair.agent}","run":"${pair.run}","revision":$revision,"progress_revision":1,"work":null$numbers$busy}"""
    }

    private fun snapshot(
        revision: ULong = 2uL,
        progressRevision: ULong = 1uL,
        sample: String? = null,
        eta: Long? = null,
        goal: String = "Synthetic goal",
    ): BotWorkSnapshot = BotWorkSnapshot(
        pair.agent, pair.run, revision, progressRevision,
        work = BotWorkReport(goal, 1uL, revision, emptyList()),
        progress = BotWorkProgress(BotWorkKind.Steps, done = 1, failed = 0, skipped = 0, total = 2,
            fraction = 0.5, timeLeftSeconds = eta, sampledAt = sample),
        activity = BotWorkActivity(BotWorkBusy.Working, needsYou = 0),
    )

    private class FakeSource(override val pair: BotWorkPair) : BotWorkSource {
        var authorized = true
        var credentialEpoch = 1
        var memberGeneration = 1
        var foreground = true
        var selectedPair = pair
        var subscriptions = 0
        var closes = 0
        private var listener: ((BotWorkMessage) -> Unit)? = null

        override fun current(): Boolean = authorized && credentialEpoch == 1 && memberGeneration == 1 && foreground && selectedPair == pair

        override fun subscribe(deliver: (BotWorkMessage) -> Unit): AutoCloseable {
            subscriptions++
            listener = deliver
            return AutoCloseable { closes++ }
        }

        fun snapshot(snapshot: BotWorkSnapshot) = send(BotWorkMessage.Snapshot(snapshot))
        fun signalAuthorityChange() {
            if (!current()) send(BotWorkMessage.Refused)
        }
        fun send(message: BotWorkMessage) = checkNotNull(listener).invoke(message)
    }
}
