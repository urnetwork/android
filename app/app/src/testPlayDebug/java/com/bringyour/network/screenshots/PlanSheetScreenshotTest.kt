package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.balance.EnclaveDisclosure
import com.bringyour.network.ui.bot.balance.EnclaveLaunch
import com.bringyour.network.ui.bot.balance.EnclaveRow
import com.bringyour.network.ui.bot.balance.EnclaveTerms
import com.bringyour.network.ui.bot.balance.OtherPlan
import com.bringyour.network.ui.bot.balance.PlanButton
import com.bringyour.network.ui.bot.balance.PlanCredits
import com.bringyour.network.ui.bot.balance.PlanFoot
import com.bringyour.network.ui.bot.balance.PlanInvoice
import com.bringyour.network.ui.bot.balance.PlanPurchase
import com.bringyour.network.ui.bot.balance.PlanRequest
import com.bringyour.network.ui.bot.balance.PlanRequestList
import com.bringyour.network.ui.bot.balance.PlanRow
import com.bringyour.network.ui.bot.balance.PlanSheetActions
import com.bringyour.network.ui.bot.balance.PlanSheetBody
import com.bringyour.network.ui.bot.balance.PlanStorage
import com.bringyour.network.ui.bot.balance.PlansUi
import com.bringyour.network.ui.bot.balance.SellerRow
import com.bringyour.network.ui.bot.balance.SuggestionCard
import com.bringyour.network.ui.bot.balance.planSheetTitle
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** T63 to T68 from fixed values: a made-up catalog, and renewals at UTC noon. */
@Config(qualifiers = WindowSizes.COMPACT)
class PlanSheetScreenshotTest : ScreenshotTest() {
    private val content = kitShown("content", "", false)
    private val month = 1_799_928_000_000
    private val plans = listOf(
        PlanRow("community", "Community", compute = false, monthNanoUsd = 0, credits = 0, current = true),
        PlanRow("network_pro", "Pro", compute = false, monthNanoUsd = 5_000_000_000, credits = 0),
        PlanRow("mini", "Compute Mini", compute = true, monthNanoUsd = 14_990_000_000, credits = 5, chosen = true),
        PlanRow("pro", "Compute Pro", compute = true, monthNanoUsd = 29_990_000_000, credits = 15),
        PlanRow("ultra", "Compute Ultra", compute = true, monthNanoUsd = 99_990_000_000, credits = 70),
        PlanRow("team", "Team", compute = false, monthNanoUsd = 10_000_000_000, credits = 0),
    )
    private val ready = PlanButton(Sdk.SidecarComputeActPlan, Sdk.SidecarComputeButtonReady, offerId = "offer", nanoUsd = 14_990_000_000)
    private val choosing = PlansUi(
        read = content, sheet = Sdk.SidecarComputeSheetPlans, action = "enclave", currentPlan = "community", mayBuy = true, plans = plans,
        chosenPlan = "mini", enclaveMonthNanoUsd = 4_380_000_000, storageGbMonthNanoUsd = 20_000_000, searchNanoUsd = 5_000_000, button = ready,
        credits = PlanCredits(25, 5, 500, 5, method = "card", methods = listOf("card")),
    )
    private val mini = plans.map { it.copy(current = it.plan == "mini", chosen = it.plan == "pro") }

    private object Actions : PlanSheetActions {
        override fun next(offerId: String) = Unit
        override fun dismiss() = Unit
        override fun refresh() = Unit
        override fun open(sheet: String, action: String) = Unit
        override fun choose(plan: String) = Unit
        override fun setCredits(credits: Long) = Unit
        override fun setMethod(method: String) = Unit
        override fun openPage(url: String) = Unit
        override fun setName(name: String) = Unit
        override fun setShape(shape: String) = Unit
        override fun chooseSeller(provider: String) = Unit
        override fun setReserve(reserve: Boolean) = Unit
        override fun chooseEnclave(enclaveId: String) = Unit
        override fun searchSellers(search: String) = Unit
        override fun moreSellers() = Unit
        override fun disclosureShown(disclosure: EnclaveDisclosure) = Unit
        override fun openCloud(indexer: Boolean) = Unit
        override fun manageRenewal(market: String) = Unit
    }

