package com.bringyour.network.screenshots

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.harnesses.BotHarnessAgent
import com.bringyour.network.ui.bot.harnesses.BotHarnessAgents
import com.bringyour.network.ui.bot.harnesses.BotHarnessHere
import com.bringyour.network.ui.bot.harnesses.BotHarnessItem
import com.bringyour.network.ui.bot.harnesses.BotHarnessesActions
import com.bringyour.network.ui.bot.harnesses.BotHarnessesFrame
import com.bringyour.network.ui.bot.harnesses.BotHarnessesUi
import com.bringyour.network.ui.bot.run.BotThreadCan
import com.bringyour.network.ui.bot.run.BotThreadRequest
import com.bringyour.network.ui.bot.run.BotThreadRow
import com.bringyour.network.ui.bot.run.BotThreadTold
import com.bringyour.network.ui.bot.run.BotThreadTool
import com.bringyour.network.ui.bot.run.BotThreadUi
import com.bringyour.network.ui.bot.sessions.BotRemoteSessionActions
import com.bringyour.network.ui.bot.sessions.BotRemoteSessionRoute
import com.bringyour.network.ui.bot.sessions.BotRemoteSessionScreen
import com.bringyour.network.ui.bot.sessions.BotSessionDevice
import com.bringyour.network.ui.bot.sessions.BotSessionFile
import com.bringyour.network.ui.bot.sessions.BotSessionItem
import com.bringyour.network.ui.bot.sessions.BotSessionSwitch
import com.bringyour.network.ui.bot.sessions.BotSessionsActions
import com.bringyour.network.ui.bot.sessions.BotSessionsFrame
import com.bringyour.network.ui.bot.sessions.BotSessionsUi
import com.bringyour.network.ui.bot.sessions.BotSwitchContent
import com.bringyour.network.ui.bot.sessions.BotSwitchFoot
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

// the compact window in Arabic, which the app ships and which reads right to left
private const val RIGHT_TO_LEFT_COMPACT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

// the largest font size Android's settings offer (200%, Android 14 on)
private const val LARGEST_FONT_SCALE = 2.0f

