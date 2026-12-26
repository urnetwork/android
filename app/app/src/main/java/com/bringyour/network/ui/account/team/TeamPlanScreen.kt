package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.storage.storageSize
import com.bringyour.network.ui.bot.balance.PlanPurchase
import com.bringyour.network.ui.bot.balance.manageOf
import com.bringyour.network.ui.bot.balance.openPlanPage
import com.bringyour.network.ui.bot.balance.planDate
import com.bringyour.network.ui.bot.balance.planErrorWords
import com.bringyour.network.ui.bot.balance.planLocale
import com.bringyour.network.ui.bot.balance.planSays
import com.bringyour.network.ui.bot.balance.rememberPlanStore
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSplitRow
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.LocalAddSignIn
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** What the page of the Team's plan and seats asks for. Only [proceed] can lead to a payment, and only [confirmSeats] changes seats. */
internal interface TeamPlanActions {
    fun refresh() = Unit
    fun chooseTerm(termId: String) = Unit
    fun setSeats(seats: Long) = Unit

    /** The page's one button, with the offer it was drawn with. */
    fun proceed(offerId: String) = Unit
    fun cancelPurchase() = Unit
    fun payAgain(purchaseId: Long) = Unit

    /** Opens the page where a subscription is ended or paid. It ends nothing by itself. */
    fun manageRenewal(market: String) = Unit
    fun support() = Unit

    /** Reads what the Team having [seats] in all would cost. It changes nothing. */
    fun askSeats(seats: Long) = Unit
    fun confirmSeats(quoteId: String) = Unit
    fun cancelSeats() = Unit
}

/** A4 for a network without the Team plan, and Billing of one that has it. [team] is what the Team page knows until this one has read. */
@Composable
internal fun TeamPlanPage(
    team: Boolean,
    balance: SubscriptionBalanceViewModel,
    onMoveStorage: () -> Unit,
    onSupport: () -> Unit,
    // the plan or its seats are others now
    onChanged: () -> Unit,
    // the Team has its plan
    onPlanOn: () -> Unit,
    onBack: () -> Unit,
) {
    val viewModel = hiltViewModel<TeamPlanViewModel>()
    val ui = viewModel.page.shown()
    val context = LocalContext.current
    val products = remember { Sdk.sidecarTeamStoreProductIds().let { ids -> sdkValues(ids.len(), ids::get) { it } } }
    val store = rememberPlanStore(viewModel::api, products)
    val addSignIn by rememberUpdatedState(LocalAddSignIn.current)
    val openMove by rememberUpdatedState(onMoveStorage)
    DisposableEffect(viewModel, store, balance) {
        viewModel.attach(
            store,
            object : TeamPlanApp {
                override fun openPage(url: String): Boolean = openPlanPage(context, balance, url)
                override fun addSignIn() {
                    addSignIn?.invoke()
                }

                override fun checkGuest() = balance.refreshSubscriptionBalance()
                override fun moveStorage() = openMove()
            },
        )
        onDispose { viewModel.detach() }
    }
    LifecycleStartEffect(viewModel) {
        viewModel.reportKept()
        onStopOrDispose {}
    }
    val guest by balance.isGuestNetwork.collectAsState()
    val guestKnown by balance.guestStatusKnown.collectAsState()
    LaunchedEffect(viewModel, guest, guestKnown) { viewModel.setGuest(guestKnown, guest) }

    val bought = ui?.purchase?.state == Sdk.SidecarComputePurchaseDone
    val changed = ui?.change?.stateId == Sdk.SidecarTeamStepDone
    LaunchedEffect(bought, changed) {
        if (bought) balance.refreshSubscriptionBalance()
        if (bought || changed) onChanged()
    }
    val planOn = ui?.planOn == true
    LaunchedEffect(planOn) { if (planOn) onPlanOn() }
    val openSupport by rememberUpdatedState(onSupport)
    val actions = remember(viewModel) {
        object : TeamPlanActions {
            override fun refresh() {
                viewModel.controller?.refresh()
            }

            override fun chooseTerm(termId: String) {
                viewModel.controller?.chooseTerm(termId)
            }

            override fun setSeats(seats: Long) {
                viewModel.controller?.setSeats(seats)
            }

            override fun proceed(offerId: String) {
                viewModel.controller?.proceed(offerId)
            }

            override fun cancelPurchase() {
                viewModel.controller?.cancelPurchase()
            }

            override fun payAgain(purchaseId: Long) {
                viewModel.controller?.payAgain(purchaseId)
            }

            override fun manageRenewal(market: String) {
                viewModel.controller?.manageRenewal(market)
            }

            override fun support() = openSupport()

            override fun askSeats(seats: Long) {
                viewModel.controller?.askSeats(seats)
            }

            override fun confirmSeats(quoteId: String) {
                viewModel.controller?.confirmSeats(quoteId)
            }

            override fun cancelSeats() {
                viewModel.controller?.cancelSeats()
            }
        }
    }
    TeamPlanFrame(ui, team, actions, onBack)
}

