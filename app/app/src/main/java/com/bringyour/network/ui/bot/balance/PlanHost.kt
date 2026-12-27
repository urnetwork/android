package com.bringyour.network.ui.bot.balance

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.BuildConfig
import com.bringyour.network.R
import com.bringyour.network.ui.components.rememberAppSignOut
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.upgrade.buyDataLinkAllowed
import com.bringyour.sdk.Sdk

/** The plan sheets of the signed-in shell, null outside of it. */
internal val LocalPlanSheets = staticCompositionLocalOf<PlanSheets?> { null }

/** Switches to Burner's tab (true) or Bot's. */
private val LocalSwitchTab = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/** The shell's one plan sheet, over whichever screen asked for it. */
@Composable
internal fun PlanSheetHost(
    enabled: Boolean,
    balance: SubscriptionBalanceViewModel,
    switchTab: (Boolean) -> Unit,
    openCloud: (Boolean) -> Unit,
    openSupport: () -> Unit,
    signIn: @Composable (added: () -> Unit, left: () -> Unit) -> Unit,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    val plans = hiltViewModel<PlansViewModel>()
    val context = LocalContext.current
    val store = rememberPlanStore(plans::api)
    val cloud by rememberUpdatedState(openCloud)
    val support by rememberUpdatedState(openSupport)
    DisposableEffect(plans, store, balance) {
        plans.attach(
            store,
            object : PlanHandoffApp {
                override fun openPage(url: String): Boolean = openPlanPage(context, url)
                override fun addSignIn() = plans.signIn()
                override fun checkGuest() = balance.refreshSubscriptionBalance()
                override fun signInAgain() = plans.signInAgain()
            },
            openCloud = { cloud(it) },
            openSupport = { support() },
        )
        onDispose { plans.detach() }
    }

    val guest by balance.isGuestNetwork.collectAsState()
    val guestKnown by balance.guestStatusKnown.collectAsState()
    val proStore by balance.currentStore.collectAsState()
    val proWindows by balance.computeProWindows.collectAsState()
    LaunchedEffect(plans, guest, guestKnown) { plans.setGuest(guestKnown, guest) }
    LaunchedEffect(plans, proStore) { plans.setProStore(proStore) }
    LaunchedEffect(plans, proWindows) { plans.setProWindows(proWindows) }

    plans.page.shown()
    val ui = plans.ui
    // the rest of the app learns of the plan when it is on
    LaunchedEffect(ui.purchase.state) {
        if (ui.purchase.state == Sdk.SidecarComputePurchaseDone) balance.refreshSubscriptionBalance()
    }
    CompositionLocalProvider(LocalPlanSheets provides plans, LocalSwitchTab provides switchTab) { content() }
    // it has questions of its own, so it stays while the one below closes
    val signOut = rememberAppSignOut()
    if (plans.signingIn) {
        signIn({ plans.signInEnded(true) }, { plans.signInEnded(false) })
        return
    }
    PlanSheet(ui, plans, webLinks = buyDataLinkAllowed(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION), why = plans.enclaveWhy)
    plans.asksAccount?.let { ask ->
        AskAccount(
            ask,
            onSignOut = {
                plans.accountAnswered()
                signOut()
            },
            onDismiss = plans::accountAnswered,
        )
    }
}

/** Why the account's own sign-in is asked for, and that this phone signs out for it. */
@Composable
internal fun AskAccount(ask: AccountAsk, onSignOut: () -> Unit, onDismiss: () -> Unit) = KitConfirm(
    title = stringResource(R.string.sidecar_sign_in_again_title),
    body = stringResource(ask.words) + "\n\n" + stringResource(R.string.sidecar_sign_in_again_body),
    confirm = KitAction(stringResource(R.string.sign_out), danger = true, onClick = onSignOut),
    onDismiss = onDismiss,
)

/** A page of a plan, as its address is: it gets no code of a sign-in. */
internal fun openPlanPage(context: Context, url: String): Boolean = Uri.parse(url).scheme == "https" && openPayment(context, url)

/** A payment's page or a wallet: whether anything opened. The url is not logged. */
internal fun openPayment(context: Context, url: String): Boolean {
    val uri = Uri.parse(url)
    if (uri.scheme == "https" && runCatching { CustomTabsIntent.Builder().build().launchUrl(context, uri) }.isSuccess) return true
    return runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.isSuccess
}

/** T67's entry: a machine of the network's own for mail, or for its agents. */
@Composable
internal fun EnclaveOffer(indexer: Boolean) {
    val plans = LocalPlanSheets.current ?: return
    KitGroup {
        WordsRow(stringResource(enclaveOfferWords(plans.ui.currentPlan, indexer)), onClick = { plans.openEnclave(indexer) })
    }
}

/** T68, on the first screens of Burner and Bot until it is done or put away. [used] is whether this tab was. */
@Composable
internal fun FirstSuggestion(burner: Boolean, used: Boolean, start: () -> Unit) {
    val plans = LocalPlanSheets.current ?: return
    val switchTab = LocalSwitchTab.current
    val suggestion = plans.ui.suggestion
    val own = if (burner) Sdk.SidecarComputeSuggestionBurner else Sdk.SidecarComputeSuggestionBot
    LaunchedEffect(plans, suggestion, used) {
        if (used && suggestion == own) plans.advanceSuggestion(suggestion, true)
    }
    if (used && suggestion == own) return
    SuggestionCard(
        suggestion,
        activate = {
            when (suggestion) {
                Sdk.SidecarComputeSuggestionCompute -> plans.open(Sdk.SidecarComputeSheetPlans, "enclave")
                own -> start()
                else -> switchTab(suggestion == Sdk.SidecarComputeSuggestionBurner)
            }
        },
        dismiss = { plans.advanceSuggestion(suggestion, false) },
    )
}

@Composable
internal fun SuggestionCard(suggestion: String, activate: () -> Unit, dismiss: () -> Unit) {
    val words = when (suggestion) {
        Sdk.SidecarComputeSuggestionBurner -> R.string.compute_tier_burner
        Sdk.SidecarComputeSuggestionBot -> R.string.compute_tier_bot
        Sdk.SidecarComputeSuggestionCompute -> R.string.compute_tier_suggest
        else -> return
    }
    KitGroup {
        WordsRow(stringResource(words), onClick = activate, action = KitAction(stringResource(R.string.dismiss), onClick = dismiss))
    }
}

/** What members asked for, in Needs you. Opening one reads the plans again, and never approves a charge. */
@Composable
internal fun PlanRequests() {
    val plans = LocalPlanSheets.current ?: return
    LifecycleResumeEffect(plans) {
        plans.refresh()
        onPauseOrDispose {}
    }
    PlanRequestList(plans.ui, plans::openRequest)
}

@Composable
internal fun PlanRequestList(ui: PlansUi, open: (String) -> Unit) {
    if (ui.requests.isEmpty()) return
    KitSectionTitle(stringResource(R.string.compute_plans_title))
    KitGroup {
        ui.requests.forEach { request ->
            val plan = ui.plan(request.plan)?.name ?: stringResource(R.string.compute_add_credit)
            KitRow(
                title = if (request.memberName.isEmpty()) {
                    stringResource(R.string.compute_request_from_member, plan)
                } else {
                    stringResource(R.string.compute_request_from, request.memberName, plan)
                },
                supporting = stringResource(planForWords(request.action)),
                end = KitEnd.Go(),
                onClick = { open(request.key) },
            )
        }
    }
}
