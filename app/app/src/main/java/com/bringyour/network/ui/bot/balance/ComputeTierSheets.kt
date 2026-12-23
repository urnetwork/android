package com.bringyour.network.ui.bot.balance

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.BuildConfig
import com.bringyour.network.ProWindow
import com.bringyour.network.R
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.upgrade.buyDataLinkAllowed
import java.math.BigDecimal
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.Locale

/** Descendants can request a sheet only inside the enrolled shell. */
private val LocalCloudSetup = staticCompositionLocalOf<((Boolean) -> Unit)?> { null }
private val LocalStore = staticCompositionLocalOf<ComputePlanStore?> { null }
private val LocalProWindows = staticCompositionLocalOf<List<ProWindow>> { emptyList() }
internal val LocalComputePlans = staticCompositionLocalOf<ComputePlanViewModel?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComputePlanHost(
    enabled: Boolean,
    balance: SubscriptionBalanceViewModel,
    switchTab: (Boolean) -> Unit,
    openCloud: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val plans = if (enabled) hiltViewModel<ComputePlanViewModel>() else null
    if (plans == null) {
        content()
        return
    }
    val pro by balance.computeProWindows.collectAsState()
    val store = rememberComputePlanStore(balance)
    DisposableEffect(plans, store) {
        plans.store = store
        plans.showShell(true)
        onDispose {
            plans.showShell(false)
            plans.store = null
        }
    }
    CompositionLocalProvider(LocalComputePlans provides plans, LocalSuggestionTab provides switchTab) { content() }
    val ui = plans.ui
    val context = LocalContext.current
    val url = ui.receipt?.url
    LaunchedEffect(url) {
        if (url != null) {
            plans.checkoutOpened()
            openCheckout(context, url)
        }
    }
    if (ui.prompt != null) {
        ModalBottomSheet(onDismissRequest = plans::dismiss) {
            val setup: (Boolean) -> Unit = { indexer ->
                if (!ui.busy) {
                    plans.dismiss()
                    openCloud(indexer)
                }
            }
            CompositionLocalProvider(LocalStore provides store, LocalProWindows provides pro.orEmpty(), LocalCloudSetup provides setup) {
                ComputeTierSheet(ui, plans, BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION)
            }
        }
    }
}

/** T63 through T67, also rendered by the screenshot tests. */
@Composable
internal fun ComputeTierSheet(ui: ComputePlanUi, actions: ComputePlanActions, distribution: String?) {
    val prompt = ui.prompt ?: return
    val plans = ui.catalog
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (prompt.sheet == "storage" || (ui.action == "storage" && prompt.sheet in setOf("tiers", "upgrade", "credits", "request", "renewal"))) {
            ui.estimate?.let {
                ui.estimatedBytes?.let { bytes ->
                    val amount = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0])
                        .format(BigDecimal.valueOf(bytes, 9))
                    Text(stringResource(R.string.account_storage) + " · " + stringResource(R.string.compute_tier_gigabytes, amount))
                }
                Text(stringResource(R.string.compute_tier_storage, credits(it.reserve)))
                Text(stringResource(R.string.compute_tier_monthly, credits(it.month)))
                Text(stringResource(R.string.compute_tier_retention))
            }
        }
        when (prompt.sheet) {
            "tiers", "upgrade" -> if (plans != null) ComputeTiers(plans, prompt, actions, distribution, ui.busy)
            "credits" -> if (plans != null) ComputeCreditPurchase(plans, actions, distribution, ui.busy)
            "invoice" -> ui.receipt?.invoice?.let { ComputeInvoice(it) }
            "renewal" -> if (plans != null) ComputeCurrentPlan(plans)
            "request" -> if (plans != null && !plans.mayBuy) {
                Text(stringResource(R.string.compute_tier_ask), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.compute_may_not_buy))
                Text(listOf(actionTitle(ui.action), plans.plan(prompt.plan)?.name ?: stringResource(R.string.compute_add_credit)).joinToString(" · "))
                Button(onClick = actions::request, enabled = !ui.busy) { Text(stringResource(R.string.send)) }
            }
            "pending" -> Text(stringResource(R.string.purchase_pending_body))
            "sent" -> Text(stringResource(R.string.sent))
            "done" -> Text(stringResource(R.string.done))
            "enclave", "task" -> if (plans != null) {
                ComputeEnclaveChoice(ui, plans, indexer = prompt.sheet == "enclave", actions)
            }
            "review" -> ComputeReview(ui, actions)
        }
        if (prompt.raiseCap && plans?.mayBuy == true && buyDataLinkAllowed(distribution)) ComputeWebLink(raise = true)
        if (ui.busy) CircularProgressIndicator()
        if (ui.failed) Text(stringResource(R.string.plans_failed))
        val complete = prompt.sheet in setOf("sent", "done", "storage", "invoice", "pending")
        TextButton(onClick = actions::dismiss, enabled = !ui.busy) {
            Text(stringResource(if (complete) R.string.done else R.string.not_now))
        }
    }
}

