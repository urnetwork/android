package com.bringyour.network.ui.bot.balance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.storage.StorageMoveLinks
import com.bringyour.network.ui.account.storage.StoragePlanEndCard
import com.bringyour.network.ui.account.storage.StoragePlanEndViewModel
import com.bringyour.network.ui.bot.providers.ProviderCards
import com.bringyour.network.ui.bot.providers.hasProviders
import com.bringyour.network.ui.components.ComputeBarParts
import com.bringyour.network.ui.components.ComputeBarUi
import com.bringyour.network.ui.components.LocalComputeBar
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.computeBarSpoken
import com.bringyour.network.ui.components.computeStorageAmount
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSplitRow
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.writtenIn
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.math.BigDecimal
import java.text.DateFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

/** T7. */
@Composable
internal fun BalanceScreen(
    onBack: () -> Unit,
    // null where there is no Storage to open, as in the introduction
    openStorage: (() -> Unit)? = null,
    // the pages that the card about a plan's end opens, null where there is no Storage either
    storageLinks: StorageMoveLinks? = null,
    viewModel: BalanceViewModel = hiltViewModel(),
) {
    val planEnd = if (storageLinks == null) null else hiltViewModel<StoragePlanEndViewModel>().storage.shown()?.planEnd
    val sidecarHost by viewModel.host.collectAsState()
    val host = if (viewModel.isAccountOnly) SidecarHostState.Online else sidecarHost
    val ui = viewModel.page.shown() ?: BalanceUi(read = pageReadOf(host).shown)
    val plans = LocalPlanSheets.current
    LaunchedEffect(plans) { plans?.need() }
    val providers: @Composable () -> Unit = { ProviderCards() }
    BalanceFrame(
        ui, viewModel, onBack, openPlans = { plans?.open(it, "enclave") }, providers.takeIf { hasProviders() }, host,
        renewals = plans?.takeIf { sayRenewals(it.ui) }?.let {
            {
                Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                    OtherRenewals(it.ui, it::manageRenewal)
                    PlanManageFailed(it.ui)
                }
            }
        },
        manage = { plans?.manageRenewal(it) },
        bar = LocalComputeBar.current?.ui?.takeIf { it.shown && it.hasAmounts },
        openStorage = openStorage,
        planEnd = if (planEnd == null || storageLinks == null) null else ({ StoragePlanEndCard(planEnd, storageLinks) }),
        paygo = plans?.ui?.paygo ?: PaygoPageUi(),
        paygoActions = plans,
        change = plans?.ui?.change ?: PlanChangeUi(),
        changeActions = plans,
        raisesCap = plans?.raisesCap == true,
        onRaisesCap = { plans?.raisesCap = false },
    )
}

