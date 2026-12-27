package com.bringyour.network.ui.bot.balance

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.bot.tiers.TiersOverAct
import com.bringyour.network.ui.components.expandableRow
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.math.BigDecimal
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

/*
 * T63 to T67 on one sheet. Its foot has what is said of the payment, why the
 * button is off, and the button, so a price and a refusal are always beside the
 * press that they are about.
 */

/** The sheet that is open. [why] is a string resource, what stood in the way of an enclave in one tap, or 0. */
@Composable
internal fun PlanSheet(ui: PlansUi, actions: PlanSheetActions, webLinks: Boolean, why: Int = 0) {
    if (ui.sheet.isEmpty()) return
    if (ui.launch?.needsTiers == true) {
        TiersOverAct(onNotNow = actions::cancelStart)
        return
    }
    // an enclave's terms, up to the press that starts it
    val launch = ui.launch?.takeIf { it.terms != null && it.state != Sdk.SidecarComputeLaunchStarted }
    val asked = if (launch == null) null else rememberKitAsked(remember(launch.terms) { launch.terms.toString() })
    KitSheet(
        title = planSheetTitle(ui),
        onDismiss = actions::dismiss,
        foot = { PlanFoot(ui, actions, read = asked == null || asked.read) },
        asked = asked,
        content = {
            if (why != 0 && ui.launch != null && ui.launch.state != Sdk.SidecarComputeLaunchStarted) KitNote(stringResource(why))
            PlanSheetBody(ui, actions, webLinks)
        },
    )
}

@Composable
internal fun planSheetTitle(ui: PlansUi): String = when (if (ui.paymentOnly) planPaymentSheet(ui) else ui.sheet) {
    Sdk.SidecarComputeSheetPlans -> stringResource(R.string.compute_plans_title)
    Sdk.SidecarComputeSheetUpgrade -> ui.plan(ui.chosenPlan)?.name
    Sdk.SidecarComputeSheetCredits -> stringResource(R.string.compute_add_credit)
    Sdk.SidecarComputeSheetRenewal -> ui.current?.name
    Sdk.SidecarComputeSheetRequest -> stringResource(R.string.compute_tier_ask)
    Sdk.SidecarComputeSheetStorage -> stringResource(R.string.account_storage)
    else -> ui.launch?.let {
        stringResource(if (it.indexer) R.string.cloud_kind_indexer_enclave else R.string.cloud_kind_agents_enclave)
    }
} ?: stringResource(R.string.compute_plans_title)

/** A sheet's inside, without its foot. */
@Composable
internal fun ColumnScope.PlanSheetBody(ui: PlansUi, actions: PlanSheetActions, webLinks: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        // the page that was left still takes money, and only the person can close it
        if (ui.pageLeft) KitNote(stringResource(R.string.compute_pay_left_page))
        if (!ui.paymentOnly) ui.storage?.let { PlanStorageCost(it) }
        val launch = ui.launch
        when {
            launch != null -> EnclaveLaunchBody(ui, launch, actions)
            ui.paymentOnly -> PlanPayment(ui, actions)
            ui.plans.isEmpty() -> when {
                ui.read.body == KitBody.Skeleton -> KitSkeleton(3)
                planReadFails(ui) -> KitMessage(
                    stringResource(R.string.compute_plans_failed),
                    action = KitAction(stringResource(R.string.retry), onClick = actions::refresh).takeIf { ui.read.retry },
                    inCard = true,
                )
            }
            else -> when (ui.sheet) {
                Sdk.SidecarComputeSheetPlans -> PlanChoice(ui, actions)
                Sdk.SidecarComputeSheetUpgrade -> PlanUpgrade(ui, actions::manageRenewal)
                Sdk.SidecarComputeSheetCredits -> ui.invoice?.let { PlanInvoiceBody(it, actions) } ?: PlanCreditsBody(ui, actions)
                Sdk.SidecarComputeSheetRenewal -> PlanInForce(ui, actions::manageRenewal)
                Sdk.SidecarComputeSheetRequest -> PlanAsk(ui)
            }
        }
        if (ui.purchase.state == Sdk.SidecarComputePurchaseDone) OtherRenewals(ui, actions::manageRenewal)
        PlanManageFailed(ui)
        if (ui.raiseCap && ui.mayBuy && webLinks && !ui.paymentOnly) {
            KitGroup {
                KitRow(stringResource(R.string.compute_paygo_raise), end = KitEnd.Go(), onClick = actions::raiseCap)
            }
        }
    }
}