@Composable
private fun actionTitle(name: String): String = stringResource(
    when (name) {
        "model" -> R.string.models_title
        "storage" -> R.string.account_storage
        "search" -> R.string.compute_service_web_search
        else -> R.string.compute_service_enclaves
    },
)

@Composable
private fun money(value: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance("USD")
        minimumFractionDigits = 2
        maximumFractionDigits = 9
    }.format(BigDecimal.valueOf(value, 9))
}

@Composable
private fun credits(value: Long) = computeAmountText(value, LocalConfiguration.current.locales[0])

@Composable
private fun date(value: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, LocalConfiguration.current.locales[0]).format(Date(value))

@Composable
private fun ComputeCurrentPlan(plans: ComputePlans) {
    val current = plans.plan(plans.current) ?: return
    Text(current.name, style = MaterialTheme.typography.titleLarge)
    if (current.credits > 0) Text(stringResource(R.string.compute_tier_monthly, current.credits.toString()))
    val period = plans.paid ?: return
    Text(stringResource(R.string.compute_tier_renews, date(period.endMs)))
    when (period.market) {
        "app_store" -> Text(stringResource(R.string.compute_monthly_app_store))
        "google_play", "play" -> Text(stringResource(R.string.compute_monthly_google_play))
    }
}

@Composable
private fun ComputeTiers(
    plans: ComputePlans,
    prompt: ComputePrompt,
    actions: ComputePlanActions,
    distribution: String?,
    busy: Boolean,
) {
    val upgrade = prompt.sheet == "upgrade"
    val store = LocalStore.current
    if (store?.beta == true) {
        Text(stringResource(R.string.compute_tier_why))
        return
    }
    var selected by remember(plans, prompt) { mutableStateOf(prompt.plan) }
    if (upgrade) ComputeCurrentPlan(plans) else Text(stringResource(R.string.compute_tier_why), style = MaterialTheme.typography.titleMedium)
    val rows = if (upgrade) listOfNotNull(plans.plan(prompt.plan)) else plans.plans
    for (row in rows) {
        val current = row.plan == plans.current
        val title = if (current) "✓  " + row.name else row.name
        val price = stringResource(R.string.compute_per_month, money(row.monthNanoUsd))
        if (row.tier.isBlank()) {
            Text("$title · $price", style = MaterialTheme.typography.bodyMedium)
        } else {
            val chosen = selected == row.tier
            Card(Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton) { selected = row.tier }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(chosen, onClick = null)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(price)
                        Text(stringResource(R.string.compute_tier_includes))
                        Text(stringResource(R.string.compute_tier_monthly, row.credits.toString()))
                    }
                }
            }
        }
    }
    if (!upgrade) ComputeComparison(plans)
    if (plans.paid == null && plans.networkPlan == "network_pro") {
        for (window in LocalProWindows.current.filter { it.renews }) {
            val message = when (window.store) {
                "apple" -> R.string.delete_account_subscription_app_store
                "google" -> if (store == null) R.string.delete_account_subscription_google_play else null
                "stripe" -> if (store != null) R.string.delete_account_subscription_stripe else null
                else -> null
            }
            if (message != null) Text(stringResource(message, date(window.endTimeMillis)))
        }
    }
    val play = store != null && plans.playOffer(selected, distribution, store.beta) != null
    if (play || plans.subscribe(distribution, selected)) {
        if (upgrade) {
            val difference = (plans.plan(selected)?.monthNanoUsd ?: 0) - (plans.plan(plans.current)?.monthNanoUsd ?: 0)
            Text(stringResource(R.string.compute_tier_prorated, money(difference)))
        }
        if (!play) Text(stringResource(R.string.compute_tier_charge_now))
        Button(onClick = { actions.subscribe(selected) }, enabled = !busy) {
            Text(stringResource(if (upgrade) R.string.upgrade_now else R.string.continue_txt))
        }
    } else if (plans.paid == null) {
        Text(stringResource(R.string.compute_sales_closed))
    }
    if (plans.amounts(distribution, "card").isNotEmpty()) {
        OutlinedButton(onClick = { actions.open("enclave", "credits") }, enabled = !busy) {
            Text(stringResource(R.string.compute_add_credit))
        }
    }
}