/** The page in its frame, drawn from state alone. Nobody pays before the last of what the plan changes for them was on screen. */
@Composable
internal fun TeamPlanFrame(ui: TeamPlanUi?, team: Boolean, actions: TeamPlanActions, onBack: () -> Unit) {
    // the page needs the app's sign-in alone, so no state of a Sidecar is in its words
    val host = SidecarHostState.Online
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = "",
        failed = stringResource(R.string.team_plan_failed),
        unavailable = teamSignInWords(read),
        notAllowed = stringResource(R.string.team_reason_role),
    )
    val shows = ui != null && read.shown.body == KitBody.Content
    val isTeam = if (ui != null && shows) ui.team else team
    val asked = if (ui == null || !shows || ui.notes.isEmpty()) null else rememberKitAskedPage(remember(ui.notes) { ui.notes.toString() })
    // the seats a person is about to ask for, 0 while they ask for none
    var wanted by rememberSaveable { mutableStateOf(0L) }
    val body = if (ui == null) null else teamPlanBody(ui, actions, onSeats = { wanted = it })
    val content: KitColumnScope.() -> Unit = { read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) { body?.invoke(this) } }
    KitScreen(
        title = stringResource(if (isTeam) R.string.team_billing else R.string.team_plan_info),
        onBack = onBack,
        foot = if (ui == null || !shows || !ui.asksAtFoot) null else ({ TeamPlanFoot(ui, read = asked?.read != false, actions) }),
    ) {
        if (asked == null) KitColumn(content = content) else KitAskedPage(asked, content = content)
    }
    val seats = ui?.seats ?: return
    if (wanted == 0L && ui.change.stateId == Sdk.SidecarTeamStepEdit) return
    TeamSeatsSheet(seats, ui.change, wanted, actions, onSeats = { wanted = it })
}

/** Whether the page has a button, or something to say of a payment. */
private val TeamPlanUi.asksAtFoot: Boolean get() = button.act.isNotEmpty() || purchase.state.isNotEmpty()

// ---------------------------------------------------------------- the page

/** The page's blocks. Their words are read here, since a column's own scope is no composition. */
@Composable
private fun teamPlanBody(ui: TeamPlanUi, actions: TeamPlanActions, onSeats: (Long) -> Unit): KitColumnScope.() -> Unit {
    val none = stringResource(R.string.team_plan_none)
    // with a button, the foot says what stands before it
    val reason = if (ui.button.act.isNotEmpty() || ui.planOn) null else teamPlanReason(ui.button.reason)
    val manageFailed = if (ui.manageState == Sdk.SidecarComputeActionFailed) stringResource(R.string.compute_manage_failed) else null
    return {
        // why it can't be bought comes before what it would be
        if (reason != null) block("reason") { KitMessage(reason) }
        if (ui.team && !ui.planOn) note(none, key = "none")
        if (!ui.team && ui.button.reason != Sdk.SidecarComputeReasonOwnStorage) {
            block("about") {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
                    Text(stringResource(R.string.team_create_features), style = KitType.body, color = TextPrimary)
                    Text(stringResource(R.string.team_create_continuity), style = KitType.body, color = TextPrimary)
                }
            }
        }
        if (ui.planOn) billing(ui, actions, onSeats)
        if (ui.terms.isNotEmpty()) offer(ui, actions)
        if (ui.purchase.state == Sdk.SidecarComputePurchaseFailed) payment(ui.purchase, actions)
        manageFailed?.let { note(it, key = "manage:failed") }
        if (ui.notes.isNotEmpty()) {
            group("notes") { ui.notes.forEach { TeamPlanNoteRow(it, actions) } }
        }
    }
}

