package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.team.AccountTeam
import com.bringyour.network.ui.account.team.AccountTeamIdentity
import com.bringyour.network.ui.account.team.TeamPlanActions
import com.bringyour.network.ui.account.team.TeamPlanFrame
import com.bringyour.network.ui.account.team.TeamPlanNote
import com.bringyour.network.ui.account.team.TeamPlanSeats
import com.bringyour.network.ui.account.team.TeamPlanTerm
import com.bringyour.network.ui.account.team.TeamPlanUi
import com.bringyour.network.ui.account.team.TeamSeatChange
import com.bringyour.network.ui.account.team.TeamSeatsContent
import com.bringyour.network.ui.account.team.TeamSeatsFoot
import com.bringyour.network.ui.account.team.TeamSubscription
import com.bringyour.network.ui.account.team.teamAmount
import com.bringyour.network.ui.bot.balance.PlanButton
import com.bringyour.network.ui.bot.balance.PlanPurchase
import com.bringyour.network.ui.bot.balance.planPeriod
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * Buying the Team plan (A4), and the seats and the bill of a Team that has it
 * (TM1), from made-up state with made-up prices. Nothing here can pay: the
 * actions only write down what was asked for.
 */
class TeamPlanScreenshotTest : ScreenshotTest() {

    // --------------------------------------------------------------- buying it

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactStore() = draw("team-buy-store-compact", store)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedStore() = draw("team-buy-store-expanded", store)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactStoreGerman() = draw("team-buy-store-german-compact", store)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactStoreLargeTextRtl() = draw("team-buy-store-large-rtl", store)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWeb() = draw("team-buy-web-compact", web)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactComingSoon() = draw("team-buy-soon-compact", nothing(Sdk.SidecarTeamReasonComingSoon))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOwnStorage() = draw("team-buy-own-storage-compact", nothing(Sdk.SidecarComputeReasonOwnStorage))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactMoveFirst() = draw(
        "team-buy-move-compact",
        store.copy(
            notes = emptyList(),
            button = PlanButton(Sdk.SidecarTeamActMove, Sdk.SidecarComputeButtonReady, Sdk.SidecarComputeReasonOwnStorage),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactInBrowser() = draw("team-buy-browser-compact", inBrowser)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactUnknown() = draw("team-buy-unknown-compact", unknown)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactRefused() = draw("team-buy-refused-compact", refused(Sdk.SidecarTeamPlanErrorOtherTeam))

    // the button names the whole price and how often it is charged, and hands back the offer it was drawn with
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theButtonBuysWhatItSays() {
        show(web)
        compose.onNodeWithText("More below").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Buy the Team plan · $80.00 · Monthly").assertIsEnabled().performClick()
        assertEquals(listOf("proceed web|month|4"), calls)
    }

    // what the plan changes for the person was on the screen first
    @Test
    @Config(qualifiers = "w360dp-h420dp")
    fun nobodyBuysBeforeTheNotesWereShown() {
        show(web)
        compose.onNodeWithText("Buy the Team plan · $80.00 · Monthly").assertIsNotEnabled()
        compose.onNodeWithText("More below").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Buy the Team plan · $80.00 · Monthly").assertIsEnabled()
    }

    // a note that this app has no words for keeps the button off
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun nobodyAgreesToWhatThisAppCantSay() {
        show(web.copy(notes = listOf(TeamPlanNote("later", 0, ""))))
        compose.onNodeWithText("Buy the Team plan · $80.00 · Monthly").assertIsNotEnabled()
    }

    // storage on the person's own devices: no price and no button where it can't be moved, and never "Coming soon"
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun ownStorageThatCantMoveSellsNothing() {
        show(nothing(Sdk.SidecarComputeReasonOwnStorage))
        compose.onNodeWithText("moving them isn’t possible yet", substring = true).assertExists()
        compose.onNodeWithText("Coming soon").assertDoesNotExist()
        compose.onNodeWithText("Buy the Team plan", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Continue").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun ownStorageMovesBeforeAnythingIsPaid() {
        show(store.copy(notes = emptyList(), button = PlanButton(Sdk.SidecarTeamActMove, Sdk.SidecarComputeButtonReady, Sdk.SidecarComputeReasonOwnStorage)))
        compose.onNodeWithText("you pay nothing before they have arrived", substring = true).assertExists()
        compose.onNodeWithText("Continue").performClick()
        assertEquals(listOf("proceed "), calls)
    }

    // a store sells the first seats alone, at its own price
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aStoreShowsItsPriceAlone() {
        show(store)
        compose.onNodeWithText("The first 3 seats together · 59,99 €").assertExists()
        compose.onNodeWithText("Each further seat", substring = true).assertDoesNotExist()
        compose.onNodeWithText("+").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theSeatsStayWithinWhatCanBeBought() {
        show(web.copy(buySeats = 3))
        compose.onNodeWithText("−").assertIsNotEnabled()
        compose.onNodeWithText("+").performClick()
        assertEquals(listOf("seats 4"), calls)
    }

    // a payment that nobody can tell of is looked for, and a second one is the person's own word
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anUnknownPaymentIsNotSoldAgain() {
        show(unknown)
        compose.onNodeWithText("Buy the Team plan", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Nothing was charged.").assertDoesNotExist()
        compose.onNodeWithText("Check again").performClick()
        compose.onNodeWithText("Pay again").performScrollTo().performClick()
        assertEquals(listOf("proceed ", "again 7"), calls)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRefusalSaysFirstThatNothingWasCharged() {
        show(refused(Sdk.SidecarTeamPlanErrorTooFew).copy(buySeatsLeast = 5))
        compose.onNodeWithText("Nothing was charged.", substring = true).assertExists()
        compose.onNodeWithText("Fewest seats you need: 5", substring = true).assertExists()
    }

    // what each seat includes, what they include together, and what the rest is paid with
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theStorageOfTheSeatsStandsBesideTheirPrice() {
        show(web)
        compose.onNodeWithText("10 GB of storage with URnetwork for each seat, shared by the team").assertExists()
        compose.onNodeWithText("Storage included: 40 GB", substring = true).assertExists()
        compose.onNodeWithText("What’s above that is paid from compute credits.", substring = true).assertExists()
    }

    // nothing is promised where the service doesn't say it
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noStorageIsSaidWhereNobodyKnowsIt() {
        show(web.copy(seatStorageByteCount = 0, storageByteCount = 0))
        compose.onNodeWithText("storage", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    // ---------------------------------------------------------------- the seats

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactBilling() = draw("team-billing-compact", billing)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedBilling() = draw("team-billing-expanded", billing)

    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun compactBillingGerman() = draw("team-billing-german-compact", billing)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactBillingInStore() = draw(
        "team-billing-store-compact",
        billing.copy(
            subscriptions = listOf(TeamSubscription("google", Sdk.SidecarTeamTermYear, 3, 0, renews = false, endMillis = RENEWS)),
            seats = seats.copy(
                paid = 3, used = 3, next = 3, waitingCount = 0,
                addReasonId = Sdk.SidecarTeamReasonElsewhere, removeReasonId = Sdk.SidecarTeamReasonInStore,
            ),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactPaymentDue() = draw("team-billing-due-compact", billing.copy(seats = seats.copy(addReasonId = Sdk.SidecarTeamReasonPaymentDue)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactSeats() = drawSeats("team-seats-compact", TeamSeatChange(), wanted = 7)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactSeatsPrice() = drawSeats("team-seats-price-compact", more)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactSeatsPriceLargeTextRtl() = drawSeats("team-seats-price-large-rtl", more)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactSeatsFewer() = drawSeats("team-seats-fewer-compact", fewer)

    // fewer seats include less, which the person reads before they agree
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun fewerSeatsSayWhatStorageStays() {
        compose.setContent { Window { TeamSeatsContent(seats, fewer, wanted = 5, onSeats = {}) } }
        compose.onNodeWithText("50 GB of storage is included.", substring = true).assertExists()
        compose.onNodeWithText("Without credits, new mail and files aren’t accepted.", substring = true).assertExists()
    }

    // a reason that both have is said once, and neither is offered then
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aReasonForBothIsSaidOnce() {
        val reason = Sdk.SidecarTeamReasonFixed
        show(billing.copy(seats = seats.copy(addReasonId = reason, removeReasonId = reason)))
        compose.onAllNodesWithText("This plan is from before seats were sold.", substring = true).fetchSemanticsNodes().let { assertEquals(1, it.size) }
        compose.onNodeWithText("Add seats").assertDoesNotExist()
        compose.onNodeWithText("Remove seats").assertDoesNotExist()
    }

    // it asks what everybody's seat costs, and changes nothing yet
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aSeatForEveryoneWhoWaits() {
        show(billing)
        compose.onNodeWithText("Add seats for everyone who waits").performClick()
        assertEquals(listOf("ask 8"), calls)
    }

    // the seats are chosen, then priced, and only the price is agreed to
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theSeatsArePaidForOnlyWithTheirPrice() {
        val change = mutableStateOf(TeamSeatChange())
        compose.setContent { Window { TeamSeatsFoot(change.value, wanted = 7, read = true, actions, onClose = {}) } }
        compose.onNodeWithText("Continue").performClick()
        change.value = more
        compose.onNodeWithText("Pay $12.90").performClick()
        assertEquals(listOf("ask 7", "confirm q1"), calls)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun nobodyPaysAnAmountThatCantBeSaid() {
        compose.setContent { Window { TeamSeatsFoot(more.copy(currency = "???"), wanted = 7, read = true, actions, onClose = {}) } }
        compose.onNodeWithText("Continue").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aChangeThatIsSentCantBeLeft() {
        compose.setContent {
            Window { TeamSeatsFoot(more.copy(stateId = Sdk.SidecarTeamStepSending), wanted = 7, read = true, actions, onClose = { calls += "close" }) }
        }
        compose.onNodeWithText("Cancel").assertIsNotEnabled()
    }

    @Test
    fun amountsAreWrittenInTheirCurrency() {
        assertEquals("$12.90", teamAmount(1_290, "usd", Locale.US))
        assertEquals("¥1,290", teamAmount(1_290, "jpy", Locale.US))
        assertNull(teamAmount(1_290, "", Locale.US))
    }

    // a yearly product that a store bills by the month, or the other way round, isn't sold
    @Test
    fun aProductIsBilledAsItIsCalled() {
        assertEquals("P1M", planPeriod("team.seats3.monthly"))
        assertEquals("P1Y", planPeriod("team.seats3.yearly"))
        assertEquals("P1M", planPeriod("compute.pro.monthly"))
    }

    // --------------------------------------------------------- the made-up state

    private val calls = mutableListOf<String>()
    private val actions = object : TeamPlanActions {
        override fun setSeats(seats: Long) {
            calls += "seats $seats"
        }

        override fun proceed(offerId: String) {
            calls += "proceed $offerId"
        }

        override fun payAgain(purchaseId: Long) {
            calls += "again $purchaseId"
        }

        override fun askSeats(seats: Long) {
            calls += "ask $seats"
        }

        override fun confirmSeats(quoteId: String) {
            calls += "confirm $quoteId"
        }
    }

    private val seats = TeamPlanSeats(
        paid = 6, used = 6, next = 6, waitingCount = 2, neededSeats = 8, addReasonId = "", removeReasonId = Sdk.SidecarTeamReasonLeast, least = 6, most = 25,
        storageByteCount = gigabytes(60),
    )

    private val web = TeamPlanUi(
        read = PageRead(KitShown(KitBody.Content)),
        team = false,
        planOn = false,
        subscriptions = emptyList(),
        seats = null,
        terms = listOf(
            TeamPlanTerm(Sdk.SidecarTeamTermMonth, chosen = true, firstSeats = 3, storePrice = "", firstSeatsNanoUsd = dollars(60), seatNanoUsd = dollars(20)),
            TeamPlanTerm(Sdk.SidecarTeamTermYear, chosen = false, firstSeats = 3, storePrice = "", firstSeatsNanoUsd = dollars(600), seatNanoUsd = dollars(200)),
        ),
        notes = listOf(
            TeamPlanNote(Sdk.SidecarTeamNoteBecomesTeam, 0, ""),
            TeamPlanNote(Sdk.SidecarTeamNoteTransferBilled, dollars(5), ""),
            TeamPlanNote(Sdk.SidecarTeamNoteProGoesOn, dollars(4), "apple"),
        ),
        buySeats = 4,
        buySeatsLeast = 3,
        buySeatsMost = 100,
        button = PlanButton(Sdk.SidecarComputeActPlan, Sdk.SidecarComputeButtonReady, offerId = "web|month|4", nanoUsd = dollars(80)),
        purchase = PlanPurchase(),
        purchaseMessage = "",
        change = TeamSeatChange(),
        manageState = "",
        handoffs = emptyList(),
        seatStorageByteCount = gigabytes(10),
        storageByteCount = gigabytes(40),
    )

    private val store = web.copy(
        terms = listOf(
            TeamPlanTerm(Sdk.SidecarTeamTermMonth, chosen = true, firstSeats = 3, storePrice = "59,99 €", firstSeatsNanoUsd = 0, seatNanoUsd = 0),
            TeamPlanTerm(Sdk.SidecarTeamTermYear, chosen = false, firstSeats = 3, storePrice = "599,99 €", firstSeatsNanoUsd = 0, seatNanoUsd = 0),
        ),
        notes = listOf(
            TeamPlanNote(Sdk.SidecarTeamNoteBecomesTeam, 0, ""),
            TeamPlanNote(Sdk.SidecarTeamNoteTransferStops, 0, ""),
            TeamPlanNote(Sdk.SidecarTeamNoteProBeside, 0, "google"),
        ),
        buySeats = 3,
        buySeatsMost = 3,
        storageByteCount = gigabytes(30),
        button = PlanButton(Sdk.SidecarComputeActPlan, Sdk.SidecarComputeButtonReady, offerId = "store|month", storePrice = "59,99 €"),
    )

    private fun nothing(reason: String) = web.copy(terms = emptyList(), notes = emptyList(), button = PlanButton(reason = reason))

    private val inBrowser = web.copy(
        button = PlanButton(Sdk.SidecarComputeActPage, Sdk.SidecarComputeButtonReady),
        purchase = PlanPurchase(state = Sdk.SidecarComputePurchaseBrowser, moneyMoved = Sdk.SidecarComputeMoneyNo, url = "https://pay.example.test/1"),
    )

    private val unknown = store.copy(
        button = PlanButton(Sdk.SidecarComputeActCheck, Sdk.SidecarComputeButtonReady),
        purchase = PlanPurchase(
            state = Sdk.SidecarComputePurchaseFailed, moneyMoved = Sdk.SidecarComputeMoneyUnknown, errorId = Sdk.SidecarComputeErrorUnanswered,
            canPayAgain = true, purchaseId = 7,
        ),
    )

    private fun refused(errorId: String) =
        web.copy(purchase = PlanPurchase(state = Sdk.SidecarComputePurchaseFailed, moneyMoved = Sdk.SidecarComputeMoneyNo, errorId = errorId))

    private val billing = web.copy(
        team = true,
        planOn = true,
        subscriptions = listOf(TeamSubscription("stripe", Sdk.SidecarTeamTermMonth, 6, 6, renews = true, endMillis = RENEWS)),
        seats = seats,
        terms = emptyList(),
        notes = emptyList(),
        button = PlanButton(reason = Sdk.SidecarTeamReasonOn),
    )

    private val more = TeamSeatChange(
        Sdk.SidecarTeamStepConfirm, seats = 7, fromSeats = 6, quoteId = "q1", amountNow = 1_290, currency = "usd", renewMillis = RENEWS,
        storageByteCount = gigabytes(70),
    )
    private val fewer = more.copy(seats = 5, amountNow = 0, storageByteCount = gigabytes(50))

    @Composable
    private fun Window(page: @Composable () -> Unit) =
        AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) { page() }

    private fun capture(name: String, page: @Composable () -> Unit) {
        viewModels.account.setLoginMode(LoginMode.Authenticated)
        compose.setContent {
            Window {
                AccountListDetail(
                    viewModels,
                    chosenRoute = Route.Team,
                    sidecarRows = shellAccountRows,
                    teamIdentity = { AccountTeamIdentity(AccountTeam("Example Team", Sdk.SidecarTeamRoleOwner), it) },
                    detail = page,
                )
            }
        }
        compose.captureWindow(name)
    }

    private fun show(ui: TeamPlanUi) = compose.setContent { Window { TeamPlanFrame(ui, team = ui.team, actions, onBack = {}) } }

    private fun draw(name: String, ui: TeamPlanUi) = capture(name) { TeamPlanFrame(ui, team = ui.team, actions, onBack = {}) }

    private fun drawSeats(name: String, change: TeamSeatChange, wanted: Long = 0) {
        val open = if (change.adds || 0 < wanted) seats else seats.copy(removeReasonId = "", least = 3, used = 3, waitingCount = 0)
        capture(name) {
            SheetOver(
                page = { TeamPlanFrame(billing, team = true, actions, onBack = {}) },
                sheet = {
                    KitSheetContent(
                        title = if (change.adds || 0 < wanted) "Add seats" else "Remove seats",
                        foot = { TeamSeatsFoot(change, wanted, read = true, actions, onClose = {}) },
                    ) { TeamSeatsContent(open, change, wanted, onSeats = {}) }
                },
            )
        }
    }

    private companion object {
        // 24 January 2027, midday UTC
        const val RENEWS = 1_800_792_000_000L
        fun dollars(amount: Long) = amount * 1_000_000_000L
        fun gigabytes(amount: Long) = amount * 1_000_000_000L
    }
}
