package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.review.ApprovalFile
import com.bringyour.network.ui.bot.review.ApprovalFiles
import com.bringyour.network.ui.bot.review.ApprovalFilesShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T1's state machine over a fake controller and a scripted model: every
 * call is recorded and answered by the test, and every event is one the
 * script emits, the way the sdk's Harness would. Nothing here loads the sdk.
 */
class BotRunScreenModelTest {

    private class FakeSidecar(val owner: String)

    private class FakeController(override val owner: String, val listener: BotRunListener) : BotRunController {
        val calls = mutableListOf<String>()
        val harnessOpened = ArrayDeque<(BotRead<Unit>) -> Unit>()
        val agentsAsked = ArrayDeque<(BotRead<List<BotHarnessAgent>>) -> Unit>()
        val newAgents = ArrayDeque<(BotRead<String>) -> Unit>()
        val sends = ArrayDeque<(BotRead<Unit>) -> Unit>()
        val modelsAsked = ArrayDeque<(BotRead<BotModels>) -> Unit>()
        val approvalsAsked = ArrayDeque<(BotRead<List<BotPendingApproval>>) -> Unit>()
        val decisions = ArrayDeque<(SidecarAnswer) -> Unit>()
        val disclosuresAsked = ArrayDeque<(BotRead<List<BotDisclosure>>) -> Unit>()
        val acks = ArrayDeque<(SidecarAnswer) -> Unit>()
        val responses = ArrayDeque<(BotRead<Unit>) -> Unit>()
        var closed = false

        override fun openHarness(foreground: Boolean, answer: (BotRead<Unit>) -> Unit) {
            calls += "openHarness $foreground"
            harnessOpened += answer
        }

        override fun setForeground(foreground: Boolean) {
            calls += "setForeground $foreground"
        }

        override fun harnessAgents(answer: (BotRead<List<BotHarnessAgent>>) -> Unit) {
            agentsAsked += answer
        }

        override fun newAgent(model: String, task: String, answer: (BotRead<String>) -> Unit) {
            calls += "newAgent $task $model".trim()
            newAgents += answer
        }

        override fun prompt(agentId: String, text: String, answer: (BotRead<Unit>) -> Unit) {
            calls += "prompt $agentId $text"
            sends += answer
        }

        override fun steer(agentId: String, text: String, answer: (BotRead<Unit>) -> Unit) {
            calls += "steer $agentId $text"
            sends += answer
        }

        override fun followUp(agentId: String, text: String, answer: (BotRead<Unit>) -> Unit) {
            calls += "followUp $agentId $text"
            sends += answer
        }

        override fun abort(agentId: String) {
            calls += "abort $agentId"
        }

        override fun modelSwitchCost(agentId: String, model: String, answer: (BotRead<BotModelSwitch>) -> Unit) {
            calls += "quote $agentId $model"
            answer(BotRead.Ok(BotModelSwitch("chutes-qwen3.8-27b-medium", model, 79_360, 80, 0, 1_000)))
        }

        override fun setModel(agentId: String, model: String, answer: (BotRead<Unit>) -> Unit) {
            calls += "setModel $agentId $model"
            sends += answer
        }

        override fun compact(agentId: String, focus: String, answer: (BotRead<Unit>) -> Unit) {
            calls += "compact $agentId $focus"
            sends += answer
        }

        override fun respondUi(requestId: String, answer: BotUiAnswer, done: (BotRead<Unit>) -> Unit) {
            calls += "respondUi $requestId $answer"
            responses += done
        }

        override fun models(answer: (BotRead<BotModels>) -> Unit) {
            modelsAsked += answer
        }

        override fun memberAgents(answer: (BotRead<BotAgentCount>) -> Unit) = answer(BotRead.Ok(BotAgentCount(5, waiting = true)))

        override fun balance(answer: (BotRead<BotBalance>) -> Unit) = answer(BotRead.Ok(BotBalance(12_400_000_000)))

        override fun pendingApprovals(answer: (BotRead<List<BotPendingApproval>>) -> Unit) {
            approvalsAsked += answer
        }

        override fun decide(approvalId: String, decision: String, answer: (SidecarAnswer) -> Unit) {
            calls += "decide $approvalId $decision"
            decisions += answer
        }

        override fun disclosures(answer: (BotRead<List<BotDisclosure>>) -> Unit) {
            disclosuresAsked += answer
        }

        override fun ackDisclosureShown(disclosure: BotDisclosure, answer: (SidecarAnswer) -> Unit) {
            calls += "ack ${disclosure.id} ${disclosure.version} ${disclosure.revision} ${disclosure.locale}"
            acks += answer
        }

        val cards = mutableListOf<(BotRead<BotDeadlineCard>) -> Unit>()
        val edits = mutableListOf<Pair<BotDeadlineAction, (BotRead<Unit>) -> Unit>>()

        override fun runCard(agentId: String, answer: (BotRead<BotDeadlineCard>) -> Unit) {
            cards.add(answer)
        }

        override fun changeDeadline(action: BotDeadlineAction, answer: (BotRead<Unit>) -> Unit) {
            edits.add(action to answer)
        }