@Composable
private fun ComputeComparison(plans: ComputePlans) {
    var showing by remember { mutableStateOf(false) }
    TextButton(onClick = { showing = !showing }) { Text(stringResource(R.string.compute_tier_compare)) }
    if (!showing) return
    Text(stringResource(R.string.compute_tier_shared))
    Text(stringResource(R.string.compute_tier_community_pro))
    Text(stringResource(R.string.compute_tier_local))
    Text(plans.plans.filter { it.tier.isNotEmpty() }.joinToString(" · ") { it.name })
    Text(stringResource(R.string.compute_tier_includes))
    Text(stringResource(R.string.compute_tier_team))
    if (plans.prices.search > 0) Text(stringResource(R.string.compute_service_web_search) + " · " + money(plans.prices.search))
    if (plans.prices.storage > 0) {
        val rate = stringResource(R.string.compute_tier_per_gigabyte, money(plans.prices.storage))
        Text(stringResource(R.string.account_storage) + " · " + stringResource(R.string.compute_per_month, rate))
    }
    plans.prices.summary?.firstOrNull { it.shape == "cpu-1" }?.let {
        Text(it.shape + " · " + stringResource(R.string.compute_per_month, money(it.month)))
    }
}

@Composable
private fun ComputeCreditPurchase(plans: ComputePlans, actions: ComputePlanActions, distribution: String?, busy: Boolean) {
    var method by remember { mutableStateOf("card") }
    var index by remember(method) { mutableStateOf(0) }
    val amounts = plans.amounts(distribution, method)
    val amount = amounts.getOrNull(index) ?: return
    Text(stringResource(R.string.compute_add_credit), style = MaterialTheme.typography.titleLarge)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { index-- }, enabled = !busy && index > 0) { Text("−") }
        Text(money(computeCreditsNanoUsd(amount)) + " · " + stringResource(R.string.compute_tier_credits, amount.toString()), Modifier.padding(10.dp))
        OutlinedButton(onClick = { index++ }, enabled = !busy && index < amounts.lastIndex) { Text("+") }
    }
    Text(stringResource(R.string.compute_tier_expiry))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (asset in listOf("card") + ComputePlans.assets) {
            if (plans.amounts(distribution, asset).isEmpty()) continue
            val label = if (asset == "card") stringResource(R.string.pay_method_card) else asset.replace('_', ' ').uppercase(Locale.ROOT)
            OutlinedButton(onClick = { method = asset }, enabled = !busy) {
                Text(if (method == asset) "✓ $label" else label)
            }
        }
    }
    Button(onClick = { actions.buy(amount, method) }, enabled = !busy) { Text(stringResource(R.string.continue_txt)) }
}

