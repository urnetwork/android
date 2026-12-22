package com.bringyour.network.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.BotAgentCount
import com.bringyour.network.ui.bot.BotAssurance
import com.bringyour.network.ui.bot.BotModelEntry
import com.bringyour.network.ui.bot.BotModelPill
import com.bringyour.network.ui.bot.BotModels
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
import com.bringyour.network.ui.bot.programs.ProgramActions
import com.bringyour.network.ui.bot.programs.ProgramsActions
import com.bringyour.network.ui.bot.programs.ProgramsFrame
import com.bringyour.network.ui.bot.programs.ProgramsJson
import com.bringyour.network.ui.bot.programs.ProgramsPart
import com.bringyour.network.ui.bot.programs.ProgramsUi
import com.bringyour.network.ui.bot.programs.ProgramsUiRow
import com.bringyour.network.ui.bot.programs.ProgramsUiSection
import com.bringyour.network.ui.bot.programs.programRowStatusInput
import com.bringyour.network.ui.bot.sessions.BotHarnessSummary
import com.bringyour.network.ui.bot.sessions.BotHarnessesFrame
import com.bringyour.network.ui.bot.sessions.BotSessionAction
import com.bringyour.network.ui.bot.sessions.BotSessionListActions
import com.bringyour.network.ui.bot.sessions.BotSessionListFrame
import com.bringyour.network.ui.bot.sessions.BotSessionListSettings
import com.bringyour.network.ui.bot.sessions.BotSessionListUi
import com.bringyour.network.ui.bot.sessions.BotSessionPart
import com.bringyour.network.ui.bot.sessions.BotSessionPlan
import com.bringyour.network.ui.bot.sessions.BotSessionRow
import com.bringyour.network.ui.bot.sessions.BotSessionSpec
import com.bringyour.network.ui.bot.sessions.BotSwitchContent
import com.bringyour.network.ui.bot.sessions.BotSwitchUi
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.SheetBackground
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

// the compact window in Arabic, which the app ships and which reads right to left
private const val RIGHT_TO_LEFT_COMPACT = "ar-ldrtl-" + WindowSizes.COMPACT

// the largest font size Android's settings offer (200%, Android 14 on)
private const val LARGEST_FONT_SCALE = 2.0f

/**
 * The Bot's sessions (T9) at each window size, over sample sessions as the
 * design draws them: the current one with Compact and its context, one this
 * device's harness holds, others last run here or on another device, one
 * with no agent name, and search in the bar. At the medium width, a long
 * list grouped by when each ran. At the compact width alone: Switch (T10)
 * with what carries over, Switch where the old model can't run here with the
 * models offered, and Switch refused while the agent works, each drawn in
 * place of the sheet (a modal sheet is not in the window's capture); the
 * harnesses (T2); the live programs list (T13); and the run (T1) with the session,
 * harness and programs pills that open them. T9, T10 and T2 again in Arabic,
 * right to left, and at the largest font scale Android offers, both at the
 * compact width. The content is drawn from a fixed state, not the sdk: the
 * Harness calls are the ScreenModel tests' to cover.
 */
class BotSessionsScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = list("bot-sessions-compact")

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumWidthGrouped() = list("bot-sessions-medium", long)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidth() = list("bot-sessions-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() = list("bot-sessions-compact-height")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theSwitch() = switch("bot-switch-compact", carried, models = null)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theSwitchWhereTheModelCantRunHere() = switch("bot-switch-model-compact", elsewhere, models)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theSwitchRefusedWhileTheAgentWorks() = switch("bot-switch-live-compact", live, models = null)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theHarnesses() = harnesses("bot-harnesses-compact")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun theHarnessesExpanded() = harnesses("bot-harnesses-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun programsList() = programs("bot-programs-compact")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theRunsPillsOpenTheseScreens() = run("bot-run-pills-compact")

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT_COMPACT)
    fun rightToLeft() = list("bot-sessions-rtl-compact")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun largestFont() = list("bot-sessions-large-font-compact")

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT_COMPACT)
    fun theSwitchRightToLeft() = switch("bot-switch-rtl-compact", carried, models = null)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun theSwitchAtTheLargestFont() = switch("bot-switch-large-font-compact", carried, models = null)

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT_COMPACT)
    fun theHarnessesRightToLeft() = harnesses("bot-harnesses-rtl-compact")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun theHarnessesAtTheLargestFont() = harnesses("bot-harnesses-large-font-compact")

    private val settings = BotSessionListSettings.default()

    // 13:20 UTC on the day the sample happens
    private val now = 1_796_736_000_000L

    private fun ago(minutes: Long) = now - minutes * 60_000

    private val noActions = object : BotSessionListActions {
        override fun retry() = Unit
        override fun choose(row: BotSessionRow) = Unit
        override fun toggleModels() = Unit
        override fun chooseModel(name: String) = Unit
        override fun dismissSwitch() = Unit
        override fun switch() = Unit
    }

    private fun row(
        runId: String,
        label: String,
        minutes: Long?,
        here: Boolean = false,
        agentId: String? = null,
        current: Boolean = false,
        action: BotSessionAction = BotSessionAction.SWITCH,
    ) = BotSessionRow(
        runId = runId,
        label = label,
        here = here,
        lastMillis = minutes?.let(::ago),
        agentId = agentId,
        current = current,
        contextPercent = if (current) 62 else null,
        contextTokens = if (current) 81_000 else 0,
        contextWindow = if (current) 131_072 else 0,
        action = action,
    )

    private val rows = listOf(
        row("3f2a9c10-1b2c-4d3e-8f40-5a6b7c8d9e01", "limiter-fix", 1, here = true, agentId = "a1", current = true, action = BotSessionAction.COMPACT),
        row("4a3b0d21-2c3d-4e4f-9051-6b7c8d9e0f12", "docs-sync", 9, here = true, agentId = "a2", action = BotSessionAction.OPEN),
        row("5b4c1e32-3d4e-4f50-8162-7c8d9e0f1a23", "release-notes", 95),
        row("6c5d2f43-4e5f-4061-9273-8d9e0f1a2b34", "", 60L * 26),
        row("7d6e3054-5f60-4172-8384-9e0f1a2b3c45", "test-runner", 60L * 24 * 3, here = true),
    )

    private val sample = BotSessionListUi(
        sessions = BotSessionPart.Ready(rows),
        harness = BotSessionPart.Ready(BotHarnessSummary(open = true, agentCount = 2, working = false)),
    )

    // past the plain list's twelve rows, so grouped by when each ran
    private val long = BotSessionListUi(
        sessions = BotSessionPart.Ready(
            rows + (1..10).map { index ->
                row(
                    runId = "8e7f4165-6071-4283-9495-0f1a2b3c4d%02d".format(index),
                    label = listOf("fuzz-dns", "triage", "bench-quic", "notes", "vault-sync")[index % 5],
                    minutes = 60L * 24 * (2 + index * 3),
                )
            },
        ),
    )

    // Tapping the search control opens one search without choosing or switching a session.
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun searchOpensOnce() {
        var searches = 0
        showList(sample) { searches++ }
        val label = ApplicationProvider.getApplicationContext<Application>().getString(R.string.bot_sessions_search_field)
        compose.onNodeWithContentDescription(label).performClick()
        compose.runOnIdle { assertEquals(1, searches) }
    }

    private fun list(name: String, ui: BotSessionListUi = sample) {
        showList(ui) {}
        compose.captureWindow(name)
    }

    private fun showList(ui: BotSessionListUi, onSearch: () -> Unit) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BotSessionListFrame(
                    ui = ui, nowMillis = now, settings = settings, actions = noActions, onBack = {}, onCompact = {},
                    onNewSession = {}, zone = ZoneOffset.UTC, onSearch = onSearch,
                )
            }
        }
    }

    private val otherDevice = "9f805276-7182-4394-a5a6-1a2b3c4d5e6f"

    private fun plan(
        model: String = "chutes-qwen3.8-27b",
        previousModelHere: Boolean = true,
        tainted: Boolean = false,
        privateMark: Boolean = false,
        cut: Boolean = false,
        live: Boolean = false,
    ) = BotSessionPlan(
        runId = rows[2].runId, writer = otherDevice, model = model, previousModel = "", previousModelHere = previousModelHere,
        tainted = tainted, privateMark = privateMark, limitedUse = false, cut = cut, live = live, liveUnknown = false,
    )

    private val carried = BotSwitchUi(
        label = "release-notes", here = false, spec = BotSessionSpec(rows[2].runId),
        plan = plan(tainted = true, privateMark = true, cut = true),
    )

    private val elsewhere = BotSwitchUi(
        label = "release-notes", here = false, spec = BotSessionSpec(rows[2].runId),
        plan = plan(model = "frontier-xl-2", previousModelHere = false), choosing = true,
    )

    private val live = BotSwitchUi(
        label = "release-notes", here = false, spec = BotSessionSpec(rows[2].runId), plan = plan(live = true),
    )

    private fun model(name: String, provider: String, label: String) = BotModelEntry(
        name = name, names = listOf(name), alias = "", provider = provider, label = label, efforts = listOf(),
        contextWindow = 131_072, unavailable = "", disclosureLine = "",
    )

    private val models = BotModels(
        defaultModel = "chutes-qwen3.8-27b",
        allow = null,
        teeOnly = false,
        entries = listOf(model("chutes-qwen3.8-27b", "chutes", BotModels.LABEL_AP), model("gemma-4-12b", "this device", BotModels.LABEL_LOCAL)),
    )

    // the sheet's content where the sheet would be, over the list it opens from, scrolling as the sheet does where it is tall
    private fun switch(name: String, sheet: BotSwitchUi, models: BotModels?) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                Box(modifier = Modifier.fillMaxSize().background(PageBackground)) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                            .background(SheetBackground)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BotSwitchContent(sheet, models, settings, noActions)
                    }
                }
            }
        }
        compose.captureWindow(name)
    }

    private fun harnesses(name: String) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BotHarnessesFrame(
                    ui = sample.copy(harness = BotSessionPart.Ready(BotHarnessSummary(open = true, agentCount = 3, working = true))),
                    actions = noActions, onBack = {}, onCreate = {},
                )
            }
        }
        compose.captureWindow(name)
    }

    private fun programs(name: String) {
        val json = checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/programs/list-status.json"))
            .bufferedReader().use { it.readText() }
        val list = ProgramsJson.list(json, withStatus = true)
        val now = 1_797_336_000_000L
        val sections = list.sections.map { section ->
            ProgramsUiSection(section.section, section.rows.map { row ->
                ProgramsUiRow(row, programRowStatusInput(list.statuses[row.programId], now))
            })
        }
        val ui = ProgramsUi(list = ProgramsPart.Ready(sections, list.partial, list.external))
        val actions = object : ProgramsActions {
            override val programs = ProgramActions({ it() }, {}, {}, { now })
            override fun retry() = Unit
        }
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                ProgramsFrame(ui, actions, onBack = {}, zone = ZoneOffset.UTC)
            }
        }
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

    private val runSample = BotRunUi(
        body = BotRunBody.Open,
        ready = true,
        model = BotModelPill("qwen3.8-27b", BotAssurance.TEE),
        agents = BotAgentCount(active = 2, waiting = false),
        balanceNanoUsd = 12_400_000_000,
        session = BotSessionPill("limiter-fix", 62, warn = false),
        terminal = BotTerminal(
            running = false,
            entries = listOf(
                BotTerminalEntry.Prompt(0, "Fix the flaky limiter test"),
                BotTerminalEntry.Assistant(1, "The test slept on the wall clock; it uses the fake clock now.", "", writing = false),
            ),
        ),
    )

    private fun run(name: String) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BotRunContent(
                    ui = runSample,
                    draft = "",
                    settings = BotRunSettings.default(),
                    actions = noRunActions,
                    openLink = {},
                    openModels = {},
                    openBalance = {},
                    openAgents = {},
                    openSessions = {},
                    openHarnesses = {},
                    openPrograms = {},
                )
            }
        }
        compose.captureWindow(name)
    }
}
