package com.bringyour.network.ui.bot.balance

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.BuildConfig
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.TeamPlanActions
import com.bringyour.network.ui.account.team.TeamPlanFrame
import com.bringyour.network.ui.account.team.TeamPlanNote
import com.bringyour.network.ui.account.team.TeamPlanSeats
import com.bringyour.network.ui.account.team.TeamPlanUi
import com.bringyour.network.ui.account.team.TeamSeatChange
import com.bringyour.network.ui.account.team.TeamSubscription
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.upgrade.ProOutOfDataActions
import com.bringyour.network.ui.upgrade.SubscriptionStateText
import com.bringyour.network.ui.upgrade.WhereDataCodesAreSold
import com.bringyour.network.ui.upgrade.buyDataLinkAllowed
import com.bringyour.sdk.Sdk
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Owner decision 1478, in the build that Google Play sells: nothing about a plan, the balance, a Team's plan or
 * pay as you go names a place to pay outside the store, nor opens one. The values are those the sdk has for a store.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h3000dp")
class StoreBuildTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = kitShown("content", "", false)
    private val elsewhere = Sdk.SidecarComputeMarketElsewhere
    private val called = mutableListOf<String>()
    private var page by mutableStateOf<@Composable () -> Unit>({})
    private var step by mutableStateOf(0)

    private fun words(id: Int, vararg with: Any) = application.getString(id, *with)

    /** Actions that only note their names. */
    private inline fun <reified T : Any> noted(): T = T::class.java.cast(
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            called += method.name
            null
        },
    )!!

    private fun start() = compose.setContent { URNetworkTheme { key(step) { page() } } }

    private fun draw(next: @Composable () -> Unit) {
        compose.runOnIdle {
            page = next
            step++
        }
        compose.waitForIdle()
        for (word in listOf("ur.io", "stripe", "on the web", "website")) {
            compose.onAllNodesWithText(word, substring = true, ignoreCase = true).assertCountEquals(0)
        }
        // the page of the card's own plan, and what turns pay as you go on
        for (id in listOf(R.string.compute_billing_open, R.string.compute_paygo_pay, R.string.site_compute_paygo_setup, R.string.compute_paygo_on_web)) {
            compose.onNodeWithText(words(id)).assertDoesNotExist()
        }
    }

    private fun saysElsewhereAlone() {
        compose.onAllNodesWithText(words(R.string.compute_plan_change_there), substring = true).assertCountEquals(1)
        compose.onAllNodes(hasText(words(R.string.compute_plan_change_there), substring = true) and hasClickAction()).assertCountEquals(0)
    }

    @Test
    fun thisIsTheStoresBuild() {
        assertEquals("play", BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION)
        assertFalse(buyDataLinkAllowed(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION))
        assertNull(manageOf(elsewhere) { called += it })
        manageOf("google_play") { called += it }!!.invoke()
        assertEquals(listOf("google_play"), called)
        val card = OtherPlan("Compute Mini", elsewhere, Sdk.SidecarComputeRenewalStopping, 25)
        assertEquals(R.string.compute_takes_over_ended, takesOverWords(card))
    }

    /** After a failed payment the notice says what happened, and asks for nothing. */
    @Test
    fun aFailedPaymentIsSaidWithoutAWayToPay() {
        for (key in listOf(Sdk.PaymentFailedMessageFirstCharge, Sdk.PaymentFailedMessageRenewal, "")) {
            assertEquals(R.string.site_sub_past_due_title, SubscriptionStateText.paymentFailedMessage(key))
        }
        assertEquals("Your payment didn't go through", words(R.string.site_sub_past_due_title))
    }

    /** Owner decision 1538: a data code is redeemed here, and nothing says where one is sold. */
    @Test
    fun dataCodesAreRedeemedAndNotSold() {
        start()
        for (requested in listOf(false, true)) {
            draw { ProOutOfDataActions(refreshBalance = {}, connectionRequested = requested) }
            compose.onNodeWithText(words(R.string.redeem_balance_code)).assertHasClickAction()
            compose.onNodeWithText(words(R.string.out_of_data_buy_data)).assertDoesNotExist()
            compose.onNodeWithText(words(R.string.balance_code_where_to_buy)).assertDoesNotExist()
        }
        draw { WhereDataCodesAreSold() }
        compose.onNodeWithText(words(R.string.balance_code_where_to_buy)).assertDoesNotExist()
    }

    @Test
    fun payAsYouGoSaysHowItStandsAndNoMore() {
        start()
        val store = PaygoPageUi(
            open = true, read = content, blockNanoUsd = 0, addedNanoUsd = 7_000_000_000, thresholdNanoUsd = 5_000_000_000,
            billAtNanoUsd = 20_000_000_000, capNanoUsd = 50_000_000_000,
        )
        val states = listOf(Sdk.SidecarComputePaygoOn, Sdk.SidecarComputePaygoOff, Sdk.SidecarComputePaygoSuspended, "")
        val reasons = listOf("", Sdk.SidecarComputeErrorMayNotBuy, Sdk.SidecarComputeErrorSalesClosed)
        for (state in states) for (reason in reasons) for (off in listOf(false, true)) {
            draw { PaygoPage(store.copy(state = state, reasonId = reason, canTurnOff = off), noted(), SidecarHostState.Online, onBack = {}) }
            for (id in listOf(R.string.site_compute_paygo_threshold, R.string.site_compute_paygo_bill, R.string.site_compute_paygo_cap)) {
                compose.onNodeWithText(words(id)).assertDoesNotExist()
            }
            // what was added this month and the limit, without a price
            val stands = if (state == Sdk.SidecarComputePaygoOn) 1 else 0
            compose.onAllNodesWithText(words(R.string.site_compute_paygo_usage, "$7.00", "$50.00")).assertCountEquals(stands)
        }
    }

    @Test
    fun theBalanceOfAPlanThatACardPays() {
        start()
        for (paygo in listOf(Sdk.SidecarComputePaygoOn, Sdk.SidecarComputePaygoOff, Sdk.SidecarComputePaygoSuspended, "")) {
            val ui = BalanceUi(
                read = content, state = "active", planRead = content, planName = "Compute Mini", planCredits = 5, planMarket = elsewhere,
                planRenewMillis = 1_799_928_000_000, paygo = PaygoUi(paygo, 0, 7_000_000_000, 50_000_000_000),
            )
            draw { BalanceFrame(ui, noted(), onBack = {}, openPlans = {}, manage = { called += "manage $it" }) }
            saysElsewhereAlone()
            compose.onAllNodesWithText(words(R.string.site_compute_paygo_usage, "$7.00", "$50.00")).assertCountEquals(if (paygo == Sdk.SidecarComputePaygoOn) 1 else 0)
        }
        assertEquals(emptyList<String>(), called.filter { it.startsWith("manage") })
    }

    @Test
    fun theSheetsBesideAPlanThatACardPays() {
        start()
        val row = PlanRow("mini", "Compute Mini", compute = true, monthNanoUsd = 5_000_000_000, credits = 5, current = true)
        val ui = PlansUi(read = content, currentPlan = "mini", mayBuy = true, raiseCap = true, plans = listOf(row), choices = listOf(row), paidMarket = elsewhere)
        val sheets = listOf(Sdk.SidecarComputeSheetPlans, Sdk.SidecarComputeSheetUpgrade, Sdk.SidecarComputeSheetCredits, Sdk.SidecarComputeSheetRenewal)
        val renewals = listOf(Sdk.SidecarComputeRenewalOn, Sdk.SidecarComputeRenewalOff, Sdk.SidecarComputeRenewalStopping)
        for (sheet in sheets) for (renewal in renewals) {
            val other = OtherPlan("Compute Max", elsewhere, renewal, 1_799_928_000_000)
            val shown = ui.copy(
                sheet = sheet, takesOver = other, otherPlan = other, proRenewals = listOf(ProRenewal(elsewhere, 1_799_928_000_000)),
                purchase = PlanPurchase(Sdk.SidecarComputePurchaseDone), paymentOnly = true,
            )
            for (each in listOf(shown, shown.copy(purchase = PlanPurchase(), paymentOnly = false))) draw {
                Column {
                    KitSheetContent(planSheetTitle(each)) {
                        PlanSheetBody(each, noted(), webLinks = buyDataLinkAllowed(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION))
                    }
                }
            }
            draw { Column { OtherRenewals(shown) { called += "manage $it" } } }
            compose.onAllNodes(hasClickAction()).assertCountEquals(0)
        }
        assertEquals(emptyList<String>(), called.filter { it.startsWith("manage") })
    }

    @Test
    fun aTeamsPlanThatACardPays() {
        start()
        val seats = TeamPlanSeats(paid = 3, used = 3, next = 3, waitingCount = 0, neededSeats = 3, addReasonId = "", removeReasonId = "", least = 3, most = 3)
        val billing = TeamPlanUi(
            read = PageRead(KitShown(KitBody.Content)), team = true, planOn = true, seats = seats,
            subscriptions = listOf(TeamSubscription(elsewhere, Sdk.SidecarTeamTermMonth, 3, 3, renews = true, endMillis = 1_799_928_000_000)),
            terms = emptyList(), notes = emptyList(), buySeats = 0, buySeatsLeast = 0, buySeatsMost = 0,
            button = PlanButton(reason = Sdk.SidecarTeamReasonOn), purchase = PlanPurchase(), purchaseMessage = "", change = TeamSeatChange(),
            manageState = "", handoffs = emptyList(),
        )
        val reasons = listOf(
            Sdk.SidecarTeamReasonElsewhere, Sdk.SidecarTeamReasonPaymentDue, Sdk.SidecarTeamReasonFixed, Sdk.SidecarTeamReasonInStore,
            Sdk.SidecarTeamReasonComingSoon, Sdk.SidecarTeamReasonLeast, Sdk.SidecarTeamReasonUnread,
        )
        for (reason in reasons) {
            draw { TeamPlanFrame(billing.copy(seats = seats.copy(addReasonId = reason, removeReasonId = reason)), team = true, noted(), onBack = {}) }
            // the button away: what is due stands, and nothing pays it here
            teamDue().forEach { it.assertHasNoClickAction() }
            compose.onAllNodes(hasText(words(R.string.compute_plan_change_there), substring = true) and hasClickAction()).assertCountEquals(0)
        }
        for (note in listOf(Sdk.SidecarTeamNoteProGoesOn, Sdk.SidecarTeamNoteProBeside)) {
            draw { TeamPlanFrame(billing.copy(subscriptions = emptyList(), notes = listOf(TeamPlanNote(note, 5_000_000_000, elsewhere))), team = true, noted(), onBack = {}) }
            saysElsewhereAlone()
            compose.onNodeWithText(words(R.string.manage_subscription)).assertDoesNotExist()
        }
        assertEquals(emptyList<String>(), called.filter { it == "manageRenewal" })
    }

    private fun teamDue() = compose.onAllNodesWithText(words(R.string.team_plan_payment_due)).let { nodes ->
        List(nodes.fetchSemanticsNodes().size) { nodes[it] }
    }
}
