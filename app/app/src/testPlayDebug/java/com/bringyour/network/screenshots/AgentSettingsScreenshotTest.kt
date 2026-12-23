package com.bringyour.network.screenshots

import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.intent.AgentApprovalUi
import com.bringyour.network.ui.bot.intent.AgentDigestUi
import com.bringyour.network.ui.bot.intent.AgentFolderUi
import com.bringyour.network.ui.bot.intent.AgentSettingsActions
import com.bringyour.network.ui.bot.intent.AgentSettingsFrame
import com.bringyour.network.ui.bot.intent.AgentSettingsUi
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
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

    private fun capture(name: String, ui: AgentSettingsUi) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) { AgentSettingsFrame(ui, NoAgentActions, onBack = {}, openInstructions = {}) }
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