/** What the Team pays for now, and more or fewer of it. */
private fun KitColumnScope.billing(ui: TeamPlanUi, actions: TeamPlanActions, onSeats: (Long) -> Unit) {
    val seats = ui.seats
    if (seats != null) {
        group("seats") {
            // the one that ends or changes next says from when
            val changes = ui.subscriptions.firstOrNull { it.nextSeats != it.seats } ?: ui.subscriptions.firstOrNull()
            KitRow(
                title = stringResource(R.string.team_seats_title),
                supporting = listOfNotNull(
                    stringResource(R.string.team_seats_used, seats.used, seats.paid),
                    if (seats.next == seats.paid || changes == null || changes.endMillis == 0L) null else {
                        stringResource(R.string.team_seats_from, planDate(changes.endMillis, planLocale()), seats.next)
                    },
                    if (seats.waitingCount == 0L) null else stringResource(R.string.team_seats_waiting, seats.waitingCount),
                    teamStorage(seats.storageByteCount),
                ).joinToString("\n"),
            )
        }
        val elsewhere = ui.subscriptions.any { it.market == Sdk.SidecarComputeMarketElsewhere }
        group("change") { TeamSeatActions(seats, elsewhere, actions, onSeats) }
    }
    if (ui.subscriptions.isNotEmpty()) {
        rows(ui.subscriptions.withIndex().toList(), key = { "subscription:" + it.index }) { (_, subscription) ->
            TeamSubscriptionRow(subscription, actions)
        }
    }
}

/**
 * Adding and removing seats, each with why it can't be done now. A reason that both have is said once.
 * What is paid [elsewhere] has no way to pay it from here.
 */
@Composable
private fun TeamSeatActions(seats: TeamPlanSeats, elsewhere: Boolean, actions: TeamPlanActions, onSeats: (Long) -> Unit) {
    val add = seats.addReasonId
    val remove = seats.removeReasonId
    if (add == Sdk.SidecarTeamReasonPaymentDue) {
        // paid first: it opens where the card is
        KitRow(
            title = stringResource(R.string.team_plan_payment_due),
            titleLines = KIT_WHOLE,
            end = if (elsewhere) KitEnd.None else KitEnd.Go(),
            onClick = if (elsewhere) null else ({ actions.manageRenewal(MARKET_STRIPE) }),
        )
    } else if (add.isEmpty()) {
        if (0 < seats.waitingCount && seats.next < seats.neededSeats && seats.neededSeats <= seats.most) {
            KitRow(
                title = stringResource(R.string.team_seats_for_waiting),
                titleLines = KIT_WHOLE,
                end = KitEnd.Go(kitCount(seats.neededSeats - seats.next)),
                onClick = { actions.askSeats(seats.neededSeats) },
            )
        }
        KitRow(
            title = stringResource(R.string.team_seats_add),
            end = KitEnd.Go(),
            enabled = seats.next < seats.most,
            onClick = { onSeats(seats.next + 1) },
        )
    } else {
        // the button at the foot sells them, which is no reason to say
        teamPlanReason(add)?.let { KitRow(it, titleLines = KIT_WHOLE) }
    }
    when {
        remove.isEmpty() -> KitRow(stringResource(R.string.team_seats_remove), end = KitEnd.Go(), onClick = { onSeats(seats.next - 1) })
        remove == add -> Unit
        else -> teamPlanReason(remove)?.let { KitRow(it, titleLines = KIT_WHOLE) }
    }
}

