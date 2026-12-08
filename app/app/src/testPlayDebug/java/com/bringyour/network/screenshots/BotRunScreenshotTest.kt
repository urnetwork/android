package com.bringyour.network.screenshots

import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.BotAgentCount
import com.bringyour.network.ui.bot.BotAssurance
import com.bringyour.network.ui.bot.BotDiffKind
import com.bringyour.network.ui.bot.BotDiffLine
import com.bringyour.network.ui.bot.BotModelPill
import com.bringyour.network.ui.bot.BotPendingApproval
import com.bringyour.network.ui.bot.BotRunActions
import com.bringyour.network.ui.bot.BotRunBody
import com.bringyour.network.ui.bot.BotRunContent
import com.bringyour.network.ui.bot.BotRunSettings
import com.bringyour.network.ui.bot.BotRunUi
import com.bringyour.network.ui.bot.BotSessionPill
import com.bringyour.network.ui.bot.BotSlash
import com.bringyour.network.ui.bot.BotTerminal
import com.bringyour.network.ui.bot.BotTerminalEntry
import com.bringyour.network.ui.bot.BotToolState
import com.bringyour.network.ui.bot.BotUiAnswer
import com.bringyour.network.ui.bot.BotOutput
import com.bringyour.network.ui.bot.BotDiff
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The Bot tab's run (T1) at each window size, over a sample run as the
 * design draws it: the pills, a prompt, the agent's text, a failed bash card
 * folded to its last lines, an edit's diff, the answer's status line and an
 * approval this device may decide. The content is drawn from a fixed state,
 * not the sdk: the view model's Harness is the ScreenModel tests' to cover.
 */
class BotRunScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = capture("bot-run-compact")

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumWidth() = capture("bot-run-medium")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidth() = capture("bot-run-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() = capture("bot-run-compact-height")

    private val noActions = object : BotRunActions {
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
    }

    private val sample = BotRunUi(
        body = BotRunBody.Open,
        ready = true,
        model = BotModelPill("qwen3.8-27b", BotAssurance.TEE),
        agents = BotAgentCount(active = 5, waiting = true),
        balanceNanoUsd = 12_400_000_000,
        session = BotSessionPill("limiter-fix", 62, warn = false),
        terminal = BotTerminal(
            running = true,
            runNanoUsd = 40_000_000,
            made = 7,
            entries = listOf(
                BotTerminalEntry.Prompt(0, "Fix the flaky limiter test"),
                BotTerminalEntry.Assistant(1, "I'll run the test to see how it fails.", "", writing = false),
                BotTerminalEntry.Tool(
                    key = 2,
                    callId = "c1",
                    toolName = "bash",
                    summary = "go test ./limiter -run TestBurst -count 20",
                    state = BotToolState.FAILED,
                    durationMs = 2_100,
                    output = BotOutput(
                        listOf("--- FAIL: TestBurst (0.01s)", "    limiter_test.go:41: got 11 tokens, want 10", "FAIL", "exit status 1"),
                        14,
                    ),
                    diff = BotDiff(listOf(), 0, 0, 0),
                    search = null,
                ),
                BotTerminalEntry.Tool(
                    key = 3,
                    callId = "c2",
                    toolName = "edit",
                    summary = "limiter/limiter_test.go",
                    state = BotToolState.DONE,
                    durationMs = 12,
                    output = BotOutput(listOf(), 0),
                    diff = BotDiff(
                        listOf(
                            BotDiffLine(BotDiffKind.REMOVED, "-41 time.Sleep(10 * time.Millisecond)"),
                            BotDiffLine(BotDiffKind.ADDED, "+41 clock.Advance(10 * time.Millisecond)"),
                        ),
                        added = 1,
                        removed = 1,
                        omitted = 0,
                    ),
                    search = null,
                ),
                BotTerminalEntry.Status(4, "chutes-qwen3.8-27b-medium", "AP", 1_200_000, 40_000_000),
                BotTerminalEntry.Approval(
                    key = 5,
                    approvalId = "p1",
                    kind = "git_push",
                    text = PUSH,
                    tainted = false,
                    state = "",
                    automatic = false,
                ),
            ),
        ),
        decidable = mapOf("p1" to BotPendingApproval("p1", "git_push", PUSH, setOf("approve", "deny"))),
    )

    private fun capture(name: String) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BotRunContent(
                    ui = sample,
                    draft = "",
                    settings = BotRunSettings.default(),
                    actions = noActions,
                    openLink = {},
                )
            }
        }
        compose.captureWindow(name)
    }

    private companion object {
        // the action an approval asks for, as the daemon built it: the run's, not the app's words
        const val PUSH = "git push origin limiter-fix"
    }
}