/** T7 over its values and callbacks. */
@Composable
internal fun BalanceFrame(
    ui: BalanceUi,
    actions: BalanceActions,
    onBack: () -> Unit,
    // a sheet of the plans, "" for the one that fits the plan in force
    openPlans: (String) -> Unit,
    // null where there is none, so that nothing keeps room for it
    providerRows: (@Composable () -> Unit)? = null,
    host: SidecarHostState = SidecarHostState.Online,
    // what still renews beside the plan
    renewals: (@Composable () -> Unit)? = null,
    // opens where a plan is changed or ended, by its market
    manage: (String) -> Unit = {},
    // the compute balance bar, null before it was read and where there is none
    bar: ComputeBarUi? = null,
    openStorage: (() -> Unit)? = null,
    // what becomes of the files at URnetwork since the plan ended
    planEnd: (@Composable () -> Unit)? = null,
    paygo: PaygoPageUi = PaygoPageUi(),
    // null where no plans are read
    paygoActions: PaygoActions? = null,
    change: PlanChangeUi = PlanChangeUi(),
    changeActions: PlanChangeActions? = null,
    // pay as you go is to be shown at once, which is then told
    raisesCap: Boolean = false,
    onRaisesCap: () -> Unit = {},
) {
    var activity by rememberSaveable { mutableStateOf(false) }
    var credits by rememberSaveable { mutableStateOf(false) }
    var redeeming by rememberSaveable { mutableStateOf(false) }
    var paygoShown by rememberSaveable { mutableStateOf(false) }
    var changeShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(raisesCap) {
        if (!raisesCap) return@LaunchedEffect
        activity = false
        credits = false
        changeShown = false
        paygoShown = true
        onRaisesCap()
    }
    LaunchedEffect(activity) { actions.setActivityShown(activity) }
    LaunchedEffect(credits) { actions.setCreditsShown(credits) }
    if (activity) {
        BackHandler { activity = false }
        BalanceActivity(ui, actions, host) { activity = false }
        return
    }
    if (credits) {
        BackHandler { credits = false }
        BalanceCredits(ui, actions, host) { credits = false }
        return
    }
    if (changeShown && changeActions != null) {
        val back = {
            changeShown = false
            // what was sent goes on
            changeActions.closeChange()
        }
        BackHandler(onBack = back)
        PlanChangePage(change, changeActions, host, back)
        return
    }
    if (paygoShown && paygoActions != null) {
        val back = {
            paygoShown = false
            // what was sent goes on
            paygoActions.closePaygo()
        }
        BackHandler(onBack = back)
        PaygoPage(paygo, paygoActions, host, back)
        return
    }
    val locale = planLocale()
    val words = balanceWords(
        ui.read,
        host,
        empty = "",
        failed = stringResource(R.string.compute_balance_unread),
        stale = if (ui.updateMillis == 0L) null else stringResource(R.string.compute_balance_as_of, balanceTime(ui.updateMillis, locale)),
    )
    val titles = BalanceTitles(
        reserved = stringResource(R.string.compute_reserved),
        agents = stringResource(R.string.compute_by_agent),
        models = stringResource(R.string.compute_by_model),
        terms = stringResource(R.string.compute_search_title),
    )
    KitScreen(title = stringResource(R.string.account_compute_balance), onBack = onBack) {
        KitColumn {
            planEnd?.let { block("plan-end") { it() } }
            providerRows?.let { block("providers") { it() } }
            read(ui.read, words, actions::refresh, skeletonRows = 3) {
                warnings(ui, saysFiles = planEnd == null)
                group("balance") {
                    bar?.let { BalanceParts(it, openStorage) }
                    KitRow(
                        title = kitMoney(ui.balanceNanoUsd, KitMoney.Balance, locale),
                        titleStyle = KitType.heading,
                        supporting = listOfNotNull(
                            if (ui.creditExpireMillis == 0L) null else {
                                kitFacts(stringResource(R.string.expires), planDate(ui.creditExpireMillis, locale))
                            },
                            // a part of the balance above, never an amount beside it
                            if (ui.promoNanoUsd == 0L) null else {
                                stringResource(R.string.compute_promo_part, kitMoney(ui.promoNanoUsd, KitMoney.Balance, locale))
                            },
                        ).joinToString("\n").ifEmpty { null },
                    )
                    BalanceFigures(ui, locale)
                }
            }
            // where the sidecar can't run, nothing below could answer a press, or ever load
            if (ui.read.body == KitBody.Unavailable && host != SidecarHostState.Online) return@KitColumn
            // paying never waits for the balance's read, nor hides with it
            block("pay") {
                BalanceButtons(ui.payAct, openPlans) {
                    actions.clearNotices()
                    redeeming = true
                }
            }
            plan(
                ui, openPlans, manage, paygo.showsOff,
                openPaygo = if (paygoActions == null) null else ({ paygoShown = true }),
                openChange = if (changeActions == null || !change.shows) null else ({ changeShown = true }),
            )
            renewals?.let { block("renewals") { it() } }
            reserves(ui, actions, openPlans, titles)
            spend(ui, actions, titles)
            group("activity") {
                KitRow(stringResource(R.string.activity), end = KitEnd.Go(), onClick = { activity = true })
                if (hasCredits(ui.creditRead)) KitRow(stringResource(R.string.compute_credits), end = KitEnd.Go(), onClick = { credits = true })
            }
            ui.terms?.let { searchTerms(it, actions, titles) }
        }
    }
    if (redeeming) RedeemSheet(ui.redeem, actions) { redeeming = false }
}

/** The words of T7's readings: where the sidecar can't run, the app's line says why, and tries again where that can help. */
@Composable
internal fun balanceWords(read: KitShown, host: SidecarHostState, empty: String, failed: String, stale: String? = null): KitReadWords =
    pageWords(PageRead(read), host, empty = empty, failed = failed, unavailable = failed.takeIf { host == SidecarHostState.Online }).copy(stale = stale)

/** The names over the page's cards. */
private class BalanceTitles(val reserved: String, val agents: String, val models: String, val terms: String)

/** What waits on the person: credit that ran low, and with [saysFiles] hosted files that will go, which the card about a plan's end says else. */
private fun KitColumnScope.warnings(ui: BalanceUi, saysFiles: Boolean) {
    val state = balanceStateWords(ui.state)
    if (state != 0) {
        block("state") {
            KitAttention(
                title = stringResource(state),
                actions = emptyList(),
                body = if (ui.atRiskEnclaveCount == 0) null else {
                    pluralStringResource(R.plurals.compute_at_risk_enclaves, ui.atRiskEnclaveCount, ui.atRiskEnclaveCount)
                },
            )
        }
    }
    if (saysFiles && 0 < ui.storageDaysLeft) {
        block("storage-warning") {
            val days = ui.storageDaysLeft.toInt()
            KitAttention(
                title = pluralStringResource(R.plurals.compute_storage_delete_days, days, days),
                actions = emptyList(),
                body = balanceTime(ui.storageDeleteMillis, planLocale()),
            )
        }
    }
}