        val workAsked = ArrayDeque<Pair<BotWorkPair, (BotRunWorkSource?) -> Unit>>()

        override fun work(pair: BotWorkPair, answer: (BotRunWorkSource?) -> Unit) {
            workAsked += pair to answer
        }

        override fun close() {
            closed = true
        }

        fun emit(json: String) = listener.onEvent(json)
    }

    // a session's Work as the sdk's Harness.Work would give it: each observation held until the test answers it
    private class FakeWorkSource(override val pair: BotWorkPair) : BotRunWorkSource {
        val bars = mutableListOf<(BotWorkMessage) -> Unit>()
        var barsClosed = 0
        val plans = mutableListOf<(String) -> Unit>()
        var plansClosed = 0

        override fun current() = true

        override fun subscribe(deliver: (BotWorkMessage) -> Unit): AutoCloseable {
            bars += deliver
            return AutoCloseable { barsClosed += 1 }
        }

        override fun subscribeStates(onState: (String) -> Unit, onWithdraw: () -> Unit): AutoCloseable {
            plans += onState
            return AutoCloseable { plansClosed += 1 }
        }
    }

    private val settings = BotRunSettings.default()
    private val opened = mutableListOf<FakeController>()
    // posted blocks run in order when the test says, as the main thread would
    private val posted = ArrayDeque<() -> Unit>()

    private val files = mutableListOf<Pair<String, String>>()
    private var firstPassNotices = 0
    private val model = BotRunScreenModel<FakeSidecar>(
        openFile = { words, agent -> files.add(words to agent) },
        openController = { sidecar, listener -> FakeController(sidecar.owner, listener).also { opened += it } },
        decode = BotEvents::decode,
        post = { posted += it },
        settings = settings,
        firstPass = { firstPassNotices++ },
    )

    private fun run() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    private val controller get() = opened.last()

    private val models = BotModels(
        defaultModel = "chutes-qwen3.8-27b-medium",
        allow = null,
        teeOnly = false,
        entries = listOf(
            BotModelEntry("chutes-qwen3.8-27b-medium", listOf("chutes-qwen3.8-27b-medium"), "chutes-qwen3.8-27b", "chutes", "A1", listOf("medium"), 128_000, "", ""),
            BotModelEntry("local-gemma-4-e2b-off", listOf("local-gemma-4-e2b-off"), "", "local", "local", listOf("off"), 32_000, "", ""),
        ),
    )

    private fun agent(running: Boolean = false, tokens: Long = 79_360) =
        BotHarnessAgent("a1", "limiter-fix", "chutes-qwen3.8-27b-medium", "r1", running, tainted = false, contextTokens = tokens, contextWindow = 128_000)