// a payment that is told of alone is named by what it is for, whatever sheet it was made on
private fun planPaymentSheet(ui: PlansUi) =
    if (0 < ui.purchase.credits) Sdk.SidecarComputeSheetCredits else Sdk.SidecarComputeSheetPlans

/**
 * That payment: its invoice, what it is for, who can help with one that didn't go through, another choice in the place of one that
 * waits, and paying a second time, both of which only the person asks for. Once credit came it is the balance as it is now, never the amount: another member may have bought it.
 */
@Composable
private fun PlanPayment(ui: PlansUi, actions: PlanSheetActions) {
    val purchase = ui.purchase
    val locale = planLocale()
    val plan = ui.plan(purchase.plan)
    val helps = purchase.state == Sdk.SidecarComputePurchaseFailed && purchase.moneyMoved == Sdk.SidecarComputeMoneyYes
    val credits = plan == null && 0 < purchase.credits && purchase.state != Sdk.SidecarComputePurchaseDone
    ui.invoice?.let { PlanInvoiceBody(it, actions) }
    val other = purchase.chooseAnother
    if (plan == null && !credits && purchase.balanceNanoUsd == null && !helps && !purchase.canPayAgain && other.isEmpty()) return
    KitGroup {
        if (plan != null) {
            KitRow(
                plan.name,
                supporting = stringResource(R.string.compute_tier_monthly, kitCount(plan.credits)),
                end = if (plan.current) KitEnd.Value(stringResource(R.string.compute_plan_yours)) else KitEnd.None,
            )
        }
        if (credits) KitRow(stringResource(R.string.compute_add_credit), end = KitEnd.Value(planDollars(purchase.credits, locale)))
        if (purchase.balanceNanoUsd != null) PlanBalance(purchase.balanceNanoUsd)
        if (helps) KitRow(stringResource(R.string.support), end = KitEnd.Go(), onClick = actions::openSupport)
        if (other.isNotEmpty()) {
            // it looks first whether the payment is in
            val looks = other == Sdk.SidecarComputeButtonBusy
            KitRow(
                stringResource(if (0 < purchase.credits) R.string.compute_pay_other_credit else R.string.compute_pay_other_plan),
                titleLines = KIT_WHOLE,
                end = if (looks) KitEnd.Busy(stringResource(R.string.loading)) else KitEnd.Go(),
                onClick = if (looks) null else ({ actions.chooseAnother(purchase.purchaseId) }),
            )
        }
        if (purchase.canPayAgain) {
            WordsRow(
                stringResource(R.string.compute_pay_again),
                onClick = { actions.payAgain(purchase.purchaseId) },
                supporting = stringResource(R.string.compute_pay_again_note),
            )
        }
    }
}

@Composable
private fun PlanBalance(nanoUsd: Long) {
    KitRow(stringResource(R.string.balance), end = KitEnd.Value(kitMoney(nanoUsd, KitMoney.Balance, planLocale())))
}

/** Whether the plans' read is told as failed. Once money moved, or may have, the payment is what is told. */
internal fun planReadFails(ui: PlansUi): Boolean =
    ui.read.body != KitBody.Skeleton && ui.read.body != KitBody.Content &&
        (ui.purchase.moneyMoved.isEmpty() || ui.purchase.moneyMoved == Sdk.SidecarComputeMoneyNo)

/**
 * What is said of the payment, why the button is off, and the one button. An
 * enclave's terms are accepted, and it is started, only once they were [read].
 */
