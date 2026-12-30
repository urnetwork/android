package com.bringyour.network.ui.upgrade

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import com.bringyour.network.ui.components.URTextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.bringyour.network.R
import com.bringyour.network.analytics.ClientEvents
import com.bringyour.network.ui.account.GuestAccount
import com.bringyour.network.ui.account.PurchaseRefusal
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.sdk.PurchaseAttempt
import com.bringyour.sdk.Sdk
import com.stripe.android.PaymentConfiguration
import com.stripe.android.core.exception.StripeException
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetResult
import java.text.DateFormat
import java.util.Date

/**
 * The inline Stripe PaymentSheet (the solana_dapp flavor, which ships Google
 * services): the server prepares the customer and the intent
 * (StripeSheetRequest), the sheet confirms it in the app -- a SetupIntent for
 * the yearly plan (card saved, 14-day trial, the welcome coupon when the offer
 * is active), a PaymentIntent for the monthly plan -- and on completion the
 * purchase is reported to the server (StripePurchaseReport) and the balance is
 * polled until Pro lands. A trial the server refuses when it is reported (its
 * card failed the CVC check) ends the confirmation and shows the refusal with
 * Try again (MainNavHost), which opens Get Pro for a new sheet.
 *
 * The sheet puts a PaymentIntent's amount on its button, but a SetupIntent
 * carries no amount and no date: the sheet only saves the card. So before the
 * trial's sheet opens, its terms are said in a dialog, from the SDK's
 * Sdk.paySheetDisclosureFor (the facts the ur.io pay page says above its form
 * on the other card flavors): the trial starts today, and on the first charge
 * date the card is charged the first year's price, cancel anytime before. The
 * sheet opens on Continue; Cancel ends the purchase as the sheet's own cancel
 * does. An older server's answer names no date, and the sheet opens as before.
 */