    @OptIn(ExperimentalMaterial3Api::class)
    private fun sheet(name: String, ui: PlansUi) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                Column(Modifier.widthIn(max = BottomSheetDefaults.SheetMaxWidth).fillMaxSize().background(SheetBackground).padding(top = 20.dp)) {
                    KitSheetContent(planSheetTitle(ui), foot = { PlanFoot(ui, Actions) }) { PlanSheetBody(ui, Actions, webLinks = true) }
                }
            }
        }
        compose.captureWindow("plan-sheet-$name")
    }

    @Test
    fun plans() = sheet("plans", choosing)

    @Test
    fun loading() = sheet(
        "loading",
        PlansUi(
            sheet = Sdk.SidecarComputeSheetPlans,
            button = PlanButton(Sdk.SidecarComputeActPlan, Sdk.SidecarComputeButtonOff, Sdk.SidecarComputeReasonLoading),
        ),
    )

    /** The plans' read failed after the store charged: the payment is what is told. */
    @Test
    fun paidWithoutARead() = sheet(
        "paid-unread",
        PlansUi(
            read = kitShown("failed", "", true), sheet = Sdk.SidecarComputeSheetPlans,
            purchase = PlanPurchase(Sdk.SidecarComputePurchaseCrediting, Sdk.SidecarComputeMoneyYes, plan = "mini"),
            button = PlanButton(Sdk.SidecarComputeActRetry, Sdk.SidecarComputeButtonReady),
        ),
    )

    /** A guest is told why a sign-in comes first, beside the plan and its price. */
    @Test
    fun guest() = sheet("guest", choosing.copy(button = choosing.button.copy(signInFirst = true)))

    @Test
    fun refused() = sheet(
        "refused",
        choosing.copy(
            purchase = PlanPurchase(
                Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputeMoneyNo, Sdk.SidecarComputeErrorStoreOtherNetwork, plan = "mini",
            ),
        ),
    )

    @Test
    fun otherStore() = sheet(
        "other-store",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetUpgrade, currentPlan = "mini", chosenPlan = "pro", plans = mini, paidMarket = "app_store",
            takesOver = OtherPlan("Compute Mini", "app_store", Sdk.SidecarComputeRenewalOn, 1_799_000_000_000),
            button = ready.copy(nanoUsd = 29_990_000_000),
        ),
    )

    /** The plan is paid for, and the App Store's still renews. */
    @Test
    fun otherStorePaid() = sheet(
        "other-store-paid",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetUpgrade, currentPlan = "mini", chosenPlan = "pro", plans = mini,
            otherPlan = OtherPlan("Compute Mini", "app_store", Sdk.SidecarComputeRenewalOn, 1_799_000_000_000),
            purchase = PlanPurchase(Sdk.SidecarComputePurchaseDone, Sdk.SidecarComputeMoneyYes, plan = "pro"),
            button = PlanButton(),
        ),
    )

    @Test
    fun creditsPastALimit() = sheet(
        "credits-limit",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetCredits,
            purchase = PlanPurchase(
                Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputeMoneyNo, Sdk.SidecarComputeErrorBalanceCap, credits = 100, limitCredits = 25,
            ),
            button = PlanButton(Sdk.SidecarComputeActCredits, Sdk.SidecarComputeButtonReady, offerId = "offer", nanoUsd = 25_000_000_000),
        ),
    )

    @Test
    fun nextPlan() = sheet(
        "next",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetUpgrade, currentPlan = "mini", chosenPlan = "pro", plans = mini, changeNanoUsd = 15_000_000_000,
            raiseCap = true, button = ready.copy(nanoUsd = 29_990_000_000, chargesNow = true),
        ),
    )

    @Test
    fun credits() = sheet(
        "credits",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetCredits,
            button = PlanButton(Sdk.SidecarComputeActCredits, Sdk.SidecarComputeButtonReady, offerId = "offer", nanoUsd = 25_000_000_000),
        ),
    )

    @Test
    fun browser() = sheet(
        "browser",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetCredits,
            purchase = PlanPurchase(
                Sdk.SidecarComputePurchaseBrowser, Sdk.SidecarComputeMoneyUnknown, credits = 25, url = "https://pay.example/checkout",
            ),
            button = PlanButton(Sdk.SidecarComputeActPage, Sdk.SidecarComputeButtonReady),
        ),
    )

    @Test
    fun ask() = sheet(
        "ask",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetRequest, mayBuy = false,
            button = PlanButton(Sdk.SidecarComputeActRequest, Sdk.SidecarComputeButtonReady),
        ),
    )

    @Test
    fun storage() = sheet(
        "storage",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetStorage, button = PlanButton(),
            storage = PlanStorage(2_500_000_000, 4_930_000_000, 50_000_000),
        ),
    )

    private val launch = EnclaveLaunch(
        read = content, indexer = true, name = "mail-indexer", shape = "cpu-1", layout = Sdk.SidecarComputeLayoutSmall, sellerCount = 2,
        enclaves = listOf(EnclaveRow("enclave-a", "agents-1", running = true, chosen = false, month, 3_000_000_000)),
        shapes = listOf("cpu-1"),
        sellers = listOf(
            SellerRow("cathedral", "cathedral", "", "us-east", 6_000_000, 0),
            SellerRow("hippius", "hippius", "S1", "eu-west", 8_000_000, 1_440_000_000),
        ),
    )

    /** No seller is chosen for the person, and the button says that one is needed. */
    @Test
    fun enclave() = sheet(
        "enclave",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetIndexer, launch = launch,
            button = PlanButton(Sdk.SidecarComputeActReview, Sdk.SidecarComputeButtonOff, Sdk.SidecarComputeReasonChooseSeller),
        ),
    )

    @Test
    fun enclaveReview() = sheet(
        "enclave-review",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetIndexer,
            button = PlanButton(Sdk.SidecarComputeActAcknowledge, Sdk.SidecarComputeButtonReady),
            launch = launch.copy(
                state = Sdk.SidecarComputeLaunchReview, provider = "hippius",
                terms = EnclaveTerms("mail-indexer", true, "cpu-1", "hippius", "S1", "eu-west", "auto", 8_000_000, true, 5_760_000_000, false),
                disclosure = EnclaveDisclosure(
                    "enclave:hippius", 3, "S1", "Run your mail's index on this machine?", "Someone else holds this machine.",
                    listOf("What the enclave holds in memory"), listOf("Your devices' keys"), shown = true,
                ),
            ),
        ),
    )

    // T3: what Create remote harness opens over the harnesses
    private val harness = choosing.copy(
        sheet = Sdk.SidecarComputeSheetTask, launch = launch.copy(indexer = false, name = "build-box", enclaves = emptyList()),
        button = PlanButton(Sdk.SidecarComputeActReview, Sdk.SidecarComputeButtonOff, Sdk.SidecarComputeReasonChooseSeller),
    )

    @Test
    fun createHarness() = sheet("harness", harness)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun createHarnessExpanded() = sheet("harness-expanded", harness)

    @Test
    fun suggestionsAndRequests() {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                Column(
                    Modifier.fillMaxSize().background(SheetBackground).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    listOf(
                        Sdk.SidecarComputeSuggestionBurner, Sdk.SidecarComputeSuggestionBot, Sdk.SidecarComputeSuggestionCompute,
                        Sdk.SidecarComputeSuggestionDone,
                    ).forEach { SuggestionCard(it, {}, {}) }
                    PlanRequestList(
                        choosing.copy(requests = listOf(PlanRequest("a", "Dana", "enclave", "mini"), PlanRequest("b", "", "model", "pro"))),
                    ) {}
                }
            }
        }
        compose.captureWindow("plan-suggestions-requests")
    }
}