@Composable
internal fun PlanFoot(ui: PlansUi, actions: PlanSheetActions, read: Boolean = true) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlanStatus(ui)
        if (ui.button.act == Sdk.SidecarComputeActCheck || ui.purchase.chooseAnother.isNotEmpty()) PlanCheckFailed(ui.purchase)
        ui.launch?.let { LaunchRemedy(it, ui.action, actions) }
        val button = ui.button
        val reason = if (button.act.isEmpty() || button.ready || button.busy) 0 else planReasonWords(button.reason)
        if (reason != 0) KitNote(stringResource(reason))
        if (button.act == Sdk.SidecarComputeActPlan) {
            ui.takesOver?.let { KitNote(stringResource(takesOverWords(it), it.name, planDate(it.endMillis, planLocale()))) }
        }
        if (button.chargesNow) KitNote(stringResource(R.string.compute_tier_charge_now))
        // why a guest is asked for a sign-in, before the press that asks
        if (button.signInFirst) KitNote(stringResource(R.string.compute_pay_guest))
        // PlanStatus says it once it was pressed
        if (button.accountSignInFirst && ui.purchase.state != Sdk.SidecarComputePurchaseAccountSignIn) KitNote(stringResource(R.string.compute_buy_sign_in))
        if (button.act == Sdk.SidecarComputeActCheck) {
            PlanCheck(ui, actions)
            return@Column
        }
        if (button.act.isNotEmpty()) {
            val accepts = button.act == Sdk.SidecarComputeActStart
            KitButton(
                KitAction(planButtonWords(ui), enabled = button.ready && (read || !accepts)) { actions.next(button.offerId) },
                KitWeight.Primary,
                fill = true,
                busy = button.busy || button.reason == Sdk.SidecarComputeReasonLoading,
            )
        }
        if (ui.purchase.url.isNotEmpty()) {
            val copy = rememberKitCopy()
            val label = stringResource(R.string.vless_copy_link)
            KitButton(KitAction(label) { copy(label, ui.purchase.url, false) }, KitWeight.Text)
        }
        KitButton(KitAction(stringResource(if (planSettled(ui)) R.string.done else R.string.not_now), onClick = actions::dismiss), KitWeight.Text)
    }
}

/** Why the last look for the payment didn't answer. */
@Composable
private fun PlanCheckFailed(purchase: PlanPurchase) {
    if (purchase.checkErrorId.isNotEmpty()) KitNote(stringResource(planErrorWords(purchase.checkErrorId, R.string.compute_pay_check_failed)))
}

/** After a payment that is not confirmed yet: nothing is left to do here, so Done leads, and looking again only reads. */
@Composable
private fun PlanCheck(ui: PlansUi, actions: PlanSheetActions) {
    if (ui.purchase.moneyMoved == Sdk.SidecarComputeMoneyYes) KitNote(stringResource(R.string.compute_pay_no_second_charge))
    KitButton(KitAction(stringResource(R.string.done), onClick = actions::dismiss), KitWeight.Primary, fill = true)
    KitButton(
        KitAction(stringResource(R.string.compute_pay_check), enabled = ui.button.ready) { actions.next(ui.button.offerId) },
        KitWeight.Text,
        busy = ui.button.busy,
    )
}

/** Whether nothing is left to decide on the sheet. */
internal fun planSettled(ui: PlansUi): Boolean = when (ui.purchase.state) {
    Sdk.SidecarComputePurchaseDone, Sdk.SidecarComputePurchaseCrediting, Sdk.SidecarComputePurchaseStorePending -> true
    else -> ui.requestState == Sdk.SidecarComputeRequestSent || ui.sheet == Sdk.SidecarComputeSheetStorage ||
        ui.launch?.state == Sdk.SidecarComputeLaunchStarted
}

/** Why the cloud computer wasn't started, null for nothing. A limit whose number isn't known is not told as a number. */
@Composable
private fun launchErrorWords(launch: EnclaveLaunch): String? = when {
    launch.errorId.isEmpty() -> null
    launch.errorId == Sdk.SidecarComputeErrorCreditFirst -> stringResource(R.string.compute_launch_credit_first)
    launch.errorId == Sdk.SidecarComputeErrorDeviceLimit && 0 < launch.deviceLimit ->
        stringResource(R.string.compute_launch_device_limit, kitCount(launch.deviceLimit))
    else -> stringResource(planErrorWords(launch.errorId, R.string.compute_launch_failed))
}

