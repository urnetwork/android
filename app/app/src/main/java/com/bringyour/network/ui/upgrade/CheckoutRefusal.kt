package com.bringyour.network.ui.upgrade

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.network.ui.shared.models.apiFailureCommonLineRes
import com.bringyour.sdk.Sdk
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Why the server did not prepare an inline Stripe purchase
 * (`POST /subscription/stripe/payment-sheet`, StripeSheetRequest).
 */
sealed interface StripeSheetFailure {
    /**
     * The server refused: its code (one of the server's PurchaseErrorCode*
     * values, empty from an older server) and its words.
     */
    data class Refused(val code: String, val words: String) : StripeSheetFailure

    /**
     * The free trial was started too often (Sdk.StripeRefusedStartLineTrial): when it can
     * be started again. Nothing was charged, and the account keeps its trial.
     */
    data class TrialLimit(val retryAtMillis: Long) : StripeSheetFailure

    /**
     * Too many card purchases were started, with a free trial or without one
     * (Sdk.StripeRefusedStartLineGeneral): when to try again. Nothing was charged.
     */
    data class PurchaseLimit(val retryAtMillis: Long) : StripeSheetFailure

    /**
     * No answer: the sdk's kind of the call's error (Sdk.ApiErrorKind*), never
     * its text, which is Go's or a raw response body.
     */
    data class NoAnswer(val errorKind: String) : StripeSheetFailure
}

/**
 * The line the plan purchase shows for a failed StripeSheetRequest, worded
 * the way ur.io's payment screens word the same refusals
 * (src/lib/paymentFailure.js):
 * - a code with a line of its own reads that translated line alone;
 * - `invalid_request` (a client defect) and `start_failed` (a start to try
 *   again) read the screen's own line, with nothing under it;
 * - any other code, or none from an older server, reads the screen's own line
 *   with the server's words under it;
 * - no answer reads the line every screen shares for its kind
 *   (apiFailureCommonLineRes): that the service is busy when the server could
 *   not take the request (retry_shortly), or to sign in again when the sheet
 *   was refused before it was sent (not_sent): the network credential it
 *   needs was dropped after the server rejected it at a renewal, and every
 *   retry is refused the same way until the person signs in again, as the
 *   Windows and Linux apps and ur.io say. Any other kind says that the
 *   checkout may not have started and that nothing was charged
 *   ([startUnknownLine]): nothing is charged until the person confirms, so a
 *   sheet whose outcome is unknown is safe to ask for again (android audit
 *   AND-11).
 *
 * Every line a failed payment ends with says whether money moved (owner
 * 2026-12-22): [notChargedLine] when certainly none did, [outcomeUnknownLine]
 * when the app cannot know, so the person looks at the plan before paying
 * again.
 * `guest_sign_in_required` never gets here: it opens the add-sign-in sheet
 * (GuestAccount.purchaseRefusal). The non-Play flavors word a refused crypto
 * invoice start, and a card purchase the server refused when it was reported
 * (StripePurchaseReport), the same way ([refusedMessage]).
 */
object CheckoutRefusal {

    // the server's PurchaseErrorCode* values the payment sheet refuses with,
    // beside guest_sign_in_required
    const val ALREADY_SUBSCRIBED = "already_subscribed"
    const val PLAN_UNAVAILABLE = "plan_unavailable"
    const val INVALID_REQUEST = "invalid_request"
    const val START_FAILED = "start_failed"

    // the refusals of a card purchase's report (StripePurchaseReport): a yearly
    // trial whose card failed its CVC check, or whose bank declined the card
    // check (a temporary authorization, released at once; owner 2026-11-30),
    // gets no Pro, and the card is detached, so it is never charged
    const val INCORRECT_CVC = "incorrect_cvc"
    // the sdk's constant, which the compiler inlines, so the unit tests run
    // without the native sdk
    const val CARD_DECLINED = Sdk.PurchaseErrorCodeCardDeclined

    // a yearly trial that didn't start (owner 2026-12-22): its card or its account
    // already had one, or the way to pay is no card. Nothing was charged
    const val TRIAL_USED = Sdk.PurchaseErrorCodeTrialUsed
    const val TRIAL_NEEDS_CARD = Sdk.PurchaseErrorCodeTrialNeedsCard

    /** The payment certainly failed and nothing was charged. */
    @StringRes
    val notChargedLine: Int = R.string.payment_failed_not_charged