/** T35's lines for the files the network keeps: what is set aside for their last days, and what stops when it ran out. */
@Composable
internal fun StorageKept(viewModel: BalanceViewModel = hiltViewModel()) {
    val ui = viewModel.page.shown() ?: return
    val plans = LocalPlanSheets.current
    if (ui.storageKeptNanoUsd == 0L && !ui.storagePaused) return
    KitGroup { StorageRows(ui) { plans?.open(it, "storage") } }
}

@Composable
private fun StorageRows(ui: BalanceUi, openPlans: (String) -> Unit) {
    val locale = planLocale()
    if (0 < ui.storageKeptNanoUsd) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = KitSpace.edge, vertical = KitSpace.m)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
        ) {
            KitSplitRow(
                modifier = Modifier.fillMaxWidth(),
                start = { Text(stringResource(R.string.compute_storage_reserve), style = KitType.body, color = TextPrimary) },
                end = { Text(kitMoney(ui.storageKeptNanoUsd, KitMoney.Balance, locale), style = KitType.body, color = TextPrimary) },
            )
            KitNote(stringResource(R.string.compute_tier_retention))
        }
    }
    if (ui.storagePaused) {
        WordsRow(stringResource(R.string.compute_tier_paused), onClick = { openPlans(Sdk.SidecarComputeSheetNone) })
    }
}

/** The balance's parts as every compute balance bar draws them, and first the storage the plan includes, which is used before the money. */
@Composable
private fun BalanceParts(bar: ComputeBarUi, openStorage: (() -> Unit)?) {
    val context = LocalContext.current
    val spoken = computeBarSpoken(context, planLocale(), bar)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpace.edge, vertical = KitSpace.m)
            .clearAndSetSemantics { contentDescription = spoken },
    ) { ComputeBarParts(bar) }
    if (bar.sinceDay.isNotEmpty()) {
        val locale = planLocale()
        KitRow(
            stringResource(R.string.compute_used_since, balanceDay(bar.sinceDay, locale)),
            end = KitEnd.Value(kitMoney(bar.usedNanoUsd, KitMoney.Balance, locale)),
        )
    }
    if (!bar.storageShown) return
    val amount = computeStorageAmount(context, bar.storageUsedByteCount, bar.storageIncludedByteCount)
    KitRow(
        stringResource(R.string.compute_storage_included),
        supporting = stringResource(R.string.compute_storage_first),
        end = if (openStorage == null) KitEnd.Value(amount) else KitEnd.Go(amount),
        onClick = openStorage,
    )
}

@Composable
private fun BalanceFigures(ui: BalanceUi, locale: Locale) {
    KitFacts(
        listOfNotNull(
            KitFact(stringResource(R.string.available), kitMoney(ui.availableNanoUsd, KitMoney.Balance, locale)),
            if (ui.heldNanoUsd == 0L) null else {
                KitFact(stringResource(R.string.compute_held), kitMoney(ui.heldNanoUsd, KitMoney.Balance, locale))
            },
        ),
    )
}

@Composable
private fun BalanceButtons(payAct: String, openPlans: (String) -> Unit, redeem: () -> Unit) {
    val (words, sheet) = when (payAct) {
        Sdk.SidecarComputePayCredits -> R.string.compute_add_credit to Sdk.SidecarComputeSheetCredits
        Sdk.SidecarComputePayChange -> R.string.compute_tier_plans to Sdk.SidecarComputeSheetNone
        Sdk.SidecarComputePayRequest -> R.string.compute_tier_ask to Sdk.SidecarComputeSheetNone
        else -> R.string.compute_tier_plans to Sdk.SidecarComputeSheetPlans
    }
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.compute_redeem_code), onClick = redeem), KitWeight.Secondary, fill = true) },
        primary = { KitButton(KitAction(stringResource(words)) { openPlans(sheet) }, KitWeight.Primary, fill = true) },
    )
}

