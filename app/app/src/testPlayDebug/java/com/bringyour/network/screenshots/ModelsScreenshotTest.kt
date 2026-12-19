package com.bringyour.network.screenshots

import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.models.ModelDecodeRate
import com.bringyour.network.ui.bot.models.ModelEntry
import com.bringyour.network.ui.bot.models.ModelFileState
import com.bringyour.network.ui.bot.models.ModelKind
import com.bringyour.network.ui.bot.models.ModelLocal
import com.bringyour.network.ui.bot.models.ModelPrices
import com.bringyour.network.ui.bot.models.ModelPull
import com.bringyour.network.ui.bot.models.ModelPullState
import com.bringyour.network.ui.bot.models.ModelResidency
import com.bringyour.network.ui.bot.models.ModelsActions
import com.bringyour.network.ui.bot.models.ModelsAllowOver
import com.bringyour.network.ui.bot.models.ModelsCatalog
import com.bringyour.network.ui.bot.models.ModelsFrame
import com.bringyour.network.ui.bot.models.ModelsMode
import com.bringyour.network.ui.bot.models.ModelsPart
import com.bringyour.network.ui.bot.models.ModelsSettings
import com.bringyour.network.ui.bot.models.ModelsUi
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The Bot tab's Models (T4) at each window size, over a sample catalog as the
 * design draws it: the TEE-only switch and the allow list, the modes, the
 * default's effort, a local model pulling with its progress beside one on the
 * phone, the TEE models with their labels, prices and disclosure lines, one
 * the network may not use, a direct model, and the rows still coming. The
 * content is drawn from a fixed state, not the sdk: the view model's Models()
 * is the ScreenModel tests' to cover. At the compact width alone, the allow
 * list being edited past the number of names the models key holds.
 */
class ModelsScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = capture("models-compact")

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumWidth() = capture("models-medium")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidth() = capture("models-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() = capture("models-compact-height")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anAllowListPastTheKeysBound() = capture("models-allow-over-compact", allowOver)

    private val noActions = object : ModelsActions {
        override fun retry() = Unit
        override fun setMode(mode: ModelsMode) = Unit
        override fun choose(name: String) = Unit
        override fun setEffort(effort: String) = Unit
        override fun setTeeOnly(on: Boolean) = Unit
        override fun setResidency(rule: ModelResidency) = Unit
        override fun setSeller(name: String, on: Boolean) = Unit
        override fun setCacheLonger(mode: String) = Unit
        override fun editAllow() = Unit
        override fun toggleAllow(name: String) = Unit
        override fun saveAllow() = Unit
        override fun cancelAllow() = Unit
        override fun allowEvery() = Unit
        override fun pull(name: String) = Unit
        override fun askRemove(name: String) = Unit
        override fun confirmRemove() = Unit
        override fun cancelRemove() = Unit
        override fun dismissFailure() = Unit
    }

    private fun model(
        name: String,
        kind: ModelKind,
        label: String,
        names: List<String> = listOf(name),
        alias: String = "",
        provider: String = "",
        efforts: List<String> = listOf(),
        defaultEffort: String = "",
        contextWindow: Long = 131_072,
        unavailable: String = "",
        disclosureLine: String = "",
        local: ModelLocal? = null,
        remote: ModelPrices? = null,
    ) = ModelEntry(
        name = name,
        names = names,
        alias = alias,
        provider = provider,
        kind = kind,
        label = label,
        efforts = efforts,
        defaultEffort = defaultEffort,
        contextWindow = contextWindow,
        unavailable = unavailable,
        disclosureLine = disclosureLine,
        local = local,
        remote = remote,
        signed = true,
    )

    private val catalog = ModelsCatalog(
        entries = listOf(
            model(
                "gemma-3-4b", ModelKind.LOCAL, "local",
                contextWindow = 32_768,
                local = ModelLocal(2_500_000_000, ModelFileState.ABSENT, 4_000_000_000, listOf(ModelDecodeRate("Pixel 9 Pro", "gpu", 18.5))),
            ),
            model(
                "gemma-3-1b", ModelKind.LOCAL, "local",
                contextWindow = 32_768,
                local = ModelLocal(600_000_000, ModelFileState.WHOLE, 1_500_000_000, listOf(ModelDecodeRate("Pixel 9 Pro", "gpu", 52.0))),
            ),
            model(
                "chutes-qwen3.8-27b", ModelKind.TEE, "A1",
                names = listOf("chutes-qwen3.8-27b-low", "chutes-qwen3.8-27b", "chutes-qwen3.8-27b-high"),
                alias = "qwen3.8-27b",
                provider = "chutes",
                efforts = listOf("low", "medium", "high"),
                defaultEffort = "medium",
                disclosureLine = "Prompts are not kept after the answer.",
                remote = ModelPrices(600_000_000, 2_400_000_000, 150_000_000, servingCodeUnmeasured = true),
            ),
            model(
                "nearai-glm-5", ModelKind.TEE, "AP",
                provider = "nearai",
                disclosureLine = "Prompts are kept for 30 days for abuse review.",
                remote = ModelPrices(1_000_000_000, 3_200_000_000, 0, servingCodeUnmeasured = false),
            ),
            model(
                "chutes-deepseek-v4", ModelKind.TEE, "A2",
                provider = "chutes",
                unavailable = "Not on this network's plan",
                remote = ModelPrices(2_000_000_000, 8_000_000_000, 500_000_000, servingCodeUnmeasured = false),
            ),
            model(
                "openrouter-kimi-k3", ModelKind.DIRECT, "none",
                provider = "openrouter",
                disclosureLine = "The model's provider may keep prompts under its own terms.",
                remote = ModelPrices(900_000_000, 3_000_000_000, 0, servingCodeUnmeasured = false),
            ),
        ),
        recommended = "gemma-3-4b",
        localUnavailable = "",
        remoteUnavailable = "",
    )

    private val sample = ModelsUi(
        catalog = ModelsPart.Ready(catalog),
        settings = ModelsPart.Ready(ModelsSettings(defaultModel = "chutes-qwen3.8-27b", allow = null, teeOnly = false, unreadable = false)),
        pulls = mapOf("gemma-3-4b" to ModelPull("gemma-3-4b", ModelPullState.RUNNING, 1_000_000_000, 2_500_000_000, "model", "")),
    )

    // as the state machine decides it under this key: usable, and on the phone where local
    private fun choosable(entry: ModelEntry): Boolean =
        entry.unavailable.isEmpty() && (entry.kind != ModelKind.LOCAL || entry.local?.state == ModelFileState.WHOLE)

    // every model chosen, at more names than the key holds: said before Save, which waits
    private val allowOver = sample.copy(
        allowEdit = catalog.entries.map { it.name }.toSet(),
        allowOver = ModelsAllowOver(count = 70, maxCount = 64),
    )

    private fun capture(name: String, ui: ModelsUi = sample) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                ModelsFrame(ui = ui, actions = noActions, choosable = ::choosable, onBack = {})
            }
        }
        compose.captureWindow(name)
    }
}
