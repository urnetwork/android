package com.bringyour.network.ui.upgrade

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.util.Locale

/*
 * The question after a free trial that didn't start, as plain values with their
 * words (owner, 2026-12-22: one free trial per card and per account, then "ask the
 * user if they want to start a sub now"). The sdk decides all of it
 * (TrialQuestionViewController): what was shown is what a yes charges, and after a
 * failure it says whether money moved. Only the sdk's string constants are read
 * here, which the compiler inlines, so the unit tests run without the native sdk.
 */

/** The sdk's TrialQuestionState, as the dialog shows it. The keys are the store's, "" for no text. */
data class TrialQuestionSnapshot(
    // Sdk.TrialQuestionPhase*
    val phase: String = Sdk.TrialQuestionPhaseNone,
    val titleKey: String = "",
    // the question, what happened to the last try, or how it ended
    val textKey: String = "",
    val termsKey: String = "",
    // what a yes charges now
    val amountDue: PlanChangeAmount? = null,
    // what each later year costs
    val renewPrice: PlanChangeAmount? = null,
    // the page of the bank's confirmation
    val confirmUrl: String = "",
    // the button for a new purchase by card instead
    val otherWayKey: String = "",
    // that purchase is charged at once, without the trial
    val skipTrial: Boolean = false,
) {
    /** An answer is on its way: neither button works. */
    val answering: Boolean
        get() = phase == Sdk.TrialQuestionPhaseAnswering
}

object TrialQuestionText {

    /** The question's title; null once it is over. */
    fun title(state: TrialQuestionSnapshot): Int? = when (state.titleKey) {
        "trial_used_title" -> R.string.trial_used_title
        "trial_needs_card_title" -> R.string.trial_needs_card_title
        else -> null
    }

    /**
     * What is asked, what happened to the last try, or what the bank asks for. A
     * key this version has no words for never leaves the money unmentioned.
     */
    fun text(state: TrialQuestionSnapshot): Int = when {
        state.phase == Sdk.TrialQuestionPhaseConfirm -> R.string.plan_change_bank_confirm
        state.textKey == "trial_used_card_body" -> R.string.trial_used_card_body
        state.textKey == "trial_used_account_body" -> R.string.trial_used_account_body
        state.textKey == "trial_needs_card_body" -> R.string.trial_needs_card_body
        state.textKey == "trial_question_not_now_notice" -> R.string.trial_question_not_now_notice
        state.textKey == Sdk.PaymentFailedMessageNotCharged -> R.string.payment_failed_not_charged
        else -> R.string.payment_outcome_unknown
    }

    /** What is paid today and what each later year costs; null without the amounts. */
    fun terms(state: TrialQuestionSnapshot, locale: Locale): ResourceText? {
        val amountDue = state.amountDue ?: return null
        val renewPrice = state.renewPrice ?: return null
        return when (state.termsKey) {
            "plan_terms_first_year_billed_today" -> ResourceText(
                R.string.plan_terms_first_year_billed_today,
                listOf(price(amountDue, locale), price(renewPrice, locale)),
            )
            "plan_terms_yearly_billed_today" -> ResourceText(
                R.string.plan_terms_yearly_billed_today,
                listOf(price(renewPrice, locale)),
            )
            else -> null
        }
    }

    /** The button that subscribes, with the amount it charges. */
    fun pay(state: TrialQuestionSnapshot, locale: Locale): ResourceText? =
        state.amountDue?.let { ResourceText(R.string.plan_change_pay, listOf(price(it, locale))) }

    /**
     * The button for a new purchase by card: the free trial with a card, for a way to
     * pay that was none, and another way once the saved one couldn't be charged. Null
     * for no button.
     */
    fun otherWay(state: TrialQuestionSnapshot): Int? = when (state.otherWayKey) {
        "trial_start_with_card" -> R.string.trial_start_with_card
        "crypto_invoice_pay_another_way" -> R.string.crypto_invoice_pay_another_way
        else -> null
    }

    private fun price(amount: PlanChangeAmount, locale: Locale): String =
        SubscriptionStateText.price(amount.amountMicros, amount.currency, locale)
}