/** What lifts that refusal, on its own sheet: credit, or a plan with more devices. The form stays as it is until the press. */
@Composable
private fun LaunchRemedy(launch: EnclaveLaunch, action: String, actions: PlanSheetActions) {
    val (words, sheet) = when (launch.errorId) {
        Sdk.SidecarComputeErrorCreditFirst -> R.string.compute_add_credit to Sdk.SidecarComputeSheetCredits
        Sdk.SidecarComputeErrorDeviceLimit -> R.string.compute_tier_plans to Sdk.SidecarComputeSheetPlans
        else -> return
    }
    KitButton(KitAction(stringResource(words)) { actions.open(sheet, action) }, KitWeight.Secondary, fill = true)
}

@Composable
private fun PlanStatus(ui: PlansUi) {
    val locale = planLocale()
    val launch = ui.launch
    val money: String?
    val why: String?
    when {
        launch != null -> {
            money = if (launch.state == Sdk.SidecarComputeLaunchStarted) stringResource(R.string.compute_launch_started, launch.name) else null
            why = launchErrorWords(launch)
        }
        ui.requestState == Sdk.SidecarComputeRequestSent -> {
            money = stringResource(R.string.compute_request_sent)
            why = null
        }
        ui.requestState == Sdk.SidecarComputeRequestFailed -> {
            money = null
            why = stringResource(planErrorWords(ui.requestErrorId, R.string.compute_request_failed))
        }
        ui.purchase.state == Sdk.SidecarComputePurchaseDone -> {
            val plan = ui.plan(ui.purchase.plan)
            money = when {
                plan != null -> stringResource(R.string.compute_pay_on, plan.name)
                // only the balance shows that credit came, and another member may have bought it
                0 < ui.purchase.credits -> stringResource(R.string.compute_pay_credit_came)
                else -> stringResource(R.string.payment_received_title)
            }
            why = if (ui.purchase.pageOpen) stringResource(R.string.compute_pay_close_page) else null
        }
        else -> {
            val says = planSays(ui.purchase)
            money = if (says.money == 0) null else stringResource(says.money)
            why = when {
                0 < ui.purchase.limitCredits -> stringResource(R.string.compute_limit_up_to, planDollars(ui.purchase.limitCredits, locale))
                0 < ui.purchase.limitMillis -> stringResource(R.string.compute_limit_from, planTime(ui.purchase.limitMillis, locale))
                0 < ui.purchase.againMillis -> stringResource(R.string.compute_pay_again_from, planClock(ui.purchase.againMillis, locale))
                says.why == 0 -> null
                else -> stringResource(says.why)
            }
        }
    }
    if (money == null && why == null) return
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        money?.let { Text(it, style = KitType.body, color = TextPrimary) }
        // a page that still takes money is told as plainly as what came
        why?.let { Text(it, style = KitType.detail, color = if (money == null || ui.purchase.pageOpen) TextPrimary else TextMuted) }
    }
}

@Composable
private fun planButtonWords(ui: PlansUi): String {
    val button = ui.button
    val locale = planLocale()
    val price = button.storePrice.ifEmpty { if (button.nanoUsd == 0L) "" else kitMoney(button.nanoUsd, KitMoney.Exact, locale) }
    val words = stringResource(
        when (button.act) {
            Sdk.SidecarComputeActPlan -> if (ui.sheet == Sdk.SidecarComputeSheetUpgrade) R.string.upgrade_now else R.string.continue_txt
            Sdk.SidecarComputeActQuote -> PLAN_QUOTE_WORDS
            Sdk.SidecarComputeActRequest -> R.string.compute_request_send
            Sdk.SidecarComputeActSignIn -> R.string.add_sign_in_method
            Sdk.SidecarComputeActAccountSignIn -> R.string.sign_in
            Sdk.SidecarComputeActPage -> R.string.compute_pay_open_page
            Sdk.SidecarComputeActRetry -> R.string.retry
            Sdk.SidecarComputeActReview -> R.string.continue_txt
            Sdk.SidecarComputeActStart -> R.string.compute_launch_start
            else -> R.string.continue_txt
        },
    )
    if (button.act == Sdk.SidecarComputeActStart && price.isNotEmpty()) return stringResource(R.string.compute_launch_start_reserve, price)
    if (price.isEmpty() || button.act != Sdk.SidecarComputeActPlan && button.act != Sdk.SidecarComputeActCredits) return words
    val monthly = button.act == Sdk.SidecarComputeActPlan
    return kitFacts(words, if (monthly) stringResource(R.string.compute_per_month, price) else price).orEmpty()
}

