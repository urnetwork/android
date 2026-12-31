package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.providers.OverrunUi
import com.bringyour.network.ui.bot.providers.ProviderActions
import com.bringyour.network.ui.bot.providers.ProviderCards
import com.bringyour.network.ui.bot.providers.ProviderScreen
import com.bringyour.network.ui.bot.providers.ProviderUi
import com.bringyour.network.ui.bot.providers.ProvidersUi
import com.bringyour.network.ui.kit.KitFrame
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSurface
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Model providers (DESIGN-UI T60) with one provider in each state, for an Owner and for a member, and the cards on other pages. */
class ProviderScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun owner() = capture("providers-compact", sample)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun member() = capture(
        "providers-member-compact",
        sample.copy(canAnswer = false, rows = sample.rows.map { it.copy(canKeep = false, canStop = false, canResume = false) }),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun question() = capture("providers-question-compact", opened)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun questionBesideTheList() = capture("providers-question-expanded", opened)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unread() = capture("providers-failed", ProvidersUi(read = kitShown("failed", "", true)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun cards() = draw("providers-cards") {
        KitFrame(KitSurface.Page) {
            Column(Modifier.padding(KitSpace.edge)) { ProviderCards(sample, needsYouOnly = false, open = {}, ask = { _, _ -> }) }
        }
    }

    private fun capture(name: String, ui: ProvidersUi) = draw(name) { ProviderScreen(ui, NoProviderActions, onBack = {}) }

    private fun draw(name: String, content: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open, screen = content) }
        compose.captureWindow(name)
    }

    private companion object {
        const val CENT = 10_000_000L

        // the rows say how long ago a call was: whole days, or the words change with the hour of the run
        fun hoursAgo(hours: Long) = System.currentTimeMillis() - hours * 3_600_000

        val call = OverrunUi(
            key = "c1", settleMillis = hoursAgo(3), nanoUsd = 42 * CENT, overrunNanoUsd = 12 * CENT, leftNanoUsd = 30 * CENT,
            budget = "agent_day", agentName = "Scout", model = "DeepSeek R2", askedModel = "",
        )
        val sample = ProvidersUi(
            read = kitShown("content", "", false),
            canAnswer = true,
            stoppedCount = 2,
            rows = listOf(
                ProviderUi(
                    "p1", "Northwind", Sdk.SidecarModelProviderPaused, question = true, canKeep = true, canStop = true,
                    overrunCount = 2, overrunNanoUsd = 20 * CENT, latest = call,
                ),
                ProviderUi("p2", "Contoso", Sdk.SidecarModelProviderStopped, canResume = true, answeredBy = "Dana", answerMillis = hoursAgo(50)),
                ProviderUi(
                    "p3", "Fabrikam", Sdk.SidecarModelProviderKept, canStop = true, answeredBy = "Dana", answerMillis = hoursAgo(200),
                    overrunCount = 4, overrunNanoUsd = 1_234_567, sinceAnswerCount = 3, latest = call.copy(model = "Qwen4 Coder"),
                ),
                ProviderUi("p4", "Tailspin", Sdk.SidecarModelProviderInUse, canStop = true),
            ),
            verifiedHardware = listOf("Chutes", "Engy"),
        )
        val opened = sample.copy(
            open = sample.rows.first(),
            overrunsRead = kitShown("content", "", false),
            overruns = KitWindow(
                listOf(call, call.copy(key = "c2", settleMillis = hoursAgo(72), budget = "device_month", model = "Qwen4 Coder", askedModel = "DeepSeek R2")),
                KitNewest.First, KitMore.End, KitMore.End, 1,
            ),
        )
    }
}

private object NoProviderActions : ProviderActions {
    override fun refresh() = Unit
    override fun openProvider(provider: String) = Unit
    override fun closeProvider() = Unit
    override fun loadOlder() = Unit
    override fun loadNewer() = Unit
    override fun setAtNewest(atNewest: Boolean) = Unit
    override fun ask(provider: String, answer: String) = Unit
    override fun answer(revision: String) = Unit
    override fun cancelAnswer() = Unit
    override fun clearError() = Unit
}
