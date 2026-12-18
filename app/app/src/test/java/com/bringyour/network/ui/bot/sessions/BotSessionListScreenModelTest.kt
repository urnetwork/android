package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotHarnessAgent
import com.bringyour.network.ui.bot.BotModels
import com.bringyour.network.ui.bot.BotRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T9, T10 and T2's state machine over a fake Harness: every call is recorded
 * and answered by the test, and every answer reaches the model through the
 * posted queue, as the main thread would run it. Nothing here loads the sdk.
 * The ids are made up.
 */
class BotSessionListScreenModelTest {

    private class FakeHarness(override val device: String) : BotSessionListController {
        val calls = mutableListOf<String>()
        private val pending = mutableMapOf<String, ArrayDeque<(BotRead<*>) -> Unit>>()
        var closed = false

        @Suppress("UNCHECKED_CAST")
        private fun <T> hold(call: String, answer: (BotRead<T>) -> Unit) {
            calls += call
            pending.getOrPut(call) { ArrayDeque() }.addLast { answer(it as BotRead<T>) }
        }

        fun waiting(call: String): Int = pending[call]?.size ?: 0

        fun answer(call: String, read: BotRead<*>) = pending.getValue(call).removeFirst()(read)

        override fun runs(answer: (BotRead<List<BotSessionRun>?>) -> Unit) = hold("runs", answer)
        override fun agents(answer: (BotRead<List<BotHarnessAgent>?>) -> Unit) = hold("agents", answer)
        override fun models(answer: (BotRead<BotModels>) -> Unit) = hold("models", answer)
        override fun continuePlan(spec: BotSessionSpec, answer: (BotRead<BotSessionPlan?>) -> Unit) =
            hold("plan:${spec.runId}:${spec.model}", answer)

        override fun continueRun(spec: BotSessionSpec, answer: (BotRead<BotSessionContinued?>) -> Unit) =
            hold("continue:${spec.runId}:${spec.model}", answer)

        override fun join(run: String, holder: String): BotSessionLink? {
            calls += "join:$run:$holder"
            return null
        }

        override fun close() {
            closed = true
            calls += "close"
        }
    }

    private val here = "0f5b4a96-8b12-4ecf-9a7b-5c6d7e8f90a1"
    private val elsewhere = "1a6c5b07-9c23-4fd0-8b8c-6d7e8f90a1b2"

    private val posted = ArrayDeque<() -> Unit>()
    private val model = BotSessionListScreenModel(post = { posted += it })
    private val opened = mutableListOf<FakeHarness>()
    private val fake: FakeHarness get() = opened.last()

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private fun bind(key: Any = "s1", host: SidecarHostState = SidecarHostState.Online) {
        model.setTarget(host, key) { FakeHarness(here).also { opened += it } }
    }

