package com.bringyour.network.ui.press

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.PurchaseErrorDialog
import com.bringyour.network.ui.bot.balance.BalanceActions
import com.bringyour.network.ui.bot.balance.BalanceFrame
import com.bringyour.network.ui.bot.balance.BalanceUi
import com.bringyour.network.ui.bot.balance.ChangePlan
import com.bringyour.network.ui.bot.balance.PaygoActions
import com.bringyour.network.ui.bot.balance.PaygoAskUi
import com.bringyour.network.ui.bot.balance.PaygoPage
import com.bringyour.network.ui.bot.balance.PaygoPageUi
import com.bringyour.network.ui.bot.balance.PlanButton
import com.bringyour.network.ui.bot.balance.PlanChangeActions
import com.bringyour.network.ui.bot.balance.PlanChangeAsk
import com.bringyour.network.ui.bot.balance.PlanChangePage
import com.bringyour.network.ui.bot.balance.PlanChangeRow
import com.bringyour.network.ui.bot.balance.PlanChangeUi
import com.bringyour.network.ui.bot.balance.PlanFoot
import com.bringyour.network.ui.bot.balance.PlanPurchase
import com.bringyour.network.ui.bot.balance.PlanSheetActions
import com.bringyour.network.ui.bot.balance.PlansUi
import com.bringyour.network.ui.bot.balance.SpendUi
import com.bringyour.network.ui.bot.balance.actionsStandIn
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.settings.approvals.ApprovalDetail
import com.bringyour.network.ui.settings.approvals.ApprovalField
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.ApprovalValue
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.upgrade.PlanPicker
import com.bringyour.network.ui.upgrade.PlanPresentation
import com.bringyour.network.ui.upgrade.PlanPurchaser
import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The main things of compute and its money, and buying Pro. */
@Config(qualifiers = "en-rUS-w411dp-h1600dp")
class ScreenPressComputeTest : ScreenPressTest() {

    private val content = KitShown(KitBody.Content)

    // the sheet of a plan that Play sells: the failure is the shell's dialog, over whatever is open
    @Test
    fun proIsChosenAndBoughtAndAFailedPurchaseIsSaid() {
        val presentation = PlanPresentation("$39.99", "$4.99", "$3.34", 33, "", "USD", 39.99, 4.99, null)
        var selected by mutableStateOf(PlanType.YEARLY)
        var failure by mutableStateOf<String?>(null)
        val purchaser = PlanPurchaser("play") { plan, _ -> calls += "purchase $plan" }
        compose.setContent {
            URNetworkTheme {
                PlanPicker(presentation, selected, { selected = it }, purchaser, upgradeInProgress = false, surface = "account", experiment = "" to "", freeTrialDays = 0, trialNoteKey = "", skipTrialButton = { _, _ -> "" })
                failure?.let { PurchaseErrorDialog(it, retry = { calls += "again" }, dismiss = { failure = null }) }
            }
        }
        press(R.string.subscribe)
        called("purchase ${PlanType.YEARLY}")
        set { failure = words(R.string.payment_failed_not_charged) }
        says(R.string.payment_problem)
        says(R.string.payment_failed_not_charged)
        press(R.string.try_again)
        called("again")
        saysNot(R.string.payment_problem)
    }

    @Test
    fun theBalanceItsChargesAndItsActivityAreReadAndAFailedReadIsAskedAgain() {
        val page = BalanceUi(read = content, balanceNanoUsd = 12_340_000_000, spend = SpendUi(read = content, window = Sdk.SidecarComputeWindowRecent))
        var ui by mutableStateOf(page)
        val actions = actionsStandIn(BalanceActions::class.java) { name, values ->
            if (name == "setWindow" || name == "refresh" || name == "setActivityShown" && values == listOf(true)) calls += "$name ${values.joinToString()}".trim()
        }
        compose.setContent { URNetworkTheme { BalanceFrame(ui, actions, onBack = {}, openPlans = {}) } }
        says("$12.34")
        press(R.string.compute_window_all)
        press(R.string.activity)
        compose.waitForIdle()
        called("setWindow ${Sdk.SidecarComputeWindowAll}", "setActivityShown true")
        compose.onNode(hasContentDescription(words(R.string.back)) and hasClickAction()).performClick()
        compose.waitForIdle()
        set { ui = BalanceUi(read = kitShown("failed", "", true)) }
        says(R.string.compute_balance_unread)
        press(R.string.retry)
        called("refresh")
    }