/** What a plan's row says of its price: only Community is free, and a price that the service did not say is not 0. */
@Composable
private fun planPriceWords(row: PlanRow): String = when (row.priceState) {
    Sdk.SidecarComputePriceFree -> stringResource(R.string.free)
    Sdk.SidecarComputePriceMissing -> stringResource(R.string.compute_plan_no_price)
    else -> stringResource(R.string.compute_per_month, row.storePrice.ifEmpty { kitMoney(row.monthNanoUsd, KitMoney.Exact, planLocale()) })
}

/** T63: the plans that renew credits each month to choose from, and what each of them includes, said once. */
@Composable
private fun PlanChoice(ui: PlansUi, actions: PlanSheetActions) {
    KitNote(stringResource(R.string.compute_tier_why))
    KitNote(stringResource(R.string.compute_plans_include))
    KitGroup {
        ui.choices.forEach { row ->
            KitRow(
                title = row.name,
                supporting = listOfNotNull(
                    kitFacts(planPriceWords(row), stringResource(R.string.compute_tier_monthly, kitCount(row.credits))),
                    planStorageWords(row),
                ).joinToString("\n"),
                end = if (row.current) KitEnd.Value(stringResource(R.string.compute_plan_yours)) else KitEnd.Choice(row.chosen),
                selected = row.chosen,
                onClick = if (row.current) null else ({ actions.choose(row.plan) }),
            )
        }
    }
    if (ui.choices.any { 0 < it.storageByteCount }) KitNote(stringResource(R.string.plan_storage_beyond))
    PlanElsewhere(ui, actions::manageRenewal)
    PlanComparison(ui)
    if (ui.credits.sold) {
        KitGroup {
            KitRow(
                stringResource(R.string.compute_add_credit),
                end = KitEnd.Go(),
                onClick = { actions.open(Sdk.SidecarComputeSheetCredits, ui.action) },
            )
        }
    }
}

/** Said where a plan is changed or ended elsewhere, once under all of its rows. */
@Composable
internal fun PlanManageFailed(ui: PlansUi) {
    if (ui.manageState == Sdk.SidecarComputeActionFailed) KitNote(stringResource(R.string.compute_manage_failed))
}

/** Whether [OtherRenewals] and [PlanManageFailed] have anything to say. */
internal fun sayRenewals(ui: PlansUi): Boolean =
    ui.otherPlan != null || ui.proRenewals.isNotEmpty() || ui.manageState == Sdk.SidecarComputeActionFailed

/** What another store has beside the compute plan. The controller names none before a compute plan is paid for. */
@Composable
internal fun OtherRenewals(ui: PlansUi, manage: (String) -> Unit) {
    val other = ui.otherPlan
    if (other == null && ui.proRenewals.isEmpty()) return
    val locale = planLocale()
    val plan = ui.current?.name
    if (other != null && other.renewal != Sdk.SidecarComputeRenewalOn) {
        KitNote(stringResource(R.string.compute_other_off, other.name, plan.orEmpty()))
        if (ui.proRenewals.isEmpty()) return
    }
    KitGroup {
        if (other != null && other.renewal == Sdk.SidecarComputeRenewalOn) {
            val market = planMarketWords(other.market)
            WordsRow(
                stringResource(R.string.compute_other_renews, other.name, planDate(other.endMillis, locale)),
                onClick = manageOf(other.market, manage),
                supporting = if (market == 0) null else stringResource(market),
            )
        }
        ui.proRenewals.forEach { renewal ->
            WordsRow(
                stringResource(proRenewalWords(renewal.market), planDate(renewal.renewMillis, locale)),
                onClick = manageOf(renewal.market, manage),
                supporting = if (plan == null) null else stringResource(R.string.compute_plan_includes_pro, plan),
            )
        }
    }
}

/** The second choice beside a plan of another store: to change it there. */
@Composable
private fun PlanElsewhere(ui: PlansUi, manage: (String) -> Unit) {
    val plan = ui.takesOver ?: return
    val words = planMarketWords(plan.market)
    if (words == 0) return
    val change = manageOf(plan.market, manage)
    KitGroup { KitRow(plan.name, supporting = stringResource(words), end = if (change == null) KitEnd.None else KitEnd.Go(), onClick = change) }
}

