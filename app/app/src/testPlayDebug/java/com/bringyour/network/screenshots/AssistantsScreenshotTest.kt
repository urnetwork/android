package com.bringyour.network.screenshots

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.assistants.Assistant
import com.bringyour.network.ui.settings.assistants.AssistantFrame
import com.bringyour.network.ui.settings.assistants.AssistantsActions
import com.bringyour.network.ui.settings.assistants.AssistantsCloud
import com.bringyour.network.ui.settings.assistants.AssistantsComputer
import com.bringyour.network.ui.settings.assistants.AssistantsHere
import com.bringyour.network.ui.settings.assistants.AssistantsPage
import com.bringyour.network.ui.settings.assistants.AssistantsReview
import com.bringyour.network.ui.settings.assistants.AssistantsUi
import com.bringyour.network.ui.settings.lastingapprovals.LastingApproval
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Settings > Agents > Assistants on a phone, which serves none itself. */
class AssistantsScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun none() = page("assistants-none-compact", AssistantsUi(content))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun some() = page("assistants-compact", some)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun wide() = page("assistants-expanded", some)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 2f)
    fun largestTextFromTheRight() = page("assistants-large-rtl", some)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun removal() = page("assistants-remove-compact", some.copy(review = AssistantsReview("r", Sdk.SidecarAssistantsActRemove, assistantName = "Contoso Assistant")))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun clouds() = page("assistants-clouds-compact", some.copy(computers = emptyList(), assistants = emptyList(), clouds = clouds))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun cloudQuestion() = page(
        "assistants-cloud-turn-on-compact",
        some.copy(review = AssistantsReview("r", Sdk.SidecarAssistantsActTurnOn, cloudName = "Build box", warningId = Sdk.SidecarAssistantsWarningCathedral)),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun one() {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) { AssistantFrame(some.assistants[0], object : AssistantsActions {}) {} }
        }
        compose.captureWindow("assistants-one-compact")
    }

    private fun page(name: String, ui: AssistantsUi) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
                AssistantsPage(ui, SidecarHostState.Online, object : AssistantsActions {}, onBack = {}, openApprovals = {})
            }
        }
        compose.captureWindow(name)
    }

    private companion object {
        val content = PageRead(KitShown(KitBody.Content))
        val clouds = listOf(
            AssistantsCloud("c1", "Build box", AssistantsHere(Sdk.SidecarAssistantsAsked, "", canTurnOff = true)),
            AssistantsCloud("c2", "Mail helper", AssistantsHere(Sdk.SidecarAssistantsOn, "", "https://helper.dana.example/mcp", canTurnOff = true, canConnect = true)),
        )
        val some = AssistantsUi(
            content,
            computers = listOf(AssistantsComputer("d1", "Studio Mac", "https://studio.dana.example/mcp"), AssistantsComputer("d2", "", "https://nas.dana.example/mcp")),
            assistants = listOf(
                Assistant(approval("a1", "Contoso Assistant"), "assistant.contoso.example", readsFiles = true, readsMail = true, readsSessions = true, mayChange = true),
                Assistant(approval("a2", "Fabrikam"), "fabrikam.example", readsNetwork = true),
            ),
        )

        fun approval(key: String, name: String) = LastingApproval(
            key = key, kindId = Sdk.SidecarStandingKindAssistant, name = name, deviceName = "Studio Mac", approvedOnName = "Pixel 9",
            approvedAtMillis = 1_772_444_460_000, expiresAtMillis = 1_775_036_460_000, canTakeBack = true,
        )
    }
}