    @Test
    fun creditsAreBoughtOrTheAdminAskedAndARefusalIsSaid() {
        val buy = PlansUi(
            read = content, sheet = Sdk.SidecarComputeSheetCredits,
            button = PlanButton(Sdk.SidecarComputeActCredits, Sdk.SidecarComputeButtonReady, offerId = "o1", nanoUsd = 10_000_000_000),
        )
        var ui by mutableStateOf(buy)
        val actions = actionsStandIn(PlanSheetActions::class.java) { name, values -> calls += "$name ${values.joinToString()}" }
        compose.setContent { URNetworkTheme { Column { PlanFoot(ui, actions) } } }
        node(hasText("$10", substring = true) and hasClickAction()).performClick()
        called("next o1")
        set {
            ui = buy.copy(purchase = PlanPurchase(Sdk.SidecarComputePurchaseFailed, Sdk.SidecarComputeMoneyNo, Sdk.SidecarComputeErrorOffline))
        }
        says(R.string.compute_pay_not_charged)
        says(R.string.compute_pay_offline)
        val ask = PlansUi(read = content, sheet = Sdk.SidecarComputeSheetRequest, button = PlanButton(Sdk.SidecarComputeActRequest, Sdk.SidecarComputeButtonReady, offerId = "r1"))
        set { ui = ask }
        press(R.string.compute_request_send)
        called("next r1")
        set { ui = ask.copy(requestState = Sdk.SidecarComputeRequestFailed, requestErrorId = Sdk.SidecarComputeErrorOffline) }
        says(R.string.compute_pay_offline)
        set { ui = ask.copy(requestState = Sdk.SidecarComputeRequestSent) }
        says(R.string.compute_request_sent)
    }

    @Test
    fun anotherPlanWaitsForTheNextMonthAndIsTakenBack() {
        val mini = ChangePlan("mini", "Compute Mini", 10_000_000_000, credits = 10)
        val pro = ChangePlan("pro", "Compute Pro", 30_000_000_000, credits = 32)
        val end = 1_798_800_000_000L
        val waits = PlanChangeUi(
            shows = true, open = true, read = content, state = Sdk.SidecarComputeChangeWaits, plan = pro, endMillis = end, next = mini, nextMillis = end,
            whereId = Sdk.SidecarComputeChangeHere,
            rows = listOf(PlanChangeRow(mini, next = true), PlanChangeRow(pro, current = true, atRenewalId = Sdk.SidecarComputeChangeKeep)),
        )
        var ui by mutableStateOf(waits)
        val actions = object : PlanChangeActions {
            override fun openChange() = Unit
            override fun closeChange() = Unit
            override fun askChange(plan: String) { calls += "ask $plan" }
            override fun sendChange(revision: String) { calls += "send $revision" }
            override fun openPlan(plan: String) = Unit
            override fun manageRenewal(market: String) = Unit
            override fun refresh() = Unit
        }
        compose.setContent { URNetworkTheme { PlanChangePage(ui, actions, SidecarHostState.Online, onBack = {}) } }
        says("Compute Mini")
        press(R.string.compute_change_keep_plan)
        called("ask pro")
        val ask = PlanChangeAsk(Sdk.SidecarComputeChangeKeep, "r1", Sdk.SidecarComputeChangeLineKeep, from = pro, to = pro, leaves = mini, startMillis = end)
        set { ui = waits.copy(rows = emptyList(), ask = ask) }
        press(R.string.compute_change_keep_plan)
        called("send r1")
        set { ui = waits.copy(rows = emptyList(), ask = ask.copy(revision = "r2", state = Sdk.SidecarComputeActionFailed, errorId = Sdk.SidecarComputeErrorPlanPayer)) }
        says(R.string.compute_change_payer)
    }

