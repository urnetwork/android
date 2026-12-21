package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.BotModelSwitch
import com.bringyour.network.ui.bot.balance.ComputeCacheLine
import com.bringyour.network.ui.bot.balance.ComputeCreditLimits
import com.bringyour.network.ui.bot.balance.ComputeEnclaveCard
import com.bringyour.network.ui.bot.balance.ComputeFigures
import com.bringyour.network.ui.bot.balance.ComputeLaunchDisclosure
import com.bringyour.network.ui.bot.balance.ComputeMachine
import com.bringyour.network.ui.bot.balance.ComputePaidPeriod
import com.bringyour.network.ui.bot.balance.ComputePaygoState
import com.bringyour.network.ui.bot.balance.ComputePlan
import com.bringyour.network.ui.bot.balance.ComputePlanActions
import com.bringyour.network.ui.bot.balance.ComputePlanSummaryBody
import com.bringyour.network.ui.bot.balance.ComputePlanUi
import com.bringyour.network.ui.bot.balance.ComputePlans
import com.bringyour.network.ui.bot.balance.ComputePrices
import com.bringyour.network.ui.bot.balance.ComputePrompt
import com.bringyour.network.ui.bot.balance.ComputeReservations
import com.bringyour.network.ui.bot.balance.ComputeReserveRow
import com.bringyour.network.ui.bot.balance.ComputeRetention
import com.bringyour.network.ui.bot.balance.ComputeSeller
import com.bringyour.network.ui.bot.balance.ComputeShapePrice
import com.bringyour.network.ui.bot.balance.ComputeStorageEstimate
import com.bringyour.network.ui.bot.balance.ComputeSuggestion
import com.bringyour.network.ui.bot.balance.ComputeSuggestionCard
import com.bringyour.network.ui.bot.balance.ComputeSwitchCost
import com.bringyour.network.ui.bot.balance.ComputeTierSheet
import com.bringyour.network.ui.theme.SheetBackground
import java.util.Locale
import org.junit.Test
import org.robolectric.annotation.Config

/** Fixed catalog, UTC noon renewals, and a separate sample of each T68 step. */
@Config(qualifiers = WindowSizes.COMPACT)
class ComputeTierScreenshotTest : ScreenshotTest() {
    private val direct = "android_direct"
    private val plans = ComputePlans(
        listOf(
            ComputePlan("community", "Community", 0),
            ComputePlan("network_pro", "Pro", 5_000_000_000),
            ComputePlan("mini", "Compute Mini", 14_990_000_000, 5, tier = "mini"),
            ComputePlan("pro", "Compute Pro", 29_990_000_000, 15, tier = "pro"),
            ComputePlan("ultra", "Compute Ultra", 99_990_000_000, 70, tier = "ultra"),
            ComputePlan("team", "Team", 10_000_000_000),
        ),
        "community",
        ComputePrices(
            credits = ComputeCreditLimits(5_000_000_000, 5_000_000_000, 500_000_000_000, 5_000_000_000, 100_000_000_000),
            summary = listOf(ComputeShapePrice("cpu-1", 4_380_000_000)),
            enclaves = listOf(
                ComputeSeller("cpu-1", "cathedral", 6_000_000, 4_320_000_000),
                ComputeSeller("cpu-1", "hippius", 8_000_000, 5_760_000_000),
            ),
        ),
        salesOpen = true,
        mayBuy = true,
    )
    private val period = ComputePaidPeriod("mini", "active", "stripe", 1_799_928_000_000)
    private val actions = object : ComputePlanActions {
        override fun open(action: String, sheet: String) = Unit
        override fun dismiss() = Unit
        override fun subscribe(plan: String) = Unit
        override fun buy(amount: Long, method: String) = Unit
        override fun request() = Unit
        override fun reserve(enclave: String, on: Boolean) = Unit
        override fun preview(name: String, seller: ComputeSeller, reserve: Boolean, card: ComputeEnclaveCard?) = Unit
        override fun disclosure(shown: ComputeLaunchDisclosure, acknowledge: Boolean) = Unit
        override fun launch() = Unit
        override fun refresh() = Unit
    }

