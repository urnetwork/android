package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.models.CombinationUi
import com.bringyour.network.ui.bot.models.ModelAllowRowUi
import com.bringyour.network.ui.bot.models.ModelAllowUi
import com.bringyour.network.ui.bot.models.ModelAlternateUi
import com.bringyour.network.ui.bot.models.ModelCacheUi
import com.bringyour.network.ui.bot.models.ModelCellUi
import com.bringyour.network.ui.bot.models.ModelDefaultUi
import com.bringyour.network.ui.bot.models.ModelExitRowUi
import com.bringyour.network.ui.bot.models.ModelExitUi
import com.bringyour.network.ui.bot.models.ModelExitsUi
import com.bringyour.network.ui.bot.models.ModelFiguresUi
import com.bringyour.network.ui.bot.models.ModelFileUi
import com.bringyour.network.ui.bot.models.ModelMemberUi
import com.bringyour.network.ui.bot.models.ModelPickUi
import com.bringyour.network.ui.bot.models.ModelResidencyUi
import com.bringyour.network.ui.bot.models.ModelRowUi
import com.bringyour.network.ui.bot.models.ModelSettingsActions
import com.bringyour.network.ui.bot.models.ModelSettingsFrame
import com.bringyour.network.ui.bot.models.ModelSettingsUi
import com.bringyour.network.ui.bot.models.ModelTagUi
import com.bringyour.network.ui.bot.models.PickerActions
import com.bringyour.network.ui.bot.models.PickerFrame
import com.bringyour.network.ui.bot.models.PickerUi
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The model picker (DESIGN-UI T4, T47, T48) and Settings > Models (T49, T62, T24) over sample values. */
class ModelsScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun picker() = picker("models-compact", sample)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun pickerBesideACombination() = picker("models-expanded", sample.copy(combination = combination))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun combination() = picker("models-combination", sample.copy(combination = combination))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun loading() = picker("models-loading", PickerUi(task = Sdk.SidecarModelTaskChat))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unread() = picker("models-failed", PickerUi(PageRead(kitShown("failed", "", true)), task = Sdk.SidecarModelTaskChat))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun settings() = settings("models-settings", settingsSample)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun allowed() = settings(
        "models-allowed",
        settingsSample.copy(
            allow = ModelAllowUi(
                "", listOf(
                    ModelAllowRowUi("a", "Gemma 4 27B", "", "", local = true, allowed = true, nameCount = 1),
                    ModelAllowRowUi("b", "DeepSeek R2", "Northwind", "A1", local = false, allowed = true, nameCount = 3),
                    ModelAllowRowUi("c", "Qwen4 Coder", "Contoso", "AP", local = false, allowed = false, nameCount = 2),
                ),
                KitMore.Ready, 41, 4, 64, canSave = true, saving = false,
            ),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun exits() = settings(
        "models-exits",
        settingsSample.copy(
            exitsPage = ModelExitsUi(
                PageRead(kitShown("content", "", false)), settingsSample.exits.first(),
                listOf(
                    ModelExitRowUi("auto", Sdk.SidecarModelExitAuto, "", chosen = true, away = false, canChoose = true, refusedBy = "", refusal = ""),
                    ModelExitRowUi("de", Sdk.SidecarModelExitAuto, "de", chosen = false, away = false, canChoose = true, refusedBy = "", refusal = ""),
                    ModelExitRowUi("mac", Sdk.SidecarModelExitDevice, "Dana's Mac", chosen = false, away = true, canChoose = false, refusedBy = "", refusal = ""),
                ),
            ),
        ),
    )

    private fun picker(name: String, ui: PickerUi) = draw(name) { PickerFrame(ui, NoPickerActions, onBack = {}) }

    private fun settings(name: String, ui: ModelSettingsUi) = draw(name) {
        ModelSettingsFrame(ui, NoSettingsActions, onBack = {}, openPicker = {}, openDefault = {}, openPlans = {})
    }

    private fun draw(name: String, content: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open, screen = content) }
        compose.captureWindow(name)
    }

    private companion object {
        val local = ModelRowUi(
            "gemma", "r1", Sdk.SidecarModelGroupDevice, "Gemma 4 27B", local = true, free = true, picked = true,
            tag = ModelTagUi(Sdk.SidecarModelTagMeasured, "1×"), whyId = Sdk.SidecarModelWhyBest, rank = 1,
        )
        val pair = ModelRowUi(
            "gemma+mentor:r2", "r1", Sdk.SidecarModelGroupTee, "Gemma 4 27B with DeepSeek R2", price = "$0.02 a task",
            privacy = "Northwind sees what it reviews", tag = ModelTagUi(Sdk.SidecarModelTagProjected, "3.2×", "Solved 74 of 100 like it"), tagOpen = true,
        )
        val remote = ModelRowUi(
            "r2", "r1", Sdk.SidecarModelGroupTee, "DeepSeek R2", providerName = "Northwind", label = "A1", inputNanoUsd = 270_000_000,
            outputNanoUsd = 1_100_000_000, privacy = "Verified hardware", tag = ModelTagUi(Sdk.SidecarModelTagMeasured, "2.4×"),
        )
        val sample = PickerUi(
            read = PageRead(kitShown("content", "", false)),
            use = Sdk.SidecarModelUsePersonal,
            task = Sdk.SidecarModelTaskChat,
            baseline = "Against Gemma 4 27B on this device",
            recommended = listOf(local),
            rows = listOf(
                local, pair, remote,
                remote.copy(key = "off", name = "Qwen4 Coder", canPick = false, reason = "Your team's rules turned it off", tag = ModelTagUi()),
                ModelRowUi(
                    "phi", "r1", Sdk.SidecarModelGroupDevice, "Phi 5 mini", local = true, free = true, canPick = false,
                    onDevice = ModelFileUi(Sdk.SidecarModelFileDownloading, 2_400_000_000, 41),
                ),
            ),
            totalCount = 5,
            hiddenCount = 3,
            canSetTeeOnly = true,
        )
        val combination = CombinationUi(
            row = pair,
            members = listOf(
                ModelMemberUi("Gemma 4 27B", "", "", true, "", "weak", true, "Dec 2026"),
                ModelMemberUi("DeepSeek R2", "Northwind", "A1", true, "Northwind sees what it reviews.", "strong", false, ""),
            ),
            cells = listOf(
                ModelCellUi(Sdk.SidecarModelTaskChat, "", false, pair.tag, "Gemma 4 27B", ModelTagUi(Sdk.SidecarModelTagMeasured, "1×")),
                ModelCellUi(Sdk.SidecarModelTaskHardBug, "", true, null, "Gemma 4 27B", null),
            ),
            figures = ModelFiguresUi(0.74, 21_000_000, 6.5),
            reference = ModelFiguresUi(0.61, 0, 9.0),
            source = "ur.io/models",
            priceDate = "2026-12-20",
            alternates = listOf(ModelAlternateUi("alt", "Qwen4 Max", "Contoso", "$0.03 a task", "Contoso sees what it reviews.", on = false)),
        )
        val settingsSample = ModelSettingsUi(
            read = PageRead(kitShown("content", "", false)),
            canChange = true,
            picks = listOf(
                ModelPickUi(Sdk.SidecarModelTaskChat, Sdk.SidecarModelUsesPick, "Gemma 4 27B", "", local = true, unavailable = false),
                ModelPickUi(Sdk.SidecarModelTaskHardBug, Sdk.SidecarModelUsesPick, "Gemma 4 27B", "DeepSeek R2", local = false, unavailable = false),
            ),
            default = ModelDefaultUi(Sdk.SidecarModelUsesPick, "gemma", "Gemma 4 27B", local = true, effort = "medium", efforts = listOf("low", "medium", "high")),
            cache = ModelCacheUi(Sdk.SidecarModelCacheAuto, "Northwind keeps a prompt for an hour.", listOf("DeepSeek R2" to 6200L)),
            allowedCount = 38,
            modelCount = 41,
            residency = ModelResidencyUi(Sdk.SidecarModelResidencyAnywhere, emptyList()),
            residencySaved = ModelResidencyUi(Sdk.SidecarModelResidencyAnywhere, emptyList()),
            exits = listOf(ModelExitUi("", "", tee = false, kind = Sdk.SidecarModelExitAuto, target = "", own = true)),
        )
    }
}

