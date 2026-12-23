package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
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
import com.bringyour.network.ui.bot.agents.BotAgentActions
import com.bringyour.network.ui.bot.agents.BotAgentFacts
import com.bringyour.network.ui.bot.agents.BotAgentFrame
import com.bringyour.network.ui.bot.agents.BotAgentRun
import com.bringyour.network.ui.bot.agents.BotAgentSummary
import com.bringyour.network.ui.bot.agents.BotAgentThread
import com.bringyour.network.ui.bot.agents.BotAgentUi
import com.bringyour.network.ui.bot.agents.BotAgentsActions
import com.bringyour.network.ui.bot.agents.BotAgentsFrame
import com.bringyour.network.ui.bot.agents.BotAgentsUi
import com.bringyour.network.ui.bot.agents.BotApproval
import com.bringyour.network.ui.bot.agents.BotApprovalsUi
import com.bringyour.network.ui.bot.agents.BotFeedComposer
import com.bringyour.network.ui.bot.agents.BotFeedItem
import com.bringyour.network.ui.bot.agents.BotFeedReply
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The agents' feed (T5) at each window size, with what waits for approval at
 * its head and the message to them at its foot; a mention being typed (T6);
 * the feed kept offline and one that couldn't be read; the feed beside the
 * run (T1) at the expanded width; and an agent's page (T8). The content is a
 * fixed snapshot of the sdk's controllers, whose tests cover how each comes
 * to be.
 */
class BotAgentsScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = feed("agents-feed-compact")

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumWidth() = feed("agents-feed-medium", sample.copy(composer = named), draft = named.draft)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidthBesideTheRun() = home("agents-home-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() = feed("agents-feed-compact-height")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theMentionPicker() = feed("agents-picker-compact", sample.copy(composer = picking), draft = picking.draft)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun offlineKeepsTheFeed() = feed(
        "agents-feed-offline-compact",
        sample.copy(
            shown = KitShown(KitBody.Content, KitStale.Offline, retry = true),
            composer = BotFeedComposer(outcome = "unsure"),
        ),
        waiting = BotApprovalsUi(content),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aFeedThatCouldNotBeRead() = feed(
        "agents-feed-failed-compact",
        BotAgentsUi(
            agentsShown = KitShown(KitBody.Failed, retry = true), agents = window(emptyList()),
            shown = KitShown(KitBody.Failed, retry = true), window = window(emptyList()),
        ),
        waiting = BotApprovalsUi(content),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anAgentsPage() = agent("agents-card-compact")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun anAgentsPageExpanded() = agent("agents-card-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anAgentsPageAtItsRuns() = agent("agents-card-runs-compact", scrollTo = "run:r2")

    // 13:20 on the day the sample happens
    private val now = 1_796_736_000_000L

    private fun ago(minutes: Long) = now - minutes * 60_000

    private val content = KitShown(KitBody.Content)

    private fun <R : KitRowValue> window(rows: List<R>) = KitWindow(rows, KitNewest.First)

    private val limiter = BotAgent("limiter-fix", "build1", "working", "Fix the flaky limiter test and open a PR")
    private val docs = BotAgent("docs-sync", "laptop", "waiting")
    private val tests = BotAgent("test-runner", "ci-runner", "idle", "Run the race detector on the limiter")
    private val reviewer = BotAgent("reviewer", "build1", "blocked")

    private val waiting = BotApprovalsUi(
        content,
        approvals = listOf(
            BotApproval(
                key = "p1", version = 1, runId = "r2", atMillis = ago(2),
                text = "git push origin limiter-fix\nPush 2 commits to origin/limiter-fix",
                tainted = true, canApprove = true, canDeny = true,
            ),
        ),
        waitingCount = 1,
    )

    private val items = listOf(
        BotFeedItem(
            key = "thread:t1", kind = "thread", atMillis = ago(1), person = true, toNames = listOf("limiter-fix", "docs-sync"),
            text = "Hold pushes to main until the release is cut.",
            replies = listOf(BotFeedReply("m2", "limiter-fix", text = "Understood. Holding; PR only.", atMillis = ago(1))), replyCount = 1,
        ),
        BotFeedItem("status:limiter-fix", "status", ago(2), "limiter-fix", "build1", "working", "Running go test ./limiter -count 20"),
        BotFeedItem(
            key = "thread:t3", kind = "thread", atMillis = ago(5), agentName = "test-runner", toNames = listOf("limiter-fix"),
            text = "Race detector is clean on 20 runs.",
        ),
        BotFeedItem(
            "summary:docs-sync", "summary", ago(9), "docs-sync", "laptop",
            text = "Updated the limiter's API docs; waiting on a review before the PR.",
        ),
        BotFeedItem("launch:test-runner", "launch", ago(30), "test-runner", "ci-runner", text = tests.task, parentName = "limiter-fix"),
    )

    private val sample = BotAgentsUi(
        agentsShown = content,
        agents = window(listOf(reviewer, docs, limiter, tests)),
        activeCount = 4,
        shown = content,
        updatedAtMillis = ago(180),
        window = window(items),
        itemCount = items.size,
        composer = BotFeedComposer(),
    )

    private val named = BotFeedComposer(
        draft = "@limiter-fix also bump the version in go.mod", recipients = "named", names = listOf("limiter-fix"), canSend = true,
    )

    private val picking = BotFeedComposer(draft = "@", mentions = listOf(docs, limiter, reviewer, tests), mentionCount = 4, mentionAll = true)

    private fun feed(name: String, ui: BotAgentsUi = sample, draft: String = "", waiting: BotApprovalsUi = this.waiting) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) { Feed(ui, draft, waiting, onBack = {}) } }
        compose.captureWindow(name)
    }

    @Composable
    private fun Feed(ui: BotAgentsUi, draft: String, waiting: BotApprovalsUi, onBack: (() -> Unit)?) = BotAgentsFrame(
        ui = ui, approvals = waiting, host = null, query = TextFieldValue(), draft = TextFieldValue(draft, TextRange(draft.length)),
        nowMillis = now, actions = object : BotAgentsActions {}, onQuery = {}, onDraft = {}, onBack = onBack, onAgent = {}, onOpenRun = {},
    )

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
                BotHomeSideBySide(pane = { modifier -> Box(modifier) { Feed(sample, "", waiting, onBack = null) } }) {
                    BotRunContent(
                        ui = run, draft = "", settings = BotRunSettings.default(), actions = noRunActions,
                        openLink = {}, openModels = {}, openBalance = {}, openAgents = {},
                    )
                }
            }
        }
        compose.captureWindow(name)
    }

    private val page = BotAgentUi(
        shown = content,
        name = "limiter-fix",
        facts = BotAgentFacts(
            hostName = "build1", harness = "ur-harness 1.4", model = "chutes-qwen3.8-27b", strength = "weak", state = "working",
            activity = "Running go test ./limiter -count 20", task = limiter.task, startedAtMillis = ago(140),
        ),
        summaries = listOf(
            BotAgentSummary("Found the flake: the test slept on the wall clock. It uses the fake clock now, and 20 runs pass.", ago(11)),
        ),
        threads = listOf(
            BotAgentThread("t3", listOf("test-runner"), messageCount = 3, lastMillis = ago(5)),
            BotAgentThread("t1", listOf("docs-sync"), person = true, messageCount = 2, closed = true, lastMillis = ago(62)),
        ),
        threadCount = 2,
        children = listOf(tests),
        childCount = 1,
        runsShown = content,
        runs = listOf(
            BotAgentRun("r2", "chutes-qwen3.8-27b", ago(1), 14, open = true),
            BotAgentRun("r1", "chutes-qwen3.8-27b", ago(60), 32),
        ),
        runCount = 2,
        canMessage = true,
    )

    // [scrollTo] is the key of the row scrolled into view first
    private fun agent(name: String, scrollTo: String? = null) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BotAgentFrame(
                    name = "limiter-fix", ui = page, host = null, nowMillis = now, actions = object : BotAgentActions {},
                    onBack = {}, onAgent = {}, onMessage = {}, onRun = {},
                )
            }
        }
        if (scrollTo != null) compose.onNode(hasScrollToIndexAction()).performScrollToKey(scrollTo)
        compose.captureWindow(name)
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
}
