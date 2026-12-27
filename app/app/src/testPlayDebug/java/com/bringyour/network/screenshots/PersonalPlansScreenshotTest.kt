package com.bringyour.network.screenshots

import com.bringyour.network.ui.Route
import com.bringyour.network.ui.account.plans.PersonalPlanUi
import com.bringyour.network.ui.account.plans.PersonalPlansActions
import com.bringyour.network.ui.account.plans.PersonalPlansUi
import com.bringyour.network.ui.account.plans.PlanStepUi
import com.bringyour.network.ui.account.plans.PlansFrame
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Account > Plans (DESIGN-UI A6) over sample values. */
class PersonalPlansScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun none() = capture("plans-none", sample.copy(plans = listOf(chatGpt, grok)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun connected() = capture("plans-connected", sample)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun wide() = capture("plans-expanded", sample)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun code() = capture(
        "plans-code",
        sample.copy(
            step = PlanStepUi(
                "r1", Sdk.SidecarPersonalPlanStepCode, Sdk.SidecarPersonalPlanConnect, Sdk.SidecarPersonalPlanGrok, "Grok", "xAI",
                code = "WXYZ-1234", address = "https://accounts.example.com/device", expireMillis = RESET_MILLIS,
            ),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unread() = capture("plans-failed", PersonalPlansUi(read = PageRead(kitShown("failed", "", true))))

    private fun capture(name: String, ui: PersonalPlansUi) {
        compose.setContent { AccountPageWindow(viewModels, Route.Settings) { PlansFrame(ui, NoPlanActions, onBack = {}) } }
        compose.captureWindow(name)
    }

    private companion object {
        // Monday the 4th of January 2027, noon in UTC
        const val RESET_MILLIS = 1_799_064_000_000

        val chatGpt = PersonalPlanUi(Sdk.SidecarPersonalPlanChatGpt, "ChatGPT", "OpenAI", Sdk.SidecarPersonalPlanNotConnected, canConnect = true)
        val grok = PersonalPlanUi(Sdk.SidecarPersonalPlanGrok, "Grok", "xAI", Sdk.SidecarPersonalPlanNotConnected, canConnect = true)
        val sample = PersonalPlansUi(
            read = PageRead(kitShown("content", "", false)),
            plans = listOf(
                chatGpt.copy(
                    state = Sdk.SidecarPersonalPlanActive, account = "dana@example.com", waitAtLimit = true, canConnect = false, canUseAnother = true,
                    canDisconnect = true, canSetLimitWait = true, canSetBackground = true,
                ),
                grok.copy(
                    state = Sdk.SidecarPersonalPlanLimited, account = "dana@example.com", retryMillis = RESET_MILLIS, usageUrl = "https://grok.example.com/usage",
                    canConnect = false, canTryAgain = true, canUseAnother = true, canDisconnect = true, canSetLimitWait = true,
                ),
            ),
        )
    }
}

/** A page's acts that do nothing. */
internal object NoPlanActions : PersonalPlansActions