    private fun capture(name: String, beforeCapture: () -> Unit = {}, content: @Composable () -> Unit) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                Column(
                    modifier = Modifier.fillMaxSize().background(SheetBackground).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    content()
                }
            }
        }
        beforeCapture()
        compose.captureWindow("compute-tier-$name")
    }

    @Test
    fun plans() = capture("plans") {
        ComputeTierSheet(ComputePlanUi(plans, prompt = ComputePrompt("tiers", "mini")), actions, direct)
    }

    @Test
    fun nextPlan() = capture("next") {
        val paid = plans.copy(period = period)
        ComputeTierSheet(ComputePlanUi(paid, prompt = ComputePrompt("upgrade", "pro", raiseCap = true)), actions, direct)
    }

    @Test
    fun credits() = capture("credits") {
        ComputeTierSheet(ComputePlanUi(plans, prompt = ComputePrompt("credits")), actions, direct)
    }

    @Test
    fun renewalInPlay() = capture("renewal") {
        val store = plans.copy(period = period.copy(market = "google_play", tier = "ultra"))
        ComputeTierSheet(ComputePlanUi(store, prompt = ComputePrompt("renewal")), actions, "play")
    }

    @Test
    fun request() = capture("request") {
        val member = plans.copy(mayBuy = false)
        ComputeTierSheet(ComputePlanUi(member, prompt = ComputePrompt("request", "mini"), action = "enclave"), actions, direct)
    }

    @Test
    fun enclave() = capture("enclave", beforeCapture = {
        compose.onNodeWithText("mail · Running").assertIsDisplayed()
        compose.onNodeWithText("Reserved until", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Prices for your connected clouds are unavailable.").assertDoesNotExist()
    }) {
        val card = ComputeEnclaveCard("a", "mail", "running", 2, "indexer", "cpu-1", "cathedral")
        val month = ComputeReserveRow("a", period.endMs, 4_320_000_000, renew = true, open = true)
        val balance = ComputeReservations(reserves = listOf(month))
        val ui = ComputePlanUi(plans, balance, prompt = ComputePrompt("enclave"), cards = listOf(card))
        ComputeTierSheet(ui, actions, direct)
    }

    @Test
    fun task() = capture("task", beforeCapture = {
        compose.onNodeWithText("Prices for your connected clouds are unavailable.").assertIsDisplayed()
        val first = compose.onNodeWithText("cathedral · $0.006/h")
        first.assertIsNotSelected()
        compose.onNodeWithText("hippius · $0.008/h").assertIsNotSelected()
        compose.onNodeWithText("AP · anonymous holder").assertExists()
        compose.onNodeWithText("The seller says it’s in Finland").assertExists()
        compose.onNodeWithText("$1.44 a month more than the cheapest").assertExists()
        compose.onNodeWithText("Preview").assertDoesNotExist()
        first.performClick()
        compose.mainClock.advanceTimeBy(1_000)
        first.assertIsSelected()
        compose.onNodeWithText("Reserve this month · $4.32 for 30 days").assertExists()
        compose.onNode(isToggleable()).assertIsOff()
        compose.onNodeWithText("Preview").assertIsNotEnabled()
    }) {
        val prices = plans.prices.copy(
            machines = listOf(
                ComputeMachine("cpu-1", "cathedral", 6_000_000),
                ComputeMachine("cpu-1", "hippius", 8_000_000, "AP", "Finland"),
            ),
        )
        ComputeTierSheet(ComputePlanUi(plans.copy(prices = prices), prompt = ComputePrompt("task")), actions, direct)
    }

    @Test
    fun estimate() = capture("estimate") {
        val estimate = ComputeStorageEstimate(1_972_602_740, 2_000_000_000)
        ComputeTierSheet(ComputePlanUi(plans, prompt = ComputePrompt("storage"), estimate = estimate, estimatedBytes = 40_000_000_000), actions, direct)
    }

    @Test
    fun storagePaused() = capture("storage") {
        val storage = ComputeRetention(0, 100_000_000_000, 4_931_506_850, funded = false)
        val ui = ComputePlanUi(plans, ComputeReservations(storage))
        ComputePlanSummaryBody(ui, actions, direct, storageOnly = true)
    }

    @Test
    fun paidWithReserves() = capture("reserves") {
        val paid = plans.copy(period = period, paygo = ComputePaygoState("on", 30_000_000_000, 5_000_000_000, 10_000_000_000))
        val storage = ComputeRetention(4_931_506_850, 100_000_000_000, 4_931_506_850, funded = true)
        val month = ComputeReserveRow("mail-indexer", period.endMs, 4_320_000_000, renew = true, open = true)
        ComputePlanSummaryBody(ComputePlanUi(paid, ComputeReservations(storage, reserves = listOf(month))), actions, direct)
    }

    @Test
    fun burner() = capture("burner") {
        ComputeSuggestionCard(ComputeSuggestion.BURNER, {}, {})
    }

    @Test
    fun localBot() = capture("bot") {
        ComputeSuggestionCard(ComputeSuggestion.BOT, {}, {})
    }

    @Test
    fun compute() = capture("suggestion") {
        ComputeSuggestionCard(ComputeSuggestion.COMPUTE, {}, {})
    }

    @Test
    fun switchCost() = capture("model-switch") {
        ComputeCacheLine(ComputeFigures(input = 10_000, cached = 8_000, writes = 2_000), Locale.US)
        ComputeSwitchCost(BotModelSwitch("Qwen", "Gemma", 10_000, 80, 4_000_000, 500_000))
    }
}
