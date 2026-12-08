package com.bringyour.network.ui.bot.balance

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.OffBlack
import com.bringyour.network.ui.theme.OffWhite
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.SheetBlack
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import java.time.ZoneId
import java.util.Locale

/** What T7 lets the person do. */
internal interface ComputeActions {
    fun retry()
    fun setWindow(window: ComputeWindow)
    fun openAddCredit()
    fun setCheckoutThreshold(on: Boolean)
    fun checkout(pack: ComputePack)
    fun openRedeem()
    fun editCode(text: String)
    fun redeem()
    fun dismissSheet()
    fun dismissNotice()
    fun setThreshold(on: Boolean)
    fun stopMonthly()
    fun acceptTerms()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComputeBalanceScreen(
    onBack: () -> Unit,
    viewModel: ComputeViewModel = hiltViewModel(),
) {
    LifecycleResumeEffect(viewModel) {
        viewModel.setVisible(true)
        onPauseOrDispose { viewModel.setVisible(false) }
    }
    val context = LocalContext.current
    val model = viewModel.model
    // Checkout's url opens once, in a Custom Tab on every flavor
    val url = model.ui.openUrl
    LaunchedEffect(url) {
        if (url != null) {
            openCheckout(context, url)
            model.urlOpened()
        }
    }
    ComputeFrame(model.ui, computeActions(model), onBack)
}

/** T7 in its frame, the top bar with Back over the body, drawn from state alone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComputeFrame(ui: ComputeUi, actions: ComputeActions, onBack: () -> Unit) {
    Scaffold(
        containerColor = Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(id = R.string.account_compute_balance), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Black),
            )
        },
    ) { padding ->
        ComputeContent(ui, actions, Modifier.padding(padding))
    }
}

/** The screen's actions, the state machine's. */
internal fun computeActions(model: ComputeScreenModel): ComputeActions = object : ComputeActions {
    override fun retry() = model.retry()
    override fun setWindow(window: ComputeWindow) = model.setWindow(window)
    override fun openAddCredit() = model.openAddCredit()
    override fun setCheckoutThreshold(on: Boolean) = model.setCheckoutThreshold(on)
    override fun checkout(pack: ComputePack) = model.checkout(pack)
    override fun openRedeem() = model.openRedeem()
    override fun editCode(text: String) = model.editCode(text)
    override fun redeem() = model.redeem()
    override fun dismissSheet() = model.dismissSheet()
    override fun dismissNotice() = model.dismissNotice()
    override fun setThreshold(on: Boolean) = model.setThreshold(on)
    override fun stopMonthly() = model.stopMonthly()
    override fun acceptTerms() = model.acceptTerms()
}

// Stripe Checkout in a Custom Tab, else the person's browser; the url is not logged
private fun openCheckout(context: Context, url: String) {
    val uri = Uri.parse(url)
    runCatching { CustomTabsIntent.Builder().build().launchUrl(context, uri) }
        .onFailure { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) } }
}

/** T7's body over ui, drawn from state alone. */
@Composable
internal fun ComputeContent(ui: ComputeUi, actions: ComputeActions, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    Column(
        modifier = modifier
            .tabletReadableColumn()
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val host = ui.host
        if (host != null) {
            val words = sidecarStateWords(host)
            Text(stringResource(id = words.lineId))
            if (words.message.isNotBlank()) Text(words.message)
            if (!sidecarSurfaceShows(host)) return@Column
        }
        ComputeBalanceCard(computeCardState(ui.account), onRetry = actions::retry, held = ui.account.heldAndPromo())
        val account = (ui.account as? ComputePart.Ready)?.value
        if (account != null) {
            ComputeAccountLines(account, ui, actions, locale)
        }
        ui.notice?.let { ComputeNoticeLine(it, actions, locale) }
        ComputeSpendCard(ui, actions, locale)
        val terms = (ui.terms as? ComputePart.Ready)?.value
        if (terms != null) ComputeSearchTerms(terms, ui.accepting, actions, locale)
    }
    ui.sheet?.let { ComputeSheetView(it, actions, locale) }
}

/** The balance card's state from the account's part. */
internal fun computeCardState(account: ComputePart<ComputeAccount>): ComputeBalanceState = when (account) {
    ComputePart.Loading -> ComputeBalanceState.Loading
    is ComputePart.Failed -> ComputeBalanceState.Failed
    is ComputePart.Ready -> ComputeBalanceState.Ready(
        ComputeBalanceAmounts(balanceNanoUsd = account.value.balanceNanoUsd, availableNanoUsd = account.value.availableNanoUsd),
    )
}

