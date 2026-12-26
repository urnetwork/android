package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.run.BotRunRequest
import com.bringyour.network.ui.bot.run.BotRunRequestActions
import com.bringyour.network.ui.bot.run.BotRunRequestCard
import com.bringyour.network.ui.bot.run.BotRunRequestOption
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.toconfirm.SettingNotUsed
import com.bringyour.network.ui.settings.toconfirm.SettingToConfirm
import com.bringyour.network.ui.settings.toconfirm.SettingToConfirmRow
import com.bringyour.network.ui.settings.toconfirm.SettingValue
import com.bringyour.network.ui.settings.toconfirm.SettingsToConfirmActions
import com.bringyour.network.ui.settings.toconfirm.SettingsToConfirmFrame
import com.bringyour.network.ui.settings.toconfirm.SettingsToConfirmRow
import com.bringyour.network.ui.settings.toconfirm.SettingsToConfirmUi
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The settings that a removed device left to confirm (D-UI-109): their page, the rows that lead there, and a run that waits for them. */
class SettingsToConfirmScreenshotTest : ScreenshotTest() {

    private val laptop = "Kim\u2019s old laptop"
    private val allow = waits(Sdk.SidecarSettingModelsAllow, SettingValue(Sdk.SidecarSettingValueList, items = listOf("claude-sonnet-*", "gemma-4-e4b")))
    private val residency = waits(
        Sdk.SidecarSettingModelsResidency, SettingValue(Sdk.SidecarSettingValueFields, fields = listOf("allow" to """["EU/EEA","CH"]""")), Sdk.SidecarSettingReset,
    )
    private val egress = waits(
        Sdk.SidecarSettingModelsEgress, SettingValue(Sdk.SidecarSettingValueFields, fields = listOf("default" to "auto:DE", "openai" to "exit:office")),
        Sdk.SidecarSettingUnclear, SettingValue(Sdk.SidecarSettingValueFields, fields = listOf("default" to "device")),
    )
    private val approvals = waits(Sdk.SidecarSettingApprovals, SettingValue(Sdk.SidecarSettingValueWord, "ask"), Sdk.SidecarSettingReset)
    private val deadlines = waits(
        Sdk.SidecarSettingDeadlines,
        SettingValue(
            Sdk.SidecarSettingValueFields,
            fields = listOf("default_minutes" to "90", "notify_first_pass" to "true", "proposal_cap_minutes" to "480"),
        ),
    )
    private val instructions = waits(
        Sdk.SidecarSettingInstructions, SettingValue(Sdk.SidecarSettingValueText, "Answer in German.\nNever push to main."), Sdk.SidecarSettingOther,
        SettingValue(Sdk.SidecarSettingValueText, "Answer in German."),
    )

    private val ui = SettingsToConfirmUi(
        PageRead(KitShown(KitBody.Content)),
        listOf(kept(approvals), kept(allow), SettingToConfirmRow(egress, Sdk.SidecarSettingChoiceNone, canChooseTheirs = true), kept(residency)),
        modelsWait = true, remoteModelsWait = true, revision = "r1", chosenCount = 3, canConfirm = true,
    )

    private fun waits(key: String, value: SettingValue, reason: String = Sdk.SidecarSettingWritten, theirs: SettingValue? = null) =
        SettingToConfirm(key, value, theirs, reason, laptop)

    private fun kept(setting: SettingToConfirm) = SettingToConfirmRow(setting, Sdk.SidecarSettingChoiceKeep)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatWaits() = page("settings-confirm-compact", ui)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun wide() = page("settings-confirm-expanded", ui)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 2f)
    fun largestTextFromTheRight() = page("settings-confirm-large-rtl", ui)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun textsDeadlinesAndWhatIsNotUsed() = page(
        "settings-confirm-texts-compact",
        ui.copy(
            settings = listOf(kept(instructions), kept(deadlines)), modelsWait = false, remoteModelsWait = false, chosenCount = 2,
            notUsed = listOf(SettingNotUsed("models.default", SettingValue(Sdk.SidecarSettingValueWord, "claude-sonnet-5"))),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theyChangedMeanwhile() = page("settings-confirm-changed-compact", ui.copy(failedReason = Sdk.SidecarSettingsToConfirmChanged))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theRowsThatLeadThere() = draw("settings-confirm-rows-compact") {
        SettingsToConfirmRow(ui) {}
        SettingsToConfirmRow(ui.copy(modelsWait = false)) {}
        SettingsToConfirmRow(ui.copy(settings = listOf(kept(instructions)), modelsWait = false, remoteModelsWait = false)) {}
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRunWaitsForThem() = draw("settings-confirm-run-compact") {
        BotRunRequestCard(
            BotRunRequest(
                key = "q1", version = 1, kind = Sdk.SidecarRunRequestSelect, purpose = Sdk.SidecarRunPurposeSettings,
                options = listOf(
                    BotRunRequestOption("confirm", Sdk.SidecarRunChoiceConfirmSettings), BotRunRequestOption("stop", Sdk.SidecarRunChoiceStop),
                ),
                settings = listOf(allow, egress, residency), canAnswer = true, canCancel = true,
            ),
            object : BotRunRequestActions {},
        )
    }

    private fun page(name: String, ui: SettingsToConfirmUi) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                SettingsToConfirmFrame(ui, SidecarHostState.Online, object : SettingsToConfirmActions {}, onBack = {})
            }
        }
        compose.captureWindow(name)
    }

    private fun draw(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, TopLevelTabs.open) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) { content() }
            }
        }
        compose.captureWindow(name)
    }
}