@Composable
private fun TeamSubscriptionRow(subscription: TeamSubscription, actions: TeamPlanActions) {
    val billed = when (subscription.market) {
        MARKET_STRIPE -> R.string.compute_monthly_stripe
        MARKET_APPLE -> R.string.compute_monthly_app_store
        MARKET_GOOGLE -> R.string.compute_monthly_google_play
        // paid by card, which a store's build names no place for
        Sdk.SidecarComputeMarketElsewhere -> R.string.compute_plan_change_there
        else -> 0
    }
    val change = if (billed == 0) null else manageOf(subscription.market, actions::manageRenewal)
    val date = if (subscription.endMillis == 0L) null else planDate(subscription.endMillis, planLocale())
    KitRow(
        title = kitFacts(
            teamTerm(subscription.termId),
            date?.let { stringResource(if (subscription.renews) R.string.site_sub_renews_on else R.string.site_sub_ends_on, it) },
        ).orEmpty(),
        titleLines = KIT_WHOLE,
        supporting = if (billed == 0) null else stringResource(billed),
        end = if (change == null) KitEnd.None else KitEnd.Go(),
        onClick = change,
    )
}

/** What can be bought here: by the month or the year, and on ur.io's checkout how many seats. */
private fun KitColumnScope.offer(ui: TeamPlanUi, actions: TeamPlanActions) {
    val only = ui.terms.size == 1
    group("terms") {
        ui.terms.forEach { term ->
            KitRow(
                title = teamTerm(term.id).orEmpty(),
                supporting = teamTermPrices(term, further = ui.planOn).joinToString("\n"),
                end = if (only) KitEnd.None else KitEnd.Choice(term.chosen),
                enabled = !ui.button.busy,
                onClick = if (only) null else ({ actions.chooseTerm(term.id) }),
            )
        }
    }
    if (ui.buySeatsLeast < ui.buySeatsMost) {
        group("buy:seats") {
            TeamSeatSteps(ui.buySeats, ui.buySeatsLeast, ui.buySeatsMost, enabled = !ui.button.busy, onSeats = actions::setSeats)
        }
    }
    if (0 < ui.seatStorageByteCount) {
        group("storage") {
            KitRow(
                title = stringResource(R.string.plan_storage_seat, storageSize(ui.seatStorageByteCount)),
                titleLines = KIT_WHOLE,
                supporting = listOfNotNull(teamStorage(ui.storageByteCount), stringResource(R.string.plan_storage_beyond)).joinToString("\n"),
            )
        }
    }
}

/** What all paid seats include together; null for nothing, or what the service doesn't say. */
@Composable
private fun teamStorage(byteCount: Long): String? =
    if (byteCount <= 0) null else stringResource(R.string.team_storage_included, storageSize(byteCount))

/** A term's prices, each beside what it is for. With [further] the first seats are billed already, elsewhere. */
@Composable
private fun teamTermPrices(term: TeamPlanTerm, further: Boolean): List<String> {
    val first = stringResource(R.string.team_plan_first_seats, term.firstSeats)
    if (term.storePrice.isNotEmpty()) return listOfNotNull(kitFacts(first, term.storePrice))
    val locale = planLocale()
    return listOfNotNull(
        if (further) null else kitFacts(first, kitMoney(term.firstSeatsNanoUsd, KitMoney.Exact, locale)),
        kitFacts(stringResource(R.string.team_plan_further_seat), kitMoney(term.seatNanoUsd, KitMoney.Exact, locale)),
    )
}

@Composable
private fun teamTerm(id: String): String? = when (id) {
    Sdk.SidecarTeamTermMonth -> stringResource(R.string.monthly)
    Sdk.SidecarTeamTermYear -> stringResource(R.string.yearly)
    else -> null
}

/** How many seats, a step at a time. */
@Composable
internal fun TeamSeatSteps(seats: Long, least: Long, most: Long, enabled: Boolean, onSeats: (Long) -> Unit) {
    KitSplitRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
        start = {
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(kitCount(seats), style = KitType.figure, color = TextPrimary)
                KitNote(stringResource(R.string.team_seats_title))
            }
        },
        end = {
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                KitButton(KitAction("−", enabled = enabled && least < seats) { onSeats(seats - 1) }, KitWeight.Secondary)
                KitButton(KitAction("+", enabled = enabled && seats < most) { onSeats(seats + 1) }, KitWeight.Secondary)
            }
        },
    )
}