/** The plan, and pay as you go, which needs none. */
private fun KitColumnScope.plan(
    ui: BalanceUi,
    openPlans: (String) -> Unit,
    manage: (String) -> Unit,
    paygoShowsOff: Boolean,
    openPaygo: (() -> Unit)?,
    // null where no plan is paid for
    openChange: (() -> Unit)?,
) {
    val paygo = ui.paygo?.takeIf { paygoRowShows(it.state, paygoShowsOff) }
    if (ui.planName.isEmpty() && paygo == null) return
    group("plan") {
        if (ui.planName.isNotEmpty()) PlanRows(ui, openPlans, manage)
        if (openChange != null && ui.planName.isNotEmpty()) KitRow(stringResource(R.string.compute_change_title), end = KitEnd.Go(), onClick = openChange)
        paygo?.let { PaygoRow(it, openPaygo) }
    }
}

@Composable
private fun PlanRows(ui: BalanceUi, openPlans: (String) -> Unit, manage: (String) -> Unit) {
    val locale = planLocale()
    KitRow(
        title = ui.planName,
        supporting = kitFacts(
            if (ui.planCredits == 0L) null else stringResource(R.string.compute_tier_monthly, kitCount(ui.planCredits)),
            planEndWords(ui.planRenewMillis, ui.planEnding, locale),
        ),
        end = KitEnd.Go(),
        onClick = { openPlans(if (ui.planCredits == 0L) Sdk.SidecarComputeSheetPlans else Sdk.SidecarComputeSheetNone) },
    )
    val market = planMarketWords(ui.planMarket)
    if (market != 0) WordsRow(stringResource(market), onClick = manageOf(ui.planMarket, manage))
}

/** What is set aside, apart from what can be spent. */
private fun KitColumnScope.reserves(ui: BalanceUi, actions: BalanceActions, openPlans: (String) -> Unit, titles: BalanceTitles) {
    if (ui.reserves.isEmpty() && ui.storageKeptNanoUsd == 0L && !ui.storagePaused) return
    title(titles.reserved)
    group("reserves") {
        val locale = planLocale()
        ui.reserves.forEach { reserve ->
            KitRow(
                title = reserve.name.ifEmpty { stringResource(R.string.compute_service_enclaves) },
                supporting = when {
                    0 < reserve.needNanoUsd ->
                        stringResource(R.string.compute_reserve_needs, kitMoney(reserve.needNanoUsd, KitMoney.Exact, locale))
                    reserve.state == Sdk.SidecarComputeActionFailed -> stringResource(R.string.compute_reserve_failed)
                    else -> stringResource(
                        R.string.compute_tier_reserved,
                        planDate(reserve.endMillis, locale),
                        kitMoney(reserve.leftNanoUsd, KitMoney.Exact, locale),
                    )
                },
                end = KitEnd.Switch(reserve.renew) { actions.setReserve(reserve, it) },
            )
        }
        StorageRows(ui, openPlans)
    }
}

private fun KitColumnScope.spend(ui: BalanceUi, actions: BalanceActions, titles: BalanceTitles) {
    val spend = ui.spend
    if (spend.window.isNotEmpty()) block("window") {
        // the sdk asks for 30 days, and an older server can still answer with seven
        val recent = if (spend.dayCount == WEEK) R.string.compute_window_week else R.string.compute_window_month
        KitChoice(
            listOf(
                KitOption(Sdk.SidecarComputeWindowRecent, stringResource(recent)),
                KitOption(Sdk.SidecarComputeWindowAll, stringResource(R.string.compute_window_all)),
            ),
            spend.window,
            actions::setWindow,
        )
    }
    when (spend.read.body) {
        KitBody.Content -> group("spend") { SpendRows(spend) }
        KitBody.Skeleton -> block("spend-loading") { KitSkeleton(3) }
        else -> block("spend-unread") {
            KitMessage(
                stringResource(R.string.compute_spend_unread),
                action = KitAction(stringResource(R.string.retry), onClick = actions::refresh).takeIf { spend.read.retry },
                inCard = true,
            )
        }
    }
    if (spend.read.body != KitBody.Content) return
    if (spend.agents.isNotEmpty()) {
        title(titles.agents)
        rows(spend.agents, { "agent:" + it.key }) { SpendLine(it) }
        if (spend.agentsRecentOnly) {
            block("agents-note") {
                KitNote(stringResource(if (spend.dayCount == WEEK) R.string.compute_by_agent_week else R.string.compute_by_agent_month))
            }
        }
    }
    if (spend.models.isNotEmpty()) {
        title(titles.models)
        rows(spend.models, { "model:" + it.key }) { SpendLine(it) }
    }
}

