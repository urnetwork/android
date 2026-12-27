package com.bringyour.network.ui.bot.balance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarComputeChange
import com.bringyour.sdk.SidecarComputeChangePlan

/*
 * Another amount for the monthly purchase, over T7. Which plans, when each of
 * them starts, what it costs and which sentence says so are the sdk's
 * (sidecar_compute_change.go), as is a change that Google Play has under way.
 */

/** The change of the plan as the plans' controller has it. */
@Immutable
internal data class PlanChangeUi(
    // a compute plan is paid for, so T7 has the row that opens this
    val shows: Boolean = false,
    val open: Boolean = false,
    val read: KitShown = kitShown("loading", "", false),
    // an Sdk.SidecarComputeChange* (Renews, Waits, Ends), "" until it was read
    val state: String = "",
    val plan: ChangePlan? = null,
    val endMillis: Long = 0,
    // the plan that starts at the renewal
    val next: ChangePlan? = null,
    val nextMillis: Long = 0,
    // where it is changed, and what ManageRenewal opens for it, "" for nothing
    val whereId: String = "",
    val manageMarket: String = "",
    val manageFailed: Boolean = false,
    val accountSignInFirst: Boolean = false,
    val rows: List<PlanChangeRow> = emptyList(),
    val ask: PlanChangeAsk = PlanChangeAsk(),
)

@Immutable
internal data class ChangePlan(val plan: String, val name: String, val monthNanoUsd: Long = 0, val storePrice: String = "", val credits: Long = 0)

@Immutable
internal data class PlanChangeRow(
    val plan: ChangePlan,
    val current: Boolean = false,
    val next: Boolean = false,
    // it can start today, for at most this much
    val canNow: Boolean = false,
    val nowNanoUsd: Long = 0,
    // what a press does at the renewal: Sdk.SidecarComputeChangeToOther, …Keep or …Renew, "" for no such press
    val atRenewalId: String = "",
    val reasonId: String = "",
)

/** The question before anything is changed, and what came of it. */
@Immutable
internal data class PlanChangeAsk(
    // "" for no question
    val kind: String = "",
    // what is sent with the yes, "" while there is nothing to send
    val revision: String = "",
    val lineId: String = "",
    val from: ChangePlan? = null,
    val to: ChangePlan? = null,
    // the plan that waited, and starts no more
    val leaves: ChangePlan? = null,
    val startMillis: Long = 0,
    // an Sdk.SidecarComputeAction*
    val state: String = "",
    val errorId: String = "",
) {
    /** Nothing more is asked: it is done, or nobody knows yet, which the sdk finds out. */
    val isOver: Boolean get() = state == Sdk.SidecarComputeActionDone || state == Sdk.SidecarComputeActionUnknown
}

/** What a person does about the plan's change. Each is the controller's own action. */
internal interface PlanChangeActions {
    fun openChange()
    fun closeChange()

    /** Asks about [plan] at the renewal, and with "" takes the question back. */
    fun askChange(plan: String)

    /** Does what is asked, with the revision that is on the screen. */
    fun sendChange(revision: String)

    /** The sheet that starts [plan] today (T64). */
    fun openPlan(plan: String)

    /** Opens the page where a renewal is ended or a store's plan is changed. It changes nothing by itself. */
    fun manageRenewal(market: String)
    fun refresh()
}

internal fun planChange(change: SidecarComputeChange, read: KitShown, manageState: String) = PlanChangeUi(
    shows = change.shows,
    open = change.open,
    read = read,
    state = change.state,
    plan = change.plan?.let(::changePlan),
    endMillis = change.endMillis,
    next = change.next?.let(::changePlan),
    nextMillis = change.nextMillis,
    whereId = change.whereId,
    manageMarket = change.manageMarket,
    manageFailed = manageState == Sdk.SidecarComputeActionFailed,
    accountSignInFirst = change.accountSignInFirst,
    rows = sdkValues(change.rows.len(), change.rows::get) {
        PlanChangeRow(changePlan(it.plan), it.current, it.next, it.canNow, it.nowNanoUsd, it.atRenewalId, it.reasonId)
    },
    ask = change.ask.let {
        PlanChangeAsk(
            it.kind, it.revision, it.lineId, it.from?.let(::changePlan), it.to?.let(::changePlan), it.leaves?.let(::changePlan), it.startMillis, it.state, it.errorId,
        )
    },
)

private fun changePlan(plan: SidecarComputeChangePlan) = ChangePlan(plan.plan, plan.name, plan.monthNanoUsd, plan.storePrice, plan.computeCredits)