@Composable
private fun PlanComparison(ui: PlansUi) {
    var open by rememberSaveable { mutableStateOf(false) }
    val locale = planLocale()
    KitGroup {
        // the network's own plan, where it is none of those above
        val own = ui.current?.takeIf { !it.compute }
        WordsRow(
            stringResource(R.string.compute_tier_compare),
            onClick = { open = !open },
            modifier = Modifier.expandableRow(expanded = open, onToggle = { open = !open }),
            supporting = own?.let { kitFacts(it.name, stringResource(R.string.compute_plan_yours)) },
            end = if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
        )
        if (open) {
            KitFacts(
                listOfNotNull(
                    KitFact(stringResource(R.string.compute_tier_community_pro), stringResource(R.string.compute_tier_local)),
                    KitFact(kitFacts(ui.choices.map { it.name }).orEmpty(), stringResource(R.string.compute_tier_includes)),
                    ui.plan("network_pro")?.let { pro -> planStorageWords(pro)?.let { KitFact(pro.name, it) } },
                    ui.plan("team")?.let {
                        KitFact(it.name, listOfNotNull(stringResource(R.string.compute_tier_team), planStorageWords(it)).joinToString("\n"))
                    },
                    price(R.string.compute_service_enclaves, ui.enclaveMonthNanoUsd) {
                        stringResource(R.string.compute_per_month, kitMoney(it, KitMoney.Exact, locale))
                    },
                    price(R.string.compute_service_web_search, ui.searchNanoUsd) { kitMoney(it, KitMoney.Exact, locale) },
                    price(R.string.account_storage, ui.storageGbMonthNanoUsd) {
                        stringResource(
                            R.string.compute_per_month,
                            stringResource(R.string.compute_tier_per_gigabyte, kitMoney(it, KitMoney.Exact, locale)),
                        )
                    },
                ),
            )
        }
    }
    if (open) {
        KitNote(stringResource(R.string.compute_tier_shared))
        // once on the page: the choices above have said it where they have storage of their own
        if (ui.choices.none { 0 < it.storageByteCount } && listOf("network_pro", "team").any { 0 < (ui.plan(it)?.storageByteCount ?: 0) }) {
            KitNote(stringResource(R.string.plan_storage_beyond))
        }
    }
}

/** The storage with URnetwork that a plan includes; null where it has none, or the service didn't say. */
@Composable
private fun planStorageWords(row: PlanRow): String? {
    val words = planStorageOf(row)
    if (words == 0) return null
    val size = NumberFormat.getIntegerInstance(planLocale()).format(row.storageByteCount / 1_000_000_000)
    return stringResource(words, stringResource(R.string.compute_tier_gigabytes, size))
}

/**
 * A row that says a sentence. The sentence wraps, where a row's title is cut
 * at one line, which most languages need more than.
 */
@Composable
internal fun WordsRow(
    text: String,
    // null for one that only says it
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    end: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    // a second thing the row does, in place of its icon
    action: KitAction? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (onClick == null) Modifier
                else Modifier.focusRing(KitShape.group).pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.Button, onClick = onClick),
            )
            .heightIn(min = KitSpace.row)
            .padding(start = KitSpace.edge, end = if (action == null) KitSpace.edge else KitSpace.s, top = KitSpace.s, bottom = KitSpace.s),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, style = KitType.body, color = TextPrimary)
            supporting?.let { KitNote(it) }
        }
        when {
            action != null -> KitButton(action, KitWeight.Text)
            onClick != null -> Icon(end, contentDescription = null, tint = TextFaint, modifier = Modifier.size(KitSpace.icon))
        }
    }
}

/** A price that is known, 0 for one that is not. */
@Composable
private fun price(label: Int, nanoUsd: Long, words: @Composable (Long) -> String): KitFact? =
    if (nanoUsd == 0L) null else KitFact(stringResource(label), words(nanoUsd))