    // the host online with one sidecar, the Harness open, its reads answered
    private fun openRun(owner: String = "owner-1") {
        model.setForeground(true)
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar(owner))
        run()
        controller.harnessOpened.removeFirst()(BotRead.Ok(Unit))
        run()
        controller.modelsAsked.removeFirst()(BotRead.Ok(models))
        controller.approvalsAsked.removeFirst()(BotRead.Ok(listOf()))
        controller.disclosuresAsked.removeFirst()(BotRead.Ok(listOf()))
        controller.agentsAsked.removeFirst()(BotRead.Ok(listOf()))
        run()
    }

    // the first message: an agent on the default model, then the prompt
    private fun startSession(text: String = "Fix the flaky limiter test") {
        model.editDraft(text)
        model.send()
        run()
        controller.newAgents.removeFirst()(BotRead.Ok("a1"))
        run()
        controller.agentsAsked.removeFirst()(BotRead.Ok(listOf(agent(running = true))))
        controller.sends.removeFirst()(BotRead.Ok(Unit))
        run()
    }

    private fun attachedModels() = BotRunJson.models(
        """{"default":"harness/claude/opus","tee_only":true,"mcp_read_rule":"tee_only"}""",
        """{
            "entries":[
                {"name":"harness/claude/opus","label":"none","kind":"attached","provider":"harness:claude"},
                {"name":"local-gemma-off","label":"local","kind":"local","signed":true,"local":{"state":"whole"}}
            ],
            "recommended":"local-gemma-off"
        }""",
    )

    private fun changedModels(next: BotModels) {
        controller.listener.onModelsChanged()
        run()
        controller.modelsAsked.removeFirst()(BotRead.Ok(next))
        run()
    }

    @Test
    fun attachedPillDoesNotDispatchOrReplaceTheChosenModelWithoutASeparateTap() {
        openRun()
        val held = attachedModels()
        changedModels(held)
        val shown = requireNotNull(model.ui.attachedHold)
        assertEquals(AttachedHold.TEE_ONLY, shown.reason)
        assertEquals("local-gemma-off", shown.local)
        assertEquals(listOf(shown.local), held.choices.map { it.name })
        model.editDraft("Fix this locally")
        model.send()
        model.queue()
        run()
        assertEquals("Fix this locally", model.draft)
        assertTrue(controller.newAgents.isEmpty() && controller.sends.isEmpty())
        val current = requireNotNull(model.ui.attachedHold)
        model.chooseLocal(current)
        controller.modelsAsked.removeFirst()(BotRead.Ok(held))
        run()
        assertEquals("local-gemma-off", model.ui.canonicalModel)
        assertEquals("Fix this locally", model.draft)
        assertTrue(controller.newAgents.isEmpty() && controller.sends.isEmpty())
        model.send()
        run()
        assertEquals("newAgent chat local-gemma-off", controller.calls.last())
    }

    @Test
    fun attachedPillRechecksLocalAvailabilityAndKeepsDraftPrivateAcrossOwnerChanges() {
        openRun()
        val held = attachedModels().copy(teeOnly = false, teamFloor = true)
        changedModels(held)
        val shown = requireNotNull(model.ui.attachedHold)
        assertEquals(AttachedHold.TEAM, shown.reason)
        model.chooseLocal(shown)
        controller.modelsAsked.removeFirst()(BotRead.Ok(held.copy(allow = emptyList())))
        run()
        assertTrue(model.ui.attachedHold?.local == null)
        assertEquals(held.defaultModel, model.ui.canonicalModel)
        changedModels(held)
        model.editDraft("Keep on the original device")
        model.chooseLocal(requireNotNull(model.ui.attachedHold))
        val late = controller.modelsAsked.removeFirst()
        model.setSidecar(FakeSidecar("owner-2"))
        late(BotRead.Ok(held))
        run()
        assertEquals("", model.draft)
        assertTrue(model.ui.attachedHold == null)
        assertTrue(controller.newAgents.isEmpty() && controller.sends.isEmpty())
    }

    @Test
    fun itOpensTheHarnessInTheForegroundAndFillsThePills() {
        openRun()
        assertEquals(listOf("openHarness true", "setForeground true"), controller.calls)
        val ui = model.ui
        assertEquals(BotRunBody.Open, ui.body)
        assertTrue(ui.ready)
        assertEquals(BotModelPill("qwen3.8-27b", BotAssurance.TEE), ui.model)
        assertEquals(BotAgentCount(5, waiting = true), ui.agents)
        assertEquals(12_400_000_000, ui.balanceNanoUsd)
        assertNull(ui.session)
    }

    @Test
    fun aHarnessThatCannotOpenSaysWhyAndTriesAgain() {
        model.setForeground(true)
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar("owner-1"))
        controller.harnessOpened.removeFirst()(BotRead.Failed("no workspace"))
        run()
        assertEquals(BotRunBody.Failed("no workspace"), model.ui.body)
        assertFalse(model.ui.ready)
        model.retry()
        assertEquals(BotRunBody.Opening, model.ui.body)
        assertEquals("openHarness true", controller.calls.last())
    }

    @Test
    fun theFirstMessageResolvesTheChatPickOnTheHostThenPrompts() {
        openRun()
        startSession()
        assertEquals(
            listOf("newAgent chat", "prompt a1 Fix the flaky limiter test"),
            controller.calls.drop(2),
        )
        assertEquals("", model.draft)
        assertEquals(BotSessionPill("limiter-fix", 62, warn = false), model.ui.session)
    }

    @Test
    fun theRunsEventsFoldIntoItsTerminal() {
        openRun()
        startSession()
        controller.emit("""{"type":"agent_start","agent":"a1"}""")
        controller.emit("""{"type":"message_start","agent":"a1","message":{"role":"user","content":"Fix the flaky limiter test"}}""")
        controller.emit("""{"type":"message_end","agent":"a1","message":{"role":"assistant","model":"chutes-qwen3.8-27b-medium","content":[{"type":"text","text":"On it."}]}}""")
        // another agent's events are its own
        controller.emit("""{"type":"message_start","agent":"other","message":{"role":"user","content":"elsewhere"}}""")
        run()
        val terminal = model.ui.terminal
        assertTrue(terminal.running)
        assertEquals(
            listOf("Fix the flaky limiter test", "On it."),
            terminal.entries.mapNotNull {
                (it as? BotTerminalEntry.Prompt)?.text ?: (it as? BotTerminalEntry.Assistant)?.text
            },
        )
    }

    @Test
    fun whileTheAgentWorksSendSteersQueueFollowsUpAndStopAborts() {
        openRun()
        startSession()
        controller.emit("""{"type":"agent_start","agent":"a1"}""")
        run()
        model.editDraft("use the fake clock")
        model.send()
        run()
        assertEquals("steer a1 use the fake clock", controller.calls.last())
        controller.sends.removeFirst()(BotRead.Ok(Unit))
        run()
        model.editDraft("then open a PR")
        model.queue()
        assertEquals("followUp a1 then open a PR", controller.calls.last())
        controller.sends.removeFirst()(BotRead.Failed("queue full"))
        run()
        // the message stays, with why
        assertEquals("then open a PR", model.draft)
        assertEquals(BotRunNotice.Failed(BotFailure.SEND, "queue full"), model.ui.notice)
        model.abort()
        assertEquals("abort a1", controller.calls.last())
        controller.emit("""{"type":"agent_settled","agent":"a1","aborted":true}""")
        run()
        assertFalse(model.ui.terminal.running)
        model.send()
        assertEquals("prompt a1 then open a PR", controller.calls.last())
    }

    @Test
    fun openUsesTheCurrentWorkspaceWithoutPromptingTheModel() {
        openRun()
        startSession()
        val before = controller.calls.toList()
        model.editDraft("/open budget notes")
        model.send()
        assertEquals(listOf("budget notes" to "a1"), files)
        assertEquals("", model.draft)
        assertEquals(before, controller.calls)
        assertEquals("a1", model.ui.sessionAgent)
    }

    @Test
    fun slashCommandsStartAnewCompactAndChangeTheModel() {
        openRun()
        startSession()
        model.editDraft("/compact the limiter only")
        model.send()
        val sheet = model.ui.sheet as BotRunSheet.Compact
        assertEquals(BotRunSheet.Compact("a1", 79_360, 128_000, "the limiter only"), sheet)
        assertEquals("", model.draft)
        model.compact()
        assertEquals("compact a1 the limiter only", controller.calls.last())
        controller.sends.removeFirst()(BotRead.Ok(Unit))
        run()
        assertNull(model.ui.sheet)

        model.editDraft("/model local-gemma-4-e2b-off")
        model.send()
        assertEquals("quote a1 local-gemma-4-e2b-off", controller.calls.last())
        run()
        val switch = (model.ui.sheet as BotRunSheet.Models).quote!!
        assertEquals(80, switch.cached)
        assertEquals(79_360L, switch.tokens)
        model.chooseModel(switch.to)
        assertEquals("setModel a1 local-gemma-4-e2b-off", controller.calls.last())
        controller.sends.removeFirst()(BotRead.Ok(Unit))
        run()

        model.editDraft("/model nothing-like-it")
        model.send()
        assertEquals(BotRunNotice.UnknownModel("nothing-like-it"), model.ui.notice)

        model.editDraft("/sessions")
        model.send()
        assertEquals(BotRunNotice.UnknownCommand("/sessions"), model.ui.notice)
        // an unknown command stays in the field
        assertEquals("/sessions", model.draft)

        model.command(BotSlash.New)
        assertNull(model.ui.session)
        assertTrue(model.ui.terminal.entries.isEmpty())
        // with no session, /model chooses the next one's, and /compact has nothing to compact
        model.command(BotSlash.Model("local-gemma-4-e2b-off"))
        assertEquals(BotRunNotice.NextModel("local-gemma-4-e2b-off"), model.ui.notice)
        assertEquals(BotModelPill("gemma-4-e2b", BotAssurance.LOCAL), model.ui.model)
        model.command(BotSlash.Compact(""))
        assertEquals(BotRunNotice.NoSession, model.ui.notice)
        model.editDraft("hello")
        model.send()
        assertEquals("newAgent chat local-gemma-4-e2b-off", controller.calls.last())
    }

    // The summary takes as long as its model works. Stop ends it, on the sheet and, once the sheet is away, in the composer,
    // and the end the person asked for is no error.
    @Test
    fun stopEndsTheSummaryBeingMade() {
        openRun()
        startSession()
        controller.emit("""{"type":"agent_settled","agent":"a1"}""")
        run()
        model.command(BotSlash.Compact(""))
        model.compact()
        assertTrue((model.ui.sheet as BotRunSheet.Compact).compacting)
        model.abort()
        assertEquals("abort a1", controller.calls.last())
        controller.sends.removeFirst()(BotRead.Failed("the summary was stopped"))
        run()
        val stopped = model.ui.sheet as BotRunSheet.Compact
        assertFalse(stopped.compacting)
        assertNull(stopped.error)

        // one that fails by itself says why
        model.compact()
        controller.sends.removeFirst()(BotRead.Failed("nothing to compact"))
        run()
        assertEquals("nothing to compact", (model.ui.sheet as BotRunSheet.Compact).error)

        model.compact()
        controller.emit("""{"type":"compaction_start","agent":"a1","reason":"manual"}""")
        run()
        model.dismissSheet()
        val asked = controller.calls.count { it == "abort a1" }
        model.abort()
        assertEquals(asked + 1, controller.calls.count { it == "abort a1" })
        controller.emit("""{"type":"compaction_end","agent":"a1","reason":"manual","aborted":true}""")
        controller.sends.removeFirst()(BotRead.Failed("the summary was stopped"))
        run()
        // idle again, there is nothing to stop
        model.abort()
        assertEquals(asked + 1, controller.calls.count { it == "abort a1" })
    }

    @Test
    fun anApprovalIsDecidedHereOnlyWhereThisDeviceMayDecideIt() {
        openRun()
        startSession()
        controller.emit("""{"type":"approval_pending","agent":"a1","approvalId":"p1","kind":"send","text":"run's text","evidence":[],"tainted":false}""")
        run()
        // before GetPending answers, the card waits on another device
        assertTrue(model.ui.decidable.isEmpty())
        model.decide("p1", approve = true)
        assertFalse(controller.calls.last().startsWith("decide"))
        controller.approvalsAsked.removeFirst()(
            BotRead.Ok(listOf(BotPendingApproval("p1", "send", "send mail to sam", setOf("approve", "deny")))),
        )
        run()
        assertEquals("send mail to sam", model.ui.decidable.getValue("p1").text)
        model.decide("p1", approve = true)
        assertEquals("decide p1 approve", controller.calls.last())
        assertEquals(setOf("p1"), model.ui.deciding)
        controller.decisions.removeFirst()(SidecarAnswer.Refused("expired", "the approval expired"))
        run()
        assertEquals(BotRunNotice.Failed(BotFailure.DECIDE, "the approval expired"), model.ui.notice)
        assertTrue(model.ui.deciding.isEmpty())
    }

    @Test
    fun anAnswerThatHasNotGoneOutIsSaidOnItsCardAndTakesNoOther() {
        openRun()
        startSession()
        controller.emit("""{"type":"approval_pending","agent":"a1","approvalId":"p1","kind":"send","text":"run's text","evidence":[],"tainted":false}""")
        run()
        controller.approvalsAsked.removeFirst()(
            BotRead.Ok(listOf(BotPendingApproval("p1", "send", "send mail to sam", setOf(), answerUnsent = true))),
        )
        run()
        // not the card of a request that another device answers
        assertTrue(model.ui.decidable.getValue("p1").answerUnsent)
        val before = controller.calls.toList()
        model.decide("p1", approve = false)
        assertEquals(before, controller.calls)
        assertTrue(model.ui.deciding.isEmpty())
        assertTrue(controller.decisions.isEmpty())
    }

    @Test
    fun aMessageWithFilesIsApprovedOnItsCardOnlyOnceEachWasSeenWhole() {
        openRun()
        startSession()
        controller.emit("""{"type":"approval_pending","agent":"a1","approvalId":"p1","kind":"support_send","text":"run's text","evidence":[],"tainted":false}""")
        run()
        val picture = ApprovalFile(0, "screen.png", 4_000, "bb", inText = false)
        val files = ApprovalFiles("p1", listOf(picture), withheld = false, ApprovalFilesShown()) { _, answer -> answer(null) }
        controller.approvalsAsked.removeFirst()(
            BotRead.Ok(listOf(BotPendingApproval("p1", "request", "the message", setOf("approve", "deny"), files = files))),
        )
        run()
        model.decide("p1", approve = true)
        assertTrue(model.ui.deciding.isEmpty())
        assertTrue(controller.decisions.isEmpty())
        files.showed(picture)
        model.decide("p1", approve = true)
        assertEquals("decide p1 approve", controller.calls.last())
    }

    @Test
    fun aDisclosureIsReadAtTheVersionAskedAndAcknowledgedAsShown() {
        openRun()
        startSession()
        controller.emit("""{"type":"ui_request","agent":"a1","id":"u1","method":"disclosure","disclosureId":"search:parallel","disclosureVersion":3}""")
        run()
        // the policy's text at another version is not the one asked for
        controller.disclosuresAsked.removeFirst()(
            BotRead.Ok(listOf(BotDisclosure("search:parallel", 2, 0, "en", "old", listOf(), listOf(), 0))),
        )
        run()
        model.openDisclosure("u1")
        assertNull(model.ui.sheet)
        val shown = BotDisclosure("search:parallel", 3, 1, "en", "Parallel and Vercel read this search", listOf("your query"), listOf(), 2)
        controller.disclosuresAsked.removeFirst()(BotRead.Ok(listOf(shown)))
        run()
        model.openDisclosure("u1")
        assertEquals(BotRunSheet.Disclosure("u1", shown), model.ui.sheet)
        model.acknowledge()
        assertEquals("ack search:parallel 3 1 en", controller.calls.last())
        controller.acks.removeFirst()(SidecarAnswer.Done(""))
        run()
        assertNull(model.ui.sheet)
        controller.emit("""{"type":"ui_response","agent":"a1","id":"u1","acknowledged":true}""")
        run()
        assertTrue(model.ui.terminal.openRequests.isEmpty())
    }

    @Test
    fun aDialogsAnswerGoesThroughRespondUi() {
        openRun()
        startSession()
        controller.emit("""{"type":"ui_request","agent":"a1","id":"u2","method":"select","title":"The model failed","options":["retry","local"]}""")
        run()
        model.answer("u2", BotUiAnswer(value = "retry"))
        assertEquals("respondUi u2 BotUiAnswer(value=retry, confirmed=null, cancelled=false)", controller.calls.last())
        assertEquals(setOf("u2"), model.ui.answering)
        // a second tap waits for the first
        model.answer("u2", BotUiAnswer(value = "local"))
        assertEquals(1, controller.calls.count { it.startsWith("respondUi") })
        controller.emit("""{"type":"ui_response","agent":"a1","id":"u2","value":"retry"}""")
        run()
        assertTrue(model.ui.answering.isEmpty())
        assertTrue(model.ui.terminal.openRequests.isEmpty())
    }

    @Test
    fun theForegroundReachesTheHarness() {
        openRun()
        model.setForeground(false)
        model.setForeground(true)
        assertEquals(listOf("setForeground false", "setForeground true"), controller.calls.takeLast(2))
    }

    @Test
    fun aBackgroundEndsTheSessionAndKeepsWhatItShowed() {
        openRun()
        startSession()
        controller.emit("""{"type":"message_start","agent":"a1","message":{"role":"user","content":"Fix the flaky limiter test"}}""")
        run()
        val first = controller
        model.setForeground(false)
        model.setHost(SidecarHostState.Paused)
        model.setSidecar(null)
        assertTrue(first.closed)
        // a late answer of the closed controller is dropped
        first.emit("""{"type":"message_start","agent":"a1","message":{"role":"user","content":"late"}}""")
        run()
        val held = model.ui.terminal.entries
        assertEquals(BotLineKind.ENDED, (held.last() as BotTerminalEntry.Line).kind)
        assertFalse(held.any { (it as? BotTerminalEntry.Prompt)?.text == "late" })
        assertFalse(model.ui.ready)
        // back in the foreground, the same person: a new Harness, the ended run still shown
        openRun()
        assertEquals(2, opened.size)
        assertNull(model.ui.session)
        assertEquals(BotLineKind.ENDED, (model.ui.terminal.entries.last() as BotTerminalEntry.Line).kind)
        model.editDraft("again")
        model.send()
        assertEquals("newAgent chat", controller.calls.last())
    }

    @Test
    fun anotherPersonsSidecarForgetsEverything() {
        openRun()
        startSession()
        model.editDraft("half written")
        model.setSidecar(null)
        openRun(owner = "owner-2")
        assertTrue(model.ui.terminal.entries.isEmpty())
        assertEquals("", model.draft)
        model.setHost(SidecarHostState.NotSignedIn)
        assertTrue(model.ui.body is BotRunBody.Host)
        assertNull(model.ui.balanceNanoUsd)
    }

    // the sdk's agents and runs are UUIDs; the Work of a session is read only for those
    private val workAgent = "6f1d3c2a-8b4e-4f7a-9c1d-2e3f4a5b6c7d"
    private val workRun = "0a9b8c7d-6e5f-4a3b-8c2d-1e0f9a8b7c6d"
    private val workPair = BotWorkPair(workAgent, workRun)

    private fun startWorkSession() {
        model.editDraft("Fix the flaky limiter test")
        model.send()
        run()
        controller.newAgents.removeFirst()(BotRead.Ok(workAgent))
        run()
        controller.agentsAsked.removeFirst()(
            BotRead.Ok(listOf(agent(running = true).copy(agent = workAgent, run = workRun))),
        )
        controller.sends.removeFirst()(BotRead.Ok(Unit))
        run()
    }

    private val snapshot = BotWorkSnapshot(
        agent = workAgent,
        run = workRun,
        revision = 2uL,
        progressRevision = 1uL,
        work = BotWorkReport(
            goal = "Fix the flaky limiter test",
            goalRevision = 1uL,
            revision = 2uL,
            steps = listOf(
                BotWorkStep("repro", "Reproduce the flake", BotWorkStepState.Done),
                BotWorkStep("fix", "Use the fake clock", BotWorkStepState.Doing),
            ),
        ),
        progress = BotWorkProgress(BotWorkKind.Steps, done = 1, failed = 0, skipped = 0, open = 1, total = 2, fraction = 0.5),
        activity = BotWorkActivity(BotWorkBusy.Working, "running go test"),
    )

    @Test
    fun deliveryHintRequiresTheExactCheckedCardAndCurrentOwnerBeforeNotifyingOnce() {
        openRun()
        val hint = """{"type":"first_pass","agent":"$workAgent","run":"$workRun"}"""
        val card = BotDeadlineJson.decode(workAgent, """{
            "agent":"$workAgent","clock":{"run":"$workRun","revision":18,"first_ready":"2026-04-01T11:59:00Z"},
            "fit":{},"at":"2026-04-01T12:00:00Z","results":[{"at":"2026-04-01T11:59:00Z","stage":"delivered","checks":"passed","notice":true}]
        }""")
        val result = card.results.single()
        assertTrue(card.canNotify(workPair))
        assertFalse(card.copy(ready = null).canNotify(workPair))
        assertFalse(card.copy(ready = card.observed).canNotify(workPair))
        assertFalse(card.copy(results = listOf(result, result)).canNotify(workPair))
        assertFalse(card.copy(results = listOf(result.copy(delivered = null))).canNotify(workPair))
        assertFalse(card.copy(reviewed = true).canNotify(workPair))
        assertFalse(card.copy(results = listOf(result.copy(check = "failed"))).canNotify(workPair))
        assertFalse(card.copy(results = listOf(result.copy(index = 1))).canNotify(workPair))
        assertFalse(card.copy(results = listOf(result.copy(stage = "checked"))).canNotify(workPair))
        controller.emit("""{"type":"first_pass","agent":"$workAgent","run":"$workRun","withheld":true}""")
        run()
        assertTrue(controller.cards.isEmpty())
        controller.emit(hint)
        run()
        controller.cards.last()(BotRead.Ok(card.copy(results = listOf(result.copy(notice = false)))))
        controller.emit(hint)
        run()
        controller.cards.last()(BotRead.Ok(card.copy(pair = BotWorkPair(workAgent, workAgent))))
        run()
        assertEquals(0, firstPassNotices)
        controller.emit(hint)
        run()
        val stale = controller.cards.last()
        model.setSidecar(null)
        openRun(owner = "owner-2")
        stale(BotRead.Ok(card))
        run()
        assertEquals(0, firstPassNotices)
        controller.emit(hint)
        controller.emit(hint)
        run()
        controller.cards.forEach { it(BotRead.Ok(card)) }
        run()
        controller.emit(hint)
        run()
        assertEquals(1, firstPassNotices)
    }

    @Test
    fun changesUseTheFreshRevisionAndLateResultsCannotReopenAPreviousOwnersCard() {
        openRun()
        startWorkSession()
        val card = BotDeadlineJson.decode(workAgent, """{
            "agent":"$workAgent","clock":{"run":"$workRun","revision":18},
            "fit":{},"at":"2026-04-01T12:00:00Z"
        }""")
        controller.emit("""{"type":"deadline","agent":"$workAgent"}""")
        run()
        val first = controller.cards.last()
        controller.emit("""{"type":"first_pass","agent":"$workAgent"}""")
        run()
        val now = card.copy(revision = 19)
        controller.cards.last()(BotRead.Ok(now))
        first(BotRead.Ok(card))
        run()
        assertEquals(now, model.ui.deadline)
        model.deadline(card.action(BotDeadlineAction.Choice.STOP))
        assertTrue(controller.edits.isEmpty())
        val edit = now.action(BotDeadlineAction.Choice.ADD_QUARTER)
        model.deadline(edit)
        model.deadline(edit)
        assertEquals(edit, controller.edits.single().first)
        assertTrue(model.ui.deadlinePending)
        model.select("another-agent")
        controller.edits.single().second(BotRead.Failed("stale failure"))
        run()
        assertNull(model.ui.deadline)
        assertNull(model.ui.deadlineError)
        assertFalse(model.ui.deadlinePending)
    }

    @Test
    fun aRunWhoseIdsAreNotTheSdksReadsNoWork() {
        openRun()
        startSession()
        assertTrue(controller.workAsked.isEmpty())
        assertEquals(BotWorkUi.Hidden, model.work)
        assertNull(model.ui.planOpens)
    }

    @Test
    fun theSessionsWorkIsReadForItsAgentAndTheRunAgentsNames() {
        openRun()
        startWorkSession()
        val (asked, answer) = controller.workAsked.single()
        assertEquals(workPair, asked)
        assertEquals(BotWorkUi.Hidden, model.work)
        val source = FakeWorkSource(workPair)
        answer(source)
        run()
        assertEquals(BotWorkUi.Loading, model.work)
        assertEquals(workPair, model.ui.planOpens)
        source.bars.single()(BotWorkMessage.Snapshot(snapshot))
        run()
        assertEquals(BotWorkUi.Current(snapshot), model.work)
        // the run's events and the reads after them ask nothing more while the session and its run hold
        controller.emit("""{"type":"agent_start","agent":"$workAgent"}""")
        run()
        assertEquals(1, controller.workAsked.size)
        assertEquals(1, source.bars.size)
    }

    @Test
    fun aSourceForAnotherRunOrNoneShowsNoWork() {
        openRun()
        startWorkSession()
        controller.workAsked.single().second(FakeWorkSource(BotWorkPair(workAgent, "1b2c3d4e-5f60-4718-8a9b-0c1d2e3f4a5b")))
        run()
        assertEquals(BotWorkUi.Hidden, model.work)
        assertNull(model.ui.planOpens)
    }

    @Test
    fun thePlanOpensFromTheBarOrACardOfThisRunAndEndsItsOwnObservation() {
        openRun()
        startWorkSession()
        val source = FakeWorkSource(workPair)
        controller.workAsked.single().second(source)
        run()
        // a card of another run opens nothing
        model.openPlan(BotWorkPlanRef(BotWorkPair(workAgent, "1b2c3d4e-5f60-4718-8a9b-0c1d2e3f4a5b"), 1uL, 2uL))
        assertNull(model.ui.plan)
        assertTrue(source.plans.isEmpty())
        val card = BotWorkPlanRef(workPair, 1uL, 2uL)
        model.openPlan(card)
        assertEquals(card, model.ui.plan!!.target)
        assertEquals(workPair, model.ui.plan!!.owner.pair)
        assertEquals(1, source.plans.size)
        // the bar's opens the plan anew, and the card's observation ends
        model.openPlan(null)
        assertEquals(1, source.plansClosed)
        assertEquals(2, source.plans.size)
        assertNull(model.ui.plan!!.target)
        model.closePlan()
        assertNull(model.ui.plan)
        assertEquals(2, source.plansClosed)
        // the bar's own observation goes on
        assertEquals(0, source.barsClosed)
    }

    @Test
    fun aNewSessionReleasesTheWorkAndALateAnswerIsDropped() {
        openRun()
        startWorkSession()
        val source = FakeWorkSource(workPair)
        controller.workAsked.single().second(source)
        run()
        model.openPlan(null)
        model.command(BotSlash.New)
        assertEquals(BotWorkUi.Hidden, model.work)
        assertNull(model.ui.plan)
        assertNull(model.ui.planOpens)
        assertEquals(1, source.barsClosed)
        assertEquals(1, source.plansClosed)

        // the next session's answer comes after that session ended too
        model.editDraft("again")
        model.send()
        run()
        controller.newAgents.removeFirst()(BotRead.Ok(workAgent))
        run()
        controller.agentsAsked.removeFirst()(
            BotRead.Ok(listOf(agent(running = true).copy(agent = workAgent, run = workRun))),
        )
        run()
        val late = controller.workAsked.last().second
        model.command(BotSlash.New)
        val dropped = FakeWorkSource(workPair)
        late(dropped)
        run()
        assertTrue(dropped.bars.isEmpty())
        assertEquals(BotWorkUi.Hidden, model.work)
        assertNull(model.ui.planOpens)
    }

    @Test
    fun aBackgroundOrTheScreenClosingReleasesTheWork() {
        openRun()
        startWorkSession()
        val source = FakeWorkSource(workPair)
        controller.workAsked.single().second(source)
        run()
        model.openPlan(null)
        model.setForeground(false)
        model.setHost(SidecarHostState.Paused)
        model.setSidecar(null)
        assertEquals(1, source.barsClosed)
        assertEquals(1, source.plansClosed)
        assertEquals(BotWorkUi.Hidden, model.work)
        assertNull(model.ui.plan)

        openRun()
        startWorkSession()
        val next = FakeWorkSource(workPair)
        controller.workAsked.single().second(next)
        run()
        model.close()
        assertEquals(1, next.barsClosed)
    }

    @Test
    fun aWorkThatCouldNotBeReadIsAskedAgainAtTheNextAgentsRead() {
        openRun()
        startWorkSession()
        controller.workAsked.removeFirst().second(null)
        run()
        assertEquals(BotWorkUi.Hidden, model.work)
        assertNull(model.ui.planOpens)
        // nothing asks again until the agents are read again: here, when an answer ends
        model.editDraft("x")
        model.editDraft("")
        assertTrue(controller.workAsked.isEmpty())
        controller.emit("""{"type":"message_end","agent":"$workAgent","message":{"role":"assistant","model":"chutes-qwen3.8-27b-medium","content":[{"type":"text","text":"On it."}]}}""")
        run()
        controller.agentsAsked.removeFirst()(
            BotRead.Ok(listOf(agent(running = true).copy(agent = workAgent, run = workRun))),
        )
        run()
        val (asked, answer) = controller.workAsked.single()
        assertEquals(workPair, asked)
        val source = FakeWorkSource(workPair)
        answer(source)
        run()
        assertEquals(BotWorkUi.Loading, model.work)
        assertEquals(workPair, model.ui.planOpens)
        // a read Work is not asked again
        controller.emit("""{"type":"message_end","agent":"$workAgent","message":{"role":"assistant","model":"chutes-qwen3.8-27b-medium","content":[{"type":"text","text":"Done."}]}}""")
        run()
        while (controller.agentsAsked.isNotEmpty()) {
            controller.agentsAsked.removeFirst()(
                BotRead.Ok(listOf(agent(running = true).copy(agent = workAgent, run = workRun))),
            )
            run()
        }
        assertEquals(1, controller.workAsked.size)
        assertEquals(1, source.bars.size)
    }

    // T9's choice (ui/bot/sessions): an agent of this device's Harness becomes T1's session
    @Test
    fun theSessionsScreenChoosesTheSession() {
        openRun()
        startSession()
        assertEquals("a1", model.ui.sessionAgent)
        val docs = BotHarnessAgent("a2", "docs-sync", "local-gemma-4-e2b-off", "r2", false, tainted = false, contextTokens = 1_000, contextWindow = 32_000)
        model.select("a2")
        assertEquals("a2", model.ui.sessionAgent)
        // the chosen session's pill comes from the agents, read again
        assertTrue(controller.agentsAsked.isNotEmpty())
        while (controller.agentsAsked.isNotEmpty()) {
            controller.agentsAsked.removeFirst()(BotRead.Ok(listOf(agent(running = true), docs)))
            run()
        }
        assertEquals("docs-sync", model.ui.session?.name)
        assertEquals(3, model.ui.session?.percent)
        // the session it left keeps running, and choosing it again comes back to it
        model.select("a1")
        while (controller.agentsAsked.isNotEmpty()) {
            controller.agentsAsked.removeFirst()(BotRead.Ok(listOf(agent(running = true), docs)))
            run()
        }
        assertEquals("a1", model.ui.sessionAgent)
        assertEquals("limiter-fix", model.ui.session?.name)
    }

    @Test
    fun noSessionIsChosenBeforeTheHarnessOpens() {
        model.select("a2")
        assertNull(model.ui.sessionAgent)
        openRun()
        model.select("")
        assertNull(model.ui.sessionAgent)
    }

    @Test
    fun aNewTaskStartsOnTheHostWithoutSendingTheDefaultAsAnOverride() {
        openRun()
        model.resumePicker("files")
        assertEquals("files", model.ui.modelTask)
        model.editDraft("Sort the table")
        model.send()
        assertEquals("newAgent files", controller.calls.last())
        controller.newAgents.removeFirst()(BotRead.Failed("Pick a model to start"))
        run()
        assertEquals("Sort the table", model.draft)
        assertTrue(controller.calls.none { it.startsWith("prompt ") })
    }
}
