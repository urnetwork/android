package com.bringyour.network.ui.upgrade

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import com.bringyour.network.R
import com.bringyour.network.analytics.ClientEvents
import com.bringyour.network.ui.account.GuestAccount
import com.bringyour.network.ui.account.PurchaseRefusal
import com.bringyour.network.ui.components.FoldSafeDialog
import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.sdk.Sdk
import com.bringyour.network.ui.theme.PageBackground

/**
 * The F-Droid build cannot ship the Stripe SDK (it depends on Google Play
 * Services), so a card purchase hosts the ur.io pay page in an in-app web
 * view: the server prepares the intent (StripeSheetRequest), the page mounts
 * Stripe's Payment Element on it, and navigates to the `return` url when the
 * purchase is done, which the web view intercepts; the purchase is then reported
 * to the server (StripePurchaseReport). Never an external browser. The page's
 * url is the SDK's (Sdk.buildPaySheetUrl), built from the server's answer, so
 * the page says above the form what the card is charged and, for the trial,
 * on which date, in the app's language. A trial the
 * server refuses when it is reported (its card failed the CVC check) ends the
 * confirmation and shows the refusal with Try again (MainNavHost), which opens
 * Get Pro for a new pay page.
 */
@Composable
fun rememberPlanPurchaser(
    planViewModel: PlanViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    onPurchaseSuccess: () -> Unit,
): PlanPurchaser {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notCharged = stringResource(id = CheckoutRefusal.notChargedLine)
    val accountNotReady = stringResource(id = R.string.account_isn_t_ready_for_purchases)
    // saved, so a recreated activity (a fold the activity does not handle, or the
    // process coming back) reopens the checkout instead of dropping it mid-payment
    var payPage by rememberSaveable(stateSaver = PayPageSaver) { mutableStateOf<PayPage?>(null) }

    payPage?.let { page ->
        PayPageDialog(
            page = page,
            onDone = {
                payPage = null
                planViewModel.setInProgress(false)
                // the attempt the purchaser started; it outlives a recreated screen
                val attempt = ClientEvents.currentPurchase()
                onPurchaseSuccess()
                // the server credits it now, not when Stripe's webhook arrives, or
                // refuses a trial whose card failed its CVC check; after
                // onPurchaseSuccess, so the confirmation's baseline predates the credit.
                // The report's answer ends the attempt: refused, or else completed,
                // with the invoice the answer names (the server's ledgers key the
                // credit on it), else the subscription id
                subscriptionBalanceViewModel.reportCardPurchase(planViewModel.api, page.subscriptionId) { refusal, storeId ->
                    ClientEvents.endPurchase(attempt) {
                        if (refusal != null) it.fail(refusal.errorClass, storeId) else it.complete(storeId)
                    }
                }
            },
            onDismiss = {
                payPage = null
                subscriptionBalanceViewModel.cancelPurchaseConfirmation()
                planViewModel.setInProgress(false)
                ClientEvents.endPurchase(ClientEvents.currentPurchase()) { it.cancel() }
            },
        )
    }

    val purchaser = remember(planViewModel) {
        stripePlanPurchaser { plan, presentation, skipTrial ->
            scope.startPurchaseWhenReady(
                inProgress = planViewModel.inProgress,
                setInProgress = planViewModel.setInProgress,
                api = { planViewModel.api },
                notReady = { planViewModel.setChangePlanError(accountNotReady) },
            ) { api ->
                planViewModel.setInProgress(true)
                // the confirmation baseline loads while the pay page is up
                subscriptionBalanceViewModel.preparePurchaseConfirmation()
                val yearly = plan == PlanType.YEARLY
                val planName = if (yearly) Sdk.PlanYearly else Sdk.PlanMonthly
                // the attempt the pay page's hand-back or close, or the preparation's
                // failure, ends
                val attempt = ClientEvents.startPurchase(
                    Sdk.EventStoreStripe, ClientEvents.PRODUCT_STRIPE_PRO, planName, yearly && !skipTrial,
                    presentation.firstChargeAmount(plan),
                    presentation.currency,
                )
                StripeSheetRequest.request(api, plan, skipTrial, subscriptionBalanceViewModel.storefrontCountry) { result, failure, refusal ->
                    if (result == null) {
                        subscriptionBalanceViewModel.cancelPurchaseConfirmation()
                        planViewModel.setInProgress(false)
                        if (refusal == PurchaseRefusal.AddSignInMethod) {
                            // a guest network: the add-sign-in sheet instead of the error
                            ClientEvents.endPurchase(attempt) { it.fail(GuestAccount.PURCHASE_ERROR_GUEST_SIGN_IN_REQUIRED, "") }
                            subscriptionBalanceViewModel.guestSignInRequired()
                            return@request
                        }
                        ClientEvents.endPurchase(attempt) { it.fail("prepare", "") }
                        // a refusal the app has a line for reads that line, in the reader's language
                        planViewModel.setChangePlanError(
                            failure?.let {
                                CheckoutRefusal.message(it, notCharged, context.resources.configuration.locales[0]) { id, args -> context.getString(id, *args) }
                            } ?: notCharged
                        )
                        return@request
                    }
                    val secret = if (result.intentType == Sdk.StripeIntentTypeSetup) result.setupIntentClientSecret else result.paymentIntentClientSecret
                    // the pay page for that intent, with the first charge and (the
                    // trial) its date in the app's language; "" when there is
                    // nothing to confirm
                    val url = if (secret.isNullOrEmpty()) "" else Sdk.buildPaySheetUrl(
                        result,
                        planName,
                        context.resources.configuration.locales[0].toLanguageTag(),
                    )
                    if (url.isNullOrEmpty()) {
                        subscriptionBalanceViewModel.cancelPurchaseConfirmation()
                        planViewModel.setInProgress(false)
                        ClientEvents.endPurchase(attempt) { it.fail("no_intent", result.subscriptionId.orEmpty()) }
                        // nothing to pay was prepared
                        planViewModel.setChangePlanError(notCharged)
                        return@request
                    }
                    // what the server prepared is what the page charges: the trial and
                    // the first period's price (the offer applied) go on the attempt's end
                    attempt.setTerms(0 < result.trialDays, result.amountFirstPeriodUsd, result.currency.ifEmpty { "USD" })
                    payPage = PayPage(
                        url = url,
                        plan = planName,
                        trial = 0 < result.trialDays,
                        price = result.amountFirstPeriodUsd,
                        currency = result.currency.ifEmpty { "USD" },
                        subscriptionId = result.subscriptionId,
                    )
                }
            }
        }
    }
    // after a refused trial, today's charge gets a yes of its own
    return rememberPurchaserThatAsks(planViewModel, subscriptionBalanceViewModel, purchaser)
}