@Composable
fun rememberPlanPurchaser(
    planViewModel: PlanViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    onPurchaseSuccess: () -> Unit,
): PlanPurchaser {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val merchantName = stringResource(id = R.string.app_name)
    val notCharged = stringResource(id = CheckoutRefusal.notChargedLine)
    val accountNotReady = stringResource(id = R.string.account_isn_t_ready_for_purchases)
    val pending = remember { arrayOfNulls<PurchaseInFlight>(1) }
    // a prepared trial sheet waiting on the buyer's Continue; saved, so a
    // recreated activity asks again instead of leaving the purchase in progress
    var disclosedTrial by rememberSaveable(stateSaver = DisclosedTrialSaver) { mutableStateOf<DisclosedTrial?>(null) }

    val paymentSheet = remember {
        PaymentSheet.Builder { result ->
            val inFlight = pending[0]
            pending[0] = null
            planViewModel.setInProgress(false)
            // the attempt the purchase started (a recreated screen lost its
            // in-flight purchase, not the attempt)
            val attempt = inFlight?.attempt ?: ClientEvents.currentPurchase()
            val subscriptionId = inFlight?.subscriptionId.orEmpty()
            when (result) {
                is PaymentSheetResult.Completed -> {
                    onPurchaseSuccess()
                    // the server credits it now, not when Stripe's webhook arrives, or
                    // refuses a trial whose card failed its CVC check; after
                    // onPurchaseSuccess, so the confirmation's baseline predates the credit.
                    // The report's answer ends the attempt: refused, or else completed,
                    // with the invoice the answer names (the server's ledgers key the
                    // credit on it), else the subscription id
                    subscriptionBalanceViewModel.reportCardPurchase(planViewModel.api, inFlight?.subscriptionId) { refusal, storeId ->
                        ClientEvents.endPurchase(attempt) {
                            if (refusal != null) it.fail(refusal.errorClass, storeId) else it.complete(storeId)
                        }
                    }
                }
                is PaymentSheetResult.Canceled -> {
                    subscriptionBalanceViewModel.cancelPurchaseConfirmation()
                    ClientEvents.endPurchase(attempt) { it.cancel() }
                }
                is PaymentSheetResult.Failed -> {
                    subscriptionBalanceViewModel.cancelPurchaseConfirmation()
                    Log.e("PlanPurchaser", "payment sheet failed", result.error)
                    ClientEvents.endPurchase(attempt) { it.fail("sheet", subscriptionId) }
                    // whether money moved, then Stripe's own sentence
                    val line = CheckoutRefusal.sheetFailedLine(
                        savesCardOnly = inFlight?.savesCardOnly == true,
                        stripeStatus = (result.error as? StripeException)?.statusCode,
                    )
                    planViewModel.setChangePlanError(
                        listOfNotNull(context.getString(line), result.error.localizedMessage).joinToString("\n")
                    )
                }
            }
        }
    }.build()

    // opens the sheet the server prepared, for its SetupIntent or PaymentIntent
    val present: (PreparedSheet) -> Unit = { sheet ->
        PaymentConfiguration.init(context, sheet.publishableKey)
        val configuration = PaymentSheet.Configuration.Builder(merchantDisplayName = merchantName)
            .customer(PaymentSheet.CustomerConfiguration(id = sheet.customerId, ephemeralKeySecret = sheet.ephemeralKeySecret))
            .googlePay(
                PaymentSheet.GooglePayConfiguration(
                    environment = PaymentSheet.GooglePayConfiguration.Environment.Production,
                    countryCode = subscriptionBalanceViewModel.storefrontCountry ?: "US",
                    currencyCode = sheet.currency,
                )
            )
            .allowsDelayedPaymentMethods(false)
            .build()
        if (sheet.setupIntentClientSecret.isNotEmpty()) {
            paymentSheet.presentWithSetupIntent(sheet.setupIntentClientSecret, configuration)
        } else if (sheet.paymentIntentClientSecret.isNotEmpty()) {
            paymentSheet.presentWithPaymentIntent(sheet.paymentIntentClientSecret, configuration)
        } else {
            val inFlight = pending[0]
            pending[0] = null
            subscriptionBalanceViewModel.cancelPurchaseConfirmation()
            planViewModel.setInProgress(false)
            ClientEvents.endPurchase(inFlight?.attempt) { it.fail("no_intent", inFlight?.subscriptionId.orEmpty()) }
            // nothing to pay was prepared
            planViewModel.setChangePlanError(notCharged)
        }
    }

    disclosedTrial?.let { trial ->
        TrialTermsDialog(
            trial = trial,
            onContinue = {
                disclosedTrial = null
                present(trial.sheet)
            },
            onDismiss = {
                disclosedTrial = null
                // as the sheet's own cancel
                val inFlight = pending[0]
                pending[0] = null
                subscriptionBalanceViewModel.cancelPurchaseConfirmation()
                planViewModel.setInProgress(false)
                ClientEvents.endPurchase(inFlight?.attempt ?: ClientEvents.currentPurchase()) { it.cancel() }
            },
        )
    }

    val purchaser = remember(planViewModel, paymentSheet) {
        stripePlanPurchaser { plan, presentation, skipTrial ->
            scope.startPurchaseWhenReady(
                inProgress = planViewModel.inProgress,
                setInProgress = planViewModel.setInProgress,
                api = { planViewModel.api },
                notReady = { planViewModel.setChangePlanError(accountNotReady) },
            ) { api ->
                planViewModel.setInProgress(true)
                // the confirmation baseline loads while the sheet is up
                subscriptionBalanceViewModel.preparePurchaseConfirmation()
                val yearly = plan == PlanType.YEARLY
                val planName = if (yearly) Sdk.PlanYearly else Sdk.PlanMonthly
                // the attempt the sheet's result, or the preparation's failure, ends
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
                    // what the server prepared is what the sheet charges: the trial and
                    // the first period's price (the offer applied) go on the attempt's end
                    attempt.setTerms(0 < result.trialDays, result.amountFirstPeriodUsd, result.currency.ifEmpty { "USD" })
                    pending[0] = PurchaseInFlight(
                        subscriptionId = result.subscriptionId,
                        attempt = attempt,
                        savesCardOnly = result.intentType == Sdk.StripeIntentTypeSetup,
                    )
                    val sheet = PreparedSheet(
                        setupIntentClientSecret = if (result.intentType == Sdk.StripeIntentTypeSetup) result.setupIntentClientSecret else "",
                        paymentIntentClientSecret = result.paymentIntentClientSecret,
                        publishableKey = result.publishableKey,
                        customerId = result.customerId,
                        ephemeralKeySecret = result.ephemeralKeySecret,
                        currency = result.currency.ifEmpty { "USD" },
                    )
                    // the trial's first charge and its date, when the server named
                    // them (an older server does not: the sheet opens as before)
                    val disclosure = Sdk.paySheetDisclosureFor(result)
                    if (sheet.setupIntentClientSecret.isNotEmpty() && disclosure.kind == Sdk.PaySheetDisclosureTrial) {
                        disclosedTrial = DisclosedTrial(
                            sheet = sheet,
                            amountUsd = disclosure.amountUsd,
                            firstChargeTimeMillis = disclosure.firstChargeTimeUnixMillis,
                        )
                    } else {
                        present(sheet)
                    }
                }
            }
        }
    }
    // after a refused trial, today's charge gets a yes of its own
    return rememberPurchaserThatAsks(planViewModel, subscriptionBalanceViewModel, purchaser)
}

