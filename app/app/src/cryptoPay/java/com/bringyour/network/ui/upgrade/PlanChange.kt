package com.bringyour.network.ui.upgrade

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.util.Locale
import java.util.TimeZone

/*
 * The change of a monthly card plan to yearly as plain values with their words
 * (owner, 2026-12-22: the customer pays the difference now). The sdk decides
 * all of it (PlanChangeViewController): the amounts are the server's, what was
 * shown is what is charged, and after a failure it says whether money moved.
 * Only the sdk's string constants are read here, which the compiler inlines, so
 * the unit tests run without the native sdk.
 */

/** An amount of the server's: millionths of [currency]'s unit (ISO 4217). */
data class PlanChangeAmount(val amountMicros: Long, val currency: String)

/** The sdk's PlanChangeState, as the screen shows it. */
data class PlanChangeSnapshot(
    // Sdk.PlanChangePhase*
    val phase: String,
    // what is paid today; null before the amounts are read
    val amountDue: PlanChangeAmount? = null,
    // what was taken off for the unused days of the month; null for no line
    val credit: PlanChangeAmount? = null,
    // when the year ends and renews, unix milliseconds
    val endTimeMillis: Long = 0L,
    // what is charged then
    val renewPrice: PlanChangeAmount? = null,
    // the page of the bank's confirmation
    val confirmUrl: String = "",
    // what happened to the last try, a localizations key; "" for nothing to say
    val messageKey: String = "",
)

object PlanChangeText {

    /** The lines about the money, in their order: today, what was taken off, and the year's end with its price. */
    fun lines(state: PlanChangeSnapshot, locale: Locale, timeZone: TimeZone): List<ResourceText> = listOfNotNull(
        state.amountDue?.let { ResourceText(R.string.plan_change_to_pay_today, listOf(price(it, locale))) },
        state.credit?.let { ResourceText(R.string.plan_change_credit, listOf(price(it, locale))) },
        state.renewPrice?.takeIf { 0L < state.endTimeMillis }?.let {
            ResourceText(
                R.string.plan_change_year_ends,
                listOf(SubscriptionStateText.date(state.endTimeMillis, locale, timeZone), price(it, locale)),
            )
        },
    )

    /** The button, with the amount it charges; null while there is none. */
    fun pay(state: PlanChangeSnapshot, locale: Locale): ResourceText? =
        state.amountDue?.let { ResourceText(R.string.plan_change_pay, listOf(price(it, locale))) }

    /** What happened to the last try, or what the bank asks for; null for nothing to say. */
    fun message(state: PlanChangeSnapshot): Int? = when {
        state.phase == Sdk.PlanChangePhaseConfirm -> R.string.plan_change_bank_confirm
        state.messageKey == Sdk.PaymentFailedMessageNotCharged -> R.string.payment_failed_not_charged
        state.messageKey == Sdk.PaymentFailedMessageOutcomeUnknown -> R.string.payment_outcome_unknown
        state.messageKey == Sdk.PaymentFailedMessageNotStarted -> R.string.site_payment_error_outcome_unknown
        else -> null
    }

    private fun price(amount: PlanChangeAmount, locale: Locale): String =
        SubscriptionStateText.price(amount.amountMicros, amount.currency, locale)
}
