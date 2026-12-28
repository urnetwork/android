package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.models.ModelReset
import com.bringyour.network.ui.bot.models.ModelResetRowUi
import com.bringyour.network.ui.bot.models.ModelResetUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.models.CombinationUi
import com.bringyour.network.ui.bot.models.ModelAllowRowUi
import com.bringyour.network.ui.bot.models.ModelAllowUi
import com.bringyour.network.ui.bot.models.ModelAlternateUi
import com.bringyour.network.ui.bot.models.ModelCacheShareUi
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
import com.bringyour.network.ui.bot.models.ModelSellersUi
import com.bringyour.network.ui.bot.models.ModelSettingsActions
import com.bringyour.network.ui.bot.models.ModelSettingsFrame
import com.bringyour.network.ui.bot.models.ModelSettingsUi
import com.bringyour.network.ui.bot.models.ModelTagUi
import com.bringyour.network.ui.bot.models.NoModelUi
import com.bringyour.network.ui.bot.models.NoModelWayUi
import com.bringyour.network.ui.bot.models.PickerActions
import com.bringyour.network.ui.bot.models.PickerFrame
import com.bringyour.network.ui.bot.models.PickerRoutes
import com.bringyour.network.ui.bot.models.PickerUi
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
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
    fun sellers() = picker(
        "models-sellers",
        sample.copy(
            combination = combination.copy(
                row = remote.copy(sellerEligible = true, sellers = ModelSellersUi(3, 30_000_000, 1_250_000_000)),
                members = combination.members.takeLast(1),
            ),
        ),
    )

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
                    ModelAllowRowUi("a", "Gemma 4 27B", listOf("local-gemma-4-27b"), "", "", local = true, allowed = true, nameCount = 1),
                    ModelAllowRowUi("b", "DeepSeek R2", listOf("northwind-deepseek-r2-tee-high"), "Northwind", "A1", local = false, allowed = true, nameCount = 3),
                    ModelAllowRowUi("c", "Qwen4 Coder", listOf("contoso-qwen4-coder"), "Contoso", "AP", local = false, allowed = false, nameCount = 2),
                ),
                KitMore.Ready, 41, 4, 64, canSave = true, saving = false,
            ),
        ),
    )

    /** What a save was refused for is said on the page that stays open. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRefusedSaveOfTheAllowed() {
        settings(
            "models-allowed-refused",
            settingsSample.copy(
                allow = ModelAllowUi(
                    "", listOf(ModelAllowRowUi("a", "Gemma 4 27B", listOf("local-gemma-4-27b"), "", "", local = true, allowed = true, nameCount = 1)),
                    KitMore.End, 1, 1, 64, canSave = true, saving = false,
                ),
                errorAct = Sdk.SidecarModelActAllow, errorId = Sdk.SidecarModelErrorRefused,
            ),
        )
        compose.onNodeWithText(NOT_ALLOWED).assertIsDisplayed()
    }

    /** The same over the review of a reset. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRefusedReset() {
        val rows = listOf(ModelResetRowUi(Sdk.SidecarModelTaskChat, "Gemma 4 27B", local = true, free = true, price = "", privacy = "", disclosures = emptyList()))
        val review = ModelResetUi(PageRead(kitShown("content", "", false)), rows, revision = "r1", changed = false, saving = false)
        compose.setContent { URNetworkTheme { ModelReset(review, Sdk.SidecarModelErrorRefused, NoSettingsActions, SidecarHostState.Online) } }
        compose.onNodeWithText(NOT_ALLOWED).assertIsDisplayed()
    }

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

    /** Where the sidecar can't run no task can be chosen, and TEE only isn't said to be off: nobody read it. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun pickerUnavailable() {
        val host = cannotRun {}
        picker("models-unavailable", PickerUi(read = pageReadOf(host), task = Sdk.SidecarModelTaskChat), host)
        compose.onAllNodesWithText("Couldn’t set this up on this device").assertCountEquals(1)
        for (words in listOf("Chat", "How tags are made")) compose.onNodeWithText(words).assertDoesNotExist()
        compose.onNodeWithText("Retry").assertIsDisplayed()
    }

    /** In the list's place, without the words of an empty list or of an error. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPersonWithoutAModel() {
        val routes = PickerRoutes(plans = {}, computers = {})
        draw("models-none") { PickerFrame(PickerUi(PageRead(kitShown("empty", "", false)), task = Sdk.SidecarModelTaskChat, noModel = noModelSample), NoPickerActions, onBack = {}, routes = routes) }
        for (words in listOf("URnetwork has no models of its own to offer yet.", "What you can use now:", "Download a model to this device", "Download", "Use another of your computers")) {
            compose.onNodeWithText(words).assertIsDisplayed()
        }
        compose.onNodeWithText("Chat").assertDoesNotExist()
    }

    /** Somebody who switched every tier off finds the switches here too. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPersonWhoseOwnSettingsLeaveNoModel() {
        var opened = 0
        val routes = PickerRoutes(plans = {}, tiers = { opened += 1 })
        val none = NoModelUi(Sdk.SidecarNoModelOwnSettings, listOf(NoModelWayUi(Sdk.SidecarNoModelWayPlans)))
        draw("models-none-own-settings") {
            PickerFrame(PickerUi(PageRead(kitShown("empty", "", false)), task = Sdk.SidecarModelTaskChat, tiersOffCount = 3, noModel = none), NoPickerActions, onBack = {}, routes = routes)
        }
        compose.onNodeWithText("Your own settings don’t allow any of URnetwork’s models.").assertIsDisplayed()
        compose.onNodeWithText("3 tiers are off").performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    private fun picker(name: String, ui: PickerUi, host: SidecarHostState = SidecarHostState.Online) =
        draw(name) { PickerFrame(ui, NoPickerActions, onBack = {}, host = host) }

    private fun settings(name: String, ui: ModelSettingsUi) = draw(name) {
        ModelSettingsFrame(ui, NoSettingsActions, onBack = {}, openPicker = {}, openTiers = {}, openDefault = {}, openPlans = {}, openReviewer = {})
    }

    private fun draw(name: String, content: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open, screen = content) }
        compose.captureWindow(name)
    }

    private companion object {
        const val NOT_ALLOWED = "Not allowed"

        val noModelSample = NoModelUi(
            Sdk.SidecarNoModelNoneYet,
            listOf(
                NoModelWayUi(Sdk.SidecarNoModelWayDownload, "local-gemma-4-e4b", "Gemma 4 E4B", 3_200_000_000),
                NoModelWayUi(Sdk.SidecarNoModelWayPlans),
                NoModelWayUi(Sdk.SidecarNoModelWayComputer),
            ),
        )
        val local = ModelRowUi(
            "gemma", "r1", Sdk.SidecarModelGroupEnterprise, "Gemma 4 27B", Sdk.SidecarModelTierEnterprise, listOf("local-gemma-4-27b"), local = true, free = true, picked = true,
            tag = ModelTagUi(Sdk.SidecarModelTagMeasured, "1×"), whyId = Sdk.SidecarModelWhyBest, rank = 1,
        )
        val pair = ModelRowUi(
            "gemma+mentor:r2", "r1", Sdk.SidecarModelGroupLight, "Gemma 4 27B with DeepSeek R2", Sdk.SidecarModelTierLight, listOf("local-gemma-4-27b", "northwind-deepseek-r2-tee-high"),
            price = "$0.02 a task", privacy = "Northwind sees what it reviews", tag = ModelTagUi(Sdk.SidecarModelTagProjected, "3.2×", "Solved 74 of 100 like it"), tagOpen = true,
        )
        val remote = ModelRowUi(
            "r2", "r1", Sdk.SidecarModelGroupLight, "DeepSeek R2", Sdk.SidecarModelTierLight, listOf("northwind-deepseek-r2-tee-high"), providerName = "Northwind", label = "AP",
            inputNanoUsd = 270_000_000, outputNanoUsd = 1_100_000_000, privacy = "In a TEE at northwind · AP", tag = ModelTagUi(Sdk.SidecarModelTagMeasured, "2.4×"),
        )
        val sample = PickerUi(
            read = PageRead(kitShown("content", "", false)),
            use = Sdk.SidecarModelUsePersonal,
            task = Sdk.SidecarModelTaskChat,
            baseline = "Against Gemma 4 27B on this device",
            recommended = listOf(local),
            rows = listOf(
                local, pair, remote,
                remote.copy(key = "off", name = "Qwen4 Coder", fullNames = listOf("contoso-qwen4-coder"), group = Sdk.SidecarModelGroupNotPrivate, tierId = Sdk.SidecarModelTierNotPrivate, canPick = false, reason = "Your team's rules turned it off", tag = ModelTagUi()),
                ModelRowUi(
                    "phi", "r1", Sdk.SidecarModelGroupEnterprise, "phi-5-mini", Sdk.SidecarModelTierEnterprise, local = true, free = true, canPick = false,
                    onDevice = ModelFileUi(Sdk.SidecarModelFileDownloading, 2_400_000_000, 41),
                ),
            ),
            totalCount = 5,
            hiddenCount = 3,
            tiersOffCount = 1,
        )
        val combination = CombinationUi(
            row = pair,
            members = listOf(
                ModelMemberUi("Gemma 4 27B", "local-gemma-4-27b", "", "", true, "", "weak", true, "Dec 2026"),
                ModelMemberUi("DeepSeek R2", "northwind-deepseek-r2-tee-high", "Northwind", "A1", true, "Northwind sees what it reviews.", "strong", false, ""),
            ),
            cells = listOf(
                ModelCellUi(Sdk.SidecarModelTaskChat, "", false, pair.tag, "Gemma 4 27B", ModelTagUi(Sdk.SidecarModelTagMeasured, "1×")),
                ModelCellUi(Sdk.SidecarModelTaskHardBug, "", true, null, "Gemma 4 27B", null),
            ),
            figures = ModelFiguresUi(0.74, 21_000_000, 6.5),
            reference = ModelFiguresUi(0.61, 0, 9.0),
            source = "ur.io/models",
            priceDate = "2026-12-20",
            alternates = listOf(ModelAlternateUi("alt", "DeepSeek R2", listOf("contoso-deepseek-r2-tee"), "Contoso", "$0.03 a task", "Contoso sees what it reviews.", on = false)),
        )
        val settingsSample = ModelSettingsUi(
            places = listOf("DE", "FR", "US"),
            read = PageRead(kitShown("content", "", false)),
            canChange = true,
            picks = listOf(
                ModelPickUi(Sdk.SidecarModelTaskChat, Sdk.SidecarModelUsesPick, "Gemma 4 27B", "", local = true, unavailable = false),
                ModelPickUi(Sdk.SidecarModelTaskHardBug, Sdk.SidecarModelUsesPick, "Gemma 4 27B", "DeepSeek R2", local = false, unavailable = false),
            ),
            default = ModelDefaultUi(Sdk.SidecarModelUsesPick, "gemma", "Gemma 4 27B", local = true, effort = "medium", efforts = listOf("low", "medium", "high")),
            cache = ModelCacheUi(Sdk.SidecarModelCacheAuto, "Northwind keeps a prompt for an hour.", listOf(ModelCacheShareUi("DeepSeek R2", listOf("northwind-deepseek-r2-tee-high"), 6200))),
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
    override fun setCacheLonger(mode: String) = Unit
    override fun setSearchEngine(engine: String) = Unit
    override fun setResidencyRule(rule: String) = Unit
    override fun setResidencyPlace(place: String, on: Boolean) = Unit
    override fun cancelResidency() = Unit
    override fun saveResidency() = Unit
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