/** The store's own words where one sells it. */
@Composable
private fun ChangePlan.price(): String = storePrice.ifEmpty { kitMoney(monthNanoUsd, KitMoney.Exact, planLocale()) }

@Composable
private fun changeDate(millis: Long): String = planDate(millis, planLocale())

/** The plan in force, each plan with what a press of it does, and one question before anything is changed. */
@Composable
internal fun PlanChangePage(ui: PlanChangeUi, actions: PlanChangeActions, host: SidecarHostState, onBack: () -> Unit) {
    val words = balanceWords(ui.read, host, empty = "", failed = stringResource(R.string.compute_balance_unread))
    // a phone closes the controller while Google Play or a browser is in front: the next one hasn't opened it yet
    LaunchedEffect(ui.open) { if (!ui.open) actions.openChange() }
    val state = changeStateWords(ui)
    val where = changeWhereWords(ui.whereId)
    val signIn = stringResource(R.string.compute_paygo_sign_in)
    val failed = stringResource(R.string.compute_manage_failed)
    KitScreen(title = stringResource(R.string.compute_change_title), onBack = onBack) {
        KitColumn {
            read(ui.read, words, actions::refresh, skeletonRows = 4) {
                state?.let { block("state") { SheetText(it) } }
                if (where != 0) {
                    group("where") {
                        WordsRow(stringResource(where), onClick = if (ui.manageMarket.isEmpty()) null else ({ actions.manageRenewal(ui.manageMarket) }))
                    }
                    if (ui.manageFailed) note(failed, key = "where-failed", tone = KitTone.Danger)
                }
                if (ui.accountSignInFirst) note(signIn, key = "sign-in")
                for (row in ui.rows) changeRow(row, actions)
            }
        }
    }
    if (ui.ask.kind.isNotEmpty()) PlanChangeSheet(ui.ask, actions)
}

/** A plan on a card of its own: what it is, and what can be pressed. */
private fun KitColumnScope.changeRow(row: PlanChangeRow, actions: PlanChangeActions) = group("plan:" + row.plan.plan) {
    val plan = row.plan
    KitRow(
        title = plan.name,
        supporting = kitFacts(
            stringResource(R.string.compute_per_month, plan.price()),
            if (plan.credits == 0L) null else stringResource(R.string.compute_tier_monthly, kitCount(plan.credits)),
        ),
        end = when {
            row.current -> KitEnd.Value(stringResource(R.string.compute_plan_yours))
            row.next -> KitEnd.Value(stringResource(R.string.compute_change_next))
            else -> KitEnd.None
        },
    )
    if (row.canNow) {
        KitRow(
            stringResource(R.string.compute_change_now),
            supporting = stringResource(R.string.compute_change_now_price, kitMoney(row.nowNanoUsd, KitMoney.Exact, planLocale())),
            end = KitEnd.Go(),
            onClick = { actions.openPlan(plan.plan) },
        )
    }
    val atRenewal = changeActWords(row.atRenewalId)
    if (atRenewal != 0) KitRow(stringResource(atRenewal), end = KitEnd.Go(), onClick = { actions.askChange(plan.plan) })
    val reason = changeReasonWords(row.reasonId)
    if (reason != 0) WordsRow(stringResource(reason), onClick = null)
}

/** What the plan does at its renewal, null before it was read. */
@Composable
internal fun changeStateWords(ui: PlanChangeUi): String? {
    val plan = ui.plan ?: return null
    return when (ui.state) {
        Sdk.SidecarComputeChangeRenews -> stringResource(R.string.compute_change_renews, plan.name, changeDate(ui.endMillis), plan.price())
        Sdk.SidecarComputeChangeWaits -> ui.next?.let {
            stringResource(R.string.compute_change_waits, plan.name, changeDate(ui.nextMillis), it.name, it.price())
        }
        Sdk.SidecarComputeChangeEnds -> stringResource(R.string.compute_change_ends, plan.name, changeDate(ui.endMillis))
        else -> null
    }
}

/** Where the plan is changed, 0 where that is here. */
internal fun changeWhereWords(whereId: String): Int = when (whereId) {
    Sdk.SidecarComputeChangeInAppStore -> R.string.compute_change_in_app_store
    Sdk.SidecarComputeChangeInPlay -> R.string.compute_change_in_google_play
    Sdk.SidecarComputeChangeInPlayPage -> R.string.compute_change_in_google_play_page
    Sdk.SidecarComputeChangeElsewhere -> R.string.compute_plan_change_there
    else -> 0
}