/** What the person should know before they pay. One about a UR Pro that goes on opens where it is ended. */
@Composable
private fun TeamPlanNoteRow(note: TeamPlanNote, actions: TeamPlanActions) {
    val amount = kitMoney(note.nanoUsd, KitMoney.Exact, planLocale())
    val known = 0 < note.nanoUsd
    val words = when (note.id) {
        Sdk.SidecarTeamNoteBecomesTeam -> stringResource(R.string.team_plan_becomes_team)
        Sdk.SidecarTeamNoteTransferStops ->
            if (known) stringResource(R.string.team_plan_transfer_stops_month, amount) else stringResource(R.string.team_plan_transfer_stops)
        Sdk.SidecarTeamNoteTransferBilled -> stringResource(R.string.team_plan_transfer_billed, amount)
        Sdk.SidecarTeamNoteProEnds ->
            if (known) stringResource(R.string.team_plan_pro_ends, amount) else stringResource(R.string.team_plan_pro_ends_no_amount)
        Sdk.SidecarTeamNoteProGoesOn -> stringResource(R.string.team_plan_pro_goes_on, amount)
        Sdk.SidecarTeamNoteProBeside -> stringResource(R.string.team_plan_pro_beside)
        // the button waits for a newer app (saysAll)
        else -> stringResource(R.string.team_change_not_shown)
    }
    val ends = note.id == Sdk.SidecarTeamNoteProGoesOn || note.id == Sdk.SidecarTeamNoteProBeside
    val end = if (ends) manageOf(note.market, actions::manageRenewal) else null
    KitRow(
        title = words,
        titleLines = KIT_WHOLE,
        supporting = when {
            end != null -> stringResource(R.string.manage_subscription)
            ends -> stringResource(R.string.compute_plan_change_there)
            else -> null
        },
        end = if (end == null) KitEnd.None else KitEnd.Go(),
        onClick = end,
    )
}

private val saidNotes = setOf(
    Sdk.SidecarTeamNoteBecomesTeam, Sdk.SidecarTeamNoteTransferStops, Sdk.SidecarTeamNoteTransferBilled,
    Sdk.SidecarTeamNoteProEnds, Sdk.SidecarTeamNoteProGoesOn, Sdk.SidecarTeamNoteProBeside,
)

/** Whether this app has words for all that the person should know before they pay. */
internal val TeamPlanUi.saysAll: Boolean get() = notes.all { it.id in saidNotes }

/** Who can help with a payment that didn't go through, and paying a second time, which only the person asks for. */
private fun KitColumnScope.payment(purchase: PlanPurchase, actions: TeamPlanActions) {
    val helps = purchase.moneyMoved == Sdk.SidecarComputeMoneyYes
    if (!helps && !purchase.canPayAgain) return
    group("payment") {
        if (helps) KitRow(stringResource(R.string.support), end = KitEnd.Go(), onClick = actions::support)
        if (purchase.canPayAgain) {
            KitRow(
                title = stringResource(R.string.compute_pay_again),
                supporting = stringResource(R.string.compute_pay_again_note),
                end = KitEnd.Go(),
                onClick = { actions.payAgain(purchase.purchaseId) },
            )
        }
    }
}

/** Why nothing can be bought, or no seat changed; null for a reason that the page says already. */
@Composable
internal fun teamPlanReason(id: String): String? = when (id) {
    "", Sdk.SidecarTeamReasonOn, Sdk.SidecarTeamReasonCheckout, Sdk.SidecarComputeReasonLoading -> null
    Sdk.SidecarTeamReasonComingSoon -> stringResource(R.string.coming_soon)
    Sdk.SidecarTeamReasonElsewhere -> stringResource(R.string.compute_plan_change_there)
    Sdk.SidecarTeamReasonFixed -> stringResource(R.string.team_plan_from_before)
    Sdk.SidecarTeamReasonPaymentDue -> stringResource(R.string.team_plan_payment_due)
    Sdk.SidecarTeamReasonInStore -> stringResource(R.string.team_plan_in_store)
    Sdk.SidecarTeamReasonLeast -> stringResource(R.string.team_plan_least)
    Sdk.SidecarTeamReasonUnread -> stringResource(R.string.team_plan_failed)
    Sdk.SidecarComputeReasonOwnStorage -> stringResource(R.string.plan_own_storage)
    Sdk.SidecarComputeReasonNotSoldHere -> stringResource(R.string.compute_plan_not_here)
    Sdk.SidecarComputeReasonBetaBuild -> stringResource(R.string.compute_plan_test_build)
    else -> stringResource(R.string.sidecar_state_unavailable)
}