private fun ComputePart<ComputeAccount>.heldAndPromo(): Pair<Long, Long>? =
    (this as? ComputePart.Ready)?.value?.let { it.heldNanoUsd to it.promoNanoUsd }

@Composable
private fun ComputeBalanceCard(state: ComputeBalanceState, onRetry: () -> Unit, held: Pair<Long, Long>? = null) {
    val loading = state == ComputeBalanceState.Loading
    val failed = state == ComputeBalanceState.Failed
    val label = stringResource(id = R.string.account_compute_balance)
    val loadingSemantics = if (loading) {
        Modifier.clearAndSetSemantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            liveRegion = LiveRegionMode.Polite
        }
    } else Modifier
    Surface(
        modifier = Modifier.fillMaxWidth().then(loadingSemantics),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            // Both layouts are measured at the current width and font scale, including Retry.
            val hidden = Modifier.alpha(0f).clearAndSetSemantics {}
            ComputeBalanceUnavailable(
                onRetry = onRetry.takeIf { failed },
                modifier = if (failed) Modifier else hidden,
            )
            ComputeBalanceFigures(
                amounts = (state as? ComputeBalanceState.Ready)?.amounts,
                loading = loading,
                held = held,
                modifier = if (failed) hidden else Modifier,
            )
        }
    }
}

