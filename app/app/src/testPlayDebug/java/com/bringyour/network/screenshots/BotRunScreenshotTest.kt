package com.bringyour.network.screenshots

import android.graphics.Typeface
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.descendants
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
import com.bringyour.network.ui.bot.BotTerminalEntryRow
import com.bringyour.network.ui.bot.BotToolState
import com.bringyour.network.ui.bot.BotUiAnswer
import com.bringyour.network.ui.bot.BotOutput
import com.bringyour.network.ui.bot.BotDiff
import com.bringyour.network.ui.bot.BotWorkActivity
import com.bringyour.network.ui.bot.BotWorkBusy
import com.bringyour.network.ui.bot.BotWorkChangeCardModel
import com.bringyour.network.ui.bot.BotWorkChangeCounts
import com.bringyour.network.ui.bot.BotWorkKind
import com.bringyour.network.ui.bot.BotWorkPair
import com.bringyour.network.ui.bot.BotWorkPlanRef
import com.bringyour.network.ui.bot.BotWorkProgress
import com.bringyour.network.ui.bot.BotWorkReport
import com.bringyour.network.ui.bot.BotWorkSnapshot
import com.bringyour.network.ui.bot.BotWorkStep
import com.bringyour.network.ui.bot.BotWorkStepState
import com.bringyour.network.ui.bot.BotWorkUi
import com.bringyour.network.ui.bot.rememberBotWorkLabels
import com.bringyour.network.ui.settings.privacy.RunSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The Bot tab's run (T1) at each window size, over a sample run as the
 * design draws it: the pills and the session's Work under them, a prompt,
 * the agent's text, a failed bash card folded to its last lines, an edit's
 * diff, the plan's change as a card, the answer's status line and an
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

    /** A selectable terminal must keep the same tool columns and prompt emphasis. */
    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun terminalTypographySurvivesSelection() {
        val selectable = mutableStateOf(false)
        val select: (ByteArray) -> Unit = { error("No selection was made") }
        lateinit var root: ViewGroup
        lateinit var toolFace: Typeface
        lateinit var promptFace: Typeface
        var toolSize = 0f
        compose.setContent {
            val labels = rememberBotWorkLabels()
            val body = MaterialTheme.typography.bodyMedium
            val fonts = LocalFontFamilyResolver.current
            toolFace = fonts.resolve(FontFamily.Monospace, FontWeight.Normal).value as Typeface
            promptFace = fonts.resolve(body.fontFamily, FontWeight.Medium).value as Typeface
            toolSize = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.fontSize.toPx() }
            root = LocalView.current.rootView as ViewGroup
            RunSelection(if (selectable.value) select else null) {
                Column {
                    for (index in listOf(0, 2)) {
                        BotTerminalEntryRow(
                            sample.terminal.entries[index], sample, BotRunSettings.default(), noActions, {}, labels,
                        )
                    }
                }
            }
        }
        fun layout(text: String): TextLayoutResult {
            val result = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                assertTrue(it(result))
            }
            return result.single()
        }
        val prompt = "Fix the flaky limiter test"
        val output = "exit status 1"
        assertEquals(FontWeight.Medium, layout(prompt).layoutInput.style.fontWeight)
        val line = layout(output).layoutInput.style
        assertEquals(FontFamily.Monospace, line.fontFamily)
        assertEquals(toolSize, with(compose.density) { line.fontSize.toPx() }, 0.01f)
        compose.runOnIdle { selectable.value = true }
        compose.runOnIdle {
            val rows = root.descendants.filterIsInstance<TextView>()
            val tool = rows.single { it.text.toString() == output }
            val question = rows.single { it.text.toString() == prompt }
            assertEquals(toolFace, tool.typeface)
            assertEquals(toolSize, tool.textSize, 0.01f)
            assertEquals(promptFace, question.typeface)
            for (row in listOf(tool, question)) {
                assertTrue(row.isTextSelectable)
                assertNotNull(row.customSelectionActionModeCallback)
            }
        }
    }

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
        override fun openPlan(target: BotWorkPlanRef?) = Unit
        override fun closePlan() = Unit
    }

    private val pair = BotWorkPair("6f1d3c2a-8b4e-4f7a-9c1d-2e3f4a5b6c7d", "0a9b8c7d-6e5f-4a3b-8c2d-1e0f9a8b7c6d")

    private val steps = listOf(
        BotWorkStep("repro", "Reproduce the failure", BotWorkStepState.Done),
        BotWorkStep("fix", "Use the fake clock in the test", BotWorkStepState.Done),
        BotWorkStep("run", "Run the test 20 times", BotWorkStepState.Doing),
        BotWorkStep("push", "Push the fix", BotWorkStepState.Todo),
    )

    private val report = BotWorkReport(goal = "Fix the flaky limiter test", goalRevision = 1uL, revision = 3uL, steps = steps)

    private val work = BotWorkUi.Current(
        BotWorkSnapshot(
            agent = pair.agent,
            run = pair.run,
            revision = 3uL,
            progressRevision = 1uL,
            work = report,
            progress = BotWorkProgress(BotWorkKind.Steps, done = 2, failed = 0, skipped = 0, open = 2, total = 4, fraction = 0.5),
            activity = BotWorkActivity(BotWorkBusy.Working, activity = "running go test"),
        ),
    )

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
                BotTerminalEntry.Plan(
                    key = 6,
                    card = BotWorkChangeCardModel(
                        target = BotWorkPlanRef(pair, 1uL, 3uL),
                        counts = BotWorkChangeCounts(done = 1),
                        steps = steps,
                        goal = report.goal,
                    ),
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
        planOpens = pair,
    )

    private fun capture(name: String) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BotRunContent(
                    ui = sample,
                    work = work,
                    draft = "",
                    settings = BotRunSettings.default(),
                    actions = noActions,
                    openLink = {},
                    // the app's model and balance pills open T4 and T7, so the touch check sees them as targets
                    openModels = {},
                    openBalance = {},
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
