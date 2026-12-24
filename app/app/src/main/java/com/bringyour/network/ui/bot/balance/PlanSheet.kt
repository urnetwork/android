package com.bringyour.network.ui.bot.balance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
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
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

/*
 * T63 to T67 on one sheet. Its foot has what is said of the payment, why the
 * button is off, and the button, so a price and a refusal are always beside the
 * press that they are about.
 */

/** The web page where a plan and pay as you go are set. */
internal const val COMPUTE_WEB_PAGE = "https://ur.io/app/account/compute"

@Composable
internal fun PlanSheet(ui: PlansUi, actions: PlanSheetActions, webLinks: Boolean) {
    if (ui.sheet.isEmpty()) return
    // an enclave's terms and its notice, up to the press that starts it
    val launch = ui.launch?.takeIf { it.terms != null && it.state != Sdk.SidecarComputeLaunchStarted }
    // that it was shown is no part of what it says
    val disclosure = launch?.disclosure?.copy(shown = false)
    val asked = if (launch == null) null else rememberKitAsked(remember(launch.terms, disclosure) { "${launch.terms}\n$disclosure" })
    KitSheet(
        title = planSheetTitle(ui),
        onDismiss = actions::dismiss,
        foot = { PlanFoot(ui, actions, read = asked == null || asked.read) },
        asked = asked,
        content = { PlanSheetBody(ui, actions, webLinks) },
    )
}

@Composable
internal fun planSheetTitle(ui: PlansUi): String = when (ui.sheet) {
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
        ui.storage?.let { PlanStorageCost(it) }
        val launch = ui.launch
        when {
            launch != null -> EnclaveLaunchBody(ui, launch, actions)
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
        if (ui.raiseCap && ui.mayBuy && webLinks) {
            KitGroup {
                KitRow(stringResource(R.string.compute_tier_raise), end = KitEnd.Go(), onClick = { actions.openPage(COMPUTE_WEB_PAGE) })
            }
        }
    }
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
        val button = ui.button
        val reason = if (button.act.isEmpty() || button.ready || button.busy) 0 else planReasonWords(button.reason)
        if (reason != 0) KitNote(stringResource(reason))
        if (button.act == Sdk.SidecarComputeActPlan) {
            ui.takesOver?.let { KitNote(stringResource(takesOverWords(it), it.name, planDate(it.endMillis, planLocale()))) }
        }
        if (button.chargesNow) KitNote(stringResource(R.string.compute_tier_charge_now))
        // why a guest is asked for a sign-in, before the press that asks
        if (button.signInFirst) KitNote(stringResource(R.string.compute_pay_guest))
        if (button.act.isNotEmpty()) {
            val accepts = button.act == Sdk.SidecarComputeActAcknowledge || button.act == Sdk.SidecarComputeActStart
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

/** Whether nothing is left to decide on the sheet. */
internal fun planSettled(ui: PlansUi): Boolean = when (ui.purchase.state) {
    Sdk.SidecarComputePurchaseDone, Sdk.SidecarComputePurchaseCrediting, Sdk.SidecarComputePurchaseStorePending -> true
    else -> ui.requestState == Sdk.SidecarComputeRequestSent || ui.sheet == Sdk.SidecarComputeSheetStorage ||
        ui.launch?.state == Sdk.SidecarComputeLaunchStarted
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
            why = if (launch.errorId.isEmpty()) null else stringResource(planErrorWords(launch.errorId, R.string.compute_launch_failed))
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
                0 < ui.purchase.credits -> stringResource(R.string.compute_pay_added, planDollars(ui.purchase.credits, locale))
                else -> stringResource(R.string.payment_received_title)
            }
            why = null
        }
        else -> {
            val says = planSays(ui.purchase)
            money = if (says.money == 0) null else stringResource(says.money)
            why = when {
                0 < ui.purchase.limitCredits -> stringResource(R.string.compute_limit_up_to, planDollars(ui.purchase.limitCredits, locale))
                0 < ui.purchase.limitMillis -> stringResource(R.string.compute_limit_from, planTime(ui.purchase.limitMillis, locale))
                says.why == 0 -> null
                else -> stringResource(says.why)
            }
        }
    }
    if (money == null && why == null) return
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        money?.let { Text(it, style = KitType.body, color = TextPrimary) }
        why?.let { Text(it, style = KitType.detail, color = if (money == null) TextPrimary else TextMuted) }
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
            Sdk.SidecarComputeActPage -> R.string.compute_pay_open_page
            Sdk.SidecarComputeActRetry -> R.string.retry
            Sdk.SidecarComputeActReview -> R.string.continue_txt
            Sdk.SidecarComputeActAcknowledge -> R.string.bot_run_understand
            Sdk.SidecarComputeActStart -> R.string.settings_calendar_start
            else -> R.string.continue_txt
        },
    )
    if (price.isEmpty() || button.act != Sdk.SidecarComputeActPlan && button.act != Sdk.SidecarComputeActCredits) return words
    val monthly = button.act == Sdk.SidecarComputeActPlan
    return kitFacts(words, if (monthly) stringResource(R.string.compute_per_month, price) else price).orEmpty()
}