@Composable
private fun ComputeInvoice(invoice: ComputeCoinInvoice) {
    Text(invoice.network, style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.compute_tier_credits, invoice.credits.toString()))
    Text(invoice.warning)
    SelectionContainer {
        Column {
            Text(invoice.amount + " " + invoice.asset.uppercase(Locale.ROOT))
            Text(invoice.address)
            if (invoice.memo.isNotEmpty()) Text(stringResource(R.string.crypto_invoice_memo) + " · " + invoice.memo)
        }
    }
    Text(stringResource(R.string.expires) + " · " + invoice.expiry)
}

@Composable
private fun ComputeWebLink(raise: Boolean) {
    val context = LocalContext.current
    TextButton(onClick = { openCheckout(context, "https://ur.io/app/account/compute") }) {
        Text(stringResource(if (raise) R.string.compute_tier_raise else R.string.compute_tier_paygo))
    }
}

/** Refresh on return from a browser as well as when the screen first appears. */
@Composable
internal fun ComputePlanSummary(storageOnly: Boolean = false) {
    val controller = LocalComputePlans.current ?: return
    LifecycleResumeEffect(controller, controller.session) {
        controller.refresh()
        onPauseOrDispose {}
    }
    ComputePlanSummaryBody(controller.ui, controller, BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION, storageOnly)
}

@Composable
internal fun ComputePlanSummaryBody(
    ui: ComputePlanUi,
    actions: ComputePlanActions,
    distribution: String?,
    storageOnly: Boolean = false,
) {
    if (ui.failed && ui.prompt == null) {
        TextButton(onClick = actions::refresh) { Text(stringResource(R.string.retry)) }
    }
    ui.reservations?.storage?.let {
        Text(stringResource(R.string.compute_tier_storage, credits(it.amount)))
        if (storageOnly) {
            val bytes = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(it.bytes)
            Text(stringResource(R.string.compute_tier_bytes, bytes))
            Text(stringResource(R.string.compute_tier_retention))
        }
        if (!it.funded) {
            Text(stringResource(R.string.compute_tier_paused))
            TextButton(onClick = { actions.open("storage") }, enabled = !ui.busy) { Text(stringResource(R.string.plan)) }
        }
    }
    if (storageOnly) return
    val plans = ui.catalog ?: return
    ComputeCurrentPlan(plans)
    ui.reservations?.expiry?.let { Text(stringResource(R.string.expires) + " · " + it.substringBefore("T")) }
    for (row in ui.reservations?.reserves.orEmpty().filter { it.open }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(row.enclave, style = MaterialTheme.typography.labelMedium)
                Text(stringResource(R.string.compute_tier_reserved, date(row.endMs), money(row.left)))
            }
            Switch(checked = row.renew, onCheckedChange = { actions.reserve(row.enclave, it) }, enabled = !ui.busy)
        }
    }
    for (row in plans.requests.orEmpty()) {
        Text(row.memberId + " · " + actionTitle(row.action) + " · " + (plans.plan(row.plan)?.name ?: stringResource(R.string.compute_add_credit)))
    }
    plans.paygo?.let {
        Text(stringResource(R.string.compute_tier_paygo) + " · " + it.state)
        if (it.state == "on") Text(money(it.block) + " · " + money(it.charged) + " / " + money(it.cap))
    }
    if (plans.mayBuy && buyDataLinkAllowed(distribution)) ComputeWebLink(raise = false)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { actions.open("enclave", if (plans.paid == null) "tiers" else "") },
            enabled = !ui.busy,
        ) {
            Text(stringResource(if (plans.paid == null) R.string.compute_tier_plans else R.string.change))
        }
        if (plans.amounts(distribution, "card").isNotEmpty()) {
            Button(onClick = { actions.open("enclave", "credits") }, enabled = !ui.busy) {
                Text(stringResource(R.string.compute_add_credit))
            }
        }
    }
}