@Composable
private fun ComputeBalanceUnavailable(onRetry: (() -> Unit)?, modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(id = R.string.sidecar_state_unavailable),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
        URButton(onClick = { onRetry?.invoke() }, enabled = onRetry != null) { style ->
            Text(stringResource(id = R.string.try_again), style = style)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComputeBalanceFigures(
    amounts: ComputeBalanceAmounts?,
    loading: Boolean,
    held: Pair<Long, Long>?,
    modifier: Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val sizingSamples = remember(locale) {
        listOf(Long.MIN_VALUE, Long.MAX_VALUE, -1L, 1L).map { computeBalanceMoney(it, locale) }
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(id = R.string.balance), style = MaterialTheme.typography.titleSmall)
            ComputeBalanceValue(
                amounts?.balanceNanoUsd?.let { computeBalanceMoney(it, locale) },
                MaterialTheme.typography.headlineMedium,
                sizingSamples,
                loading,
            )
        }
        ComputeFigureRow(stringResource(id = R.string.available), amounts?.availableNanoUsd, sizingSamples, loading)
        val (heldNanoUsd, promoNanoUsd) = held ?: (0L to 0L)
        // what holds keep apart, and the promotional credit, which pays no search (§9.11, §9.13)
        if (heldNanoUsd != 0L) ComputeFigureRow(stringResource(id = R.string.compute_held), heldNanoUsd, sizingSamples, false)
        if (promoNanoUsd != 0L) ComputeFigureRow(stringResource(id = R.string.compute_promo), promoNanoUsd, sizingSamples, false)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComputeFigureRow(label: String, nanoUsd: Long?, sizingSamples: List<String>, loading: Boolean) {
    val locale = LocalConfiguration.current.locales[0]
    FlowRow(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, modifier = Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
        ComputeBalanceValue(
            nanoUsd?.let { computeBalanceMoney(it, locale) },
            MaterialTheme.typography.bodyMedium,
            sizingSamples,
            loading,
        )
    }
}

@Composable
private fun ComputeBalanceValue(value: String?, style: TextStyle, sizingSamples: List<String>, loading: Boolean) {
    Box {
        Box(Modifier.alpha(0f).clearAndSetSemantics {}) {
            sizingSamples.forEach { Text(it, style = style) }
        }
        if (loading) {
            Box(
                Modifier.matchParentSize()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MainBorderBase)
                    .skeletonShimmer(),
            )
        } else if (value != null) {
            Text(value, style = style)
        }
    }
}

/** The account's state, auto-renew, and Add credit and Redeem code for one who may buy. */
@Composable
private fun ComputeAccountLines(account: ComputeAccount, ui: ComputeUi, actions: ComputeActions, locale: Locale) {
    computeStateLine(account.state)?.let { line ->
        Text(
            stringResource(id = line),
            style = MaterialTheme.typography.bodyMedium,
            color = if (account.state == ComputeAccountState.LOW) Amber else Red,
        )
    }
    val buys = account.mayBuy && account.salesOpen
    ComputeAutoRenew(account, buys, ui.changingAutoRenew, actions, locale)
    if (buys) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            URButton(onClick = actions::openAddCredit, modifier = Modifier.weight(1f)) { style ->
                Text(stringResource(id = R.string.compute_add_credit), style = style, maxLines = 1)
            }
            OutlinedButton(onClick = actions::openRedeem, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(stringResource(id = R.string.compute_redeem_code), maxLines = 1)
            }
        }
    } else {
        Text(
            stringResource(id = if (!account.mayBuy) R.string.compute_may_not_buy else R.string.compute_sales_closed),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
}

/** The words for an account's state, null for active. */
internal fun computeStateLine(state: ComputeAccountState): Int? = when (state) {
    ComputeAccountState.LOW -> R.string.compute_state_low
    ComputeAccountState.GRACE -> R.string.compute_state_grace
    ComputeAccountState.SUSPENDED -> R.string.compute_state_suspended
    ComputeAccountState.CLOSED -> R.string.compute_state_closed
    ComputeAccountState.ACTIVE, ComputeAccountState.UNKNOWN -> null
}

@Composable
private fun ComputeAutoRenew(account: ComputeAccount, buys: Boolean, changing: Boolean, actions: ComputeActions, locale: Locale) {
    val threshold = account.threshold
    val monthly = account.monthly?.takeIf { it.on }
    Surface(shape = RoundedCornerShape(12.dp), color = OffBlack, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(id = R.string.compute_auto_renew),
                    style = MaterialTheme.typography.titleSmall,
                    color = OffWhite,
                    modifier = Modifier.weight(1f),
                )
                if (buys) {
                    URSwitch(checked = threshold?.on == true, enabled = !changing) { actions.setThreshold(threshold?.on != true) }
                } else {
                    Text(
                        stringResource(id = if (threshold?.on == true) R.string.on else R.string.off),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                }
            }
            if (threshold?.on == true) {
                Text(
                    stringResource(
                        id = R.string.compute_auto_renew_threshold,
                        computeBalanceMoney(computeCreditsNanoUsd(threshold.packCredits), locale),
                        computeBalanceMoney(threshold.belowNanoUsd, locale),
                        computeBalanceMoney(threshold.monthLimitNanoUsd, locale),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
            computeOffReasonLine(threshold?.takeIf { !it.on }?.offReason.orEmpty())?.let {
                Text(stringResource(id = it), style = MaterialTheme.typography.bodySmall, color = Amber)
            }
            if (monthly != null) {
                Text(
                    stringResource(id = R.string.compute_monthly_plan, computeBalanceMoney(computeCreditsNanoUsd(monthly.credits), locale)),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                if (buys) {
                    TextButton(onClick = actions::stopMonthly, enabled = !changing) {
                        Text(stringResource(id = R.string.compute_auto_renew_stop_monthly))
                    }
                }
            }
        }
    }
}

/** Why the threshold mode turned itself off, null for no reason the person acts on. */
internal fun computeOffReasonLine(reason: String): Int? = when (reason) {
    "authentication_required" -> R.string.compute_auto_renew_off_authentication
    "failed" -> R.string.compute_auto_renew_off_failed
    "payer_left" -> R.string.compute_auto_renew_off_payer_left
    else -> null
}

@Composable
private fun ComputeNoticeLine(notice: ComputeNotice, actions: ComputeActions, locale: Locale) {
    val text = when (notice) {
        is ComputeNotice.Redeemed -> stringResource(
            id = R.string.compute_redeemed,
            computeBalanceMoney(notice.redemption.creditNanoUsd, locale),
            computeDate(notice.redemption.expireTime, locale, ZoneId.systemDefault()) ?: "—",
        )
        is ComputeNotice.Refused -> stringResource(
            id = when (notice.act) {
                ComputeAct.ACCEPT ->
                    if (notice.code == ComputeJson.REFUSAL_TERMS_CHANGED) R.string.compute_search_terms_changed else R.string.compute_search_accept_failed
                ComputeAct.AUTO_RENEW, ComputeAct.MONTHLY -> R.string.compute_auto_renew_failed
            },
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = if (notice is ComputeNotice.Redeemed) OffWhite else Amber,
        )
        TextButton(onClick = actions::dismissNotice) { Text(stringResource(id = R.string.close)) }
    }
}

/** Where the credit went (§9.13): the window's total, its days, each service, each agent and each model. */
@Composable
private fun ComputeSpendCard(ui: ComputeUi, actions: ComputeActions, locale: Locale) {
    Surface(shape = RoundedCornerShape(12.dp), color = OffBlack, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val windows = listOf(ComputeWindow.WEEK to R.string.compute_window_week, ComputeWindow.ALL to R.string.compute_window_all)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                windows.forEachIndexed { index, (window, label) ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = windows.size),
                        onClick = { actions.setWindow(window) },
                        selected = ui.window == window,
                        label = { Text(stringResource(id = label), maxLines = 1) },
                    )
                }
            }
            when (val part = ui.spendByModel) {
                ComputePart.Loading -> Box(
                    Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(8.dp)).background(MainBorderBase).skeletonShimmer(),
                )
                is ComputePart.Failed -> ComputeBalanceUnavailable(onRetry = actions::retry, modifier = Modifier)
                is ComputePart.Ready -> ComputeSpendBody(part.value, ui, locale)
            }
        }
    }
}