private object NoPickerActions : PickerActions {
    override fun refresh() = Unit
    override fun setTask(task: String) = Unit
    override fun setShowAll(showAll: Boolean) = Unit
    override fun setQuery(query: String) = Unit
    override fun loadOlder() = Unit
    override fun toggleDetail(key: String) = Unit
    override fun openCombination(key: String) = Unit
    override fun closeCombination() = Unit
    override fun pick(row: ModelRowUi) = Unit
    override fun confirmPick(revision: String) = Unit
    override fun cancelPick() = Unit
    override fun setTeeOnly(teeOnly: Boolean) = Unit
    override fun setAnySeller(key: String, anySeller: Boolean) = Unit
    override fun setAlternate(key: String, on: Boolean) = Unit
    override fun download(key: String) = Unit
    override fun remove(key: String) = Unit
    override fun clearError() = Unit
}

private object NoSettingsActions : ModelSettingsActions {
    override fun refresh() = Unit
    override fun clearError() = Unit
    override fun setDefaultEffort(name: String, effort: String) = Unit
    override fun setTeeOnly(teeOnly: Boolean) = Unit
    override fun setCacheLonger(mode: String) = Unit
    override fun setResidencyRule(rule: String) = Unit
    override fun setResidencyPlace(place: String, on: Boolean) = Unit
    override fun cancelResidency() = Unit
    override fun saveResidency() = Unit
    override fun places(): List<String> = listOf("DE", "FR", "US")
    override fun editAllowed() = Unit
    override fun cancelAllowed() = Unit
    override fun setAllowed(name: String, allowed: Boolean) = Unit
    override fun setAllowedQuery(query: String) = Unit
    override fun loadMoreAllowed() = Unit
    override fun saveAllowed() = Unit
    override fun allowEvery() = Unit
    override fun openReset() = Unit
    override fun cancelReset() = Unit
    override fun confirmReset(revision: String) = Unit
    override fun openExits(provider: String, away: String) = Unit
    override fun closeExits() = Unit
    override fun chooseExit(key: String) = Unit
}
