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
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.balance.EnclaveLaunch
import com.bringyour.network.ui.bot.balance.EnclaveRow
import com.bringyour.network.ui.bot.balance.EnclaveTerms
import com.bringyour.network.ui.bot.balance.OtherPlan
import com.bringyour.network.ui.bot.balance.PlanButton
import com.bringyour.network.ui.bot.balance.PlanCredits
import com.bringyour.network.ui.bot.balance.PlanFoot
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

private const val GERMAN = "de-w360dp-h780dp-port-mdpi"
private const val LARGEST_FONT_SCALE = 2.0f

/** T63 to T68 from fixed values: a made-up catalog, and renewals at UTC noon. */
@Config(qualifiers = WindowSizes.COMPACT)
class PlanSheetScreenshotTest : ScreenshotTest() {
    private val content = kitShown("content", "", false)
    private val month = 1_799_928_000_000
    private val plans = listOf(
        PlanRow("community", "Community", compute = false, monthNanoUsd = 0, credits = 0, current = true, priceState = Sdk.SidecarComputePriceFree),
        PlanRow("network_pro", "Pro", compute = false, monthNanoUsd = 5_000_000_000, credits = 0, storageByteCount = 10_000_000_000),
        PlanRow("mini", "Compute Mini", compute = true, monthNanoUsd = 14_990_000_000, credits = 5, chosen = true, storageByteCount = 10_000_000_000),
        PlanRow("pro", "Compute Pro", compute = true, monthNanoUsd = 29_990_000_000, credits = 15, storageByteCount = 10_000_000_000),
        PlanRow("ultra", "Compute Ultra", compute = true, monthNanoUsd = 99_990_000_000, credits = 70, storageByteCount = 10_000_000_000),
        PlanRow("team", "Team", compute = false, monthNanoUsd = 10_000_000_000, credits = 0, storageByteCount = 10_000_000_000),
    )
    private val ready = PlanButton(Sdk.SidecarComputeActPlan, Sdk.SidecarComputeButtonReady, offerId = "offer", nanoUsd = 14_990_000_000)
    private val choosing = PlansUi(
        read = content, sheet = Sdk.SidecarComputeSheetPlans, action = "enclave", currentPlan = "community", mayBuy = true,
        plans = plans, choices = plans.filter { it.compute },
        chosenPlan = "mini", enclaveMonthNanoUsd = 4_380_000_000, storageGbMonthNanoUsd = 20_000_000, searchNanoUsd = 5_000_000, button = ready,
        credits = PlanCredits(25, 5, 500, 5, method = "card", methods = listOf("card")),
    )
    private val mini = plans.map { it.copy(current = it.plan == "mini", chosen = it.plan == "pro") }

    private object Actions : PlanSheetActions {
        override fun next(offerId: String) = Unit
        override fun payAgain(purchaseId: Long) = Unit
        override fun chooseAnother(purchaseId: Long) = Unit
        override fun openSupport() = Unit
        override fun dismiss() = Unit
        override fun cancelStart() = Unit
        override fun refresh() = Unit
        override fun open(sheet: String, action: String) = Unit
        override fun choose(plan: String) = Unit
        override fun setCredits(credits: Long) = Unit
        override fun setMethod(method: String) = Unit
        override fun raiseCap() = Unit
        override fun setName(name: String) = Unit
        override fun setShape(shape: String) = Unit
        override fun chooseSeller(provider: String) = Unit
        override fun setReserve(reserve: Boolean) = Unit
        override fun chooseEnclave(enclaveId: String) = Unit
        override fun searchSellers(search: String) = Unit
        override fun moreSellers() = Unit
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

    /** The service said no price for one of them: it isn't free, and has no button. */
    private val noPrice = choosing.copy(
        plans = plans.map { if (it.plan == "pro") it.missing().copy(chosen = true) else it.copy(chosen = false) },
        choices = plans.filter { it.compute }.map { if (it.plan == "pro") it.missing().copy(chosen = true) else it.copy(chosen = false) },
        chosenPlan = "pro", button = PlanButton(reason = Sdk.SidecarComputeReasonNoPrice),
    )

    private fun PlanRow.missing() = copy(monthNanoUsd = 0, priceState = Sdk.SidecarComputePriceMissing)

    @Test
    fun noPrice() = sheet("no-price", noPrice)