    private fun run(id: String, device: String = elsewhere, label: String = "", last: Long = 1_000, continues: String? = null) = BotSessionRun(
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

    private fun agent(id: String, run: String, running: Boolean = false) = BotHarnessAgent(
        agent = id,
        name = "agent-$id",
        model = "gemma-4-12b",
        run = run,
        running = running,
        tainted = false,
        contextTokens = 500,
        contextWindow = 1000,
    )

    private fun plan(
        runId: String,
        model: String = "gemma-4-12b",
        previousModel: String = "",
        previousModelHere: Boolean = true,
        live: Boolean = false,
        liveUnknown: Boolean = false,
    ) = BotSessionPlan(
        runId = runId,
        writer = elsewhere,
        model = model,
        previousModel = previousModel,
        previousModelHere = previousModelHere,
        tainted = true,
        privateMark = false,
        limitedUse = false,
        cut = false,
        live = live,
        liveUnknown = liveUnknown,
    )

    private val models = BotModels(defaultModel = "gemma-4-12b", allow = null, teeOnly = false, entries = listOf())

    private fun rows(): List<BotSessionRow> = (model.ui.sessions as BotSessionPart.Ready).value

    // T9 shown over three sessions: r1 this device's agent a1, r2 held by a2, r3 another device's
    private fun showList(current: String? = null) {
        bind()
        model.setCurrent(current)
        model.show(BotSessionListScreenModel.PAGE_LIST)
        fake.answer("runs", BotRead.Ok(listOf(run("r1", device = here, last = 3), run("r2", last = 2), run("r3", last = 1))))
        fake.answer("agents", BotRead.Ok(listOf(agent("a1", run = "r1"), agent("a2", run = "r2"))))
        drain()
    }

    private fun row(runId: String): BotSessionRow = rows().first { it.runId == runId }

    @Test
    fun nothingIsReadUntilAPageShows() {
        bind()
        assertEquals(listOf<String>(), fake.calls)
        assertEquals(BotSessionPart.Loading, model.ui.sessions)
        assertNull(model.ui.host)
        model.show(BotSessionListScreenModel.PAGE_LIST)
        assertEquals(listOf("runs", "agents"), fake.calls)
    }

    @Test
    fun theListShowsEverySessionNewestFirstNamingItsAgent() {
        showList(current = "a1")
        assertEquals(listOf("r1", "r2", "r3"), rows().map { it.runId })
        assertEquals(listOf("agent-a1", "agent-a2", ""), rows().map { it.label })
        assertEquals(listOf(true, false, false), rows().map { it.here })
        assertEquals(
            listOf(BotSessionAction.COMPACT, BotSessionAction.OPEN, BotSessionAction.SWITCH),
            rows().map { it.action },
        )
        assertEquals(BotSessionPart.Ready(BotHarnessSummary(open = true, agentCount = 2, working = false)), model.ui.harness)
    }

    @Test
    fun readsAreTakenWhenAPageShowsAndOnRetryNeverPolled() {
        showList()
        assertEquals(listOf("runs", "agents"), fake.calls)
        // shown again with no hide between: nothing more
        model.show(BotSessionListScreenModel.PAGE_LIST)
        assertEquals(2, fake.calls.size)
        model.hide(BotSessionListScreenModel.PAGE_LIST)
        model.show(BotSessionListScreenModel.PAGE_LIST)
        assertEquals(listOf("runs", "agents", "runs", "agents"), fake.calls)
        model.retry()
        // one read of a kind at a time: retry's ask waits for the one under way
        assertEquals(1, fake.waiting("runs"))
        fake.answer("runs", BotRead.Ok(listOf(run("r9"))))
        drain()
        assertEquals(1, fake.waiting("runs"))
        assertEquals(listOf("runs", "agents", "runs", "agents", "runs"), fake.calls)
    }

    @Test
    fun theHarnessesPageReadsOnlyTheAgents() {
        bind()
        model.show(BotSessionListScreenModel.PAGE_HARNESSES)
        assertEquals(listOf("agents"), fake.calls)
        fake.answer("agents", BotRead.Ok(listOf(agent("a1", run = "r1", running = true))))
        drain()
        assertEquals(BotSessionPart.Ready(BotHarnessSummary(open = true, agentCount = 1, working = true)), model.ui.harness)
    }

    @Test
    fun noHarnessShowsUntilTheRunScreenOpensOne() {
        bind()
        model.show(BotSessionListScreenModel.PAGE_LIST)
        fake.answer("runs", BotRead.Ok(null))
        fake.answer("agents", BotRead.Ok(null))
        drain()
        assertEquals(BotSessionPart.NoHarness, model.ui.sessions)
        assertEquals(BotSessionPart.Ready(BotHarnessSummary(open = false, agentCount = 0, working = false)), model.ui.harness)
    }

    @Test
    fun aFailedReadShowsAndIsAskedAgainOnRetry() {
        bind()
        model.show(BotSessionListScreenModel.PAGE_LIST)
        fake.answer("runs", BotRead.Failed("vault unreachable"))
        fake.answer("agents", BotRead.Failed(""))
        drain()
        assertEquals(BotSessionPart.Failed, model.ui.sessions)
        assertEquals(BotSessionPart.Failed, model.ui.harness)
        model.retry()
        assertEquals(BotSessionPart.Loading, model.ui.sessions)
        assertEquals(1, fake.waiting("runs"))
        assertEquals(1, fake.waiting("agents"))
        fake.answer("runs", BotRead.Ok(listOf(run("r1"))))
        fake.answer("agents", BotRead.Ok(listOf<BotHarnessAgent>()))
        drain()
        assertEquals(listOf("r1"), rows().map { it.runId })
    }

    @Test
    fun aNewBindingClosesTheLastAndDropsItsAnswers() {
        bind("s1")
        model.show(BotSessionListScreenModel.PAGE_LIST)
        val first = fake
        bind("s2")
        assertTrue(first.closed)
        assertEquals(2, opened.size)
        // the page still shows, so the new binding reads at once
        assertEquals(listOf("runs", "agents"), fake.calls)
        first.answer("runs", BotRead.Ok(listOf(run("old"))))
        first.answer("agents", BotRead.Ok(listOf<BotHarnessAgent>()))
        drain()
        assertEquals(BotSessionPart.Loading, model.ui.sessions)
        fake.answer("runs", BotRead.Ok(listOf(run("new"))))
        fake.answer("agents", BotRead.Ok(listOf<BotHarnessAgent>()))
        drain()
        assertEquals(listOf("new"), rows().map { it.runId })
    }

    @Test
    fun noBindingShowsTheHostsWordsAndNothingElse() {
        showList()
        model.setTarget(SidecarHostState.NotSignedIn, null, null)
        assertTrue(fake.closed)
        assertEquals(SidecarHostState.NotSignedIn, model.ui.host)
        assertEquals(BotSessionPart.Loading, model.ui.sessions)
        assertNull(model.ui.switch)
    }

    @Test
    fun aHostThatForgetsClearsTheScreenAndDropsAnswersUnderWay() {
        bind()
        model.show(BotSessionListScreenModel.PAGE_LIST)
        model.setTarget(SidecarHostState.Off, "s1") { error("the same binding opens nothing") }
        assertEquals(SidecarHostState.Off, model.ui.host)
        fake.answer("runs", BotRead.Ok(listOf(run("r1"))))
        fake.answer("agents", BotRead.Ok(listOf(agent("a1", run = "r1"))))
        drain()
        assertEquals(BotSessionPart.Loading, model.ui.sessions)
        assertEquals(BotSessionPart.Loading, model.ui.harness)
        assertEquals(SidecarHostState.Off, model.ui.host)
    }

    @Test
    fun aBackgroundKeepsWhatShowsUnderTheHostsWordsAndReadsAgainOnReturn() {
        showList()
        model.setTarget(SidecarHostState.Paused, "s1") { error("the same binding opens nothing") }
        assertEquals(SidecarHostState.Paused, model.ui.host)
        assertEquals(listOf("r1", "r2", "r3"), rows().map { it.runId })
        // no Switch is opened while the sidecar doesn't run
        model.choose(row("r3"))
        assertNull(model.ui.switch)
        model.setTarget(SidecarHostState.Online, "s1") { error("the same binding opens nothing") }
        assertNull(model.ui.host)
        assertEquals(listOf("runs", "agents", "runs", "agents"), fake.calls)
    }

    @Test
    fun theCurrentSessionFollowsTheRunScreen() {
        showList()
        assertEquals(BotSessionAction.OPEN, row("r1").action)
        model.setCurrent("a1")
        assertEquals(BotSessionAction.COMPACT, row("r1").action)
        assertEquals(50, row("r1").contextPercent)
        // its context and state are read again
        assertEquals(1, fake.waiting("agents"))
        fake.answer("agents", BotRead.Ok(listOf(agent("a1", run = "r1", running = true), agent("a2", run = "r2"))))
        drain()
        assertEquals(BotSessionAction.WORKING, row("r1").action)
        model.setCurrent("a1")
        assertEquals(0, fake.waiting("agents"))
    }

    @Test
    fun aSessionThisHarnessHoldsBecomesTheCurrentOneWithNothingMoved() {
        showList(current = "a1")
        model.choose(row("r2"))
        assertEquals("a2", model.ui.selected)
        assertNull(model.ui.switch)
        assertFalse(fake.calls.any { it.startsWith("plan:") || it.startsWith("continue:") })
        model.selectedTaken()
        assertNull(model.ui.selected)
        // the current one's action is T1's Compact, which the page runs
        model.choose(row("r1"))
        assertNull(model.ui.selected)
        assertNull(model.ui.switch)
    }

    @Test
    fun switchShowsThePlanBeforeContinueIsAskedAndAsksItOnce() {
        showList(current = "a1")
        model.choose(row("r3"))
        val opening = model.ui.switch
        assertNotNull(opening)
        assertEquals(BotSessionSpec("r3"), opening!!.spec)
        assertFalse(opening.here)
        assertFalse(opening.canSwitch)
        assertTrue(fake.calls.containsAll(listOf("models", "plan:r3:")))
        model.switch()
        assertEquals(0, fake.waiting("continue:r3:"))

        fake.answer("models", BotRead.Ok(models))
        fake.answer("plan:r3:", BotRead.Ok(plan("r3")))
        drain()
        assertEquals(models, model.ui.models)
        val shown = model.ui.switch!!
        assertEquals(plan("r3"), shown.plan)
        assertEquals("gemma-4-12b", shown.oldModel)
        assertTrue(shown.canSwitch)

        model.switch()
        model.switch()
        assertEquals(1, fake.waiting("continue:r3:"))
        assertTrue(model.ui.switch!!.switching)
        assertFalse(model.ui.switch!!.canSwitch)
        // a Continue under way can't be taken back
        model.dismissSwitch()
        model.chooseModel("other")
        model.toggleModels()
        assertEquals(BotSessionSpec("r3"), model.ui.switch!!.spec)
        assertFalse(model.ui.switch!!.choosing)

        val before = fake.calls.size
        fake.answer("continue:r3:", BotRead.Ok(BotSessionContinued("r4", "a9")))
        drain()
        assertNull(model.ui.switch)
        assertEquals("a9", model.ui.selected)
        // the list reads again to show the new run
        assertEquals(listOf("runs", "agents"), fake.calls.drop(before))
    }

    @Test
    fun aLiveRunOrOneWhoseLivenessIsUnknownIsRefused() {
        showList()
        model.choose(row("r3"))
        fake.answer("plan:r3:", BotRead.Ok(plan("r3", live = true)))
        drain()
        assertTrue(model.ui.switch!!.refused)
        assertFalse(model.ui.switch!!.canSwitch)
        model.switch()
        assertFalse(fake.calls.any { it.startsWith("continue:") })

        model.dismissSwitch()
        model.choose(row("r3"))
        fake.answer("plan:r3:", BotRead.Ok(plan("r3", liveUnknown = true)))
        drain()
        assertTrue(model.ui.switch!!.refused)
        assertFalse(model.ui.switch!!.canSwitch)
    }

    @Test
    fun aModelThisDeviceCantRunIsChosenAgainAndThePlanReadForIt() {
        showList()
        model.choose(row("r3"))
        model.chooseModel("gemma-4-12b")
        // the first ask's answer is for a spec no longer shown
        fake.answer("plan:r3:", BotRead.Ok(plan("r3", model = "claude-opus", previousModelHere = false)))
        drain()
        assertNull(model.ui.switch!!.plan)
        assertEquals(BotSessionSpec("r3", "gemma-4-12b"), model.ui.switch!!.spec)

        fake.answer(
            "plan:r3:gemma-4-12b",
            BotRead.Ok(plan("r3", model = "gemma-4-12b", previousModel = "claude-opus", previousModelHere = false)),
        )
        drain()
        val sheet = model.ui.switch!!
        assertEquals("claude-opus", sheet.oldModel)
        assertTrue(sheet.modelSet)
        assertTrue(sheet.canSwitch)
        model.switch()
        assertEquals(1, fake.waiting("continue:r3:gemma-4-12b"))
    }

    @Test
    fun theOldModelMustBeReplacedWhereThisDeviceCantRunIt() {
        showList()
        model.choose(row("r3"))
        fake.answer("plan:r3:", BotRead.Ok(plan("r3", model = "claude-opus", previousModelHere = false)))
        fake.answer("models", BotRead.Ok(models))
        drain()
        val sheet = model.ui.switch!!
        assertEquals("claude-opus", sheet.oldModel)
        assertFalse(sheet.modelSet)
        assertFalse(sheet.canSwitch)
        model.toggleModels()
        assertTrue(model.ui.switch!!.choosing)
        // the models are read when the list opens, as well as when the sheet does
        assertEquals(2, fake.calls.count { it == "models" })
        model.toggleModels()
        assertFalse(model.ui.switch!!.choosing)
    }

    @Test
    fun aPlanThatCantBeReadShowsTheSdksWords() {
        showList()
        model.choose(row("r3"))
        fake.answer("plan:r3:", BotRead.Failed("no such run‮"))
        drain()
        assertEquals("no such run", model.ui.switch!!.refusal)
        assertFalse(model.ui.switch!!.canSwitch)

        model.dismissSwitch()
        model.choose(row("r3"))
        fake.answer("plan:r3:", BotRead.Ok(null))
        drain()
        assertEquals("", model.ui.switch!!.refusal)
    }

    @Test
    fun aFailedSwitchShowsWhyAndCanBeAskedAgain() {
        showList()
        model.choose(row("r3"))
        fake.answer("plan:r3:", BotRead.Ok(plan("r3")))
        drain()
        model.switch()
        fake.answer("continue:r3:", BotRead.Failed("the run is live"))
        drain()
        val sheet = model.ui.switch!!
        assertFalse(sheet.switching)
        assertEquals("the run is live", sheet.failed)
        assertTrue(sheet.canSwitch)
        model.switch()
        assertEquals(1, fake.waiting("continue:r3:"))
        assertNull(model.ui.switch!!.failed)
    }

    @Test
    fun aSwitchWhoseHarnessClosedShowsNoHarness() {
        showList()
        model.choose(row("r3"))
        fake.answer("plan:r3:", BotRead.Ok(plan("r3")))
        drain()
        model.switch()
        fake.answer("continue:r3:", BotRead.Ok(null))
        drain()
        assertNull(model.ui.switch)
        assertNull(model.ui.selected)
        assertEquals(BotSessionPart.NoHarness, model.ui.sessions)
    }

    @Test
    fun aDismissedSheetDropsItsLatePlan() {
        showList()
        model.choose(row("r3"))
        model.dismissSwitch()
        fake.answer("plan:r3:", BotRead.Ok(plan("r3")))
        drain()
        assertNull(model.ui.switch)
    }

    // T8's runs (ui/bot/agents): a run an agent's card opens goes to its session

    @Test
    fun aRunACardOpensThatThisHarnessHoldsBecomesTheSessionWithNothingMoved() {
        bind()
        model.openRun("r2", "agent-a2")
        val reading = model.ui.switch!!
        assertTrue(reading.resolving)
        assertEquals(BotSessionSpec("r2"), reading.spec)
        assertEquals("agent-a2", reading.label)
        assertFalse(reading.canSwitch)
        assertEquals(listOf("runs", "agents"), fake.calls)
        // while it reads, no model is chosen and no plan read
        model.toggleModels()
        model.chooseModel("other")
        assertFalse(model.ui.switch!!.choosing)
        assertEquals(BotSessionSpec("r2"), model.ui.switch!!.spec)

        fake.answer("runs", BotRead.Ok(listOf(run("r1", device = here), run("r2"))))
        drain()
        // it waits for both reads
        assertNull(model.ui.selected)
        assertTrue(model.ui.switch!!.resolving)
        fake.answer("agents", BotRead.Ok(listOf(agent("a1", run = "r1"), agent("a2", run = "r2"))))
        drain()
        assertEquals("a2", model.ui.selected)
        assertNull(model.ui.switch)
        assertEquals(listOf("runs", "agents"), fake.calls)
    }

    @Test
    fun aRunACardOpensOpensSwitchForTheNewestRunOfItsSession() {
        bind()
        model.openRun("r1", "limiter-fix")
        fake.answer("runs", BotRead.Ok(listOf(run("r3", label = "limiter-fix-2", continues = "r1"), run("r1", label = "limiter-fix"))))
        fake.answer("agents", BotRead.Ok(listOf<BotHarnessAgent>()))
        drain()
        val sheet = model.ui.switch!!
        assertFalse(sheet.resolving)
        assertEquals(BotSessionSpec("r3"), sheet.spec)
        assertEquals("limiter-fix-2", sheet.label)
        assertTrue(fake.calls.containsAll(listOf("models", "plan:r3:")))
        assertFalse(fake.calls.contains("plan:r1:"))
        fake.answer("plan:r3:", BotRead.Ok(plan("r3")))
        drain()
        assertTrue(model.ui.switch!!.canSwitch)
        model.switch()
        fake.answer("continue:r3:", BotRead.Ok(BotSessionContinued("r4", "a9")))
        drain()
        assertNull(model.ui.switch)
        assertEquals("a9", model.ui.selected)
    }

    @Test
    fun anOpenedRunIsPlacedOnlyByReadsAskedAfterIt() {
        bind()
        model.show(BotSessionListScreenModel.PAGE_HARNESSES)
        model.show(BotSessionListScreenModel.PAGE_LIST)
        model.openRun("r2", "agent-a2")
        // the reads under way were asked before it: each is asked again once it answers
        assertEquals(1, fake.waiting("runs"))
        assertEquals(1, fake.waiting("agents"))
        fake.answer("runs", BotRead.Ok(listOf(run("r2"))))
        fake.answer("agents", BotRead.Ok(listOf<BotHarnessAgent>()))
        drain()
        // the older reads say no agent here holds r2: nothing opens on them
        assertTrue(model.ui.switch!!.resolving)
        assertFalse(fake.calls.any { it.startsWith("plan:") })
        assertEquals(1, fake.waiting("runs"))
        assertEquals(1, fake.waiting("agents"))
        fake.answer("runs", BotRead.Ok(listOf(run("r2"))))
        fake.answer("agents", BotRead.Ok(listOf(agent("a2", run = "r2"))))
        drain()
        assertEquals("a2", model.ui.selected)
        assertNull(model.ui.switch)
    }

    @Test
    fun anOpenedRunWhoseAgentsOrHistoryCantBeReadCantBeSwitchedInto() {
        bind()
        model.openRun("r2", "agent-a2")
        fake.answer("runs", BotRead.Ok(listOf(run("r2"))))
        fake.answer("agents", BotRead.Failed("vault unreachable"))
        drain()
        val sheet = model.ui.switch!!
        assertFalse(sheet.resolving)
        assertEquals("", sheet.refusal)
        assertFalse(sheet.canSwitch)
        assertNull(model.ui.selected)

        // no Harness open: the same
        model.openRun("r2", "agent-a2")
        fake.answer("runs", BotRead.Ok(null))
        fake.answer("agents", BotRead.Ok(null))
        drain()
        assertEquals("", model.ui.switch!!.refusal)
        assertNull(model.ui.selected)

        // no history: an agent here that runs the very run is still taken, but no other is guessed
        model.openRun("r2", "agent-a2")
        fake.answer("runs", BotRead.Failed(""))
        fake.answer("agents", BotRead.Ok(listOf(agent("a2", run = "r2"))))
        drain()
        assertEquals("a2", model.ui.selected)
        model.selectedTaken()
        model.openRun("r1", "agent-a1")
        fake.answer("runs", BotRead.Failed(""))
        fake.answer("agents", BotRead.Ok(listOf(agent("a2", run = "r2"))))
        drain()
        assertEquals("", model.ui.switch!!.refusal)
        assertNull(model.ui.selected)
        assertFalse(fake.calls.any { it.startsWith("plan:") || it.startsWith("continue:") })
    }

    @Test
    fun aMissingHistoryRowCannotSupplyAFreeClaimOrAnIndirectSwitch() {
        bind()
        model.openRun("r7", "limiter-fix")
        fake.answer("runs", BotRead.Ok(listOf(run("r1"))))
        fake.answer("agents", BotRead.Ok(listOf<BotHarnessAgent>()))
        drain()
        val sheet = model.ui.switch!!
        assertFalse(sheet.resolving)
        assertEquals(BotSessionSpec("r7"), sheet.spec)
        assertEquals("limiter-fix", sheet.label)
        assertEquals("", sheet.refusal)
        assertFalse(sheet.canSwitch)
        model.toggleModels()
        model.chooseModel("other")
        model.switch()
        drain()
        assertEquals(0, fake.waiting("models"))
        assertFalse(fake.calls.any { it.startsWith("plan:") || it.startsWith("continue:") })
    }

    @Test
    fun theSheetSaysWhereThePlanSaysTheSessionLastRan() {
        bind()
        model.openRun("r7", "limiter-fix")
        fake.answer("runs", BotRead.Ok(listOf(run("r7", label = "limiter-fix"))))
        fake.answer("agents", BotRead.Ok(listOf<BotHarnessAgent>()))
        drain()
        assertFalse(model.ui.switch!!.here)
        fake.answer("plan:r7:", BotRead.Ok(plan("r7").copy(writer = here)))
        drain()
        assertTrue(model.ui.switch!!.here)
        // and on T9, a row's place gives way to the plan's
        model.dismissSwitch()
        showList()
        assertTrue(row("r1").here)
        model.choose(row("r3"))
        fake.answer("plan:r3:", BotRead.Ok(plan("r3").copy(writer = here)))
        drain()
        assertTrue(model.ui.switch!!.here)
    }

    @Test
    fun aDismissedOpeningOpensNothingWhenItsReadsAnswer() {
        bind()
        model.openRun("r2", "agent-a2")
        model.dismissSwitch()
        assertNull(model.ui.switch)
        fake.answer("runs", BotRead.Ok(listOf(run("r2"))))
        fake.answer("agents", BotRead.Ok(listOf(agent("a2", run = "r2"))))
        drain()
        assertNull(model.ui.selected)
        assertNull(model.ui.switch)
    }

    @Test
    fun aRunOpenedBeforeAPauseIsPlacedByWhatIsReadOnReturn() {
        bind()
        model.openRun("r2", "agent-a2")
        model.setTarget(SidecarHostState.Paused, "s1") { error("the same binding opens nothing") }
        fake.answer("runs", BotRead.Ok(listOf(run("r2"))))
        fake.answer("agents", BotRead.Ok(listOf<BotHarnessAgent>()))
        drain()
        // nothing opens while the sidecar doesn't run, and nothing is opened from it
        assertTrue(model.ui.switch!!.resolving)
        assertFalse(fake.calls.any { it.startsWith("plan:") })
        model.openRun("r9", "other")
        assertEquals(BotSessionSpec("r2"), model.ui.switch!!.spec)

        model.setTarget(SidecarHostState.Online, "s1") { error("the same binding opens nothing") }
        assertEquals(1, fake.waiting("runs"))
        assertEquals(1, fake.waiting("agents"))
        fake.answer("runs", BotRead.Ok(listOf(run("r2"))))
        fake.answer("agents", BotRead.Ok(listOf(agent("a2", run = "r2"))))
        drain()
        assertEquals("a2", model.ui.selected)
        assertNull(model.ui.switch)
    }

    @Test
    fun aSignOutDropsAnOpeningUnderWay() {
        bind()
        model.openRun("r2", "agent-a2")
        model.setTarget(SidecarHostState.NotSignedIn, null, null)
        assertNull(model.ui.switch)
        fake.answer("runs", BotRead.Ok(listOf(run("r2"))))
        fake.answer("agents", BotRead.Ok(listOf(agent("a2", run = "r2"))))
        drain()
        assertNull(model.ui.selected)
        assertNull(model.ui.switch)
    }

    @Test
    fun closeDropsEveryAnswerAfterIt() {
        bind()
        model.show(BotSessionListScreenModel.PAGE_LIST)
        model.close()
        assertTrue(fake.closed)
        fake.answer("runs", BotRead.Ok(listOf(run("r1"))))
        fake.answer("agents", BotRead.Ok(listOf<BotHarnessAgent>()))
        drain()
        assertEquals(BotSessionPart.Loading, model.ui.sessions)
    }

    @Test
    fun heldClaimsCannotBeSwitchedOrPromotedThroughAnotherCard() {
        bind()
        model.show(BotSessionListScreenModel.PAGE_LIST)
        val holder = "device:$elsewhere"
        val held = run("r3").copy(claim = BotSessionClaim.Held(holder))
        fake.answer("runs", BotRead.Ok(listOf(held)))
        fake.answer("agents", BotRead.Ok(emptyList<BotHarnessAgent>()))
        drain()
        val displayed = row("r3")
        assertEquals(BotSessionAction.JOIN, displayed.action)
        model.choose(displayed.copy(action = BotSessionAction.SWITCH))
        model.choose(displayed.copy(holder = "device:$here"))
        assertNull(model.ui.switch)
        assertNull(model.ui.joined)
        model.choose(displayed)
        assertTrue(model.ui.joined!!.ended)
        model.hide(BotSessionListScreenModel.PAGE_LIST)
        assertNull(model.ui.joined)
        assertEquals(listOf("runs", "agents", "join:r3:$holder"), fake.calls)
        model.openRun("r3", "agent")
        fake.answer("runs", BotRead.Ok(listOf(held)))
        fake.answer("agents", BotRead.Ok(emptyList<BotHarnessAgent>()))
        drain()
        assertFalse(model.ui.switch!!.canSwitch)
        assertFalse(fake.calls.any { it.startsWith("plan:") || it.startsWith("continue:") })
    }
}