    // the Play build turns it off alone (owner decision 1478)
    @Test
    fun payAsYouGoIsTurnedOffWhereAStoreSoldTheAppAndARefusalIsSaid() {
        val store = PaygoPageUi(showsOff = true, open = true, read = content, state = Sdk.SidecarComputePaygoOn, canTurnOff = true)
        var ui by mutableStateOf(store)
        val actions = paygoActions()
        compose.setContent { URNetworkTheme { PaygoPage(ui, actions, SidecarHostState.Online, onBack = {}) } }
        saysNot(R.string.site_compute_paygo_setup)
        press(R.string.site_compute_paygo_stop)
        called("ask ${Sdk.SidecarComputePaygoOff}")
        val ask = PaygoAskUi(Sdk.SidecarComputePaygoOff, "r1")
        set { ui = store.copy(ask = ask) }
        press(R.string.turn_off)
        called("send r1")
        set { ui = store.copy(ask = ask.copy(revision = "r2", state = Sdk.SidecarComputeActionFailed, errorId = Sdk.SidecarComputeErrorMayNotBuy)) }
        says(R.string.site_compute_paygo_role)
    }

    @Test
    fun aSpendingLimitIsSetAndAnAgentsAskForMoreIsAnswered() {
        val ask = PaygoAskUi(Sdk.SidecarComputePaygoOn, "r1", thresholdText = "5", billAtText = "20", capText = "50")
        val page = PaygoPageUi(showsOff = true, showsTerms = true, open = true, read = content, state = Sdk.SidecarComputePaygoOff, canTurnOn = true, ask = ask)
        var ui by mutableStateOf(page)
        val detail = ApprovalDetail(
            version = 4, key = "a", kindId = Sdk.SidecarApprovalKindRequest, actionId = "compute_budget_raise", approvalId = "p1",
            text = "compute_budget_raise 25 USD", offersApprove = true, canApprove = true, canDeny = true,
            page = ApprovalPage(
                worded = true,
                fields = listOf(ApprovalField("budget", "USD 25", values = listOf(ApprovalValue("", Sdk.SidecarApprovalValueAmount, "USD", 25_000_000_000)))),
            ),
        )
        val more = ApprovalsUi(shown(), KitWindow(emptyList(), KitNewest.First), detail = detail)
        var asked by mutableStateOf<ApprovalsUi?>(null)
        val limits = paygoActions()
        val decisions = object : ApprovalsActions {
            override fun decide(detail: ApprovalDetail, decision: String) { calls += "decide ${detail.approvalId} $decision" }
        }
        compose.setContent {
            URNetworkTheme {
                val approval = asked
                if (approval == null) PaygoPage(ui, limits, SidecarHostState.Online, onBack = {}) else ApprovalsFrame(approval, SidecarHostState.Online, decisions, onBack = {})
            }
        }
        compose.onNode(hasSetTextAction() and hasText("50")).performTextReplacement("75")
        called("${Sdk.SidecarComputePaygoCap} 75")
        set {
            ui = page.copy(
                ask = ask.copy(
                    revision = "r2", capText = "75", limitId = Sdk.SidecarComputePaygoCap, limitReasonId = Sdk.SidecarComputePaygoLimitStep,
                    limitNanoUsd = 5_000_000_000,
                ),
            )
        }
        says("in multiples of $5.00")
        set { asked = more }
        says(R.string.approval_field_budget)
        press(R.string.bot_run_approve)
        press(R.string.bot_run_deny)
        called("decide p1 ${Sdk.SidecarDecisionApprove}", "decide p1 ${Sdk.SidecarDecisionDeny}")
        set { asked = more.copy(outcomeId = "refused") }
        says(R.string.approval_outcome_refused)
    }

    private fun paygoActions() = object : PaygoActions {
        override fun openPaygo() = Unit
        override fun closePaygo() = Unit
        override fun askPaygo(kind: String) { calls += "ask $kind" }
        override fun setPaygoLimit(limitId: String, text: String) { calls += "$limitId $text" }
        override fun sendPaygo(revision: String) { calls += "send $revision" }
        override fun openPaygoWeb() = Unit
        override fun openBilling() = Unit
        override fun refresh() = Unit
    }
}