/** T63: the six plans in order, the three that renew credits each month to choose from. */
@Composable
private fun PlanChoice(ui: PlansUi, actions: PlanSheetActions) {
    val locale = planLocale()
    KitNote(stringResource(R.string.compute_tier_why))
    KitGroup {
        ui.plans.forEach { row ->
            val price = row.storePrice.ifEmpty { kitMoney(row.monthNanoUsd, KitMoney.Exact, locale) }
            val chosen: (() -> Unit)? = if (row.compute && !row.current) ({ actions.choose(row.plan) }) else null
            KitRow(
                title = row.name,
                supporting = kitFacts(
                    if (row.monthNanoUsd == 0L) null else stringResource(R.string.compute_per_month, price),
                    if (row.compute) stringResource(R.string.compute_tier_monthly, kitCount(row.credits)) else null,
                    if (row.compute) stringResource(R.string.compute_tier_includes) else null,
                ),
                end = when {
                    row.current -> KitEnd.Value(stringResource(R.string.compute_plan_yours))
                    row.compute -> KitEnd.Choice(row.chosen)
                    else -> KitEnd.None
                },
                selected = row.chosen,
                onClick = chosen,
            )
        }
    }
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
            KitRow(
                title = stringResource(R.string.compute_other_renews, other.name, planDate(other.endMillis, locale)),
                supporting = if (market == 0) null else stringResource(market),
                end = KitEnd.Go(),
                onClick = { manage(other.market) },
            )
        }
        ui.proRenewals.forEach { renewal ->
            KitRow(
                title = stringResource(proRenewalWords(renewal.market), planDate(renewal.renewMillis, locale)),
                supporting = if (plan == null) null else stringResource(R.string.compute_plan_includes_pro, plan),
                end = KitEnd.Go(),
                onClick = { manage(renewal.market) },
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
    KitGroup { KitRow(plan.name, supporting = stringResource(words), end = KitEnd.Go(), onClick = { manage(plan.market) }) }
}

@Composable
private fun PlanComparison(ui: PlansUi) {
    var open by rememberSaveable { mutableStateOf(false) }
    val locale = planLocale()
    KitGroup {
        val more = stringResource(if (open) R.string.bot_run_show_less else R.string.bot_run_show_more)
        KitRow(stringResource(R.string.compute_tier_compare), end = KitEnd.Act(KitAction(more) { open = !open }))
        if (open) {
            KitFacts(
                listOfNotNull(
                    KitFact(stringResource(R.string.compute_tier_community_pro), stringResource(R.string.compute_tier_local)),
                    KitFact(kitFacts(ui.plans.filter { it.compute }.map { it.name }).orEmpty(), stringResource(R.string.compute_tier_includes)),
                    ui.plan("team")?.let { KitFact(it.name, stringResource(R.string.compute_tier_team)) },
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
    if (open) KitNote(stringResource(R.string.compute_tier_shared))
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
    if (now != null && now.compute) {
        KitNote(stringResource(R.string.compute_next_spent, kitCount(now.credits), next.name, kitCount(next.credits)))
    }
    KitGroup {
        listOfNotNull(now, next).forEach { row ->
            KitRow(
                title = row.name,
                supporting = if (row.compute) stringResource(R.string.compute_tier_monthly, kitCount(row.credits)) else null,
                end = KitEnd.Value(
                    stringResource(R.string.compute_per_month, row.storePrice.ifEmpty { kitMoney(row.monthNanoUsd, KitMoney.Exact, locale) }),
                ),
                selected = row === next,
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
            supporting = if (ui.paidEndMillis == 0L) null else stringResource(R.string.compute_tier_renews, planDate(ui.paidEndMillis, locale)),
        )
        val market = planMarketWords(ui.paidMarket)
        if (market != 0) KitRow(stringResource(market), end = KitEnd.Go(), onClick = { manage(ui.paidMarket) })
    }
}

/** T66: no price and no purchase, only what is asked and of whom. */
@Composable
private fun PlanAsk(ui: PlansUi) {
    KitNote(stringResource(R.string.compute_request_body))
    KitGroup {
        KitRow(
            title = ui.plan(ui.chosenPlan)?.name ?: stringResource(R.string.compute_add_credit),
            supporting = stringResource(planActionWords(ui.action)),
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
                KitFact(
                    stringResource(R.string.compute_plan_kept),
                    stringResource(R.string.compute_tier_credits, planCredits(storage.retentionNanoUsd, locale)),
                ),
                KitFact(
                    stringResource(R.string.compute_plan_month),
                    stringResource(R.string.compute_tier_credits, planCredits(storage.monthNanoUsd, locale)),
                ),
            ),
        )
    }
    KitNote(stringResource(R.string.compute_tier_retention))
}

@Composable
internal fun planLocale(): Locale = LocalConfiguration.current.locales[0]

internal fun planDate(millis: Long, locale: Locale): String = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(millis))

internal fun planTime(millis: Long, locale: Locale): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(millis))

private fun planGigabytes(byteCount: Long, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 9 }.format(BigDecimal.valueOf(byteCount, 9))

/** Whole dollars as money. A credit is a dollar. */
internal fun planDollars(credits: Long, locale: Locale): String = kitMoney(credits * 1_000_000_000L, KitMoney.Exact, locale)

/** Credits as an amount alone, whole ones bare: "5", "5.50". */
internal fun planCredits(nanoUsd: Long, locale: Locale): String {
    val amount = BigDecimal.valueOf(nanoUsd, 9).setScale(2, RoundingMode.HALF_UP)
    val digits = if (amount.remainder(BigDecimal.ONE).signum() == 0) 0 else 2
    return NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(amount)
}
