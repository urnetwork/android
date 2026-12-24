package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.account.keys.KeyAppUi
import com.bringyour.network.ui.account.keys.KeyModelPrice
import com.bringyour.network.ui.account.keys.KeyModelUi
import com.bringyour.network.ui.account.keys.KeyUsageUi
import com.bringyour.network.ui.account.keys.KeyUseUi
import com.bringyour.network.ui.account.keys.ProviderKeyOver
import com.bringyour.network.ui.account.keys.ProviderKeyPageUi
import com.bringyour.network.ui.account.keys.ProviderKeyStepUi
import com.bringyour.network.ui.account.keys.ProviderKeyUi
import com.bringyour.network.ui.account.keys.ProviderKeysActions
import com.bringyour.network.ui.account.keys.ProviderKeysUi
import com.bringyour.network.ui.account.plans.PersonalPlanUi
import com.bringyour.network.ui.account.plans.PersonalPlansUi
import com.bringyour.network.ui.account.plans.PlansFrame
import com.bringyour.network.ui.bot.run.BotRunRequest
import com.bringyour.network.ui.bot.run.BotRunRequestActions
import com.bringyour.network.ui.bot.run.BotRunRequestCard
import com.bringyour.network.ui.bot.run.BotRunRequestOption
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The person's own provider keys (section 56 of DESIGN-THIRD-PASS.md) over sample values. No picture has a key in it. */
class ProviderKeysScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun list() = plans("keys-list", sample)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun listInGerman() = plans("keys-list-de", sample)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun listWide() = plans("keys-list-expanded", sample)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun removed() = plans("keys-removed", sample.copy(removedName = "Anthropic", removedKeyPageUrl = KEY_PAGE))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun key() = over("keys-key", sample.copy(page = page))

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun keyInGerman() = over("keys-key-de", sample.copy(page = page))

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun keyWide() = over("keys-key-expanded", sample.copy(page = page))

    /** Everything a key can ask at once, the most urgent first. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun keyAsks() = over(
        "keys-key-asks",
        sample.copy(
            page = page.copy(
                row = anthropic.copy(
                    state = Sdk.SidecarProviderKeyRefused, unconfirmedLimitNanoUsd = 100_000_000_000, unconfirmedModelCount = 12,
                    notices = listOf(Sdk.SidecarProviderKeyNoticeRefused, Sdk.SidecarProviderKeyNoticeChoices, Sdk.SidecarProviderKeyNoticeFormer),
                ),
            ),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun address() = over("keys-address", sample.copy(step = ProviderKeyStepUi(kind = Sdk.SidecarProviderKeyStepAddress, act = Sdk.SidecarProviderKeyActConnect)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun addressRefused() = over(
        "keys-address-refused",
        sample.copy(
            step = ProviderKeyStepUi(
                kind = Sdk.SidecarProviderKeyStepAddress, act = Sdk.SidecarProviderKeyActConnect, address = "https://build.home.example/v1",
                errorId = Sdk.SidecarProviderKeyErrorAddressPrivate,
            ),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun terms() = over("keys-terms", sample.copy(step = terms))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun field() = over(
        "keys-field",
        sample.copy(step = ProviderKeyStepUi(kind = Sdk.SidecarProviderKeyStepKey, name = "Anthropic", keyPageUrl = KEY_PAGE)),
    )

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun fieldRefusedInGerman() = over(
        "keys-field-refused-de",
        sample.copy(
            step = ProviderKeyStepUi(
                kind = Sdk.SidecarProviderKeyStepKey, name = "Anthropic", keyPageUrl = KEY_PAGE, needsWorkspace = true,
                errorId = Sdk.SidecarProviderKeyErrorWorkspace, providerText = "The key is scoped to an organization.",
            ),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unreachable() = over("keys-unreachable", sample.copy(step = ProviderKeyStepUi(kind = Sdk.SidecarProviderKeyStepUnreachable, name = "Anthropic")))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun choices() = over("keys-choices", sample.copy(step = choices))

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun choicesInGerman() = over("keys-choices-de", sample.copy(step = choices))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun warning() = over(
        "keys-warning",
        sample.copy(
            step = ProviderKeyStepUi(
                kind = Sdk.SidecarProviderKeyStepWarning, name = "Anthropic",
                text = "OpenCode on this computer will spend from your Anthropic key, as much as its monthly limit allows. " +
                    "Turning it off stops it at once, but not a call that is already under way.",
            ),
        ),
    )

    /** What a run asks where its key stopped it: the key is mended on its page, and the run goes on after that. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun runAsks() = capture("keys-run-asks") {
        KitScreen(title = "Release notes", onBack = {}) {
            KitColumn { block("asks") { BotRunRequestCard(stopped, object : BotRunRequestActions {}, openKey = {}) } }
        }
    }

    private fun plans(name: String, ui: ProviderKeysUi) = capture(name) { PlansFrame(personal, NoPlanActions, onBack = {}, keys = ui, keysActions = NoKeyActions) }

    private fun over(name: String, ui: ProviderKeysUi) = capture(name) { ProviderKeyOver(ui, NoKeyActions, SidecarHostState.Online, onExits = {}) }

    private fun capture(name: String, content: @Composable () -> Unit) {
        compose.setContent { AccountPageWindow(viewModels, Route.Settings) { content() } }
        compose.captureWindow(name)
    }

    private companion object {
        const val KEY_PAGE = "https://console.example.com/keys"

        val shown = PageRead(kitShown("content", "", false))
        val personal = PersonalPlansUi(
            read = shown,
            plans = listOf(PersonalPlanUi(Sdk.SidecarPersonalPlanGrok, "Grok", "xAI", Sdk.SidecarPersonalPlanNotConnected, canConnect = true)),
        )
        val anthropic = ProviderKeyUi(
            "anthropickey", "anthropic", "Anthropic", state = Sdk.SidecarProviderKeyActive, revision = "1", limitNanoUsd = 20_000_000_000,
            spentNanoUsd = 4_100_000_000, unsettledNanoUsd = 120_000_000, keyPageUrl = KEY_PAGE,
            canReplace = true, canRemove = true, canChoose = true, canCheck = true,
        )
        val sample = ProviderKeysUi(
            read = shown,
            keys = listOf(
                anthropic,
                ProviderKeyUi("openaikey", "openai", "OpenAI", canConnect = true),
                ProviderKeyUi("geminikey", "gemini", "Google", canConnect = true),
                ProviderKeyUi("xaikey", "xai", "xAI", canConnect = true),
                ProviderKeyUi(
                    "openrouterkey", "openrouter", "OpenRouter", state = Sdk.SidecarProviderKeyRefused, revision = "2", limitNanoUsd = 50_000_000_000,
                    spentNanoUsd = 50_000_000_000, notices = listOf(Sdk.SidecarProviderKeyNoticeRefused), canReplace = true, canRemove = true,
                ),
                ProviderKeyUi(
                    "workkey", "custom", "work", address = "https://models.example.com/v1", state = Sdk.SidecarProviderKeyActive, revision = "3",
                    noLimit = true, canReplace = true, canRemove = true,
                ),
            ),
            canAddAddress = true, addressMaxCount = 8, modelMaxCount = 64,
        )
        val stopped = BotRunRequest(
            "p1", 1, Sdk.SidecarRunRequestSelect, Sdk.SidecarRunPurposeProviderKey, providerKey = "anthropickey", providerKeyName = "Anthropic",
            providerKeyStop = Sdk.SidecarRunKeyStopLimit, canAnswer = true, canCancel = true,
            options = listOf(
                BotRunRequestOption("retry", Sdk.SidecarRunChoiceRetry), BotRunRequestOption("local", Sdk.SidecarRunChoiceLocalModel),
                BotRunRequestOption("paid", Sdk.SidecarRunChoicePaidModel),
            ),
        )
        val models = listOf(
            KeyModelUi("large", "Claude Large", 1_000_000, price = KeyModelPrice(5_000_000_000, 25_000_000_000), chosen = true),
            KeyModelUi("small", "Claude Small", 200_000, price = KeyModelPrice(1_000_000_000, 5_000_000_000), chosen = true),
        )
        val page = ProviderKeyPageUi(
            anthropic, models,
            apps = listOf(
                KeyAppUi("a", "Dana's phone", here = true, harness = "opencode", name = "OpenCode", allowed = false, canAllow = true),
                KeyAppUi("b", "Dana's Mac", here = false, harness = "opencode", name = "OpenCode", allowed = true, canAllow = false),
            ),
            usageRead = shown,
            usage = listOf(
                KeyUsageUi("large", "Claude Large", KeyUseUi(3_900_000_000, 412_000, 73_600), KeyUseUi(21_400_000_000, 2_310_000, 402_000), 2),
                KeyUsageUi("small", "Claude Small", KeyUseUi(200_000_000, 150_000, 10_000), KeyUseUi(900_000_000, 640_000, 52_000), 0),
            ),
        )
        val terms = ProviderKeyStepUi(
            revision = "1", kind = Sdk.SidecarProviderKeyStepTerms, act = Sdk.SidecarProviderKeyActConnect, name = "work",
            address = "https://models.example.com/v1", host = "models.example.com",
            text = "Whoever runs models.example.com can read everything your agents send there: your prompts, files and what tools return. " +
                "URnetwork can't check who that is, or what they keep. Your key goes only to this address.",
            exposed = listOf("Your prompts, files and what tools return", "The address your calls leave from"),
            private = listOf("Your key, to anyone but this address"),
        )
        val choices = ProviderKeyStepUi(
            revision = "1", kind = Sdk.SidecarProviderKeyStepChoices, act = Sdk.SidecarProviderKeyActConnect, name = "Anthropic",
            listState = Sdk.SidecarProviderKeyListReady,
            models = models + listOf(
                KeyModelUi("next", "Claude Next", 200_000, chosen = true),
                KeyModelUi("embed", "Claude Embed", 8_000, canChoose = false),
            ),
            modelCount = 26, moreModels = true, chosenCount = 3, unpricedCount = 1, limitText = "20", canSave = true,
        )
    }
}

private object NoKeyActions : ProviderKeysActions {
    override fun refresh() = Unit
    override fun clearError() = Unit
    override fun openKey(key: String) = Unit
    override fun connect(provider: String) = Unit
    override fun addAddress() = Unit
    override fun replace(key: String) = Unit
    override fun choose(key: String) = Unit
    override fun remove(key: String) = Unit
    override fun checkAgain(key: String) = Unit
    override fun readTerms(key: String) = Unit
    override fun answerChoices(key: String, revision: String, keep: Boolean) = Unit
    override fun keepKey(key: String, revision: String) = Unit
    override fun setAllowed(key: String, harness: String, allowed: Boolean) = Unit
    override fun submitAddress(label: String, address: String) = Unit
    override fun submitKey(key: ByteArray, workspace: String) = Unit
    override fun tryAgain() = Unit
    override fun proceed(revision: String) = Unit
    override fun cancel() = Unit
    override fun setModelQuery(query: String) = Unit
    override fun moreModels() = Unit
    override fun setModel(id: String, on: Boolean) = Unit
    override fun addModel(id: String) = Unit
    override fun setModelPrice(id: String, input: String, output: String) = Unit
    override fun setModelWindow(id: String, tokenCount: Long) = Unit
    override fun setLimit(amount: String) = Unit
    override fun setNoLimit() = Unit
}