/** Pending approvals also shows plan requests. Opening one reads the
 * network's current inbox again and never approves a charge. */
@Composable
internal fun ComputeRequestInbox() {
    val controller = LocalComputePlans.current ?: return
    LifecycleResumeEffect(controller, controller.session) {
        controller.readRequests()
        onPauseOrDispose {}
    }
    val ui = controller.ui
    if (ui.busy || ui.failed) return
    val plans = ui.catalog ?: return
    val rows = plans.requests.orEmpty().filter { plans.review(it, BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION) != null }
    if (rows.isEmpty()) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.bot_work_needs_you, rows.size), style = MaterialTheme.typography.titleMedium)
        for (row in rows) {
            OutlinedButton(onClick = { controller.reviewRequest(row) }, modifier = Modifier.fillMaxWidth()) {
                Text(row.memberId + " · " + actionTitle(row.action) + " · " +
                    (plans.plan(row.plan)?.name ?: stringResource(R.string.compute_add_credit)))
            }
        }
    }
}

/** Restarts retain saved terms. The SDK chooses a new indexer's room from the verified mailbox count. */
@Composable
private fun ComputeEnclaveChoice(ui: ComputePlanUi, plans: ComputePlans, indexer: Boolean, actions: ComputePlanActions) {
    val shapes = if (indexer) listOfNotNull(ui.indexerShape) else
        (plans.prices.enclaves.orEmpty().map { it.shape } + plans.prices.connected.map { it.shape })
            .distinct().filter { plans.prices.comparison(it, null).isNotEmpty() }
    val stopped = ui.cards.filter { it.restartable }
    var selected by remember(indexer, ui.cards) { mutableStateOf(if (indexer) stopped.firstOrNull() else null) }
    val card = selected
    var name by remember(indexer) { mutableStateOf(if (indexer) "mail-indexer" else "") }
    var shape by remember(shapes) { mutableStateOf(shapes.firstOrNull().orEmpty()) }
    Text(
        stringResource(if (indexer) R.string.cloud_kind_indexer_enclave else R.string.cloud_kind_agents_enclave),
        style = MaterialTheme.typography.titleLarge,
    )
    for (running in ui.cards.filter { it.running }) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(running.name + " · " + stringResource(R.string.programs_section_running))
                running.reservedMonth(ui.reservations)?.let {
                    Text(stringResource(R.string.compute_tier_reserved, date(it.endMs), money(it.left)))
                }
            }
        }
    }
    LocalCloudSetup.current?.let { setup ->
        OutlinedButton(onClick = { setup(indexer) }, enabled = !ui.busy) {
            Text(stringResource(R.string.cloud_setup_entry))
        }
    }
    if (indexer && shapes.isEmpty() && stopped.isEmpty()) {
        // A running indexer uses its existing terms. No new prices were requested.
        if (ui.cards.none { it.indexer && it.running }) {
            Text(stringResource(R.string.compute_cloud_price_unavailable))
        }
        return
    }
    if (stopped.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (shapes.isNotEmpty()) {
                OutlinedButton(onClick = { selected = null }, enabled = !ui.busy && card != null) { Text(stringResource(R.string.create)) }
            }
            for (item in stopped) {
                OutlinedButton(onClick = { selected = item }, enabled = !ui.busy && card != item) {
                    Text(stringResource(R.string.settings_calendar_start) + " · " + item.name)
                }
            }
        }
    }
    if (card == null) {
        OutlinedTextField(value = name, onValueChange = { name = it }, enabled = !ui.busy,
            label = { Text(stringResource(R.string.compute_service_enclaves)) }, singleLine = true)
        if (shapes.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (item in shapes) {
                    OutlinedButton(onClick = { shape = item }, enabled = !ui.busy && item != shape) { Text(item) }
                }
            }
        }
    } else Text(card.name)
    if (indexer && card == null && shape != "cpu-1") {
        val base = plans.prices.summary?.singleOrNull { it.shape == "cpu-1" }?.month
        val month = plans.prices.summary?.singleOrNull { it.shape == shape }?.month
        if (base != null && month != null && base > 0 && month > base) {
            Text(stringResource(R.string.compute_tier_more, money(month - base)))
        }
    }
    val choice = card?.name ?: name.trim()
    ComputeEnclaveQuote(
        plans, card?.shape ?: shape, indexer, card, !ui.busy && choice.isNotEmpty(),
    ) { seller, reserve -> actions.preview(choice, seller, reserve, card) }
}