@Composable
private fun SpendRows(spend: SpendUi) {
    val locale = planLocale()
    val recent = spend.window != Sdk.SidecarComputeWindowAll
    KitRow(
        title = stringResource(R.string.compute_spent, kitMoney(spend.nanoUsd, KitMoney.Balance, locale)),
        supporting = kitFacts(
            if (spend.refundedNanoUsd == 0L) null else {
                stringResource(R.string.compute_refunded, kitMoney(spend.refundedNanoUsd, KitMoney.Balance, locale))
            },
            when {
                recent && spend.days.isNotEmpty() ->
                    stringResource(R.string.compute_window_days, balanceDay(spend.days.first().day, locale), balanceDay(spend.days.last().day, locale))
                recent -> null
                spend.firstChargeDay.isEmpty() -> stringResource(R.string.compute_no_charges)
                else -> stringResource(R.string.compute_since, balanceDay(spend.firstChargeDay, locale))
            },
        ),
    )
    if (recent && spend.days.isNotEmpty()) SpendChart(spend.days, locale)
    if (recent && spend.savedNanoUsd != 0L) {
        KitFacts(listOf(KitFact(stringResource(R.string.compute_local_wait_saving), kitMoney(spend.savedNanoUsd, KitMoney.Balance, locale))))
    }
    spend.services.forEach { service ->
        KitRow(
            title = stringResource(balanceServiceWords(service.service)),
            supporting = kitFacts(
                when (service.service) {
                    Sdk.SidecarComputeServiceInference ->
                        pluralStringResource(R.plurals.compute_inference_models, service.modelCount, service.modelCount)
                    Sdk.SidecarComputeServiceSearch -> pluralStringResource(
                        R.plurals.compute_searches, service.searchCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), service.searchCount,
                    )
                    else -> null
                },
                if (service.refundedNanoUsd == 0L) null else {
                    stringResource(R.string.compute_refunded, kitMoney(service.refundedNanoUsd, KitMoney.Balance, locale))
                },
            ),
            end = KitEnd.Value(kitMoney(service.nanoUsd, KitMoney.Balance, locale)),
        )
    }
}

@Composable
private fun SpendLine(row: SpendRowUi) {
    val locale = planLocale()
    KitRow(
        title = row.name.ifEmpty { stringResource(R.string.unknown) },
        supporting = if (row.cachedBasisPoints < 0) null else {
            stringResource(
                R.string.compute_tier_cache,
                NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2 }
                    .format(BigDecimal.valueOf(row.cachedBasisPoints, 4)),
                NumberFormat.getIntegerInstance(locale).format(row.cacheWriteTokens),
            )
        },
        end = KitEnd.Value(kitMoney(row.nanoUsd, KitMoney.Balance, locale)),
    )
}

/** The recent days' bars, every service together. A screen reader reads each with its day and amount. */
@Composable
private fun SpendChart(days: List<SpendDayUi>, locale: Locale) {
    val largest = days.maxOf { it.nanoUsd }.coerceAtLeast(1)
    Row(
        Modifier.fillMaxWidth().height(96.dp).padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
        horizontalArrangement = Arrangement.spacedBy(if (days.size == WEEK) 6.dp else 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        days.forEach { day ->
            val spoken = stringResource(R.string.compute_chart_day, balanceDay(day.day, locale), kitMoney(day.nanoUsd, KitMoney.Balance, locale))
            Box(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = spoken }, contentAlignment = Alignment.BottomCenter) {
                val share = (day.nanoUsd.coerceAtLeast(0).toDouble() / largest).toFloat()
                Box(
                    Modifier.fillMaxWidth()
                        .fillMaxHeight(share.coerceIn(0.02f, 1f))
                        .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                        .background(if (0 < day.nanoUsd) BlueMedium else MainBorderBase),
                )
            }
        }
    }
}

/** The web search clause (COMPUTE §21.9), whole, and Accept while it isn't accepted. */
private fun KitColumnScope.searchTerms(terms: SearchTermsUi, actions: BalanceActions, titles: BalanceTitles) {
    title(titles.terms)
    block("terms") {
        val locale = planLocale()
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitNote(terms.text)
            KitNote(
                when {
                    !terms.current && terms.accepted -> stringResource(R.string.compute_search_changed)
                    !terms.current -> stringResource(R.string.compute_search_not_accepted)
                    terms.acceptedMillis == 0L -> ""
                    else -> stringResource(R.string.compute_search_accepted, planDate(terms.acceptedMillis, locale))
                },
            )
            if (terms.state == Sdk.SidecarComputeActionFailed) {
                Text(
                    stringResource(
                        if (terms.errorId == Sdk.SidecarComputeErrorTermsChanged) R.string.compute_search_terms_changed else R.string.compute_search_accept_failed,
                    ),
                    style = KitType.detail,
                    color = TextDanger,
                )
            }
            if (!terms.current) {
                KitButton(
                    KitAction(stringResource(R.string.compute_search_accept)) { actions.acceptTerms(terms.version) },
                    KitWeight.Secondary,
                    busy = terms.state == Sdk.SidecarComputeActionSending,
                )
            }
        }
    }
}