/** T64: the plan in force and the next one, side by side. */
@Composable
private fun PlanUpgrade(ui: PlansUi, manage: (String) -> Unit) {
    val locale = planLocale()
    val now = ui.current
    val next = ui.plan(ui.chosenPlan) ?: return
    // once it is paid for, it is the network's own, and why it was offered is over
    if (now != null && now.compute && now != next) {
        KitNote(stringResource(R.string.compute_next_spent, kitCount(now.credits), next.name, kitCount(next.credits)))
    }
    KitGroup {
        listOfNotNull(now, next).distinct().forEach { row ->
            val priced = row.priceState != Sdk.SidecarComputePriceMissing
            KitRow(
                title = row.name,
                supporting = kitFacts(
                    if (row.current) stringResource(R.string.compute_plan_yours) else null,
                    if (row.compute) stringResource(R.string.compute_tier_monthly, kitCount(row.credits)) else null,
                    if (priced) null else planPriceWords(row),
                ),
                end = if (priced) KitEnd.Value(planPriceWords(row)) else KitEnd.None,
                selected = row == next && !row.current,
            )
        }
    }
    if (0 < ui.changeNanoUsd) {
        KitNote(stringResource(R.string.compute_tier_prorated, kitMoney(ui.changeNanoUsd, KitMoney.Exact, locale)))
    }
    PlanElsewhere(ui, manage)
}

/** T65's end of the line and T64's: when the month starts again, and where the plan is changed. */
@Composable
private fun PlanInForce(ui: PlansUi, manage: (String) -> Unit) {
    val locale = planLocale()
    val now = ui.current ?: return
    KitGroup {
        KitRow(
            title = stringResource(R.string.compute_tier_monthly, kitCount(now.credits)),
            supporting = planEndWords(ui.paidEndMillis, ui.paidEnding, locale),
        )
        val market = planMarketWords(ui.paidMarket)
        if (market != 0) {
            val device = if (ui.paidDeviceName.isEmpty()) null else stringResource(R.string.compute_monthly_device, pageName(ui.paidDeviceName))
            WordsRow(listOfNotNull(stringResource(market), device).joinToString("\n"), onClick = manageOf(ui.paidMarket, manage))
        }
    }
}

/** T66: no price and no purchase, only what is asked and of whom. */
@Composable
private fun PlanAsk(ui: PlansUi) {
    KitNote(stringResource(R.string.compute_request_body))
    KitGroup {
        KitRow(
            title = ui.plan(ui.chosenPlan)?.name ?: stringResource(R.string.compute_add_credit),
            supporting = if (ui.requestName.isEmpty()) stringResource(planForWords(ui.action)) else {
                stringResource(R.string.compute_for_named, ui.requestName)
            },
        )
    }
}

/** What keeping a file costs, before it is kept. */
@Composable
private fun PlanStorageCost(storage: PlanStorage) {
    val locale = planLocale()
    KitGroup {
        KitFacts(
            listOf(
                KitFact(stringResource(R.string.account_storage), stringResource(R.string.compute_tier_gigabytes, planGigabytes(storage.byteCount, locale))),
                KitFact(stringResource(R.string.compute_plan_month), kitMoney(storage.monthNanoUsd, KitMoney.Balance, locale)),
                KitFact(stringResource(R.string.compute_plan_kept), kitMoney(storage.retentionNanoUsd, KitMoney.Balance, locale)),
            ),
        )
    }
    KitNote(stringResource(R.string.compute_tier_retention))
}

@Composable
internal fun planLocale(): Locale = LocalConfiguration.current.locales[0]

/** When the paid month is over: the plan renews then, or it is [ending]. Null while the date isn't known. */
@Composable
internal fun planEndWords(millis: Long, ending: Boolean, locale: Locale): String? =
    if (millis == 0L) null else stringResource(if (ending) R.string.site_sub_ends_on else R.string.compute_tier_renews, planDate(millis, locale))

internal fun planDate(millis: Long, locale: Locale): String = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(millis))

internal fun planTime(millis: Long, locale: Locale): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(millis))

/** A time of today, to wait for. */
private fun planClock(millis: Long, locale: Locale): String = DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(millis))

private fun planGigabytes(byteCount: Long, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 9 }.format(BigDecimal.valueOf(byteCount, 9))

/** Whole dollars as money. A credit is a dollar. */
internal fun planDollars(credits: Long, locale: Locale): String = kitMoney(credits * 1_000_000_000L, KitMoney.Exact, locale)