/** Only an offer from the verified price list supplies a quote. */
@Composable
internal fun ComputeEnclaveQuote(
    plans: ComputePlans,
    shape: String,
    indexer: Boolean,
    card: ComputeEnclaveCard?,
    enabled: Boolean,
    onStart: (ComputeSeller, Boolean) -> Unit,
) {
    val rows = plans.prices.comparison(shape, card)
    val sellers = rows.filterIsInstance<ComputeEnclavePrice.Broker>().map { it.seller }
    val open = LocalCloudSetup.current
    var seller by remember(sellers, card) { mutableStateOf(initialEnclaveChoice(sellers, card)) }
    var reserve by remember(indexer, card) { mutableStateOf(indexer || card?.keeper != null) }
    Text(shape, style = MaterialTheme.typography.titleLarge)
    if (card == null && rows.none { it is ComputeEnclavePrice.Cloud }) {
        Text(stringResource(R.string.compute_cloud_price_unavailable))
    }
    for (item in rows) {
        if (item is ComputeEnclavePrice.Cloud) {
            val cloud = item.offer
            OutlinedButton(onClick = { open?.invoke(indexer) }, enabled = open != null) {
                Column {
                    val rate = stringResource(R.string.compute_tier_per_hour, money(cloud.hour))
                    Text(cloud.label + " · " + cloud.holder + " · " + rate)
                    Text(stringResource(R.string.compute_holder_claim, cloud.claim))
                    Text(if (cloud.cloud == "aws") stringResource(R.string.cloud_region_holder) else cloud.disclosure)
                    Text(stringResource(R.string.cloud_setup_entry))
                }
            }
            continue
        }
        val row = (item as ComputeEnclavePrice.Broker).seller
        Row(Modifier.fillMaxWidth().selectable(row == seller, role = Role.RadioButton) { seller = row }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(row == seller, onClick = null)
            Column(Modifier.padding(8.dp)) {
                Text(row.provider + " · " + stringResource(R.string.compute_tier_per_hour, money(row.hour)))
                row.machine?.let { ComputeHolder(it.provider, it.label, it.claim, indexer) }
                val minimum = rows.first().hour * 720L
                if (row.reserve > minimum) {
                    Text(stringResource(R.string.compute_tier_more, money(row.reserve - minimum)))
                }
            }
        }
    }
    val quote = seller
    if (quote == null) {
        if (rows.isEmpty()) Text(stringResource(R.string.compute_sales_closed))
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.compute_tier_reserve, money(quote.reserve)), Modifier.weight(1f))
        Switch(reserve, onCheckedChange = { reserve = it })
    }
    Text(stringResource(R.string.compute_tier_return))
    Button(onClick = { onStart(quote, reserve) }, enabled = enabled) { Text(stringResource(R.string.support_preview)) }
}

