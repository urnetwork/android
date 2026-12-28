package com.bringyour.network.ui.bot.balance

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Another amount for the monthly plan, over made-up state: every press asks first, and nothing is said to be done before the service has it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h2400dp")
class PlanChangeTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val said = mutableListOf<String>()
    private val actions = object : PlanChangeActions {
        override fun openChange() { said += "open" }
        override fun closeChange() { said += "close" }
        override fun askChange(plan: String) { said += "ask $plan" }
        override fun sendChange(revision: String) { said += "send $revision" }
        override fun openPlan(plan: String) { said += "today $plan" }
        override fun manageRenewal(market: String) { said += "manage $market" }
        override fun refresh() { said += "refresh" }
    }

    private val mini = ChangePlan("mini", "Compute Mini", 10 * DOLLAR, credits = 10)
    private val pro = ChangePlan("pro", "Compute Pro", 30 * DOLLAR, credits = 32)
    private val ultra = ChangePlan("ultra", "Compute Ultra", 100 * DOLLAR, "€99.99", 110)
    private val renews = PlanChangeUi(
        shows = true, open = true, read = kitShown("content", "", false), state = Sdk.SidecarComputeChangeRenews, plan = pro, endMillis = MONTH_END,
        whereId = Sdk.SidecarComputeChangeHere,
        rows = listOf(
            PlanChangeRow(mini, atRenewalId = Sdk.SidecarComputeChangeToOther),
            PlanChangeRow(pro, current = true, reasonId = Sdk.SidecarComputeReasonCurrentPlan),
            PlanChangeRow(ultra, canNow = true, nowNanoUsd = 41 * DOLLAR, atRenewalId = Sdk.SidecarComputeChangeToOther),
        ),
    )
    private var ui by mutableStateOf(renews)

    private fun words(id: Int, vararg args: Any) = application.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = compose.onNodeWithText(words(id, *args), substring = true)
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())

    private fun open() = compose.setContent { URNetworkTheme { PlanChangePage(ui, actions, SidecarHostState.Online, onBack = {}) } }

    private fun show(next: PlanChangeUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    @Test
    fun eachPlanHasItsOwnPresses() {
        open()
        compose.onNodeWithText("Compute Pro renews on", substring = true).assertExists()
        compose.onAllNodesWithText(words(R.string.compute_change_at_renewal)).assertCountEquals(2)
        compose.onAllNodesWithText(words(R.string.compute_plan_yours)).assertCountEquals(1)
        compose.onAllNodesWithText(words(R.string.compute_plan_yours_already)).assertCountEquals(0)
        // the store's own price where there is one
        compose.onNodeWithText("€99.99", substring = true).assertExists()
        compose.onNodeWithText("At most $41.00", substring = true).assertExists()
        button(R.string.compute_change_now).performClick()
        compose.onAllNodesWithText(words(R.string.compute_change_at_renewal))[0].performClick()
        assertEquals(listOf("today ultra", "ask mini"), said)
    }

    @Test
    fun aPlanOfAStoreIsChangedThereAndOnlyWhereSomethingOpens() {
        ui = renews.copy(state = Sdk.SidecarComputeChangeEnds, whereId = Sdk.SidecarComputeChangeInPlayPage, manageMarket = "google_play", rows = emptyList())
        open()
        text(R.string.compute_change_in_google_play_page).performClick()
        assertEquals(listOf("manage google_play"), said)
        show(ui.copy(whereId = Sdk.SidecarComputeChangeElsewhere, manageMarket = ""))
        text(R.string.compute_plan_change_there).assertHasNoClickAction()
    }

    @Test
    fun theYesIsForTheQuestionOnTheScreen() {
        val ask = PlanChangeAsk(Sdk.SidecarComputeChangeToOther, lineId = Sdk.SidecarComputeChangeLineChange, from = pro, to = mini, startMillis = MONTH_END)
        ui = renews.copy(rows = emptyList(), ask = ask)
        open()
        button(R.string.compute_change_at_renewal).assertIsNotEnabled()
        show(ui.copy(ask = ask.copy(revision = "r1")))
        compose.onNodeWithText("From then on it is Compute Mini at $10.00 a month. Nothing is charged now.", substring = true).assertExists()
        button(R.string.compute_change_at_renewal).assertIsEnabled().performClick()
        button(R.string.cancel).performClick()
        assertEquals(listOf("send r1", "ask "), said)
        // the sdk keeps what is being sent
        show(ui.copy(ask = ask.copy(revision = "r1", state = Sdk.SidecarComputeActionSending)))
        button(R.string.cancel).assertIsNotEnabled()
        // refused: why stands over the question, which can be sent again
        show(ui.copy(ask = ask.copy(revision = "r2", state = Sdk.SidecarComputeActionFailed, errorId = Sdk.SidecarComputeErrorPlanPayer)))
        text(R.string.compute_change_payer).assertExists()
        button(R.string.compute_change_at_renewal).assertIsEnabled()
        // a sentence that this app doesn't have is nobody's to agree to
        show(ui.copy(ask = ask.copy(revision = "r3", lineId = "made_up")))
        button(R.string.compute_change_at_renewal).assertIsNotEnabled()
    }

    @Test
    fun whatIsNotKnownIsNeitherDoneNorAskedAgain() {
        val ask = PlanChangeAsk(
            Sdk.SidecarComputeChangeToOther, "r1", Sdk.SidecarComputeChangeLineStoreHasIt, pro, mini, startMillis = MONTH_END, state = Sdk.SidecarComputeActionUnknown,
        )
        ui = renews.copy(rows = emptyList(), ask = ask)
        open()
        text(R.string.compute_change_line_store_has_it).assertExists()
        button(R.string.compute_change_at_renewal).assertDoesNotExist()
        show(ui.copy(ask = ask.copy(lineId = Sdk.SidecarComputeChangeLineChanged, state = Sdk.SidecarComputeActionDone)))
        compose.onNodeWithText("Compute Mini starts on", substring = true).assertExists()
        button(R.string.close).performClick()
        assertEquals(listOf("ask "), said)
    }

    @Test
    fun aControllerThatIsNewIsAskedForThePageAgain() {
        ui = PlanChangeUi(read = kitShown("content", "", false))
        open()
        compose.waitForIdle()
        assertEquals(listOf("open"), said)
    }

    private companion object {
        const val DOLLAR = 1_000_000_000L
        const val MONTH_END = 1_798_800_000_000L
    }
}