    @Test
    @Config(qualifiers = GERMAN, fontScale = LARGEST_FONT_SCALE)
    fun noPriceInLargeGerman() = sheet("no-price-german", noPrice)

    @Test
    fun planWithoutAPrice() = sheet(
        "no-price-now",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetUpgrade, currentPlan = "team",
            plans = plans.map { if (it.plan == "team") it.missing().copy(current = true) else it.copy(current = false) },
        ),
    )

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
            read = kitShown("failed", "", true), sheet = Sdk.SidecarComputeSheetPlans, paymentOnly = true,
            purchase = PlanPurchase(Sdk.SidecarComputePurchaseCrediting, Sdk.SidecarComputeMoneyYes, plan = "mini"),
            button = PlanButton(Sdk.SidecarComputeActCheck, Sdk.SidecarComputeButtonReady),
        ),
    )

    /** Paid and being added: the plan that was paid for alone, so nobody chooses and pays a second time meanwhile. */
    private val adding = choosing.copy(
        chosenPlan = "pro", paymentOnly = true, purchase = PlanPurchase(Sdk.SidecarComputePurchaseCrediting, Sdk.SidecarComputeMoneyYes, plan = "pro"),
        button = PlanButton(Sdk.SidecarComputeActCheck, Sdk.SidecarComputeButtonReady),
    )

    @Test
    fun paidAndBeingAdded() {
        sheet("adding", adding)
        compose.onNodeWithText("Compute Pro").assertExists()
        for (other in listOf("Compute Mini", "Compute Ultra", "Add credit", "Compare plans and see what credits buy")) {
            compose.onNodeWithText(other).assertDoesNotExist()
        }
    }

    @Test
    @Config(qualifiers = GERMAN, fontScale = LARGEST_FONT_SCALE)
    fun paidAndBeingAddedInLargeGerman() = sheet("adding-german", adding)

    /** The answer was lost, and so was the check's: nothing is sold for ten minutes. */
    private val notKnown = unsettled(Sdk.SidecarComputeMoneyUnknown, Sdk.SidecarComputeErrorUnanswered) {
        copy(checkErrorId = Sdk.SidecarComputeErrorOffline, againMillis = 1_798_157_400_000)
    }

    /** The ten minutes are over and a check still can't tell: the person may pay again. */
    private val notKnownStill = unsettled(Sdk.SidecarComputeMoneyUnknown, Sdk.SidecarComputeErrorUnanswered) { copy(canPayAgain = true) }

    /** The store took the money and its receipt was refused: support helps, and nothing is sold by itself. */
    private val notAccepted = unsettled(Sdk.SidecarComputeMoneyYes, Sdk.SidecarComputeErrorPaidNotAccepted) { copy(canPayAgain = true) }

    @Test
    fun notKnownYet() = sheet("not-known", notKnown)

    @Test
    fun notKnownAfterTenMinutes() = sheet("not-known-still", notKnownStill)

    @Test
    fun paidNotAccepted() = sheet("paid-not-accepted", notAccepted)

    @Test
    @Config(qualifiers = GERMAN, fontScale = LARGEST_FONT_SCALE)
    fun notKnownYetInLargeGerman() = sheet("not-known-german", notKnown)

    @Test
    @Config(qualifiers = GERMAN, fontScale = LARGEST_FONT_SCALE)
    fun notKnownAfterTenMinutesInLargeGerman() = sheet("not-known-still-german", notKnownStill)

    @Test
    @Config(qualifiers = GERMAN, fontScale = LARGEST_FONT_SCALE)
    fun paidNotAcceptedInLargeGerman() = sheet("paid-not-accepted-german", notAccepted)

    /** The balance from before these credits is not known, so the one now stands beside Pay again. */
    @Test
    fun creditsNotKnown() = sheet(
        "not-known-credits",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetCredits, paymentOnly = true,
            purchase = PlanPurchase(
                Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputeMoneyUnknown, Sdk.SidecarComputeErrorUnanswered, credits = 25,
                canPayAgain = true, balanceNanoUsd = 12_340_000_000,
            ),
            button = PlanButton(Sdk.SidecarComputeActCheck, Sdk.SidecarComputeButtonReady),
        ),
    )

    /** An earlier payment showed up while a second page is open: that page still takes money, so the sheet says to close it. */
    private val secondPage = choosing.copy(
        currentPlan = "mini", chosenPlan = "mini", plans = plans.map { it.copy(current = it.plan == "mini", chosen = it.plan == "mini") },
        paymentOnly = true, purchase = PlanPurchase(Sdk.SidecarComputePurchaseDone, Sdk.SidecarComputeMoneyUnknown, plan = "mini", pageOpen = true),
        button = PlanButton(),
    )

    @Test
    fun secondPageOpen() = sheet("second-page", secondPage)

    @Test
    @Config(qualifiers = GERMAN, fontScale = LARGEST_FONT_SCALE)
    fun secondPageOpenInLargeGerman() = sheet("second-page-german", secondPage)

    private fun unsettled(money: String, errorId: String, change: PlanPurchase.() -> PlanPurchase) = choosing.copy(
        paymentOnly = true, purchase = PlanPurchase(Sdk.SidecarComputePurchaseFailed, money, errorId, plan = "mini").change(),
        button = PlanButton(Sdk.SidecarComputeActCheck, Sdk.SidecarComputeButtonReady),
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

    /** The plan is paid for, so it is the network's own, and the App Store's still renews. */
    @Test
    fun otherStorePaid() = sheet(
        "other-store-paid",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetUpgrade, currentPlan = "pro", chosenPlan = "pro",
            plans = plans.map { it.copy(current = it.plan == "pro", chosen = it.plan == "pro") },
            otherPlan = OtherPlan("Compute Mini", "app_store", Sdk.SidecarComputeRenewalOn, 1_799_000_000_000),
            paymentOnly = true, purchase = PlanPurchase(Sdk.SidecarComputePurchaseDone, Sdk.SidecarComputeMoneyUnknown, plan = "pro"),
            button = PlanButton(),
        ),
    )

    /** Credit came: another member may have bought it, so the sheet says that and the balance, and nothing of this person's payment. */
    private val creditCame = choosing.copy(
        sheet = Sdk.SidecarComputeSheetCredits, paymentOnly = true,
        purchase = PlanPurchase(
            Sdk.SidecarComputePurchaseDone, Sdk.SidecarComputeMoneyUnknown, credits = 25, balanceNanoUsd = 43_160_000_000, pageOpen = true,
        ),
        button = PlanButton(),
    )

    @Test
    fun creditAdded() = sheet("credits-added", creditCame)

    @Test
    @Config(qualifiers = GERMAN, fontScale = LARGEST_FONT_SCALE)
    fun creditAddedInLargeGerman() = sheet("credits-added-german", creditCame)

    @Test
    fun creditsPastALimit() = sheet(
        "credits-limit",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetCredits, credits = choosing.credits.copy(max = 25),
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

    /** The payment page is open: that payment alone, and the way back to the amount and the ways to pay. */
    private val page = choosing.copy(
        sheet = Sdk.SidecarComputeSheetCredits, paymentOnly = true,
        purchase = PlanPurchase(
            Sdk.SidecarComputePurchaseBrowser, Sdk.SidecarComputeMoneyUnknown, credits = 25, url = "https://pay.example/checkout",
            chooseAnother = Sdk.SidecarComputeButtonReady,
        ),
        button = PlanButton(Sdk.SidecarComputeActPage, Sdk.SidecarComputeButtonReady),
    )

    @Test
    fun browser() {
        sheet("browser", page.copy(raiseCap = true))
        compose.onNodeWithText("Choose another amount or way to pay").assertExists()
        for (other in listOf("Raise your monthly cap", "+")) compose.onNodeWithText(other).assertDoesNotExist()
    }

    /** The look whether it was paid didn't answer, so the page stays and says why. */
    @Test
    @Config(qualifiers = GERMAN, fontScale = LARGEST_FONT_SCALE)
    fun browserNotLeftInLargeGerman() =
        sheet("browser-not-left-german", page.copy(purchase = page.purchase.copy(checkErrorId = Sdk.SidecarComputeErrorOffline)))

    /** A page that was left can still be paid: that is said over the choices. */
    @Test
    fun pageLeft() = sheet("page-left", choosing.copy(pageLeft = true))

    @Test
    fun ask() = sheet(
        "ask",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetRequest, mayBuy = false, requestName = "mail-indexer",
            button = PlanButton(Sdk.SidecarComputeActRequest, Sdk.SidecarComputeButtonReady),
        ),
    )

    @Test
    fun storage() = sheet(
        "storage",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetStorage, button = PlanButton(),
            // 100 GB at $0.05 a GB-month: a month, and the 720 of its 730 hours that are set aside
            storage = PlanStorage(100_000_000_000, 4_931_506_849, 5_000_000_000),
        ),
    )

    private val launch = EnclaveLaunch(
        read = content, indexer = true, name = "mail-indexer", shape = "cpu-1", layout = Sdk.SidecarComputeLayoutSmall, sellerCount = 2,
        enclaves = listOf(
            EnclaveRow("enclave-a", "agents-1", running = true, chosen = false, month, 3_000_000_000),
            EnclaveRow("enclave-b", "old-indexer", running = false, chosen = false, 0, 0),
        ),
        shapes = listOf("cpu-1"),
        sellers = listOf(
            SellerRow("cathedral", "cathedral", "Cathedral", "", "us-east", 6_000_000, 0, tierId = Sdk.SidecarModelTierLight),
            SellerRow("hippius", "hippius", "Hippius", "S1", "eu-west", 8_000_000, 1_440_000_000, tierId = Sdk.SidecarModelTierLight),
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

    /**
     * We rent no enclave to a network whose storage is on its own devices: it says so once. Its mail
     * doesn't reach a computer in its own cloud either, so there is no way to one.
     */
    @Test
    fun enclaveNoRoom() {
        sheet(
            "enclave-no-room",
            choosing.copy(
                sheet = Sdk.SidecarComputeSheetIndexer,
                launch = launch.copy(sellerCount = 0, sellersReason = Sdk.SidecarComputeReasonNoRoom, enclaves = emptyList(), sellers = emptyList()),
                button = PlanButton(Sdk.SidecarComputeActReview, Sdk.SidecarComputeButtonOff, Sdk.SidecarComputeReasonNoRoom),
            ),
        )
        compose.onAllNodesWithText("So you can’t rent an enclave here", substring = true).assertCountEquals(1)
        compose.onAllNodesWithText("No seller offers this machine right now.").assertCountEquals(0)
        compose.onAllNodesWithText("In your own cloud").assertCountEquals(0)
    }

    /** The text was read and accepted: the last press starts it and sets the month aside. */
    @Test
    fun enclaveStart() = sheet(
        "enclave-start",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetIndexer,
            button = PlanButton(Sdk.SidecarComputeActStart, Sdk.SidecarComputeButtonReady, offerId = "terms", nanoUsd = 5_760_000_000),
            launch = launch.copy(
                state = Sdk.SidecarComputeLaunchReview, provider = "hippius",
                terms = EnclaveTerms("mail-indexer", true, "cpu-1", "hippius", "Hippius", "S1", "eu-west", "auto", 8_000_000, true, 5_760_000_000, false),
            ),
        ),
    )

    /** Who can read the network's mail stands over the last press. */
    @Test
    fun enclaveStartWarns() = sheet(
        "enclave-start-readers",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetIndexer,
            button = PlanButton(Sdk.SidecarComputeActStart, Sdk.SidecarComputeButtonReady, offerId = "terms", nanoUsd = 4_320_000_000),
            launch = launch.copy(
                state = Sdk.SidecarComputeLaunchReview, provider = "cathedral",
                terms = EnclaveTerms(
                    "mail-indexer", true, "cpu-1", "cathedral", "Cathedral", "", "us-east", "auto", 6_000_000, true, 4_320_000_000, false,
                    mailReaders = Sdk.SidecarMailReadersCathedral,
                ),
            ),
        ),
    )

    @Test
    fun enclaveCreditFirst() = sheet(
        "enclave-credit-first", choosing.copy(sheet = Sdk.SidecarComputeSheetIndexer, launch = launch.copy(errorId = Sdk.SidecarComputeErrorCreditFirst)),
    )

    @Test
    fun enclaveDeviceLimit() = sheet(
        "enclave-device-limit",
        choosing.copy(sheet = Sdk.SidecarComputeSheetIndexer, launch = launch.copy(errorId = Sdk.SidecarComputeErrorDeviceLimit, deviceLimit = 8)),
    )

    /** The sellers' lines wrap where the words are long and the window is narrow. */
    @Test
    @Config(qualifiers = GERMAN)
    fun enclaveInGerman() = sheet(
        "enclave-de",
        choosing.copy(
            sheet = Sdk.SidecarComputeSheetIndexer, launch = launch,
            button = PlanButton(Sdk.SidecarComputeActReview, Sdk.SidecarComputeButtonOff, Sdk.SidecarComputeReasonChooseSeller),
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
