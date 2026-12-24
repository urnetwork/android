package com.bringyour.network.screenshots

import com.bringyour.network.ui.Route
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.intent.AgentApprovalUi
import com.bringyour.network.ui.bot.intent.AgentDigestUi
import com.bringyour.network.ui.bot.intent.AgentFolderUi
import com.bringyour.network.ui.bot.intent.AgentSettingsActions
import com.bringyour.network.ui.bot.intent.AgentSettingsFrame
import com.bringyour.network.ui.bot.intent.AgentSettingsUi
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** Settings > Agents (DESIGN-UI T72) over sample values. */
class AgentSettingsScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun ready() = capture("agent-settings-compact", sample)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun wide() = capture("agent-settings-expanded", sample)

    // a setting made with a newer version, and one just changed
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun changed() = capture("agent-settings-changed", sample.copy(whenBusy = "", undoSetting = Sdk.SidecarAgentSettingHedge))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun loading() = capture("agent-settings-loading", AgentSettingsUi())

    /** Where the sidecar can't run the page says so once, with nothing that loads for good or that no read stands behind. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unavailable() {
        var retries = 0
        val host = cannotRun { retries++ }
        capture("agent-settings-unavailable", AgentSettingsUi(read = pageReadOf(host)), host)
        compose.onAllNodesWithText("Couldn’t set this up on this device").assertCountEquals(1)
        for (words in listOf("Folders", "Add folder")) compose.onNodeWithText(words).assertDoesNotExist()
        compose.onNodeWithText("Retry").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    /** Approvals that couldn't be read don't pass for none. None at all are left out, with their title. */
    @Test
    @Config(qualifiers = "w411dp-h1400dp-port-xhdpi")
    fun approvalsUnread() {
        val failed = PageRead(kitShown("failed", "", true))
        capture("agent-settings-approvals-failed", sample.copy(folders = emptyList(), approvalsRead = failed, approvals = emptyList()))
        compose.onNodeWithText("Finish without asking").assertExists()
        compose.onNodeWithText("Retry").assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h1400dp-port-xhdpi")
    fun approvalsNone() {
        capture("agent-settings-approvals-none", sample.copy(folders = emptyList(), approvals = emptyList()))
        compose.onNodeWithText("Finish without asking").assertDoesNotExist()
    }

    private fun capture(name: String, ui: AgentSettingsUi, host: SidecarHostState = SidecarHostState.Online) {
        compose.setContent {
            AccountPageWindow(viewModels, Route.Settings) {
                AgentSettingsFrame(ui, NoAgentActions, onBack = {}, openInstructions = {}, host = host)
            }
        }
        compose.captureWindow(name)
    }

    private companion object {
        val shown = PageRead(kitShown("content", "", false))
        val sample = AgentSettingsUi(
            read = shown, canChange = true, instructionsByteCount = 412, instructionsChangedMillis = System.currentTimeMillis() - 7_200_000,
            hedge = Sdk.SidecarAgentHedgeAuto, whenBusy = Sdk.SidecarAgentWhenBusyAuto, defaultMinutes = 60, proposalCapMinutes = 240, notifyFirstPass = true,
            digestRead = shown, digest = AgentDigestUi(on = true, day = 1, hour = 9, minute = 0),
            approvalsRead = shown,
            approvals = listOf(
                AgentApprovalUi("a", "demo", "example.test/demo", "main", "merge", standing = true),
                AgentApprovalUi("b", "site", "example.test/site", "main", "pull_request", standing = false),
            ),
            foldersRead = shown,
            folders = listOf(
                AgentFolderUi("/home/dana/work", Sdk.SidecarAgentFolderReady, 18_204, 12, ""),
                AgentFolderUi("/home/dana/notes", Sdk.SidecarAgentFolderIndexing, 0, 0, ""),
            ),
        )
    }
}

private object NoAgentActions : AgentSettingsActions {
    override fun refresh() = Unit
    override fun clearError() = Unit
    override fun undo() = Unit
    override fun setHedge(hedge: String) = Unit
    override fun setWhenBusy(whenBusy: String) = Unit
    override fun setDefaultMinutes(minutes: Long) = Unit
    override fun setProposalCapMinutes(minutes: Long) = Unit
    override fun setNotifyFirstPass(notify: Boolean) = Unit
    override fun setDigest(digest: AgentDigestUi) = Unit
    override fun askRevoke(key: String) = Unit
    override fun askRemoveFolder(path: String) = Unit
    override fun confirm(revision: String) = Unit
    override fun cancelReview() = Unit
    override fun loadMoreApprovals() = Unit
    override fun loadMoreFolders() = Unit
}