@Composable
private fun ComputeReview(ui: ComputePlanUi, actions: ComputePlanActions) {
    val preview = ui.review ?: return
    val terms = preview.terms
    Text(terms.name, style = MaterialTheme.typography.titleLarge)
    Text(stringResource(if (terms.role == "indexer") R.string.cloud_kind_indexer_enclave else R.string.cloud_kind_agents_enclave))
    Text(listOf(terms.shape, terms.provider, terms.egress).filter { it.isNotEmpty() }.joinToString(" · "))
    ComputeHolder(terms.provider, terms.label, terms.regionClaim, terms.role == "indexer")
    Text(stringResource(R.string.compute_tier_per_hour, money(terms.hour)))
    Text(stringResource(R.string.compute_tier_reserve, money(terms.amount)))
    val shown = ui.disclosure
    if (shown != null) {
        LaunchedEffect(shown) { if (!ui.disclosureOpened) actions.disclosure(shown, acknowledge = false) }
        Text(stringResource(R.string.support_notice_version, shown.id, shown.version.toString()), style = MaterialTheme.typography.titleMedium)
        if (shown.label.isNotBlank()) Text(shown.label)
        Text(shown.asksText)
        Text(shown.summary)
        if (shown.exposed.isNotEmpty()) Text(stringResource(R.string.bot_run_exposed), style = MaterialTheme.typography.titleMedium)
        shown.exposed.forEach { Text(it) }
        if (shown.privateLines.isNotEmpty()) Text(stringResource(R.string.bot_run_private), style = MaterialTheme.typography.titleMedium)
        shown.privateLines.forEach { Text(it) }
        Button(onClick = { actions.disclosure(shown, acknowledge = true) }, enabled = ui.disclosureOpened && !ui.busy) {
            Text(stringResource(R.string.bot_run_understand))
        }
    } else {
        Button(onClick = actions::launch, enabled = !ui.busy) {
            Text(stringResource(if (preview.start) R.string.settings_calendar_start else R.string.create))
        }
    }
}

/** Compute Mini includes the indexer's enclave: only a network known to be on it is told so. */
@StringRes
internal fun computeIndexerOfferId(plans: ComputePlans?): Int =
    if (plans?.current == "mini") R.string.compute_tier_indexer else R.string.cloud_kind_indexer_enclave

@Composable
internal fun ComputeEnclaveOffer(indexer: Boolean) {
    val plans = LocalComputePlans.current ?: return
    OutlinedButton(onClick = { plans.open("enclave", if (indexer) "enclave" else "task") }, enabled = !plans.ui.busy) {
        Text(stringResource(if (indexer) computeIndexerOfferId(plans.ui.catalog) else R.string.compute_service_enclaves))
    }
}

@Composable
internal fun ComputeModelCache(models: List<com.bringyour.network.ui.bot.models.ModelCacheShare>) {
    if (models.isEmpty()) return
    Text(stringResource(R.string.compute_window_month), style = MaterialTheme.typography.titleMedium)
    for (model in models) {
        Text(model.model)
        val figures = ComputeFigures(input = model.input, cached = model.cached, writes = model.writes)
        ComputeCacheLine(figures, LocalConfiguration.current.locales[0])
    }
}

@Composable
internal fun ComputeCacheLine(figures: ComputeFigures, locale: Locale) {
    val share = computeCacheShare(figures, locale) ?: return
    val writes = NumberFormat.getIntegerInstance(locale).format(figures.writes)
    Text(stringResource(R.string.compute_tier_cache, share, writes), style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun ComputeSwitchCost(cost: com.bringyour.network.ui.bot.BotModelSwitch) {
    Text(cost.from + " → " + cost.to, style = MaterialTheme.typography.titleMedium)
    val share = NumberFormat.getPercentInstance().format(BigDecimal.valueOf(cost.cached.toLong(), 2))
    Text(stringResource(R.string.compute_tier_switch, cost.tokens.toString(), money(cost.write), money(cost.read), share))
}

/** The on-device disclosure still requires its own exact version and acknowledgment. */
@Composable
private fun ComputeHolder(provider: String, label: String, region: String, indexer: Boolean) {
    if (provider == "cathedral") {
        Text(stringResource(R.string.compute_holder_cathedral))
    } else {
        Text(label + " · " + stringResource(R.string.models_holder))
        Text(stringResource(R.string.compute_holder_notice))
        if (indexer) Text(stringResource(R.string.compute_holder_indexer))
    }
    if (region.isNotEmpty()) Text(stringResource(R.string.compute_holder_claim, region))
}