/** The button of a plan at the renewal, and the yes to its question; 0 for none. */
internal fun changeActWords(kind: String): Int = when (kind) {
    Sdk.SidecarComputeChangeToOther -> R.string.compute_change_at_renewal
    Sdk.SidecarComputeChangeKeep -> R.string.compute_change_keep_plan
    Sdk.SidecarComputeChangeRenew -> R.string.compute_change_renew_plan
    else -> 0
}

/** Why a plan can't be had, 0 where its card says it already or it isn't this build's to sell. */
internal fun changeReasonWords(reasonId: String): Int = when (reasonId) {
    Sdk.SidecarComputeReasonCurrentPlan, Sdk.SidecarComputeReasonNotSoldHere -> 0
    else -> planReasonWords(reasonId)
}

/** The sentence of the question or of what came of it, null for one that this app doesn't have, which nobody says yes to. */
@Composable
internal fun changeLineWords(ask: PlanChangeAsk): String? {
    val from = ask.from
    val to = ask.to
    val leaves = ask.leaves
    return when (ask.lineId) {
        Sdk.SidecarComputeChangeLineChange -> if (from == null || to == null) null else {
            stringResource(R.string.compute_change_line_change, from.name, changeDate(ask.startMillis), to.name, to.price())
        }
        Sdk.SidecarComputeChangeLineChangeInstead -> if (from == null || to == null || leaves == null) null else {
            stringResource(R.string.compute_change_line_change_instead, from.name, changeDate(ask.startMillis), to.name, to.price(), leaves.name)
        }
        Sdk.SidecarComputeChangeLineKeep -> if (from == null || leaves == null) null else {
            stringResource(R.string.compute_change_line_keep, from.name, from.price(), changeDate(ask.startMillis), leaves.name)
        }
        Sdk.SidecarComputeChangeLineRenew -> from?.let { stringResource(R.string.compute_change_line_renew, it.name, changeDate(ask.startMillis), it.price()) }
        Sdk.SidecarComputeChangeLineChanged -> to?.let { stringResource(R.string.compute_change_line_changed, it.name, changeDate(ask.startMillis)) }
        Sdk.SidecarComputeChangeLineChangedLater -> to?.let { stringResource(R.string.compute_change_line_changed_later, it.name, changeDate(ask.startMillis)) }
        Sdk.SidecarComputeChangeLineKept -> to?.let { stringResource(R.string.compute_change_line_kept, it.name, changeDate(ask.startMillis)) }
        Sdk.SidecarComputeChangeLineKeptLater -> to?.let { stringResource(R.string.compute_change_line_kept_later, it.name, changeDate(ask.startMillis)) }
        Sdk.SidecarComputeChangeLineStoreHasIt -> stringResource(R.string.compute_change_line_store_has_it)
        Sdk.SidecarComputeChangeLineStoreAsksOthers -> stringResource(R.string.compute_change_line_store_asks_others)
        else -> null
    }
}

/** One question for all three acts. What was sent is never told as done before the service has it, nor asked again. */
@Composable
internal fun PlanChangeSheet(ask: PlanChangeAsk, actions: PlanChangeActions) {
    val sending = ask.state == Sdk.SidecarComputeActionSending
    val line = changeLineWords(ask)
    val yes = changeActWords(ask.kind)
    // the controller keeps a question that is being sent, and so does the screen
    val takeBack = { if (!sending) actions.askChange("") }
    KitSheet(
        title = stringResource(R.string.compute_change_title),
        onDismiss = takeBack,
        foot = {
            if (ask.isOver) {
                KitButton(KitAction(stringResource(R.string.close), onClick = takeBack), KitWeight.Primary, fill = true)
            } else {
                KitButtonPair(
                    secondary = { KitButton(KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = takeBack), KitWeight.Secondary, fill = true) },
                    primary = {
                        KitButton(
                            KitAction(stringResource(if (yes == 0) R.string.continue_txt else yes), enabled = ask.revision.isNotEmpty() && line != null && yes != 0) {
                                actions.sendChange(ask.revision)
                            },
                            KitWeight.Primary,
                            fill = true,
                            busy = sending,
                        )
                    },
                )
            }
        },
    ) {
        val error = if (ask.errorId.isEmpty()) null else stringResource(planErrorWords(ask.errorId, R.string.compute_pay_failed))
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
            if (ask.state == Sdk.SidecarComputeActionFailed) SheetText(error ?: stringResource(R.string.compute_pay_failed), TextDanger)
            line?.let { SheetText(it) }
            if (ask.state == Sdk.SidecarComputeActionUnknown) error?.let { KitNote(it) }
        }
    }
}
