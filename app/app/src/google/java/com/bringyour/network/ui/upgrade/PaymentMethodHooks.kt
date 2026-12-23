package com.bringyour.network.ui.upgrade

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.bringyour.network.ui.settings.ManageSubscriptionButton
import com.bringyour.network.ui.settings.PortalPage
import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel

/*
 * The payment method hooks on the play flavor, which sells through Play
 * Billing only (mmm/ZCASH-CONTRACT.md §6.3, "Play is unchanged"): no method
 * row, no crypto invoice, no crypto copy, and no link to billing outside
 * Play Billing (PastDueRenewal, PaymentPastDueNotice). Shared code calls
 * these by name; the other flavors define them in src/cryptoPay/java.
 * Nothing here reaches the crypto payment code, which this flavor does not
 * compile.
 */

/**
 * This build sells no crypto, so the sdk's payment failed notice never
 * offers it (SubscriptionStateTracker's cryptoPaySupported).
 */
internal const val CRYPTO_PAY_SUPPORTED = false

/**
 * The coin-paid term of a plan response, for the Pro-ending alert
 * (DataPlanAlerts): this build reads none.
 */
internal fun cryptoTermWindowOf(result: com.bringyour.sdk.SubscriptionBalanceResult): com.bringyour.network.CryptoTermWindow? = null

/**
 * The event product of a Solana Pay year the balance poll sees completed
 * (SubscriptionBalanceViewModel): none, since this build records no Solana
 * purchase, so the view model sends no event.
 */
internal fun solanaPurchaseEventProduct(): String? = null

/** No crypto invoice to provide: the content as it is. */
@Composable
fun PaymentMethodsScope(content: @Composable () -> Unit) {
    content()
}

/** No crypto invoice to host. */
@Composable
fun CryptoInvoiceHost(
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    planViewModel: PlanViewModel,
    onPaid: () -> Unit,
) {
}

/** No trial of Stripe's, so no question after one: the refusal as it is. */
@Composable
fun TrialQuestionHost(
    refusal: StripePurchaseRefusal?,
    planViewModel: PlanViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    onSubscribed: () -> Unit,
    refused: @Composable (StripePurchaseRefusal) -> Unit,
) {
    refusal?.let { refused(it) }
}

/** No payment method row: the plan surfaces render as they always have. */
@Composable
fun rememberPlanMethodSlot(
    presentation: PlanPresentation,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    selectedPlan: PlanType,
    setSelectedPlan: (PlanType) -> Unit,
): PlanMethodSlot? = null

/** No crypto lines in the account plan area. */
@Composable
fun AccountPaymentNotices(
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    openUpgrade: () -> Unit,
) {
}

/**
 * The Settings plan row's subscription line: a gift's year of Pro (store family
 * SubscriptionStoreGift) does not renew and has nothing to manage, so it says
 * so; any other keeps this flavor's manage button, as before.
 */
@Composable
fun SubscriptionManageLine(currentStore: String?, openStripePortal: (onPage: (PortalPage) -> Unit) -> Unit) {
    if (isGiftStore(currentStore)) {
        GiftDoesNotRenewLine()
    } else {
        ManageSubscriptionButton(openStripePortal)
    }
}

/**
 * No "Update payment method": this flavor links to no billing outside Play
 * Billing (its Manage subscription opens nothing either), so the payment
 * failed notice (PaymentPastDueNotice) is the text alone.
 */
@Composable
fun rememberUpdatePaymentAction(subscriptionBalanceViewModel: SubscriptionBalanceViewModel): (() -> Unit)? = null

/** No "Retry payment": the failing invoice's page is billing outside Play Billing. */
@Composable
fun rememberRetryPaymentAction(): ((url: String) -> Unit)? = null

/** No "Pay with crypto": this flavor sells no crypto. */
@Composable
fun rememberPayWithCryptoAction(
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    openUpgrade: () -> Unit,
): (() -> Unit)? = null

/**
 * The Account button's "Change to yearly" (BuyProOffer.kt): the plans with the
 * yearly one chosen, whose purchase replaces the monthly plan
 * (MainActivity.upgradePlan). Google Play sells the change.
 */
@Composable
fun rememberChangeToYearlyAction(
    planViewModel: PlanViewModel,
    openUpgrade: () -> Unit,
    openChangeToYearly: () -> Unit,
): () -> Unit = {
    planViewModel.setSelectedPlan(PlanType.YEARLY)
    openUpgrade()
}

/** The change of a monthly card plan is billing outside Play Billing: never opened here. */
@Composable
fun ChangeToYearlyScreen(close: (changed: Boolean) -> Unit, openPlans: () -> Unit) {
    LaunchedEffect(Unit) { openPlans() }
}