@Composable
private fun ComputeSpendBody(spend: ComputeSpend, ui: ComputeUi, locale: Locale) {
    val window = ui.window
    val total = computeSpendTotal(spend, window)
    Text(
        stringResource(id = R.string.compute_spent, computeBalanceMoney(total.amountNanoUsd, locale)),
        style = MaterialTheme.typography.titleMedium,
        color = OffWhite,
    )
    if (total.refundedNanoUsd != 0L) {
        Text(
            stringResource(id = R.string.compute_refunded, computeBalanceMoney(total.refundedNanoUsd, locale)),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
    if (window == ComputeWindow.WEEK) {
        computeWindowDays(spend, locale)?.let { (first, last) ->
            Text(stringResource(id = R.string.compute_window_days, first, last), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        computeWindowLocalBounds(spend, locale, ZoneId.systemDefault())?.let { (start, end) ->
            Text(stringResource(id = R.string.compute_window_local, start, end), style = MaterialTheme.typography.labelSmall, color = TextFaint)
        }
        ComputeDailyChart(spend, locale)
    } else {
        Text(
            computeFirstChargeDay(spend, locale)?.let { stringResource(id = R.string.compute_since, it) }
                ?: stringResource(id = R.string.compute_no_charges),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
    if (spend.heldNanoUsd != 0L) {
        Text(
            stringResource(id = R.string.compute_held) + " " + computeBalanceMoney(spend.heldNanoUsd, locale),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
    ComputeHeading(R.string.compute_by_service)
    computeServices(spend, window).forEach { summary -> ComputeServiceRow(summary, locale) }
    Text(stringResource(id = R.string.compute_no_charge), style = MaterialTheme.typography.bodySmall, color = TextMuted)
    ComputeHeading(R.string.compute_by_agent)
    when (val agents = ui.spendByAgent) {
        ComputePart.Loading -> Box(Modifier.fillMaxWidth().height(24.dp).clip(RoundedCornerShape(6.dp)).background(MainBorderBase).skeletonShimmer())
        is ComputePart.Failed -> Text(stringResource(id = R.string.sidecar_state_unavailable), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        is ComputePart.Ready -> {
            // an agent's figures hold its 7 days alone (§9.13)
            if (window == ComputeWindow.ALL) {
                Text(stringResource(id = R.string.compute_by_agent_week), style = MaterialTheme.typography.labelSmall, color = TextFaint)
            }
            ComputeBreakdownRows(computeBreakdown(agents.value.lines, ComputeWindow.WEEK), locale)
        }
    }
    ComputeHeading(R.string.compute_by_model)
    ComputeBreakdownRows(computeBreakdown(spend.lines.filter { it.service == ComputeService.INFERENCE }, window), locale)
}

@Composable
private fun ComputeHeading(id: Int) {
    Text(
        stringResource(id = id),
        modifier = Modifier.padding(top = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = OffWhite,
    )
}

@Composable
private fun ComputeServiceRow(summary: ComputeServiceSummary, locale: Locale) {
    val name = stringResource(
        id = when (summary.service) {
            ComputeService.ENCLAVES -> R.string.compute_service_enclaves
            ComputeService.INFERENCE -> R.string.compute_service_inference
            ComputeService.WEB_SEARCH -> R.string.compute_service_web_search
            ComputeService.ADJUSTMENTS -> R.string.compute_service_adjustments
            ComputeService.OTHER -> R.string.compute_service_other
        },
    )
    val detail = when (summary.service) {
        ComputeService.INFERENCE -> pluralStringResource(R.plurals.compute_inference_models, summary.modelCount, summary.modelCount)
        ComputeService.WEB_SEARCH -> pluralStringResource(
            R.plurals.compute_searches,
            summary.figures.searches.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            summary.figures.searches,
        )
        else -> null
    }
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, color = OffWhite)
            detail?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = TextMuted) }
            if (summary.figures.refundedNanoUsd != 0L) {
                Text(
                    stringResource(id = R.string.compute_refunded, computeBalanceMoney(summary.figures.refundedNanoUsd, locale)),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
        }
        Text(computeBalanceMoney(summary.figures.amountNanoUsd, locale), style = MaterialTheme.typography.bodyMedium, color = OffWhite)
    }
}

@Composable
private fun ComputeBreakdownRows(rows: List<ComputeBreakdownRow>, locale: Locale) {
    if (rows.isEmpty()) {
        Text(stringResource(id = R.string.compute_breakdown_empty), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        return
    }
    val unknown = stringResource(id = R.string.unknown)
    rows.forEach { row ->
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.name.text.takeIf { row.name.known } ?: unknown,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (row.name.known) OffWhite else TextMuted,
                maxLines = 2,
            )
            Text(computeBalanceMoney(row.figures.amountNanoUsd, locale), style = MaterialTheme.typography.bodySmall, color = OffWhite)
        }
    }
}

/** The 7 days' bars, every service together, each read aloud with its day and amount. */
@Composable
private fun ComputeDailyChart(spend: ComputeSpend, locale: Locale) {
    val amounts = computeDailyAmounts(spend)
    if (amounts.isEmpty()) return
    val largest = amounts.maxOf { it.coerceAtLeast(0) }.coerceAtLeast(1)
    Row(
        modifier = Modifier.fillMaxWidth().height(96.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        amounts.forEachIndexed { index, amount ->
            val day = computeDayText(spend.days.getOrNull(index).orEmpty(), locale)
            val described = stringResource(id = R.string.compute_chart_day, day, computeBalanceMoney(amount, locale))
            Box(
                modifier = Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = described },
                contentAlignment = Alignment.BottomCenter,
            ) {
                val share = (amount.coerceAtLeast(0).toDouble() / largest).toFloat()
                Box(
                    Modifier.fillMaxWidth()
                        .fillMaxHeight(share.coerceIn(0.02f, 1f))
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(if (amount > 0) BlueMedium else MainBorderBase),
                )
            }
        }
    }
}

/** The web search clause (§21.9): its whole text, and Accept for an Owner or Admin while it is not accepted. */
@Composable
private fun ComputeSearchTerms(terms: ComputeTerms, accepting: Boolean, actions: ComputeActions, locale: Locale) {
    val version = terms.clauseVersion
    if (!terms.mayAccept || version == null) return
    Surface(shape = RoundedCornerShape(12.dp), color = OffBlack, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(id = R.string.compute_search_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
                color = OffWhite,
            )
            Text(terms.clauseText, style = MaterialTheme.typography.bodySmall, color = OffWhite)
            val accepted = terms.accepted.firstOrNull()
            when {
                terms.searchCurrent && accepted != null -> Text(
                    stringResource(
                        id = R.string.compute_search_accepted,
                        computeDate(accepted.acceptTime, locale, ZoneId.systemDefault()) ?: "—",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                terms.searchCurrent -> Unit
                terms.searchAccepted -> Text(stringResource(id = R.string.compute_search_changed), style = MaterialTheme.typography.bodySmall, color = Amber)
                else -> Text(stringResource(id = R.string.compute_search_not_accepted), style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            if (!terms.searchCurrent) {
                URButton(onClick = actions::acceptTerms, enabled = !accepting, isProcessing = accepting) { style ->
                    Text(stringResource(id = R.string.compute_search_accept), style = style)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComputeSheetView(sheet: ComputeSheet, actions: ComputeActions, locale: Locale) {
    FoldSafeModalBottomSheet(onDismissRequest = actions::dismissSheet, containerColor = SheetBlack) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (sheet) {
                is ComputeSheet.AddCredit -> ComputeAddCreditSheet(sheet, actions, locale)
                is ComputeSheet.Redeem -> ComputeRedeemSheet(sheet, actions)
            }
        }
    }
}

@Composable
private fun ComputeAddCreditSheet(sheet: ComputeSheet.AddCredit, actions: ComputeActions, locale: Locale) {
    Text(stringResource(id = R.string.compute_add_credit), style = MaterialTheme.typography.titleMedium, color = OffWhite)
    if (sheet.cardRequired) {
        Text(stringResource(id = R.string.compute_checkout_card_required), style = MaterialTheme.typography.bodySmall, color = Amber)
    }
    when (val packs = sheet.packs) {
        ComputePart.Loading -> Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(8.dp)).background(MainBorderBase).skeletonShimmer())
        is ComputePart.Failed -> Text(
            stringResource(
                id = when (packs.code) {
                    ComputeJson.REFUSAL_MAY_NOT_BUY -> R.string.compute_may_not_buy
                    ComputeJson.REFUSAL_SALES_CLOSED -> R.string.compute_sales_closed
                    else -> R.string.sidecar_state_unavailable
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        is ComputePart.Ready -> {
            val once = packs.value.filter { !it.monthly }
            val monthly = packs.value.filter { it.monthly }
            if (once.isEmpty() && monthly.isEmpty()) {
                Text(stringResource(id = R.string.compute_packs_none), style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            if (once.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(id = R.string.compute_checkout_threshold),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OffWhite,
                    )
                    URSwitch(checked = sheet.threshold, enabled = !sheet.opening) { actions.setCheckoutThreshold(!sheet.threshold) }
                }
                ComputePackRow(once, sheet.opening, actions) { computeBalanceMoney(computeCreditsNanoUsd(it.credits), locale) }
            }
            if (monthly.isNotEmpty()) {
                Text(stringResource(id = R.string.compute_packs_monthly), style = MaterialTheme.typography.titleSmall, color = OffWhite)
                ComputePackRow(monthly, sheet.opening, actions) {
                    stringResource(id = R.string.compute_per_month, computeBalanceMoney(computeCreditsNanoUsd(it.credits), locale))
                }
            }
            Text(stringResource(id = R.string.compute_checkout_opens), style = MaterialTheme.typography.labelSmall, color = TextFaint)
        }
    }
    sheet.error?.let { code ->
        Text(
            stringResource(
                id = when (code) {
                    ComputeJson.REFUSAL_MAY_NOT_BUY -> R.string.compute_may_not_buy
                    ComputeJson.REFUSAL_SALES_CLOSED -> R.string.compute_sales_closed
                    else -> R.string.compute_checkout_failed
                },
            ),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall,
            color = Red,
        )
    }
    TextButton(onClick = actions::dismissSheet, enabled = !sheet.opening) { Text(stringResource(id = R.string.cancel)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComputePackRow(packs: List<ComputePack>, opening: Boolean, actions: ComputeActions, label: @Composable (ComputePack) -> String) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        packs.forEach { pack ->
            OutlinedButton(onClick = { actions.checkout(pack) }, enabled = !opening, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(label(pack), maxLines = 1)
            }
        }
    }
}

@Composable
private fun ComputeRedeemSheet(sheet: ComputeSheet.Redeem, actions: ComputeActions) {
    Text(stringResource(id = R.string.compute_redeem_code), style = MaterialTheme.typography.titleMedium, color = OffWhite)
    URTextInput(
        value = TextFieldValue(sheet.code, selection = androidx.compose.ui.text.TextRange(sheet.code.length)),
        onValueChange = { actions.editCode(it.text) },
        onDone = actions::redeem,
        label = stringResource(id = R.string.compute_redeem_field),
        enabled = !sheet.redeeming,
    )
    sheet.error?.let { code ->
        Text(
            stringResource(id = computeRedeemRefusal(code)),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall,
            color = Red,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        URButton(
            onClick = actions::redeem,
            enabled = !sheet.redeeming && sheet.code.isNotBlank(),
            isProcessing = sheet.redeeming,
        ) { style -> Text(stringResource(id = R.string.redeem), style = style) }
        Spacer(Modifier.width(4.dp))
        TextButton(onClick = actions::dismissSheet, enabled = !sheet.redeeming) { Text(stringResource(id = R.string.cancel)) }
    }
}

/** The words for a redemption's refusal (§9.11), "" for a failure. */
internal fun computeRedeemRefusal(code: String): Int = when (code) {
    "code_unknown" -> R.string.compute_redeem_code_unknown
    "code_ended" -> R.string.compute_redeem_code_ended
    "code_redeemed" -> R.string.compute_redeem_code_redeemed
    "redeemed_recently" -> R.string.compute_redeem_redeemed_recently
    "paid_lot_required" -> R.string.compute_redeem_paid_lot_required
    "daily_limit" -> R.string.compute_redeem_daily_limit
    "balance_cap" -> R.string.compute_redeem_balance_cap
    "rate_limited" -> R.string.compute_redeem_rate_limited
    else -> R.string.compute_redeem_failed
}