// ---------------------------------------------------------------- the foot

/** What is said of the payment, what stands before the button, and the button. */
@Composable
internal fun ColumnScope.TeamPlanFoot(ui: TeamPlanUi, read: Boolean, actions: TeamPlanActions) {
    TeamPlanSays(ui)
    val button = ui.button
    val press = { actions.proceed(button.offerId) }
    when (button.act) {
        "" -> Unit
        Sdk.SidecarComputeActCheck -> {
            if (ui.purchase.moneyMoved == Sdk.SidecarComputeMoneyYes) TeamFootNote(stringResource(R.string.compute_pay_no_second_charge))
            KitButton(
                KitAction(stringResource(R.string.compute_pay_check), enabled = button.ready, onClick = press),
                KitWeight.Primary,
                fill = true,
                busy = button.busy,
            )
        }
        Sdk.SidecarComputeActPage -> {
            KitButtonPair(
                secondary = { KitButton(KitAction(stringResource(R.string.not_now), onClick = actions::cancelPurchase), KitWeight.Secondary, fill = true) },
                primary = { KitButton(KitAction(stringResource(R.string.compute_pay_open_page), onClick = press), KitWeight.Primary, fill = true) },
            )
            if (ui.purchase.url.isNotEmpty()) {
                val copy = rememberKitCopy()
                val label = stringResource(R.string.vless_copy_link)
                KitButton(KitAction(label) { copy(label, ui.purchase.url, false) }, KitWeight.Text)
            }
        }
        else -> {
            val pays = button.act == Sdk.SidecarComputeActPlan || button.act == Sdk.SidecarTeamActSeats
            TeamFootNote(
                when {
                    // nobody agrees to what this app can't say
                    pays && !ui.saysAll -> stringResource(R.string.team_change_not_shown)
                    button.act == Sdk.SidecarTeamActMove -> stringResource(R.string.team_storage_first)
                    button.signInFirst -> stringResource(R.string.compute_pay_guest)
                    button.act == Sdk.SidecarComputeActRetry -> stringResource(R.string.compute_pay_store_failed)
                    else -> null
                },
            )
            KitButton(
                KitAction(teamPlanButton(ui), enabled = button.ready && (!pays || read && ui.saysAll), onClick = press),
                KitWeight.Primary,
                fill = true,
                busy = button.busy || button.reason == Sdk.SidecarComputeReasonLoading,
            )
        }
    }
}

/** What the button does. One that pays says what is charged, exactly, and how often. */
@Composable
private fun teamPlanButton(ui: TeamPlanUi): String {
    val button = ui.button
    val words = stringResource(
        when (button.act) {
            Sdk.SidecarComputeActPlan -> R.string.team_plan_buy
            Sdk.SidecarTeamActSeats -> R.string.team_seats_add
            Sdk.SidecarComputeActSignIn -> R.string.add_sign_in_method
            Sdk.SidecarComputeActRetry -> R.string.retry
            else -> R.string.continue_txt
        },
    )
    if (button.act != Sdk.SidecarComputeActPlan && button.act != Sdk.SidecarTeamActSeats) return words
    val price = button.storePrice.ifEmpty { if (button.nanoUsd == 0L) null else kitMoney(button.nanoUsd, KitMoney.Exact, planLocale()) }
    return kitFacts(words, price, if (price == null) null else teamTerm(ui.terms.firstOrNull { it.chosen }?.id.orEmpty())).orEmpty()
}