/**
 * The trial's terms before its sheet opens, in the offer page's timeline
 * lines (every locale has them): today the free trial starts; on the first
 * charge date, the first year's price, cancel anytime before. The amount and
 * the date are the server's (Sdk.paySheetDisclosureFor), never a guess here.
 */
@Composable
private fun TrialTermsDialog(trial: DisclosedTrial, onContinue: () -> Unit, onDismiss: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    // the disclosure's amounts are USD, as the pay page formats them
    val price = PlanPresentations.currencyFormat("USD", locale).format(trial.amountUsd)
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(trial.firstChargeTimeMillis))
    FoldSafeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(id = R.string.start_free_trial))
        },
        text = {
            Column {
                TrialTermsRow(
                    label = stringResource(id = R.string.offer_timeline_today),
                    detail = stringResource(id = R.string.offer_timeline_trial_starts),
                )
                Spacer(modifier = Modifier.height(KitSpace.s))
                TrialTermsRow(
                    label = date,
                    detail = stringResource(id = R.string.offer_timeline_first_charge, price),
                )
            }
        },
        confirmButton = {
            URTextButton(onClick = onContinue) {
                Text(stringResource(id = R.string.continue_txt))
            }
        },
        dismissButton = {
            URTextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.cancel))
            }
        },
    )
}

@Composable
private fun TrialTermsRow(label: String, detail: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(label, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.width(KitSpace.m))
        Text(detail)
    }
}

/** The sheet's purchase, for its report (StripePurchaseReport) and its attempt's end. */
private class PurchaseInFlight(
    // the server's id for the subscription the sheet pays; "" from an older server
    val subscriptionId: String,
    val attempt: PurchaseAttempt,
    // a trial's sheet: it saves the card and charges nothing
    val savesCardOnly: Boolean,
)

/** What the sheet needs to open, from the server's answer (StripeSheetRequest). */
private class PreparedSheet(
    // the yearly plan's trial; "" otherwise
    val setupIntentClientSecret: String,
    val paymentIntentClientSecret: String,
    val publishableKey: String,
    val customerId: String,
    val ephemeralKeySecret: String,
    val currency: String,
)

/** A prepared trial sheet and the terms said before it opens (Sdk.paySheetDisclosureFor). */
private class DisclosedTrial(
    val sheet: PreparedSheet,
    val amountUsd: Double,
    // the trial's end, when the card is first charged, in epoch milliseconds
    val firstChargeTimeMillis: Long,
)

private val DisclosedTrialSaver = listSaver<DisclosedTrial?, Any>(
    save = { trial ->
        trial?.let {
            listOf(
                it.sheet.setupIntentClientSecret,
                it.sheet.paymentIntentClientSecret,
                it.sheet.publishableKey,
                it.sheet.customerId,
                it.sheet.ephemeralKeySecret,
                it.sheet.currency,
                it.amountUsd,
                it.firstChargeTimeMillis,
            )
        } ?: emptyList()
    },
    restore = { values ->
        if (values.size < 8) null
        else DisclosedTrial(
            sheet = PreparedSheet(
                setupIntentClientSecret = values[0] as String,
                paymentIntentClientSecret = values[1] as String,
                publishableKey = values[2] as String,
                customerId = values[3] as String,
                ephemeralKeySecret = values[4] as String,
                currency = values[5] as String,
            ),
            amountUsd = values[6] as Double,
            firstChargeTimeMillis = values[7] as Long,
        )
    },
)

/**
 * The Stripe sheet runs in this app, and the tunnel leaves this app out (MainService),
 * so a tunnel holding traffic does not stop a card purchase.
 */
internal const val PLAN_CHECKOUT_RIDES_TUNNEL = false
