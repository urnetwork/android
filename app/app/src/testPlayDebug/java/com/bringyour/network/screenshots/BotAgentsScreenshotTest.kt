package com.bringyour.network.screenshots

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToKey
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.BotAgentCount
import com.bringyour.network.ui.bot.BotAssurance
import com.bringyour.network.ui.bot.BotHomeSideBySide
import com.bringyour.network.ui.bot.BotModelPill
import com.bringyour.network.ui.bot.BotRunActions
import com.bringyour.network.ui.bot.BotRunBody
import com.bringyour.network.ui.bot.BotRunContent
import com.bringyour.network.ui.bot.BotRunSettings
import com.bringyour.network.ui.bot.BotRunUi
import com.bringyour.network.ui.bot.BotSessionPill
import com.bringyour.network.ui.bot.BotSlash
import com.bringyour.network.ui.bot.BotTerminal
import com.bringyour.network.ui.bot.BotTerminalEntry
import com.bringyour.network.ui.bot.BotUiAnswer
import com.bringyour.network.ui.bot.BotWorkPlanRef
import com.bringyour.network.ui.bot.agents.BotAgent
import com.bringyour.network.ui.bot.agents.BotAgentCardActions
import com.bringyour.network.ui.bot.agents.BotAgentCardFrame
import com.bringyour.network.ui.bot.agents.BotAgentCardUi
import com.bringyour.network.ui.bot.agents.BotAgentGraph
import com.bringyour.network.ui.bot.agents.BotAgentRun
import com.bringyour.network.ui.bot.agents.BotAgentState
import com.bringyour.network.ui.bot.agents.BotAgentSummary
import com.bringyour.network.ui.bot.agents.BotAgentThreadRow
import com.bringyour.network.ui.bot.agents.BotAgentsActions
import com.bringyour.network.ui.bot.agents.BotAgentsApproval
import com.bringyour.network.ui.bot.agents.BotAgentsComposer
import com.bringyour.network.ui.bot.agents.BotAgentsFeedItem
import com.bringyour.network.ui.bot.agents.BotAgentsFrame
import com.bringyour.network.ui.bot.agents.BotAgentsMessage
import com.bringyour.network.ui.bot.agents.BotAgentsPart
import com.bringyour.network.ui.bot.agents.BotAgentsRecipients
import com.bringyour.network.ui.bot.agents.BotAgentsRoster
import com.bringyour.network.ui.bot.agents.BotAgentsSettings
import com.bringyour.network.ui.bot.agents.BotAgentsTrust
import com.bringyour.network.ui.bot.agents.BotAgentsUi
import com.bringyour.network.ui.bot.agents.BotMentionChoice
import com.bringyour.network.ui.bot.agents.botAgentActive
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The Bot tab's agents (T5, T6 and T8) at each window size, over sample
 * agents as the design draws them: the active agents across the top tagged
 * with the device or client they run on, the feed in time order (the
 * person's message to two agents shown once, a reply, an approval waiting, a
 * status, a summary, a launch and a message between agents), and the chat
 * with the label of who receives it. On the expanded window the feed shows
 * beside the run (T1). At the compact width alone, the @mention picker open
 * over the input; the card of one agent at the compact and expanded widths,
 * and at the compact width scrolled to its runs, each with Switch, which
 * opens its session in the run (T1).
 * The content is drawn from a fixed state, not the sdk: the view model's
 * agents() is the ScreenModel tests' to cover.
 */
class BotAgentsScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = feed("agents-feed-compact")

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumWidth() = feed("agents-feed-medium", named)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidthBesideTheRun() = home("agents-home-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() = feed("agents-feed-compact-height")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theMentionPicker() = feed("agents-picker-compact", picking)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anAgentsCard() = card("agents-card-compact")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun anAgentsCardExpanded() = card("agents-card-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anAgentsCardAtItsRuns() = card("agents-card-runs-compact", scrollTo = "runs")

    private val settings = BotAgentsSettings.default()

    // 13:20 on the day the sample happens
    private val now = 1_796_736_000_000L

    private fun ago(minutes: Long) = now - minutes * 60_000

    private val noActions = object : BotAgentsActions {
        override fun retry() = Unit
        override fun setShowAll(on: Boolean) = Unit
        override fun editDraft(text: String, cursor: Int) = Unit
        override fun choose(choice: BotMentionChoice) = Unit
        override fun send() = Unit
        override fun decide(approvalId: String, approve: Boolean) = Unit
        override fun dismissNotice() = Unit
        override fun returnFocusTaken() = Unit
    }

    private val noCardActions = object : BotAgentCardActions {
        override fun retry() = Unit
        override fun openAgent(name: String) = Unit
        override fun message(name: String) = Unit
        override fun openRun(run: String) = Unit
    }

    private val noRunActions = object : BotRunActions {
        override fun retry() = Unit
        override fun editDraft(text: String) = Unit
        override fun send() = Unit
        override fun queue() = Unit
        override fun abort() = Unit
        override fun command(slash: BotSlash) = Unit
        override fun dismissNotice() = Unit
        override fun editCompactFocus(text: String) = Unit
        override fun compact() = Unit
        override fun chooseModel(name: String) = Unit
        override fun dismissSheet() = Unit
        override fun decide(approvalId: String, approve: Boolean) = Unit
        override fun answer(requestId: String, answer: BotUiAnswer) = Unit
        override fun openDisclosure(requestId: String) = Unit
        override fun acknowledge() = Unit
        override fun openPlan(target: BotWorkPlanRef?) = Unit
        override fun closePlan() = Unit
    }

    private fun agent(
        name: String,
        host: String,
        state: BotAgentState,
        activity: String = "",
        task: String = "",
        parent: String = "me",
        startedMinutes: Long = 140,
        updatedMinutes: Long = 2,
    ) = BotAgent(
        name = name, host = host, harness = "ur-harness 1.4", model = "chutes-qwen3.8-27b", parent = parent,
        startedMillis = ago(startedMinutes), retired = false, state = state, updatedMillis = ago(updatedMinutes),
        activity = activity, task = task, summary = "", summaryAtMillis = null, trusted = true,
    )

    private val limiter = agent(
        "limiter-fix", "build1", BotAgentState.WORKING,
        activity = "Running go test ./limiter -count 20", task = "Fix the flaky limiter test and open a PR",
    )
    private val docs = agent("docs-sync", "laptop", BotAgentState.WAITING, activity = "Waiting for review", updatedMinutes = 9)
    private val tests = agent(
        "test-runner", "ci-runner", BotAgentState.IDLE, task = "Run the race detector on the limiter",
        parent = "limiter-fix", startedMinutes = 30, updatedMinutes = 6,
    )
    private val review = agent("reviewer", "build1", BotAgentState.BLOCKED, activity = "Needs the PR link", updatedMinutes = 21)
    private val agents = listOf(limiter, docs, tests, review)

    private fun message(id: String, from: String, to: String, body: String, minutes: Long) = BotAgentsMessage(
        thread = "t-$id", id = id, seq = 1, kind = "message", from = from, fromPerson = from.isEmpty(), fromVerified = true,
        toAll = false, to = to, subject = "", body = body, withheld = false,
        trust = if (from.isEmpty()) BotAgentsTrust.PERSON else BotAgentsTrust.MEMBER_RUN, createdMillis = ago(minutes),
    )

    private val feedItems = listOf(
        BotAgentsFeedItem.Conversation(
            key = "thread:t1", atMillis = ago(1), from = "", fromPerson = true, fromVerified = true, toAll = false,
            to = listOf("limiter-fix", "docs-sync"), body = "Hold pushes to main until the release is cut.", withheld = false,
            closed = false, replies = listOf(message("m2", "limiter-fix", "", "Understood. Holding; PR only.", 1)), moreReplies = 0,
            threads = listOf("t1", "t2"),
        ),
        BotAgentsFeedItem.Approval(
            key = "approval:p1", atMillis = ago(2),
            approval = BotAgentsApproval(
                "p1", "git_push", "git push origin limiter-fix\nPush 2 commits to origin/limiter-fix", ago(2), setOf("approve", "deny"),
            ),
        ),
        BotAgentsFeedItem.Status("status:limiter-fix", ago(2), "limiter-fix", "build1", BotAgentState.WORKING, limiter.activity),
        BotAgentsFeedItem.Conversation(
            key = "thread:t3", atMillis = ago(5), from = "test-runner", fromPerson = false, fromVerified = true, toAll = false,
            to = listOf("limiter-fix"), body = "Race detector is clean on 20 runs.", withheld = false, closed = false,
            replies = listOf(), moreReplies = 0, threads = listOf("t3"),
        ),
        BotAgentsFeedItem.Summary(
            "summary:docs-sync", ago(9), "docs-sync", "laptop", "Updated the limiter's API docs; waiting on a review before the PR.",
        ),
        BotAgentsFeedItem.Launch("launch:test-runner", ago(30), "test-runner", "ci-runner", "limiter-fix", tests.task),
    )

    private val sample = BotAgentsUi(
        roster = BotAgentsPart.Ready(BotAgentsRoster(agents, me = "me", more = false)),
        strip = agents.filter(::botAgentActive),
        activeCount = agents.count(::botAgentActive),
        feed = feedItems,
        inbox = BotAgentsPart.Ready(Unit),
    )

    private val empty = BotAgentsComposer()

    private val named = BotAgentsComposer(
        draft = "@limiter-fix also bump the version in go.mod",
        cursor = 44,
        recipients = BotAgentsRecipients.Named(listOf("limiter-fix")),
    )

    private val picking = BotAgentsComposer(
        draft = "@",
        cursor = 1,
        recipients = BotAgentsRecipients.All,
        picker = agents.map { BotMentionChoice.Agent(it) } + BotMentionChoice.Everyone,
    )

    private fun feed(name: String, composer: BotAgentsComposer = empty) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BotAgentsFrame(
                    ui = sample, composer = composer, actions = noActions, settings = settings, nowMillis = now,
                    onBack = {}, onAgent = { _, _ -> },
                )
            }
        }
        compose.captureWindow(name)
    }

    private val run = BotRunUi(
        body = BotRunBody.Open,
        ready = true,
        model = BotModelPill("qwen3.8-27b", BotAssurance.TEE),
        agents = BotAgentCount(active = 4, waiting = true),
        balanceNanoUsd = 12_400_000_000,
        session = BotSessionPill("limiter-fix", 62, warn = false),
        terminal = BotTerminal(
            running = true,
            entries = listOf(
                BotTerminalEntry.Prompt(0, "Fix the flaky limiter test"),
                BotTerminalEntry.Assistant(1, "I'll run the test to see how it fails.", "", writing = false),
            ),
        ),
    )

    private fun home(name: String) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BotHomeSideBySide(
                    pane = { modifier ->
                        BotAgentsFrame(
                            ui = sample, composer = empty, actions = noActions, settings = settings, nowMillis = now,
                            onBack = null, onAgent = { _, _ -> }, modifier = modifier,
                        )
                    },
                ) {
                    BotRunContent(
                        ui = run,
                        draft = "",
                        settings = BotRunSettings.default(),
                        actions = noRunActions,
                        openLink = {},
                        openModels = {},
                        openBalance = {},
                        openAgents = {},
                    )
                }
            }
        }
        compose.captureWindow(name)
    }

    private val cardSample = BotAgentCardUi.Ready(
        graph = BotAgentGraph(
            agent = limiter,
            summary = BotAgentSummary.Text(
                "Found the flake: the test slept on the wall clock. It uses the fake clock now, and 20 runs pass.", ago(11),
            ),
            threads = listOf(
                BotAgentThreadRow("t3", 3, closed = false, with = "test-runner", withAll = false, latestMillis = ago(5)),
                BotAgentThreadRow("t1", 2, closed = true, with = "", withAll = true, latestMillis = ago(62)),
            ),
            started = listOf(tests),
        ),
        runs = BotAgentsPart.Ready(
            listOf(
                BotAgentRun("r2", "chutes-qwen3.8-27b", ago(40), ago(1), 14, open = true),
                BotAgentRun("r1", "chutes-qwen3.8-27b", ago(140), ago(60), 32, open = false),
            ),
        ),
        me = "me",
    )

    // [scrollTo] is the key of the card's section scrolled into view first
    private fun card(name: String, scrollTo: String? = null) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BotAgentCardFrame(
                    name = "limiter-fix", card = cardSample, host = null, nowMillis = now, onBack = {}, actions = noCardActions,
                )
            }
        }
        if (scrollTo != null) compose.onNode(hasScrollToIndexAction()).performScrollToKey(scrollTo)
        compose.captureWindow(name)
    }
}