/** First whether money moved, then why the payment stands there. */
@Composable
private fun TeamPlanSays(ui: TeamPlanUi) {
    val purchase = ui.purchase
    val says = planSays(purchase)
    val money = when {
        purchase.state == Sdk.SidecarComputePurchaseDone -> stringResource(R.string.compute_pay_on, stringResource(R.string.account_team))
        says.money == 0 -> null
        else -> stringResource(says.money)
    }
    val fails = purchase.state == Sdk.SidecarComputePurchaseFailed && purchase.moneyMoved == Sdk.SidecarComputeMoneyNo
    val why = when {
        fails -> teamPlanError(TeamRefusal(purchase.errorId, ui.purchaseMessage), least = ui.buySeatsLeast, used = ui.seats?.used ?: 0)
            ?: stringResource(R.string.compute_pay_failed)
        says.why == 0 -> null
        else -> stringResource(says.why)
    }
    if (money == null && why == null) return
    Column(Modifier.fillMaxWidth().padding(bottom = KitSpace.s).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        money?.let { Text(it, style = KitType.body, color = TextPrimary) }
        why?.let { Text(it, style = KitType.detail, color = if (money == null) TextPrimary else TextMuted) }
    }
}

/** Why a payment or a change of the seats was refused; null where nobody said. */
@Composable
internal fun teamPlanError(error: TeamRefusal, least: Long, used: Long): String? = when (error.id) {
    Sdk.SidecarTeamPlanErrorOtherTeam -> stringResource(R.string.team_plan_other_team)
    Sdk.SidecarTeamPlanErrorInUse -> stringResource(R.string.team_seats_in_use, used)
    Sdk.SidecarTeamPlanErrorTooFew -> stringResource(R.string.team_seats_too_few, least)
    Sdk.SidecarTeamPlanErrorTooMany -> stringResource(R.string.team_seats_too_many)
    Sdk.SidecarTeamPlanErrorBusy -> stringResource(R.string.team_seats_busy)
    Sdk.SidecarTeamPlanErrorSeatsMoved, Sdk.SidecarTeamPlanErrorQuoteOld -> stringResource(R.string.team_seats_changed)
    Sdk.SidecarTeamPlanErrorPayment -> stringResource(R.string.team_seats_refused)
    Sdk.SidecarComputeErrorOwnStorage -> stringResource(R.string.plan_own_storage)
    Sdk.SidecarTeamErrorRole -> stringResource(R.string.team_reason_role)
    Sdk.SidecarTeamErrorSignedOut -> stringResource(R.string.sidecar_state_not_signed_in)
    else -> {
        val words = planErrorWords(error.id, 0)
        if (words != 0) stringResource(words) else error.message.ifEmpty { null }
    }
}

// --------------------------------------------------------------- the seats

/** More or fewer seats: how many, then what it costs, and only then the change. It can't be left while it is sent. */
@Composable
internal fun TeamSeatsSheet(seats: TeamPlanSeats, change: TeamSeatChange, wanted: Long, actions: TeamPlanActions, onSeats: (Long) -> Unit) {
    val sending = change.stateId == Sdk.SidecarTeamStepSending
    val close = {
        if (!sending) {
            onSeats(0)
            actions.cancelSeats()
        }
    }
    val prices = change.stateId == Sdk.SidecarTeamStepConfirm || sending
    val asked = if (!prices) null else rememberKitAsked(change.quoteId)
    val adds = seats.next < if (wanted == 0L) change.seats else wanted
    KitSheet(
        title = stringResource(if (adds) R.string.team_seats_add else R.string.team_seats_remove),
        onDismiss = close,
        foot = { TeamSeatsFoot(change, wanted, read = asked?.read != false, actions, close) },
        asked = asked,
        content = { TeamSeatsContent(seats, change, wanted, onSeats) },
    )
}

