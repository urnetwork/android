package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.tiers.TierCompanyUi
import com.bringyour.network.ui.bot.tiers.TierUi
import com.bringyour.network.ui.bot.tiers.TiersActions
import com.bringyour.network.ui.bot.tiers.TiersFrame
import com.bringyour.network.ui.bot.tiers.TiersSheet
import com.bringyour.network.ui.bot.tiers.TiersUi
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** T73, Who can read your work: the page in Settings, and the sheet over the act that waits for it. */
class TiersScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun phone() = page("tiers-compact", sample)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun phoneInTheLargestText() = page("tiers-large-font-compact", sample)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun phoneInArabic() = page("tiers-ar-compact", sample)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun desktop() = page("tiers-expanded", sample)

    // an admin's switch, the last one on, and a company that is off in this region
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun locked() = page(
        "tiers-locked-compact",
        sample.copy(
            canAccept = false, changed = true,
            tiers = listOf(
                sample.tiers[0].copy(canChange = false, lockId = Sdk.SidecarModelTierLockLast),
                sample.tiers[1].copy(companies = listOf(TierCompanyUi("vast", "Vast.ai", Sdk.SidecarModelTierCompanyEnclave, offId = Sdk.SidecarModelTierCompanyOffRegion))),
                sample.tiers[2].copy(on = false, canChange = false, lockId = Sdk.SidecarModelTierLockNetwork, lockByName = "Dana"),
            ),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun overAnAct() = draw("tiers-sheet-compact") {
        KitScreen(title = "Bot", onBack = null) {}
        TiersSheet(sample, object : TiersActions {}, SidecarHostState.Online, onNotNow = {})
    }

    private fun page(name: String, ui: TiersUi) = draw(name) { TiersFrame(ui, object : TiersActions {}, SidecarHostState.Online, onBack = {}) }

    private fun draw(name: String, content: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open, screen = content) }
        compose.captureWindow(name)
    }

    private val sample = TiersUi(
        read = PageRead(kitShown("content", "", false)),
        title = "Who can read your work",
        textVersion = 3,
        canAccept = true,
        note = "Your mail, calendar and files stay on your devices unless an agent of yours needs them.",
        tiers = listOf(
            TierUi(
                "enterprise", Sdk.SidecarModelTierEnterprise,
                "The model runs on your own device, or on a machine that your device checked in full and that a named company answers for.", on = true,
                companies = listOf(
                    TierCompanyUi("own", "", Sdk.SidecarModelTierCompanyOwnDevice),
                    TierCompanyUi("gcp", "Google Cloud", Sdk.SidecarModelTierCompanyOwnCloud),
                ),
            ),
            TierUi(
                "light", Sdk.SidecarModelTierLight,
                "The model runs in protected hardware, though part of that isn’t proven, or nobody named answers for the machine.", on = true,
                companies = listOf(
                    TierCompanyUi("northwind", "Northwind", Sdk.SidecarModelTierCompanyModel),
                    TierCompanyUi("hippius", "Hippius", Sdk.SidecarModelTierCompanyEnclave, isNew = true),
                ),
            ),
            TierUi(
                "not_private", Sdk.SidecarModelTierNotPrivate, "The provider reads what you send.", on = true,
                companies = listOf(
                    TierCompanyUi("claude", "Claude Code", Sdk.SidecarModelTierCompanyHarness),
                    TierCompanyUi("brave", "Brave", Sdk.SidecarModelTierCompanySearch),
                    TierCompanyUi("parallel", "Parallel", Sdk.SidecarModelTierCompanySearch),
                    TierCompanyUi("keys", "", Sdk.SidecarModelTierCompanyKey),
                ),
            ),
        ),
    )
}
