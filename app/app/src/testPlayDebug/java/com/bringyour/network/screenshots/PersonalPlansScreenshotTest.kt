package com.bringyour.network.screenshots

import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.plans.PersonalPlanUi
import com.bringyour.network.ui.account.plans.PersonalPlansActions
import com.bringyour.network.ui.account.plans.PersonalPlansUi
import com.bringyour.network.ui.account.plans.PlanAppUi
import com.bringyour.network.ui.account.plans.PlanLimitUi
import com.bringyour.network.ui.account.plans.PlanMachineUi
import com.bringyour.network.ui.account.plans.PlansFrame
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Account > Plans (DESIGN-UI A6) and the machines of Google AI (T61) over sample values. */
class PersonalPlansScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun none() = capture("plans-none", sample.copy(plans = sample.plans.map { PersonalPlanUi(it.key, it.name, it.company, NOT_CONNECTED, canConnect = true) }))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun connected() = capture("plans-connected", sample)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun wide() = capture("plans-expanded", sample)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun machines() = capture("plans-google", sample.copy(machinesOpen = true))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unread() = capture("plans-failed", PersonalPlansUi(read = PageRead(kitShown("failed", "", true))))

    private fun capture(name: String, ui: PersonalPlansUi) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) { PlansFrame(ui, NoPlanActions, onBack = {}) } }
        compose.captureWindow(name)
    }

    private companion object {
        val NOT_CONNECTED: String = Sdk.SidecarPersonalPlanNotConnected

        // Monday the 4th of January 2027, noon in UTC
        const val RESET_MILLIS = 1_799_064_000_000

        val machines = listOf(
            PlanMachineUi(
                "m1", "Dana's Mac", state = Sdk.SidecarPlanMachineSignedIn, version = "2.4", account = "dana@example.com", plan = "AI Pro",
                canDisconnect = true, models = listOf("Gemini 4 Pro", "Gemini 4 Flash"),
                limits = listOf(PlanLimitUi("Gemini 4 Pro", "5 hr", 6200, RESET_MILLIS)),
            ),
            PlanMachineUi("m2", "Build enclave", enclave = true, state = Sdk.SidecarPlanMachineSignedOut, version = "2.4", canSignIn = true),
            PlanMachineUi("m3", "Lab PC", state = Sdk.SidecarPlanMachineNotFound),
        )
        val sample = PersonalPlansUi(
            read = PageRead(kitShown("content", "", false)),
            plans = listOf(
                PersonalPlanUi(
                    Sdk.SidecarPersonalPlanChatGpt, "ChatGPT", "OpenAI", Sdk.SidecarPersonalPlanLimited, "dana@example.com", RESET_MILLIS,
                    waitAtLimit = true, canReplace = true, canDisconnect = true,
                    apps = listOf(PlanAppUi("a", "Dana's Mac", here = false, harness = "opencode", name = "OpenCode", allowed = true)), appsWarn = true,
                ),
                PersonalPlanUi(
                    Sdk.SidecarPersonalPlanGrok, "Grok", "xAI", NOT_CONNECTED, canConnect = true, connectError = Sdk.SidecarPersonalPlanErrorNoReturn,
                ),
                PersonalPlanUi(Sdk.SidecarPersonalPlanGoogle, "Google AI", "Google", Sdk.SidecarPersonalPlanActive, canConnect = true, machines = machines.take(1)),
            ),
            machinesRead = PageRead(kitShown("content", "", false)),
            machines = machines,
            machineCount = 3,
        )
    }
}

internal object NoPlanActions : PersonalPlansActions {
    override fun refresh() = Unit
    override fun clearError() = Unit
    override fun connect(plan: String) = Unit
    override fun replace(plan: String) = Unit
    override fun disconnect(plan: String) = Unit
    override fun setLimitWait(plan: String, wait: Boolean) = Unit
    override fun setAllowed(plan: String, harness: String, allowed: Boolean) = Unit
    override fun proceed(revision: String) = Unit
    override fun cancel() = Unit
    override fun closeMachines() = Unit
    override fun setMachineQuery(query: String) = Unit
    override fun loadMoreMachines() = Unit
    override fun askMachine(key: String, act: String) = Unit
    override fun sendCode(code: String) = Unit
}