@Composable
private fun RedeemSheet(redeem: RedeemUi, actions: BalanceActions, onDismiss: () -> Unit) {
    var code by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val done = redeem.state == Sdk.SidecarComputeActionDone
    KitSheet(
        title = stringResource(R.string.compute_redeem_code),
        onDismiss = onDismiss,
        foot = {
            if (done) {
                KitButton(KitAction(stringResource(R.string.done), onClick = onDismiss), KitWeight.Primary, fill = true)
            } else {
                KitButton(
                    KitAction(stringResource(R.string.redeem), enabled = code.text.isNotBlank()) { actions.redeem(code.text) },
                    KitWeight.Primary,
                    fill = true,
                    busy = redeem.state == Sdk.SidecarComputeActionSending,
                )
            }
        },
    ) {
        val locale = planLocale()
        if (done) {
            Text(
                stringResource(
                    R.string.compute_redeemed,
                    kitMoney(redeem.nanoUsd, KitMoney.Balance, locale),
                    if (redeem.expireMillis == 0L) "—" else planDate(redeem.expireMillis, locale),
                ),
                style = KitType.body,
                color = TextPrimary,
            )
        } else {
            URTextInput(
                value = code,
                onValueChange = { code = it },
                onDone = { actions.redeem(code.text) },
                label = stringResource(R.string.compute_redeem_field),
                enabled = redeem.state != Sdk.SidecarComputeActionSending,
                isValid = redeem.state != Sdk.SidecarComputeActionFailed,
                supportingText = if (redeem.state == Sdk.SidecarComputeActionFailed) stringResource(redeemWords(redeem.errorId)) else null,
            )
        }
    }
}

/** Every charge, the newest first, by its day. */
@Composable
private fun BalanceActivity(ui: BalanceUi, actions: BalanceActions, host: SidecarHostState, onBack: () -> Unit) {
    val locale = planLocale()
    val failed = stringResource(R.string.compute_activity_unread)
    val words = balanceWords(ui.activityRead, host, empty = stringResource(R.string.compute_no_charges), failed = failed)
    KitScreen(title = stringResource(R.string.activity), onBack = onBack) {
        KitWindowList(
            ui.charges,
            failed = failed,
            onOlder = actions::loadOlder,
            onNewer = actions::loadNewer,
            onFollowing = actions::setAtNewest,
            groupTitle = { balanceDay(it, locale) },
            head = { read(ui.activityRead, words, actions::refresh, skeletonRows = 8) {} },
        ) { charge -> ChargeLine(charge, locale) }
    }
}

@Composable
private fun ChargeLine(charge: ChargeUi, locale: Locale) {
    val time = DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(charge.startMillis))
    KitRow(
        title = charge.modelName.ifEmpty { charge.enclaveName }.ifEmpty { stringResource(balanceServiceWords(charge.service)) },
        supporting = kitFacts(
            time,
            charge.agentName.ifEmpty { null },
            charge.memberName.ifEmpty { null },
            charge.providerName.ifEmpty { null },
            if (charge.overrunNanoUsd == 0L) null else {
                stringResource(R.string.compute_charge_overrun, kitMoney(charge.overrunNanoUsd, KitMoney.Exact, locale))
            },
            if (charge.askedModel.isEmpty()) null else stringResource(R.string.compute_charge_asked, charge.askedModel),
        ),
        end = KitEnd.Value(kitMoney(charge.nanoUsd, KitMoney.Price, locale)),
    )
}

/** Not for a role that may not see them, nor on a server that has none to say: known once they were asked for. */
internal fun hasCredits(read: KitShown): Boolean = read.body != KitBody.NotAllowed && read.body != KitBody.Unavailable

