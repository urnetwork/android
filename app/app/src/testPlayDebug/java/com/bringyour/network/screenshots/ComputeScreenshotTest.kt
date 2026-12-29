package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import com.bringyour.network.ui.Route
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.balance.AccountAsk
import com.bringyour.network.ui.bot.balance.AskAccount
import com.bringyour.network.ui.bot.balance.BalanceActions
import com.bringyour.network.ui.bot.balance.BalanceFrame
import com.bringyour.network.ui.bot.balance.BalanceUi
import com.bringyour.network.ui.bot.balance.CreditUi
import com.bringyour.network.ui.bot.balance.OtherRenewals
import com.bringyour.network.ui.bot.balance.PaygoActions
import com.bringyour.network.ui.bot.balance.PaygoAskUi
import com.bringyour.network.ui.bot.balance.PaygoPage
import com.bringyour.network.ui.bot.balance.PaygoPageUi
import com.bringyour.network.ui.bot.balance.PaygoUi
import com.bringyour.network.ui.bot.balance.PlanRow
import com.bringyour.network.ui.bot.balance.PlansUi
import com.bringyour.network.ui.bot.balance.ProRenewal
import com.bringyour.network.ui.bot.balance.RefundUi
import com.bringyour.network.ui.bot.balance.ReserveUi
import com.bringyour.network.ui.bot.balance.SearchTermsUi
import com.bringyour.network.ui.bot.balance.ServiceUi
import com.bringyour.network.ui.bot.balance.SpendDayUi
import com.bringyour.network.ui.bot.balance.SpendRowUi
import com.bringyour.network.ui.bot.balance.SpendUi
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.components.ComputeBarUi
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.sdk.Sdk
import java.time.LocalDate
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config
import com.bringyour.network.ui.bot.balance.ChangePlan
import com.bringyour.network.ui.bot.balance.PlanChangeActions
import com.bringyour.network.ui.bot.balance.PlanChangeAsk
import com.bringyour.network.ui.bot.balance.PlanChangePage
import com.bringyour.network.ui.bot.balance.PlanChangeRow
import com.bringyour.network.ui.bot.balance.PlanChangeUi

/**
 * The compute balance (DESIGN-UI T7) from fixed values in UTC, at every
 * width, and at the compact one a low balance, a read that failed with the
 * way to pay still there, and the first moments of a read.
 */
class ComputeScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = capture("compute-compact")

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumWidth() = capture("compute-medium")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidth() = capture("compute-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() = capture("compute-compact-height")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun lowWithEnclavesAtRiskAndAStoresPlan() = capture(
        "compute-low-compact",
        sample.copy(
            state = "low", balanceNanoUsd = 90 * CENT, availableNanoUsd = 40 * CENT, promoNanoUsd = 20 * CENT, atRiskEnclaveCount = 2,
            planMarket = "google_play",
            storagePaused = true, payAct = Sdk.SidecarComputePayCredits,
        ),
    )

    /** Paid for: only now is it said that UR Pro still renews in another store. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun proStillRenewsElsewhere() = capture(
        "compute-pro-renews",
        plans = PlansUi(
            currentPlan = "mini", plans = listOf(PlanRow("mini", "Compute Mini", compute = true, monthNanoUsd = 1_499 * CENT, credits = 5, current = true)),
            proRenewals = listOf(ProRenewal("app_store", 1_799_928_000_000)),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun failedReads() = capture(
        "compute-failed",
        BalanceUi(
            read = kitShown("failed", "", true), spend = SpendUi(read = kitShown("failed", "", true), window = Sdk.SidecarComputeWindowRecent),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun loading() = capture("compute-loading", BalanceUi(spend = SpendUi(window = Sdk.SidecarComputeWindowRecent)))

    /** Where the sidecar can't run: why, once, and Retry, with no button that couldn't answer a press. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unavailable() {
        var retries = 0
        val host = cannotRun { retries++ }
        capture("compute-unavailable", BalanceUi(read = pageReadOf(host).shown), host = host)
        compose.onAllNodesWithText("Couldn’t set this up on this device").assertCountEquals(1)
        for (words in listOf("See plans", "Redeem code", "Last 30 days", "Activity")) compose.onNodeWithText(words).assertDoesNotExist()
        compose.onNodeWithText("Retry").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    /** The activity was open when the sidecar stopped: it says the same, and nothing on it loads for good. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun activityUnavailable() {
        val host = mutableStateOf<SidecarHostState>(SidecarHostState.Online)
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER) {
                BalanceFrame(
                    if (host.value == SidecarHostState.Online) sample else BalanceUi(read = pageReadOf(host.value).shown),
                    Actions, onBack = {}, openPlans = {}, host = host.value,
                )
            }
        }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Activity"))
        compose.onNodeWithText("Activity").performClick()
        compose.runOnIdle { host.value = cannotRun {} }
        compose.captureWindow("compute-activity-unavailable")
        compose.onAllNodesWithText("Couldn’t set this up on this device").assertCountEquals(1)
        compose.onNodeWithText("Retry").assertIsDisplayed()
    }

    /** The storage the plan includes is before the money, says that it is used first, and opens Storage. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun includedStorage() {
        var opened = 0
        capture("compute-included-storage") { opened++ }
        compose.onNodeWithText("3.2 GB of 10 GB", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("This is used first. Your balance pays only for what’s stored above it.", substring = true).performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    /** Without a plan there is no such line, and the bar is money alone. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noIncludedStorage() {
        capture(
            "compute-no-included-storage",
            bar = ComputeBarUi(shown = true, read = content, availableNanoUsd = 1_240 * CENT, availablePoints = 10_000),
        )
        compose.onNodeWithText("Included storage", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    /** What was added to the balance, by day: each kind, and what became of it. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun credits() {
        captureCredits("compute-credits", sample.copy(creditRead = content, credits = KitWindow(credits, KitNewest.First)))
        for (words in listOf("+$15.00", "Added by your plan", "Used up", "$5.00 refunded", "Removed: the payment was returned")) {
            compose.onNode(hasText(words, substring = true)).assertExists()
        }
    }

    /** A credit bought by card opens the controller's question, one from a store its store's page, and any other nothing. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aCreditThatCanBeRefunded() {
        val said = mutableListOf<String>()
        val opened = mutableListOf<String>()
        val rows = listOf(
            CreditUi(
                "card", "2026-12-14", Sdk.SidecarComputeCreditBought, Sdk.SidecarComputeCreditOpen, 2_000 * CENT, leftNanoUsd = 1_240 * CENT,
                refundBy = Sdk.SidecarComputeRefundByCard, refundUntilMillis = 1_799_928_000_000,
            ),
            CreditUi("play", "2026-12-12", Sdk.SidecarComputeCreditPlan, Sdk.SidecarComputeCreditOpen, 1_500 * CENT, leftNanoUsd = 700 * CENT, refundBy = Sdk.SidecarComputeRefundByGooglePlay),
            CreditUi("gift", "2026-12-10", Sdk.SidecarComputeCreditPromotion, Sdk.SidecarComputeCreditOpen, 200 * CENT, leftNanoUsd = 200 * CENT),
        )
        val links = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        showCredits(sample.copy(creditRead = content, credits = KitWindow(rows, KitNewest.First)), RefundActions(said), links)
        compose.captureWindow("compute-credits-refundable")
        compose.onNodeWithText("Can be refunded until", substring = true).performClick()
        compose.onNodeWithText("+$2.00").assertHasNoClickAction()
        compose.onNodeWithText("+$15.00", substring = true).performClick()
        compose.onNodeWithText("Google decides about the refund and pays it.", substring = true).assertExists()
        compose.onNodeWithText("Ask Google").performClick()
        compose.runOnIdle {
            assertEquals(listOf("open card"), said)
            assertEquals(listOf(Sdk.SidecarComputeRefundGooglePlayUrl), opened)
        }
    }

    /** The question names what goes back, what stays and what is left, and each outcome says only what is known. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theRefundAndWhatCameOfIt() {
        val said = mutableListOf<String>()
        val asked = RefundUi(open = true, revision = "r1", nanoUsd = 1_200 * CENT, staysNanoUsd = 40 * CENT, afterNanoUsd = 300 * CENT)
        val shown = mutableStateOf(sample.copy(creditRead = content, credits = KitWindow(credits, KitNewest.First), refund = asked))
        showCredits(shown, RefundActions(said))
        compose.captureWindow("compute-refund-asked")
        for (words in listOf("$12.00 goes back to the card", "$0.40 stays in the balance", "$3.00 of compute is left")) {
            compose.onNodeWithText(words, substring = true).assertExists()
        }
        compose.onNodeWithText("Refund $12.00").performClick()

        fun show(refund: RefundUi) = compose.runOnIdle { shown.value = shown.value.copy(refund = refund) }
        // not known yet: neither done nor failed, and the same can be sent again
        show(asked.copy(state = Sdk.SidecarComputeActionUnknown, errorId = Sdk.SidecarComputeErrorUnanswered, revision = "r2"))
        compose.captureWindow("compute-refund-unknown")
        compose.onNodeWithText("We don’t know yet", substring = true).assertExists()
        compose.onNodeWithText("$12.00 refunded", substring = true).assertDoesNotExist()
        compose.onNodeWithText("didn’t go through", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Try again").performClick()
        // refused, with nothing left to send
        show(RefundUi(open = true, state = Sdk.SidecarComputeActionFailed, errorId = Sdk.SidecarComputeErrorNotRefundable))
        compose.onNodeWithText("Nothing of this credit can be refunded now.").assertExists()
        compose.onNodeWithText("goes back to the card", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        show(RefundUi(open = true, nanoUsd = 1_200 * CENT, state = Sdk.SidecarComputeActionDone))
        compose.onNodeWithText("$12.00 refunded", substring = true).assertExists()
        compose.onNodeWithText("Done").performClick()
        compose.runOnIdle { assertEquals(listOf("send r1", "send r2", "close"), said) }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noCredits() = captureCredits("compute-credits-empty", sample.copy(creditRead = kitShown("empty", "", false)))

    /** Someone whose role may not see them has no row that leads there. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun creditsOfAnotherRole() {
        compose.setContent {
            AccountPageWindow(viewModels, Route.ComputeBalance) {
                BalanceFrame(sample.copy(creditRead = kitShown("not_allowed", "", false)), Actions, onBack = {}, openPlans = {})
            }
        }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Activity"))
        compose.onNodeWithText("Credits").assertDoesNotExist()
    }

    private fun captureCredits(name: String, ui: BalanceUi) {
        showCredits(ui, Actions)
        compose.captureWindow(name)
    }

    private fun showCredits(ui: BalanceUi, actions: BalanceActions, links: UriHandler? = null) = showCredits(mutableStateOf(ui), actions, links)

    private fun showCredits(ui: State<BalanceUi>, actions: BalanceActions, links: UriHandler? = null) {
        compose.setContent {
            AccountPageWindow(viewModels, Route.ComputeBalance) {
                CompositionLocalProvider(LocalUriHandler provides (links ?: LocalUriHandler.current)) {
                    BalanceFrame(ui.value, actions, onBack = {}, openPlans = {})
                }
            }
        }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Credits"))
        compose.onNodeWithText("Credits").performClick()
    }

    /** Every row and button is there by its own field, and does the one thing. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun payAsYouGo() {
        val said = mutableListOf<String>()
        val shown = mutableStateOf(paygo)
        showPaygo(shown, said)
        compose.captureWindow("compute-paygo")
        compose.onNodeWithText("Adding $5.00 as you use it", substring = true).assertExists()
        compose.onNodeWithText("Set up in Stripe").performClick()
        compose.onNodeWithText("Turn off automatic credit").performClick()
        compose.onNodeWithText("Invoices, card and plans").performClick()
        compose.onNodeWithText("Change this on ur.io").assertDoesNotExist()
        compose.runOnIdle { shown.value = paygo.copy(canTurnOn = false, canTurnOff = false, webId = Sdk.SidecarComputeWebCompute) }
        compose.onNodeWithText("Set up in Stripe").assertDoesNotExist()
        compose.onNodeWithText("Turn off automatic credit").assertDoesNotExist()
        compose.onNodeWithText("Change this on ur.io").performClick()
        // an unpaid invoice: the state says so, with the way to pay
        compose.runOnIdle { shown.value = paygo.copy(state = Sdk.SidecarComputePaygoSuspended) }
        compose.captureWindow("compute-paygo-suspended")
        compose.onNodeWithText("An unpaid invoice has paused automatic credit.").assertExists()
        compose.onNodeWithText("Pay the invoice").performClick()
        compose.runOnIdle { assertEquals(listOf("ask on", "ask off", "billing", "web", "billing"), said) }
    }

    /** A store's build: the state alone, with no limit, no button, link or word of who bills it or where it is turned on (StoreBuildTest). */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun payAsYouGoInAStoresBuild() {
        val store = paygo.copy(showsTerms = false, canTurnOn = false, canTurnOff = false, canOpenBilling = false)
        val shown = mutableStateOf(store)
        showPaygo(shown, mutableListOf())
        compose.captureWindow("compute-paygo-store")
        compose.onNodeWithText("Monthly cap (USD)").assertDoesNotExist()
        fun nothingToBuy() {
            for (words in listOf("Set up in Stripe", "Turn off automatic credit", "Invoices, card and plans", "Pay the invoice", "Change this on ur.io")) {
                compose.onNodeWithText(words).assertDoesNotExist()
            }
            for (words in listOf("ur.io", "Stripe")) compose.onNodeWithText(words, substring = true).assertDoesNotExist()
        }
        nothingToBuy()
        compose.runOnIdle { shown.value = store.copy(state = Sdk.SidecarComputePaygoSuspended) }
        nothingToBuy()
        // off alone, once the service takes it from an app
        compose.runOnIdle { shown.value = store.copy(canTurnOff = true) }
        compose.onNodeWithText("Turn off automatic credit").assertExists()
        compose.onNodeWithText("Set up in Stripe").assertDoesNotExist()
    }

    /** T7 has no row for one that is off where nothing can be said of it, and one without a plan too. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun payAsYouGoThatIsOff() {
        val off = sample.copy(planName = "", paygo = PaygoUi(Sdk.SidecarComputePaygoOff, 500 * CENT, 0, 5_000 * CENT))
        val showsOff = mutableStateOf(false)
        compose.setContent {
            AccountPageWindow(viewModels, Route.ComputeBalance) {
                BalanceFrame(
                    off, Actions, onBack = {}, openPlans = {},
                    paygo = paygo.copy(showsOff = showsOff.value, state = Sdk.SidecarComputePaygoOff), paygoActions = Paygo(mutableListOf()),
                )
            }
        }
        compose.onNodeWithText("Pay as you go").assertDoesNotExist()
        compose.runOnIdle { showsOff.value = true }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Pay as you go"))
        compose.onNodeWithText("Pay as you go").performClick()
        compose.onNodeWithText("Set up in Stripe").assertExists()
    }

    /** The fields are the person's once the form is open, and Stripe's page is never told as "on". */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun payAsYouGoIsTurnedOnInStripe() {
        val said = mutableListOf<String>()
        val asked = PaygoAskUi(kind = Sdk.SidecarComputePaygoOn, revision = "r1", thresholdText = "5", billAtText = "20", capText = "50")
        val shown = mutableStateOf(paygo.copy(ask = asked))
        showPaygo(shown, said)
        fun show(ask: PaygoAskUi) = compose.runOnIdle { shown.value = shown.value.copy(ask = ask) }
        compose.captureWindow("compute-paygo-form")
        compose.onNodeWithText("20").performTextReplacement("22")
        show(
            asked.copy(
                revision = "", limitId = Sdk.SidecarComputePaygoBillAt, limitReasonId = Sdk.SidecarComputePaygoLimitStep, limitNanoUsd = 500 * CENT,
                billAtText = "a text of the sdk's",
            ),
        )
        compose.onNodeWithText("22").assertExists()
        compose.onNodeWithText("a text of the sdk's").assertDoesNotExist()
        compose.onAllNodesWithText("in multiples of $5.00", substring = true).assertCountEquals(2)
        compose.captureWindow("compute-paygo-limit")
        val button = hasText("Set up in Stripe") and hasAnyAncestor(isDialog())
        compose.onNode(button).assertIsNotEnabled()
        show(asked.copy(revision = "r2"))
        compose.onNode(button).performClick()
        show(asked.copy(revision = "r2", state = Sdk.SidecarComputeActionOpened))
        compose.onNodeWithText("Finish on Stripe’s page.", substring = true).assertExists()
        compose.onNode(button).performClick()
        compose.runOnIdle { assertEquals(listOf("bill_at 22", "send r2", "send r2"), said) }
        show(asked.copy(revision = "r2", state = Sdk.SidecarComputeActionDone))
        compose.runOnIdle { assertEquals("ask ", said.last()) }
    }

    /** Android ended the app behind Stripe's page: the new form has the controller's amounts, which are what is sent. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun payAsYouGoShowsWhatIsSent() {
        val said = mutableListOf<String>()
        val asked = PaygoAskUi(kind = Sdk.SidecarComputePaygoOn, revision = "r1", thresholdText = "5", billAtText = "50", capText = "100")
        val shown = mutableStateOf(paygo.copy(ask = asked))
        val restoring = StateRestorationTester(compose)
        // one for the page's life, as its view model is
        val actions = Paygo(said)
        restoring.setContent {
            AccountPageWindow(viewModels, Route.ComputeBalance) {
                PaygoPage(shown.value, actions, SidecarHostState.Online, onBack = {})
            }
        }
        compose.onNodeWithText("100").performTextReplacement("20")
        compose.onNodeWithText("20").assertExists()
        restoring.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("100").assertExists()
        compose.onNodeWithText("20").assertDoesNotExist()
        // the same controller, whose form was made anew, has what was typed
        compose.runOnIdle { shown.value = paygo.copy(ask = asked.copy(revision = "r2", capText = "20")) }
        compose.onNodeWithText("20").assertExists()
        compose.onNodeWithText("100").assertDoesNotExist()
        // typed after the button was pressed: the controller takes nothing more
        compose.onNodeWithText("20").performTextReplacement("150")
        compose.runOnIdle { shown.value = paygo.copy(ask = asked.copy(state = Sdk.SidecarComputeActionSending, capText = "20")) }
        compose.onNodeWithText("20").assertExists()
        compose.onNodeWithText("150").assertDoesNotExist()
    }

    /** Off holds with the answer. Without one it is told neither as off nor as failed, and the same can be sent again. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun payAsYouGoIsTurnedOff() {
        val said = mutableListOf<String>()
        val asked = PaygoAskUi(kind = Sdk.SidecarComputePaygoOff, revision = "r1")
        val shown = mutableStateOf(paygo.copy(ask = asked))
        showPaygo(shown, said)
        fun show(ask: PaygoAskUi) = compose.runOnIdle { shown.value = shown.value.copy(ask = ask) }
        compose.captureWindow("compute-paygo-off")
        compose.onNodeWithText("You still pay for credits already added.", substring = true).assertExists()
        compose.onNodeWithText("Turn off").performClick()
        show(asked.copy(state = Sdk.SidecarComputeActionSending))
        compose.onNodeWithText("Cancel").assertIsNotEnabled()
        show(asked.copy(revision = "r2", state = Sdk.SidecarComputeActionUnknown, errorId = Sdk.SidecarComputeErrorUnanswered))
        compose.onNodeWithText("We don’t know yet if it was turned off.", substring = true).assertExists()
        compose.onNodeWithText("It wasn’t turned off", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(listOf("send r1", "send r2", "ask "), said) }
    }

    /** What changes it asks for the account's own sign-in first, which the page says over the buttons that still can be pressed. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun payAsYouGoAsksForTheAccountsSignIn() {
        val why = "To change this, sign in to your account again."
        val said = mutableListOf<String>()
        val shown = mutableStateOf(paygo)
        showPaygo(shown, said)
        compose.onNodeWithText(why, substring = true).assertDoesNotExist()
        compose.runOnIdle { shown.value = paygo.copy(accountSignInFirst = true) }
        compose.onNodeWithText(why, substring = true).assertExists()
        compose.captureWindow("compute-paygo-sign-in")
        compose.onNodeWithText("Turn off automatic credit").performClick()
        compose.runOnIdle { assertEquals(listOf("ask off"), said) }
        // with nothing to press there is nothing to sign in for
        compose.runOnIdle { shown.value = paygo.copy(accountSignInFirst = true, canTurnOn = false, canTurnOff = false, canOpenBilling = false) }
        compose.onNodeWithText(why, substring = true).assertDoesNotExist()
    }

    /** The question before the sign-in says that this phone signs out, and Cancel buys nothing. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theAccountsSignInIsAskedForFirst() {
        val said = mutableListOf<String>()
        compose.setContent {
            AccountPageWindow(viewModels, Route.ComputeBalance) { AskAccount(AccountAsk.Buy, onSignOut = { said += "sign out" }, onDismiss = { said += "leave" }) }
        }
        compose.onNodeWithText("To buy, sign in to your account again.", substring = true).assertExists()
        compose.onNodeWithText("This signs you out on this device", substring = true).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(listOf("leave"), said) }
    }

    /** A setup that was finished and isn't used says why, once: on the form that waited for it, else on the page. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun payAsYouGoSaysWhyTheLastSetupIsNotUsed() {
        val card = "Your last setup in Stripe isn’t used, because its card can’t be billed."
        val shown = mutableStateOf(paygo.copy(state = Sdk.SidecarComputePaygoOff, setupRefusedId = Sdk.SidecarComputePaygoSetupCard))
        showPaygo(shown, mutableListOf())
        compose.onAllNodesWithText(card, substring = true).assertCountEquals(1)
        compose.captureWindow("compute-paygo-refused")
        val asked = PaygoAskUi(kind = Sdk.SidecarComputePaygoOn, revision = "r2", state = Sdk.SidecarComputeActionFailed, errorId = Sdk.SidecarComputePaygoSetupCard)
        compose.runOnIdle { shown.value = shown.value.copy(ask = asked) }
        compose.onAllNodesWithText(card, substring = true).assertCountEquals(1)
        for (reason in listOf(Sdk.SidecarComputePaygoSetupChanged, "a later one")) {
            compose.runOnIdle { shown.value = paygo.copy(setupRefusedId = reason) }
            compose.onNodeWithText("the settings or your plan changed", substring = true).assertExists()
        }
        compose.runOnIdle { shown.value = paygo }
        compose.onNodeWithText("Your last setup in Stripe", substring = true).assertDoesNotExist()
    }

    /** A controller that is new, as after a while in the browser, is asked to open it; back closes it. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun payAsYouGoOpensAgainAfterTheBrowser() {
        val said = mutableListOf<String>()
        val shown = mutableStateOf(paygo.copy(open = false))
        showPaygo(shown, said)
        compose.runOnIdle { assertEquals(listOf("open"), said) }
        compose.runOnIdle { shown.value = paygo }
        compose.runOnIdle { shown.value = paygo.copy(open = false) }
        compose.runOnIdle { assertEquals(listOf("open", "open"), said) }
    }

    private val paygo = PaygoPageUi(
        showsOff = true, showsTerms = true, open = true, read = kitShown("content", "", false), state = Sdk.SidecarComputePaygoOn, blockNanoUsd = 500 * CENT, addedNanoUsd = 500 * CENT,
        thresholdNanoUsd = 500 * CENT, billAtNanoUsd = 2_000 * CENT, capNanoUsd = 5_000 * CENT, canTurnOn = true, canTurnOff = true, canOpenBilling = true,
    )

    private fun showPaygo(ui: State<PaygoPageUi>, said: MutableList<String>) {
        // one for the page's life, as its view model is
        val actions = Paygo(said)
        compose.setContent {
            AccountPageWindow(viewModels, Route.ComputeBalance) {
                PaygoPage(ui.value, actions, SidecarHostState.Online, onBack = {})
            }
        }
    }

    /** The plan is changed at its renewal, and one that waits is taken back. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anotherPlanAtTheRenewal() {
        val mini = ChangePlan("mini", "Compute Mini", 1_000 * CENT, credits = 10)
        val pro = ChangePlan("pro", "Compute Pro", 3_000 * CENT, credits = 32)
        val ultra = ChangePlan("ultra", "Compute Ultra", 10_000 * CENT, credits = 110)
        val end = 1_798_800_000_000L
        val shown = mutableStateOf(
            PlanChangeUi(
                shows = true, open = true, read = kitShown("content", "", false), state = Sdk.SidecarComputeChangeWaits, plan = pro, endMillis = end, next = mini, nextMillis = end,
                rows = listOf(
                    PlanChangeRow(mini, next = true),
                    PlanChangeRow(pro, current = true, atRenewalId = Sdk.SidecarComputeChangeKeep),
                    PlanChangeRow(ultra, canNow = true, nowNanoUsd = 4_100 * CENT, atRenewalId = Sdk.SidecarComputeChangeToOther),
                ),
            ),
        )
        compose.setContent {
            AccountPageWindow(viewModels, Route.ComputeBalance) { PlanChangePage(shown.value, PlanChanges, SidecarHostState.Online, onBack = {}) }
        }
        compose.captureWindow("compute-plan-change")
        compose.runOnIdle {
            shown.value = shown.value.copy(
                ask = PlanChangeAsk(
                    Sdk.SidecarComputeChangeKeep, "r1", Sdk.SidecarComputeChangeLineKeep, from = pro, to = pro, leaves = mini, startMillis = end,
                ),
            )
        }
        compose.captureWindow("compute-plan-change-ask")
    }

    private object PlanChanges : PlanChangeActions {
        override fun openChange() = Unit
        override fun closeChange() = Unit
        override fun askChange(plan: String) = Unit
        override fun sendChange(revision: String) = Unit
        override fun openPlan(plan: String) = Unit
        override fun manageRenewal(market: String) = Unit
        override fun refresh() = Unit
    }

    private class Paygo(private val said: MutableList<String>) : PaygoActions {
        override fun openPaygo() { said += "open" }
        override fun closePaygo() { said += "close" }
        override fun askPaygo(kind: String) { said += "ask $kind" }
        override fun setPaygoLimit(limitId: String, text: String) { said += "$limitId $text" }
        override fun sendPaygo(revision: String) { said += "send $revision" }
        override fun openPaygoWeb() { said += "web" }
        override fun openBilling() { said += "billing" }
        override fun refresh() { said += "refresh" }
    }

    // the terms' date shows in local time: the samples are drawn in UTC on every machine
    private var zone: TimeZone? = null

    @Before
    fun drawInUtc() {
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restoreZone() {
        zone?.let(TimeZone::setDefault)
    }

    private class RefundActions(private val said: MutableList<String>) : BalanceActions by Actions {
        override fun openRefund(key: String) { said += "open $key" }
        override fun sendRefund(revision: String) { said += "send $revision" }
        override fun closeRefund() { said += "close" }
    }

    private object Actions : BalanceActions {
        override fun openRefund(key: String) = Unit
        override fun sendRefund(revision: String) = Unit
        override fun closeRefund() = Unit
        override fun refresh() = Unit
        override fun setWindow(window: String) = Unit
        override fun setActivityShown(shown: Boolean) = Unit
        override fun loadOlder() = Unit
        override fun loadNewer() = Unit
        override fun setAtNewest(atNewest: Boolean) = Unit
        override fun setCreditsShown(shown: Boolean) = Unit
        override fun loadOlderCredits() = Unit
        override fun loadNewerCredits() = Unit
        override fun setCreditsAtNewest(atNewest: Boolean) = Unit
        override fun redeem(code: String) = Unit
        override fun clearNotices() = Unit
        override fun acceptTerms(version: String) = Unit
        override fun setReserve(reserve: ReserveUi, on: Boolean) = Unit
    }

    private val content = kitShown("content", "", false)

    // a month with charges in its last week
    private val days = List(30) { i ->
        val cents = listOf(61L, 107, 143, 81, 21, 168, 114).getOrElse(i - 23) { 0 }
        SpendDayUi(LocalDate.of(2026, 11, 9).plusDays(i.toLong()).toString(), cents * CENT)
    }

    private val credits = listOf(
        CreditUi("f", "2026-12-14", Sdk.SidecarComputeCreditPlan, Sdk.SidecarComputeCreditOpen, 1_500 * CENT, leftNanoUsd = 1_240 * CENT),
        CreditUi(
            "e", "2026-12-14", Sdk.SidecarComputeCreditPromotion, Sdk.SidecarComputeCreditOpen, 200 * CENT, leftNanoUsd = 200 * CENT,
            expireMillis = 1_831_464_000_000,
        ),
        // no credit: all of it is valid longer
        CreditUi("x", "2026-12-05", Sdk.SidecarComputeCreditExtended, state = "", nanoUsd = 0, extendedDays = 3),
        CreditUi("d", "2026-11-30", Sdk.SidecarComputeCreditPaygo, Sdk.SidecarComputeCreditUsed, 500 * CENT),
        CreditUi("c", "2026-11-14", Sdk.SidecarComputeCreditPromotion, Sdk.SidecarComputeCreditExpired, 500 * CENT, expiredNanoUsd = 200 * CENT),
        CreditUi("b", "2026-11-02", Sdk.SidecarComputeCreditBought, Sdk.SidecarComputeCreditRefunded, 2_000 * CENT, leftNanoUsd = 300 * CENT, refundedNanoUsd = 500 * CENT),
        CreditUi("a", "2026-11-02", Sdk.SidecarComputeCreditBought, Sdk.SidecarComputeCreditReversed, 1_000 * CENT),
    )

    private val sample = BalanceUi(
        read = content, state = "active", balanceNanoUsd = 1_240 * CENT, availableNanoUsd = 1_190 * CENT, heldNanoUsd = 50 * CENT,
        promoNanoUsd = 200 * CENT, creditExpireMillis = 1_831_464_000_000,
        reserves = listOf(ReserveUi("enclave-a", "7", "mail-indexer", 1_799_928_000_000, 312 * CENT, renew = true)),
        // 100 GB: 720 hours of the price of a 730-hour month
        storageKeptNanoUsd = 4_931_506_849, storageByteCount = 100_000_000_000, planRead = content, planName = "Compute Mini", planCredits = 5,
        planMarket = "stripe", planRenewMillis = 1_799_928_000_000,
        paygo = PaygoUi("on", 500 * CENT, 500 * CENT, 5_000 * CENT), payAct = Sdk.SidecarComputePayChange,
        spend = SpendUi(
            read = content, window = Sdk.SidecarComputeWindowRecent, dayCount = 30, nanoUsd = 1_066 * CENT, refundedNanoUsd = 10 * CENT,
            savedNanoUsd = 42 * CENT, days = days, agentRead = content,
            services = listOf(
                ServiceUi(Sdk.SidecarComputeServiceInference, 912 * CENT, 10 * CENT, modelCount = 2),
                ServiceUi(Sdk.SidecarComputeServiceEnclaves, 148 * CENT),
                ServiceUi(Sdk.SidecarComputeServiceSearch, 6 * CENT, searchCount = 12),
            ),
            models = listOf(
                SpendRowUi("qwen", "Qwen 3.8 27B", 690 * CENT, cachedBasisPoints = 7_812, cacheWriteTokens = 41_200),
                SpendRowUi("kimi", "Kimi K3", 222 * CENT),
            ),
            agents = listOf(SpendRowUi("agent-a", "limiter-fix", 540 * CENT), SpendRowUi("agent-b", "", 372 * CENT)),
        ),
        terms = SearchTermsUi(
            "3", "Web searches go to a search company without your name or network. Each search is charged to the compute balance.",
            0, accepted = false, current = false,
        ),
    )

    // the balance bar of a plan with storage, once the page's own read is there
    private fun barOf(ui: BalanceUi): ComputeBarUi? = if (ui.read != content) null else ComputeBarUi(
        shown = true, read = content, usedNanoUsd = 912 * CENT, setAsideNanoUsd = ui.heldNanoUsd, availableNanoUsd = ui.availableNanoUsd,
        usedPoints = 3_729, setAsidePoints = 204, availablePoints = 4_867,
        storageShown = true, storageUsedByteCount = 3_200_000_000, storageIncludedByteCount = 10_000_000_000, storageUsedPoints = 384, storageLeftPoints = 816,
    )

    private fun capture(
        name: String,
        ui: BalanceUi = sample,
        plans: PlansUi? = null,
        host: SidecarHostState = SidecarHostState.Online,
        bar: ComputeBarUi? = barOf(ui),
        openStorage: () -> Unit = {},
    ) {
        compose.setContent {
            AccountPageWindow(viewModels, Route.ComputeBalance) {
                BalanceFrame(
                    ui, Actions, onBack = {}, openPlans = {}, host = host, renewals = plans?.let { { OtherRenewals(it) {} } }, bar = bar,
                    openStorage = openStorage,
                )
            }
        }
        compose.captureWindow(name)
    }

    private companion object {
        const val CENT = 10_000_000L
    }
}

/** A page of the signed-in Account, from medium width beside Account's list with [chosenRoute]'s row chosen, as the app has it. */
@Composable
internal fun AccountPageWindow(viewModels: ScreenshotViewModels, chosenRoute: Route, page: @Composable () -> Unit) {
    viewModels.account.setLoginMode(LoginMode.Authenticated)
    AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
        AccountListDetail(viewModels, chosenRoute, shellAccountRows, detail = page)
    }
}