@Composable
internal fun TeamSeatsContent(seats: TeamPlanSeats, change: TeamSeatChange, wanted: Long, onSeats: (Long) -> Unit) {
    val locale = planLocale()
    val date = planDate(change.renewMillis, locale)
    val lines = when (change.stateId) {
        Sdk.SidecarTeamStepConfirm, Sdk.SidecarTeamStepSending -> when {
            !change.adds -> listOfNotNull(
                stringResource(R.string.team_seats_stay, date),
                // what is stored above it costs credits from then on, which the person knows before they agree
                if (change.storageByteCount <= 0) null else stringResource(R.string.team_seats_storage_less, date, storageSize(change.storageByteCount)),
            )
            change.amountNow == 0L -> listOfNotNull(
                stringResource(R.string.team_seats_no_charge),
                stringResource(R.string.team_seats_renewal, date),
                teamStorage(change.storageByteCount),
            )
            else -> listOfNotNull(
                teamAmount(change.amountNow, change.currency, locale)?.let { stringResource(R.string.team_seats_charge_now, it) }
                    ?: stringResource(R.string.team_change_not_shown),
                stringResource(R.string.team_seats_renewal, date),
                teamStorage(change.storageByteCount),
            )
        }
        Sdk.SidecarTeamStepDone -> {
            KitMessage(
                if (change.adds) stringResource(R.string.team_seats_now, change.seats) else stringResource(R.string.team_seats_from, date, change.seats),
            )
            return
        }
        Sdk.SidecarTeamStepFailed -> {
            KitMessage(
                change.error?.let { teamPlanError(it, least = change.minSeats, used = seats.used) } ?: stringResource(R.string.try_again),
            )
            return
        }
        else -> {
            // for everyone who waits there is nothing to choose
            val shown = if (wanted == 0L) change.seats else wanted
            val adds = seats.next < shown
            TeamSeatSteps(
                seats = shown,
                least = if (adds) seats.next + 1 else seats.least,
                most = if (adds) seats.most else seats.next - 1,
                enabled = !change.busy && wanted != 0L,
                onSeats = onSeats,
            )
            return
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        Text(stringResource(R.string.team_seats_after, change.seats), style = KitType.body, color = TextPrimary)
        lines.forEach { Text(it, style = KitType.body, color = TextPrimary) }
    }
}

@Composable
internal fun TeamSeatsFoot(change: TeamSeatChange, wanted: Long, read: Boolean, actions: TeamPlanActions, onClose: () -> Unit) {
    if (change.stateId == Sdk.SidecarTeamStepDone || change.stateId == Sdk.SidecarTeamStepFailed) {
        KitButton(KitAction(stringResource(R.string.done), onClick = onClose), KitWeight.Primary, fill = true)
        return
    }
    val sending = change.stateId == Sdk.SidecarTeamStepSending
    val prices = change.stateId == Sdk.SidecarTeamStepConfirm || sending
    val charged = prices && change.adds && change.amountNow != 0L
    val amount = if (charged) teamAmount(change.amountNow, change.currency, planLocale()) else null
    val words = when {
        amount != null -> stringResource(R.string.team_seats_pay, amount)
        prices && !change.adds -> stringResource(R.string.team_seats_remove)
        else -> stringResource(R.string.continue_txt)
    }
    // nobody pays an amount that this app can't say
    val sayable = !charged || amount != null
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = onClose), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(words, enabled = !change.busy && sayable && (!prices || read)) {
                    if (prices) actions.confirmSeats(change.quoteId) else actions.askSeats(wanted)
                },
                KitWeight.Primary,
                fill = true,
                busy = change.busy,
            )
        },
    )
}

/** An amount in the smallest unit of its currency, as [locale] writes money; null in one that this phone doesn't know. */
internal fun teamAmount(amount: Long, currency: String, locale: Locale): String? {
    val code = currency.uppercase(Locale.ROOT)
    if (code == "USD") return kitMoney(amount * NANO_USD_PER_CENT, KitMoney.Exact, locale)
    val unit = runCatching { Currency.getInstance(code) }.getOrNull() ?: return null
    val digits = unit.defaultFractionDigits.coerceAtLeast(0)
    return NumberFormat.getCurrencyInstance(locale).apply {
        this.currency = unit
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(BigDecimal.valueOf(amount, digits))
}

private const val NANO_USD_PER_CENT = 10_000_000L

// who bills a subscription, in the controller's names
private const val MARKET_STRIPE = "stripe"
private const val MARKET_APPLE = "apple"
private const val MARKET_GOOGLE = "google"