    /** The payment was sent and no answer says how it ended: money may have moved. */
    @StringRes
    val outcomeUnknownLine: Int = R.string.payment_outcome_unknown

    /** A checkout, sheet or invoice start without an answer: nothing was charged. */
    @StringRes
    val startUnknownLine: Int = R.string.site_payment_error_outcome_unknown

    /**
     * The line for a Stripe sheet that ended with an error. A trial's sheet
     * only saves the card ([savesCardOnly]), and Stripe answers a declined or
     * refused payment with a 4xx [stripeStatus]: nothing was charged. Any other
     * error of a sheet that charges (no answer, a fault at Stripe, a purchase
     * the recreated screen lost) leaves the charge unknown.
     */
    @StringRes
    fun sheetFailedLine(savesCardOnly: Boolean, stripeStatus: Int?): Int =
        if (savesCardOnly || stripeStatus in 400..499) notChargedLine else outcomeUnknownLine

    /**
     * The translated line for a refusal code, or null when the screen's own
     * line words it. Codes compare exactly, like the guest code.
     */
    @StringRes
    fun lineFor(code: String): Int? = when (code) {
        ALREADY_SUBSCRIBED -> R.string.site_payment_error_already_subscribed
        PLAN_UNAVAILABLE -> R.string.site_payment_error_plan_unavailable
        INCORRECT_CVC -> R.string.checkout_error_incorrect_cvc
        CARD_DECLINED -> R.string.checkout_error_card_declined
        else -> null
    }

    /**
     * The error text for [failure]. [screenLine] is the screen's own line
     * ([notChargedLine] for a start), [locale] the reader's, and [text] reads a string
     * resource with its arguments.
     */
    fun message(failure: StripeSheetFailure, screenLine: String, locale: Locale, text: (Int, Array<out Any>) -> String): String =
        when (failure) {
            is StripeSheetFailure.Refused -> refusedMessage(failure.code, failure.words, screenLine) { id -> text(id, emptyArray()) }
            is StripeSheetFailure.TrialLimit ->
                text(R.string.trial_refused_try_after, arrayOf(retryTime(failure.retryAtMillis, locale)))
            is StripeSheetFailure.PurchaseLimit ->
                text(R.string.purchase_refused_try_after, arrayOf(retryTime(failure.retryAtMillis, locale)))
            // busy or sign in again by the sdk's kind, else that nothing was charged
            is StripeSheetFailure.NoAnswer -> text(startFailedLine(failure.errorKind), emptyArray())
        }

    /** When a refused start can be tried again, in the reader's own time and language. */
    fun retryTime(millis: Long, locale: Locale): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(millis))

    /**
     * The line for a start (a sheet's or a crypto invoice's) whose call failed,
     * by the sdk's kind (Sdk.ApiErrorKind*).
     */
    @StringRes
    fun startFailedLine(errorKind: String): Int =
        apiFailureCommonLineRes(ApiFailure(errorKind)) ?: startUnknownLine

    /** The error text for a refusal: the server's [code] (empty when it sent none) and its [words]. */
    fun refusedMessage(code: String, words: String, screenLine: String, text: (Int) -> String): String {
        val line = lineFor(code)
        return when {
            line != null -> text(line)
            code == INVALID_REQUEST || code == START_FAILED -> screenLine
            else -> withWords(screenLine, words)
        }
    }

    /**
     * The error text for a card purchase the server refused when it was reported.
     * The person has paid, so a refusal without a line of its own doesn't say
     * whether the money comes back. A trial that didn't start took none, and the
     * server's words say so: they stand alone where [StripePurchaseRefusal.trialKey]
     * has no line.
     */
    fun reportRefusedMessage(refusal: StripePurchaseRefusal, text: (Int) -> String): String {
        val trialLine = when (refusal.trialKey) {
            "checkout_error_trial_used_card" -> R.string.checkout_error_trial_used_card
            "checkout_error_trial_used_account" -> R.string.checkout_error_trial_used_account
            else -> null
        }
        return when {
            trialLine != null -> text(trialLine)
            refusal.code == TRIAL_USED || refusal.code == TRIAL_NEEDS_CARD ->
                refusal.words.ifEmpty { text(notChargedLine) }
            else -> refusedMessage(refusal.code, refusal.words, text(outcomeUnknownLine), text)
        }
    }

    private fun withWords(screenLine: String, words: String): String =
        listOf(screenLine, words).filter { it.isNotEmpty() }.joinToString("\n")
}