// the pay page's hand-back (Sdk.PaySheetReturnLink, which the page's url carries)
private const val PAY_RETURN_URL = "urnetwork://pay/done"

/** The open pay page, for its events and its report (StripePurchaseReport). */
private class PayPage(
    val url: String,
    val plan: String,
    val trial: Boolean,
    val price: Double,
    val currency: String,
    // the server's id for the subscription the page pays; "" from an older server
    val subscriptionId: String,
)

private val PayPageSaver = listSaver<PayPage?, Any>(
    save = { page -> page?.let { listOf(it.url, it.plan, it.trial, it.price, it.currency, it.subscriptionId) } ?: emptyList() },
    restore = { values ->
        if (values.size < 5) null
        else PayPage(
            url = values[0] as String,
            plan = values[1] as String,
            trial = values[2] as Boolean,
            price = values[3] as Double,
            currency = values[4] as String,
            // a page saved without the id reports nothing
            subscriptionId = values.getOrNull(5) as? String ?: "",
        )
    },
)

@Composable
private fun PayPageDialog(page: PayPage, onDone: () -> Unit, onDismiss: () -> Unit) {
    // a window the page opened (a bank's 3D Secure window, PayPageWebView), shown
    // over the page until it closes; the close and back close it first, so the
    // purchase underneath goes on
    var popup by remember { mutableStateOf<WebView?>(null) }
    val close = { if (popup != null) popup = null else onDismiss() }
    // beside a fold the page fills one side, and a fold or an unfold
    // while it is open never reloads it (FoldSafeDialog)
    FoldSafeDialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
        fullScreen = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PageBackground)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = close, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(id = R.string.close))
                }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        PayPageWebView.create(
                            context = context,
                            returnUrl = PAY_RETURN_URL,
                            onReturn = onDone,
                            onPopup = { window -> popup = window },
                            onPopupClosed = { window -> if (popup === window) popup = null },
                        ).apply {
                            loadUrl(page.url)
                        }
                    }
                )
                popup?.let { window ->
                    // a new window gets a view of its own
                    key(window) {
                        AndroidView(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(PageBackground),
                            factory = { window },
                            onRelease = { it.destroy() },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The pay page runs in this app's own web view, and the tunnel leaves this app out
 * (MainService), so a tunnel holding traffic does not stop a purchase.
 */
internal const val PLAN_CHECKOUT_RIDES_TUNNEL = false
