package com.bringyour.network.ui.upgrade

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.io.File
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The plan purchase in the F-Droid and dapp builds (StripeSheetRequest, then
 * the ur.io pay page or Stripe's PaymentSheet) showed every refusal of
 * `POST /subscription/stripe/payment-sheet` as "Your payment could not be
 * completed." with the server's English message under it. The server now
 * sends a stable code with each refusal (its PurchaseErrorCode* values), and
 * the purchase words the codes the way ur.io does. That line didn't say whether
 * money was taken either; every failed payment says so now.
 */
class CheckoutRefusalTest {

    private val screenLine = "Your payment didn't go through, and nothing was charged. Try again, or pay another way."

    // a string resource read as its id, so each check sees which line was picked
    private val text: (Int) -> String = { id -> "string resource $id" }

    private fun shown(failure: StripeSheetFailure): String =
        CheckoutRefusal.message(failure, screenLine, Locale.US) { id, args ->
            args.joinToString(separator = "") { arg -> " with $arg" }.let { values -> text(id) + values }
        }

    /**
     * A free trial that was started too often says when it can start again, in the
     * reader's own time.
     */
    @Test
    fun aTrialStartedTooOftenSaysWhenItCanStartAgain() {
        val zone = TimeZone.getDefault()
        try {
            // 2026-12-30T14:11:00Z
            val retryAt = StripeSheetFailure.TrialLimit(1798639860000)
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
            val evening = shown(retryAt).replace('\u202f', ' ')
            assertEquals("string resource ${R.string.trial_refused_try_after} with Dec 30, 2026, 10:11 PM", evening.replace(" at ", ", "))
            // a limit on every card purchase has a line of its own
            val anyCard = shown(StripeSheetFailure.PurchaseLimit(1798639860000)).replace('\u202f', ' ')
            assertEquals("string resource ${R.string.purchase_refused_try_after} with Dec 30, 2026, 10:11 PM", anyCard.replace(" at ", ", "))
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    // the server's exact refusals (controller.StripePaymentSheet)
    private val alreadySubscribed = StripeSheetFailure.Refused(
        "already_subscribed",
        "You already have an active Pro subscription, so no new payment was made. Manage your subscription from your account.",
    )
    private val planUnavailable = StripeSheetFailure.Refused("plan_unavailable", "That plan is not available.")

    @Test
    fun aCodeWithALineReadsThatLineAlone() {
        assertEquals("string resource ${R.string.site_payment_error_already_subscribed}", shown(alreadySubscribed))
        assertEquals("string resource ${R.string.site_payment_error_plan_unavailable}", shown(planUnavailable))
    }

    @Test
    fun aClientDefectOrAStartToTryAgainReadsTheScreenLine() {
        assertEquals(screenLine, shown(StripeSheetFailure.Refused("invalid_request", "Unknown plan.")))
        assertEquals(
            screenLine,
            shown(StripeSheetFailure.Refused("start_failed", "Could not start the payment. Please try again.")),
        )
    }

    @Test
    fun anUnknownCodeKeepsTheServerWordsUnderTheScreenLine() {
        assertEquals(
            "$screenLine\nA refusal this app has no line for.",
            shown(StripeSheetFailure.Refused("refusal_from_a_newer_server", "A refusal this app has no line for.")),
        )
        // an older server sends no code
        assertEquals(
            "$screenLine\nThat plan is not available.",
            shown(StripeSheetFailure.Refused("", "That plan is not available.")),
        )
        // codes compare exactly, like guest_sign_in_required
        assertEquals(
            "$screenLine\nThat plan is not available.",
            shown(StripeSheetFailure.Refused("PLAN_UNAVAILABLE", "That plan is not available.")),
        )
        // a refusal with no words reads the screen line alone
        assertEquals(screenLine, shown(StripeSheetFailure.Refused("refusal_from_a_newer_server", "")))
    }

    // the crypto invoice start (src/cryptoPay) words its refusals with the same rule
    @Test
    fun aRefusalWithoutASheetReadsTheSameLines() {
        fun refused(code: String, words: String) = CheckoutRefusal.refusedMessage(code, words, screenLine, text)

        assertEquals("string resource ${R.string.site_payment_error_plan_unavailable}", refused("plan_unavailable", "That plan is not available."))
        assertEquals(screenLine, refused("start_failed", "Could not start the payment. Please try again."))
        assertEquals(screenLine, refused("invalid_request", "Exactly one of plan and item_id."))
        assertEquals("$screenLine\nToo many invoices. Try again in a minute.", refused("rate_limited", "Too many invoices. Try again in a minute."))
        assertEquals("$screenLine\nThe welcome offer is no longer available.", refused("offer_unavailable", "The welcome offer is no longer available."))
        // a transport failure: no code, the transport's words
        assertEquals("$screenLine\ni/o timeout", refused("", "i/o timeout"))
        assertEquals(screenLine, refused("", ""))
        for (failure in listOf(alreadySubscribed, planUnavailable, StripeSheetFailure.Refused("rate_limited", "words"))) {
            assertEquals(shown(failure), refused(failure.code, failure.words))
        }
    }

    // no answer (android audit AND-11): never the call's Go or JSON text; a
    // sheet whose outcome is unknown is safe to ask for again, since nothing is
    // charged until the person confirms, and the line says so
    @Test
    fun noAnswerSaysThatNothingWasCharged() {
        for (kind in listOf(Sdk.ApiErrorKindOutcomeUnknown, Sdk.ApiErrorKindInProgress, Sdk.ApiErrorKindFailed)) {
            assertEquals(kind, "string resource ${R.string.site_payment_error_outcome_unknown}", shown(StripeSheetFailure.NoAnswer(kind)))
        }
    }

    // a crypto invoice's start is worded by the same kinds
    @Test
    fun aStartWithoutAnAnswerReadsTheSameLineForEveryWayToPay() {
        for (kind in listOf(
            Sdk.ApiErrorKindOutcomeUnknown, Sdk.ApiErrorKindInProgress, Sdk.ApiErrorKindFailed,
            Sdk.ApiErrorKindRetryShortly, Sdk.ApiErrorKindNotSent,
        )) {
            assertEquals(kind, shown(StripeSheetFailure.NoAnswer(kind)), "string resource ${CheckoutRefusal.startFailedLine(kind)}")
        }
    }

    // a reported purchase (owner 2026-12-22): a trial that didn't start read "We
    // don't know whether you were charged" above the server's "nothing was charged"
    @Test
    fun aTrialThatDidNotStartSaysWhyAndThatNothingWasCharged() {
        fun refused(code: String, words: String, trialKey: String = "") =
            CheckoutRefusal.reportRefusedMessage(StripePurchaseRefusal(code, words, trialKey), text)

        assertEquals(
            "string resource ${R.string.checkout_error_trial_used_card}",
            refused("trial_used", "the server's words", "checkout_error_trial_used_card"),
        )
        assertEquals(
            "string resource ${R.string.checkout_error_trial_used_account}",
            refused("trial_used", "the server's words", "checkout_error_trial_used_account"),
        )
        // a reason this app has no line for: the server's words, alone
        assertEquals("the server's words", refused("trial_used", "the server's words"))
        assertEquals("the server's words", refused("trial_needs_card", "the server's words"))
        assertEquals("string resource ${R.string.payment_failed_not_charged}", refused("trial_needs_card", ""))
        // any other refusal of a purchase the person has paid
        assertEquals("string resource ${R.string.checkout_error_card_declined}", refused("card_declined", "words"))
        assertEquals("string resource ${R.string.payment_outcome_unknown}\nwords", refused("refusal_from_a_newer_server", "words"))
    }

    // whether money moved (owner 2026-12-22): a sheet that failed said only that
    // the payment could not be completed
    @Test
    fun aFailedSheetSaysWhetherMoneyMoved() {
        // a trial's sheet only saves the card
        for (status in listOf(null, 0, 402, 500)) {
            assertEquals("$status", R.string.payment_failed_not_charged, CheckoutRefusal.sheetFailedLine(savesCardOnly = true, stripeStatus = status))
        }
        // Stripe refused the payment
        for (status in listOf(400, 402, 499)) {
            assertEquals("$status", R.string.payment_failed_not_charged, CheckoutRefusal.sheetFailedLine(savesCardOnly = false, stripeStatus = status))
        }
        // no answer, a fault at Stripe, or an error that isn't Stripe's
        for (status in listOf(null, 0, 399, 500, 503)) {
            assertEquals("$status", R.string.payment_outcome_unknown, CheckoutRefusal.sheetFailedLine(savesCardOnly = false, stripeStatus = status))
        }
    }

    /** "Your payment could not be completed." leaves the reader to guess whether money was taken. */
    @Test
    fun noSourceUsesTheLineThatDoesNotSayWhetherMoneyMoved() {
        val used = File("src").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && !it.path.contains("test", ignoreCase = true) }
            .filter { it.readText().contains("R.string.payment_not_completed") }
            .map { it.path }.toList()
        assertEquals(emptyList<String>(), used)
    }

    // a busy server ran nothing: say so, so the person tries again in a moment
    @Test
    fun noAnswerFromABusyServerSaysSo() {
        assertEquals("string resource ${R.string.api_error_busy}", shown(StripeSheetFailure.NoAnswer(Sdk.ApiErrorKindRetryShortly)))
    }

    // a sheet refused before it was sent (not_sent): the network credential it
    // needs was dropped after the server rejected it at a renewal, and every
    // retry is refused the same way until the person signs in again, so say
    // that, as the Windows and Linux apps do (it read the screen's line)
    @Test
    fun noAnswerWithoutTheNetworkCredentialSaysSignInAgain() {
        assertEquals("string resource ${R.string.api_error_sign_in_again}", shown(StripeSheetFailure.NoAnswer(Sdk.ApiErrorKindNotSent)))
    }

    // the card purchase report's refusal (StripePurchaseReport): a yearly trial
    // whose card failed its CVC check, worded by the shared store key, never the
    // server's English
    @Test
    fun aTrialCardThatFailedItsCvcCheckReadsItsLineAlone() {
        fun refused(code: String, words: String) = CheckoutRefusal.refusedMessage(code, words, screenLine, text)

        val serverWords = "Your card's security code (CVC) didn't match. Check the card details and try again."
        assertEquals("string resource ${R.string.checkout_error_incorrect_cvc}", refused("incorrect_cvc", serverWords))
        // the line stands without the server's words
        assertEquals("string resource ${R.string.checkout_error_incorrect_cvc}", refused("incorrect_cvc", ""))
        // codes compare exactly
        assertEquals("$screenLine\n$serverWords", refused("INCORRECT_CVC", serverWords))
    }

    // the trial card check's bank authorization (owner 2026-11-30): a trial whose
    // card the bank declined is refused the same way, by its own store key
    @Test
    fun aTrialCardTheBankDeclinedReadsItsLineAlone() {
        fun refused(code: String, words: String) = CheckoutRefusal.refusedMessage(code, words, screenLine, text)

        val serverWords = "Your card was declined. Try another card."
        assertEquals("string resource ${R.string.checkout_error_card_declined}", refused("card_declined", serverWords))
        assertEquals("string resource ${R.string.checkout_error_card_declined}", refused("card_declined", ""))
        assertEquals("$screenLine\n$serverWords", refused("CARD_DECLINED", serverWords))
    }

    @Test
    fun theLinesAreTheStoreKeysUrIoUses() {
        assertEquals(R.string.site_payment_error_already_subscribed, CheckoutRefusal.lineFor(CheckoutRefusal.ALREADY_SUBSCRIBED))
        assertEquals(R.string.site_payment_error_plan_unavailable, CheckoutRefusal.lineFor(CheckoutRefusal.PLAN_UNAVAILABLE))
        assertEquals(R.string.checkout_error_incorrect_cvc, CheckoutRefusal.lineFor(CheckoutRefusal.INCORRECT_CVC))
        assertEquals(R.string.checkout_error_card_declined, CheckoutRefusal.lineFor(CheckoutRefusal.CARD_DECLINED))
        assertNull(CheckoutRefusal.lineFor(CheckoutRefusal.INVALID_REQUEST))
        assertNull(CheckoutRefusal.lineFor(CheckoutRefusal.START_FAILED))
        assertNull(CheckoutRefusal.lineFor("guest_sign_in_required"))
        assertNull(CheckoutRefusal.lineFor(""))
    }

    @Test
    fun theCodesAreTheServers() {
        assertEquals("already_subscribed", CheckoutRefusal.ALREADY_SUBSCRIBED)
        assertEquals("plan_unavailable", CheckoutRefusal.PLAN_UNAVAILABLE)
        assertEquals("invalid_request", CheckoutRefusal.INVALID_REQUEST)
        assertEquals("start_failed", CheckoutRefusal.START_FAILED)
        assertEquals("incorrect_cvc", CheckoutRefusal.INCORRECT_CVC)
        assertEquals("card_declined", CheckoutRefusal.CARD_DECLINED)
    }
}