/**
 * The Bot's sessions (T9) at each window size, over sample sessions as the
 * design draws them: the current one with Compact and its context, one this
 * device's harness holds, others last run here or on another device, one in
 * use elsewhere and one with no agent name, all under when they ran. At the
 * medium width, a long list with the devices to choose from. At the compact width alone: a search with the files it
 * found and one that found nothing, a list kept offline, one that couldn't be
 * read, going on with a session (T10) with what carries over, where the old
 * model can't run here, and refused while the agent works, a session another
 * device runs watched from here, the harnesses (T2) with the review of this
 * device's key, the live programs list (T13), and the run (T1) with the pills
 * that open them. T9, T10 and T2 again in Arabic, right to left, and at the
 * largest font scale Android offers. The content is a fixed snapshot of the
 * sdk's controllers, whose tests cover how each comes to be.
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
    fun aSearchWithItsFiles() = list("bot-sessions-search-compact", found, query = "limiter")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aSearchThatFoundNothing() =
        list("bot-sessions-no-match-compact", found.copy(window = window(emptyList())), query = "limiter")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun offlineKeepsTheList() = list(
        "bot-sessions-offline-compact",
        sample.copy(shown = KitShown(KitBody.Content, KitStale.Offline, retry = true)),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aListThatCouldNotBeRead() = list(
        "bot-sessions-failed-compact",
        sample.copy(shown = KitShown(KitBody.Failed, retry = true), window = window(emptyList()), sessionCount = 0),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theSwitch() = switch("bot-switch-compact", carried)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theSwitchWhereTheModelCantRunHere() = switch("bot-switch-model-compact", elsewhere)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theSwitchRefusedWhileTheAgentWorks() = switch("bot-switch-live-compact", live)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aJoinedSession() = remote("bot-session-joined-compact", joined)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anEnclavesSessionAsks() = remote("bot-session-enclave-asks-compact", asking, holder = "build-box")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aJoinedSessionAsksOnItsOwnDevice() = remote("bot-session-joined-asks-compact", asking.copy(can = BotThreadCan(prompt = true)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aSessionWhoseDeviceStoppedAnswering() = remote("bot-session-lost-compact", joined.copy(can = BotThreadCan(), linkErrorId = Sdk.SidecarThreadLinkNotAnswering))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aSessionThatThisDeviceMayNotOpen() = remote("bot-session-denied-compact", refused)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatMayNotHaveArrived() = remote("bot-session-unsure-compact", asking.copy(waiting = emptyList(), told = unsure), holder = "build-box")

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT_COMPACT)
    fun anEnclavesSessionAsksRightToLeft() = remote("bot-session-enclave-asks-rtl-compact", asking, holder = "build-box")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun anEnclavesSessionAsksAtTheLargestFont() = remote("bot-session-enclave-asks-large-font-compact", asking, holder = "build-box")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun aJoinedSessionExpanded() = remote("bot-session-joined-expanded", joined)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aHarnesssAgents() = sheet("bot-harness-agents-compact", { "workshop" }, foot = null) { BotHarnessAgents(harnessSample.window.rows.first { it.agents.isNotEmpty() }) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theHarnesses() = harnesses("bot-harnesses-compact")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theHarnessesWhereTheNetworkAllowsNone() = harnesses(
        "bot-harnesses-denied-compact",
        harnessSample.copy(
            window = KitWindow(emptyList(), KitNewest.First), shown = KitShown(KitBody.Empty), devicesDeniedBy = Sdk.SidecarHarnessDeniedByFeature,
            deviceCount = 0, enclaveCount = 0, workingCount = 0, readyCount = 0, awayCount = 0,
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aSessionThatTheNetworkLetsNobodyJoin() = list(
        "bot-sessions-denied-compact",
        sample.copy(
            joinDeniedBy = Sdk.SidecarHarnessDeniedByPolicy,
            window = sample.window.copy(rows = sample.window.rows.map { if (it.action == "join") it.copy(action = "unavailable", held = true) else it }),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun theHarnessesExpanded() = harnesses("bot-harnesses-expanded")

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT_COMPACT)
    fun rightToLeft() = list("bot-sessions-rtl-compact")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun largestFont() = list("bot-sessions-large-font-compact")

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT_COMPACT)
    fun theSwitchRightToLeft() = switch("bot-switch-rtl-compact", carried)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun theSwitchAtTheLargestFont() = switch("bot-switch-large-font-compact", carried)

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT_COMPACT)
    fun theHarnessesRightToLeft() = harnesses("bot-harnesses-rtl-compact")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun theHarnessesAtTheLargestFont() = harnesses("bot-harnesses-large-font-compact")

    // 13:20 UTC on the day the sample happens
    private val now = 1_796_736_000_000L

    private fun ago(minutes: Long) = now - minutes * 60_000

    private fun window(rows: List<BotSessionItem>) = KitWindow(rows, KitNewest.First)

    private val rows = listOf(
        BotSessionItem(
            "3f2a9c10-1b2c-4d3e-8f40-5a6b7c8d9e01", label = "limiter-fix", group = "today", lastMillis = ago(1), here = true, inUseHere = true,
            current = true, contextPercent = 90, contextNearFull = true, action = "compact",
        ),
        BotSessionItem(
            "4a3b0d21-2c3d-4e4f-9051-6b7c8d9e0f12", label = "docs-sync", group = "today", lastMillis = ago(9), here = true, inUseHere = true, action = "open",
        ),
        BotSessionItem(
            "5b4c1e32-3d4e-4f50-8162-7c8d9e0f1a23", label = "release-notes", group = "today", lastMillis = ago(95), held = true, holderName = "workshop",
            deviceName = "workshop", action = "join",
        ),
        BotSessionItem("6c5d2f43-4e5f-4061-9273-8d9e0f1a2b34", group = "yesterday", lastMillis = ago(60 * 26), deviceName = "nas", action = "switch"),
        BotSessionItem("7d6e3054-5f60-4172-8384-9e0f1a2b3c45", label = "test-runner", group = "past_week", lastMillis = ago(60 * 24 * 3), here = true, action = "switch"),
    )

    private val sample = BotSessionsUi(
        shown = KitShown(KitBody.Content), updatedAtMillis = ago(180), window = window(rows), sessionCount = rows.size,
        groupCounts = mapOf("today" to 3, "yesterday" to 1, "past_week" to 1),
    )

    // the large size, whose devices can be chosen
    private val long = sample.copy(
        window = window(
            rows +
                (1..10).map { index ->
                    BotSessionItem(
                        "8e7f4165-6071-4283-9495-0f1a2b3c4d%02d".format(index),
                        label = listOf("fuzz-dns", "triage", "bench-quic", "notes", "vault-sync")[index % 5],
                        lastMillis = ago(60L * 24 * (8 + index * 3)),
                        group = "earlier",
                        deviceName = "nas",
                        action = "switch",
                    )
                },
        ),
        groupCounts = mapOf("today" to 3, "yesterday" to 1, "past_week" to 1, "earlier" to 99),
        sessionCount = 104,
        devices = listOf(BotSessionDevice("d1", "", here = true, count = 3), BotSessionDevice("d2", "nas", here = false, count = 101)),
        // the large size, where one device can be chosen
        canFilter = true,
    )

    private val found = sample.copy(
        window = window(
            listOf(rows[1].copy(files = listOf(BotSessionFile("internal/limiter/limiter_test.go", "a2"), BotSessionFile("ur://home/notes/limits.md", "")))),
        ),
        groupCounts = mapOf("today" to 1),
        query = "limiter",
        search = "complete",
    )

    private fun list(name: String, ui: BotSessionsUi = sample, query: String = "") {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                BotSessionsFrame(
                    ui = ui, host = null, query = TextFieldValue(query), nowMillis = now, actions = noActions,
                    onQuery = {}, onBack = {}, onCompact = {}, onNewSession = {}, onFile = {},
                )
            }
        }
        compose.captureWindow(name)
    }

    private val noActions = object : BotSessionsActions {}

    // a row is chosen as it was drawn, and nothing else about it is sent
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aTapOnARowChoosesItAsItWasDrawn() {
        val chosen = mutableListOf<Pair<String, Long>>()
        val actions = object : BotSessionsActions {
            override fun choose(row: BotSessionItem) {
                chosen += row.key to row.version
            }
        }
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                BotSessionsFrame(
                    ui = sample.copy(window = window(listOf(rows[1].copy(version = 7)))), host = null, query = TextFieldValue(),
                    nowMillis = now, actions = actions, onQuery = {}, onBack = {}, onCompact = {}, onNewSession = {}, onFile = {},
                )
            }
        }
        compose.onNodeWithText("docs-sync").performClick()
        compose.runOnIdle { assertEquals(listOf(rows[1].key to 7L), chosen) }
    }

    private val carried = BotSessionSwitch(
        rows[2].key, label = "release-notes", state = "planned", plan = 1, canSwitch = true, deviceName = "workshop",
        model = "chutes-qwen3.8-27b", oldModel = "chutes-qwen3.8-27b", tainted = true, private = true, limitedUse = true, cut = true,
    )

    private val elsewhere = BotSessionSwitch(
        rows[2].key, label = "release-notes", state = "planned", plan = 1, deviceName = "workshop",
        oldModel = "frontier-xl-2", oldModelHere = false,
    )

    private val live = BotSessionSwitch(rows[2].key, label = "release-notes", state = "refused", errorId = "session_live")

    private fun switch(name: String, switching: BotSessionSwitch) {
        sheet(name, { stringResource(R.string.bot_sessions_switch_title, "release-notes") }, foot = { BotSwitchFoot(switching, noActions) }) {
            BotSwitchContent(switching, onModel = {}, noActions)
        }
    }

    // a sheet's inside where the sheet would be: a modal sheet is not in the window's picture
    private fun sheet(name: String, title: @Composable () -> String, foot: (@Composable () -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                Box(modifier = Modifier.fillMaxSize().background(PageBackground)) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                            .background(SheetBackground)
                            .padding(top = 16.dp),
                    ) {
                        KitSheetContent(title(), foot = if (foot == null) null else ({ foot() }), content = content)
                    }
                }
            }
        }
        compose.captureWindow(name)
    }

    private val remoteTexts = mapOf(
        "1" to "Draft the notes for the next release",
        "2" to "Reading the commits since the last tag.",
        "3" to "14 commits touch the limiter and 3 the docs. I grouped them by what a person notices first.",
    ).mapValues { KitText(it.value) }

    private val joined = BotThreadUi(
        read = PageRead(KitShown(KitBody.Content)),
        window = KitWindow(
            listOf(
                BotThreadRow("1", 1, Sdk.SidecarThreadUser, person = true),
                BotThreadRow("2", 1, Sdk.SidecarThreadAnswer),
                BotThreadRow("t", 1, Sdk.SidecarThreadTool, part = BotThreadTool("bash", "git log --oneline v1.8..", Sdk.SidecarThreadToolDone, 420)),
                BotThreadRow("3", 1, Sdk.SidecarThreadAnswer),
            ),
            KitNewest.Last,
        ),
        texts = remoteTexts,
        can = BotThreadCan(prompt = true),
        filesElsewhere = true,
    )

    private val asking = joined.copy(
        waiting = listOf(
            BotThreadRow(
                "q", 1, Sdk.SidecarThreadRequest,
                part = BotThreadRequest(
                    "r1", "Which release are the notes for?", "The branch has two tags since the last notes.",
                    method = Sdk.SidecarRunRequestSelect, options = listOf("1.9", "2.0"),
                ),
            ),
        ),
        running = true,
        can = BotThreadCan(prompt = true, steer = true, stop = true, answer = true),
        filesElsewhere = false,
    )

    // a stop that nobody confirmed
    private val unsure = BotThreadTold(failed = Sdk.SidecarThreadToldStop, failedId = Sdk.SidecarThreadTellUnsure)

    private val refused = BotThreadUi(
        read = PageRead(KitShown(KitBody.Unavailable, retry = true), errorId = Sdk.SidecarThreadLinkDenied),
        window = KitWindow(emptyList(), KitNewest.Last),
        linkErrorId = Sdk.SidecarThreadLinkDenied,
    )

    // [barTop] is a status bar, under which nothing of the page may lie
    private fun remote(name: String, ui: BotThreadUi, holder: String = "workshop", barTop: Int = 0) {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                BotRemoteSessionScreen(
                    BotRemoteSessionRoute("device:d2", "a7", rows[2].key, holder, "release-notes"), ui, null, object : BotRemoteSessionActions {}, onBack = {},
                )
            }
        }
        if (0 < barTop) {
            compose.runOnUiThread { setSystemBars(view, barTop) }
            for (words in listOf("release-notes", "Leave")) {
                val place = compose.onNodeWithText(words).getUnclippedBoundsInRoot()
                assertTrue("$words is under the status bar: $place", barTop.dp <= place.top)
            }
        }
        compose.captureWindow(name)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aJoinedSessionStandsUnderTheStatusBar() = remote("bot-session-joined-bars-compact", joined, barTop = 48)

    private val harnessSample = BotHarnessesUi(
        here = BotHarnessHere("working", 3),
        shown = KitShown(KitBody.Content),
        window = KitWindow(
            listOf(
                BotHarnessItem(
                    "d2", name = "workshop", status = "working",
                    agents = listOf(BotHarnessAgent("a7", "release-notes", "qwen3.8-27b", "working", agentCount = 3), BotHarnessAgent("a8", "triage", "gemma-4-12b", "waiting")),
                ),
                BotHarnessItem("d3", name = "nas", status = "ready"),
                BotHarnessItem("d4", status = "not_answering"),
                BotHarnessItem("e1", enclave = true, name = "build-box", status = "ready"),
            ),
            KitNewest.First,
        ),
        deviceCount = 3, enclaveCount = 1, workingCount = 1, readyCount = 2, awayCount = 1,
    )

    private fun harnesses(name: String, ui: BotHarnessesUi = harnessSample) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                BotHarnessesFrame(
                    ui = ui, host = null, query = TextFieldValue(), actions = object : BotHarnessesActions {},
                    onQuery = {}, onBack = {}, onCreate = {}, onSkills = {},
                )
            }
        }
        compose.captureWindow(name)
    }
}