/** What was added to the balance, the newest first, by its day. */
@Composable
private fun BalanceCredits(ui: BalanceUi, actions: BalanceActions, host: SidecarHostState, onBack: () -> Unit) {
    val locale = planLocale()
    val failed = stringResource(R.string.compute_credits_unread)
    val words = pageWords(
        PageRead(ui.creditRead),
        host,
        empty = stringResource(R.string.compute_credits_none),
        failed = failed,
        notAllowed = stringResource(R.string.compute_credits_not_allowed),
        unavailable = failed.takeIf { host == SidecarHostState.Online },
    ).copy(stale = null)
    // the credit whose store is asked, a Sdk.SidecarComputeRefundBy* value, empty for no question
    var askedStore by rememberSaveable { mutableStateOf("") }
    KitScreen(title = stringResource(R.string.compute_credits), onBack = onBack) {
        KitWindowList(
            ui.credits,
            failed = failed,
            onOlder = actions::loadOlderCredits,
            onNewer = actions::loadNewerCredits,
            onFollowing = actions::setCreditsAtNewest,
            groupTitle = { balanceDay(it, locale) },
            head = { read(ui.creditRead, words, actions::refresh, skeletonRows = 8) {} },
        ) { credit ->
            CreditLine(
                credit,
                locale,
                onRefund = when (credit.refundBy) {
                    "" -> null
                    Sdk.SidecarComputeRefundByCard -> ({ actions.openRefund(credit.key) })
                    else -> ({ askedStore = credit.refundBy })
                },
            )
        }
    }
    if (ui.refund.open) RefundSheet(ui.refund, actions)
    if (askedStore.isNotEmpty()) StoreRefundSheet(askedStore) { askedStore = "" }
}

/** Whether to give a credit back to its card, and what came of it. Its yes names the amount that goes back. */
@Composable
private fun RefundSheet(refund: RefundUi, actions: BalanceActions) {
    val locale = planLocale()
    val amount = kitMoney(refund.nanoUsd, KitMoney.Balance, locale)
    val sends = refund.revision.isNotEmpty()
    KitSheet(
        title = stringResource(R.string.compute_refund_title),
        onDismiss = actions::closeRefund,
        foot = {
            if (sends) {
                KitButtonPair(
                    secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::closeRefund), KitWeight.Secondary, fill = true) },
                    primary = {
                        val label = if (refund.state == Sdk.SidecarComputeActionUnknown) stringResource(R.string.try_again) else stringResource(R.string.compute_refund_act, amount)
                        KitButton(
                            KitAction(label) { actions.sendRefund(refund.revision) },
                            KitWeight.Primary,
                            fill = true,
                            busy = refund.state == Sdk.SidecarComputeActionSending,
                        )
                    },
                )
            } else {
                KitButton(KitAction(stringResource(R.string.done), onClick = actions::closeRefund), KitWeight.Primary, fill = true)
            }
        },
    ) {
        when (refund.state) {
            Sdk.SidecarComputeActionDone -> SheetText(stringResource(R.string.compute_refund_done, amount))
            Sdk.SidecarComputeActionUnknown -> SheetText(stringResource(R.string.compute_refund_unknown))
            Sdk.SidecarComputeActionFailed -> SheetText(stringResource(refundWords(refund.errorId)), TextDanger)
        }
        if (sends) {
            SheetText(stringResource(R.string.compute_refund_card, amount))
            if (0 < refund.staysNanoUsd) SheetText(stringResource(R.string.compute_refund_stays, kitMoney(refund.staysNanoUsd, KitMoney.Balance, locale)))
            refund.afterNanoUsd?.let { SheetText(stringResource(R.string.compute_refund_after, kitMoney(it, KitMoney.Balance, locale))) }
        }
    }
}

/** Where the refund of a credit bought in a store is asked for: its own page, since the store decides and pays. */
@Composable
private fun StoreRefundSheet(store: String, onDismiss: () -> Unit) {
    val links = LocalUriHandler.current
    val google = store == Sdk.SidecarComputeRefundByGooglePlay
    val page = if (google) Sdk.SidecarComputeRefundGooglePlayUrl else Sdk.SidecarComputeRefundAppStoreUrl
    KitSheet(
        title = stringResource(R.string.compute_refund),
        onDismiss = onDismiss,
        foot = {
            KitButton(
                KitAction(stringResource(if (google) R.string.compute_refund_google_play_open else R.string.compute_refund_app_store_open)) {
                    runCatching { links.openUri(page) }
                },
                KitWeight.Primary,
                fill = true,
            )
        },
    ) {
        SheetText(stringResource(if (google) R.string.compute_refund_google_play else R.string.compute_refund_app_store))
    }
}

@Composable
internal fun SheetText(text: String, color: Color = TextPrimary) {
    Text(text, style = KitType.body, color = color)
}

@Composable
private fun CreditLine(credit: CreditUi, locale: Locale, onRefund: (() -> Unit)? = null) {
    if (credit.kind == Sdk.SidecarComputeCreditExtended) {
        // no money was added, so none is named
        KitRow(title = pluralStringResource(R.plurals.compute_credit_extended, credit.extendedDays, credit.extendedDays), titleLines = KIT_WHOLE)
        return
    }
    val kind = creditKindWords(credit.kind)
    if (kind == 0) return
    val amount = "+" + kitMoney(credit.nanoUsd, KitMoney.Balance, locale)
    val left = if (credit.leftNanoUsd == 0L) null else {
        stringResource(R.string.compute_credit_left, kitMoney(credit.leftNanoUsd, KitMoney.Balance, locale))
    }
    KitRow(
        title = stringResource(kind),
        supporting = kitFacts(
            when (credit.state) {
                Sdk.SidecarComputeCreditUsed -> stringResource(R.string.compute_credit_used)
                Sdk.SidecarComputeCreditExpired ->
                    stringResource(R.string.compute_credit_expired, kitMoney(credit.expiredNanoUsd, KitMoney.Balance, locale))
                Sdk.SidecarComputeCreditRefunded ->
                    stringResource(R.string.compute_credit_refunded, kitMoney(credit.refundedNanoUsd, KitMoney.Balance, locale))
                Sdk.SidecarComputeCreditReversed -> stringResource(R.string.compute_credit_reversed)
                else -> left
            },
            left.takeIf { credit.state == Sdk.SidecarComputeCreditRefunded },
            // all other credit expires with the balance, whose date the page has above
            if (left == null || credit.expireMillis == 0L) null else {
                kitFacts(stringResource(R.string.expires), planDate(credit.expireMillis, locale))
            },
            if (credit.refundBy != Sdk.SidecarComputeRefundByCard) null else {
                stringResource(R.string.compute_refund_until, planDate(credit.refundUntilMillis, locale))
            },
        ),
        end = if (onRefund == null) KitEnd.Value(amount) else KitEnd.Go(amount),
        onClick = onRefund,
    )
}

/** What was added, 0 for a kind that this build doesn't know: it is never said to be bought. */
internal fun creditKindWords(kind: String): Int = when (kind) {
    Sdk.SidecarComputeCreditBought -> R.string.compute_credit_bought
    Sdk.SidecarComputeCreditPlan -> R.string.compute_credit_plan
    Sdk.SidecarComputeCreditPromotion -> R.string.compute_credit_promotion
    Sdk.SidecarComputeCreditAdjustment -> R.string.compute_credit_adjustment
    Sdk.SidecarComputeCreditPaygo -> R.string.compute_tier_paygo
    else -> 0
}

/** The words for the account's state, 0 for one that needs none. */
internal fun balanceStateWords(state: String): Int = when (state) {
    "low" -> R.string.compute_state_low
    "grace" -> R.string.compute_state_grace
    "suspended" -> R.string.compute_state_suspended
    "closed" -> R.string.compute_state_closed
    else -> 0
}

internal fun balanceServiceWords(service: String): Int = when (service) {
    Sdk.SidecarComputeServiceInference -> R.string.compute_service_inference
    Sdk.SidecarComputeServiceEnclaves -> R.string.compute_service_enclaves
    Sdk.SidecarComputeServiceSearch -> R.string.compute_service_web_search
    Sdk.SidecarComputeServiceAdjustments -> R.string.compute_service_adjustments
    else -> R.string.compute_service_other
}

/** Why nothing was refunded. */
internal fun refundWords(errorId: String): Int = when (errorId) {
    Sdk.SidecarComputeErrorOfferChanged -> R.string.compute_refund_changed
    Sdk.SidecarComputeErrorNotRefundable -> R.string.compute_refund_none
    Sdk.SidecarComputeErrorMayNotRefund -> R.string.compute_refund_not_allowed
    else -> R.string.compute_refund_failed
}

/** Why a code wasn't redeemed. */
internal fun redeemWords(errorId: String): Int = when (errorId) {
    Sdk.SidecarComputeRedeemUnknown, Sdk.SidecarComputeRedeemEmpty -> R.string.compute_redeem_code_unknown
    Sdk.SidecarComputeRedeemEnded -> R.string.compute_redeem_code_ended
    Sdk.SidecarComputeRedeemUsed -> R.string.compute_redeem_code_redeemed
    Sdk.SidecarComputeRedeemRecently -> R.string.compute_redeem_redeemed_recently
    Sdk.SidecarComputeRedeemPaidNeeded -> R.string.compute_redeem_paid_lot_required
    Sdk.SidecarComputeErrorDailyLimit -> R.string.compute_redeem_daily_limit
    Sdk.SidecarComputeErrorBalanceCap -> R.string.compute_redeem_balance_cap
    Sdk.SidecarComputeErrorBusy -> R.string.compute_redeem_rate_limited
    else -> R.string.compute_redeem_failed
}

private fun balanceTime(millis: Long, locale: Locale): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(millis))

/** One of the controller's UTC days as the locale writes a date. */
internal fun balanceDay(day: String, locale: Locale): String = runCatching {
    LocalDate.parse(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).writtenIn(locale))
}.getOrDefault(day)

private const val WEEK = 7
