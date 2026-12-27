package com.bringyour.network.ui.upgrade

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.math.BigDecimal
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/*
 * The subscription state the plan areas show and the trial reminder posts
 * (owner 2026-11-30: "Card check + Radar" and "Emails + in-app status +
 * reminder", and 2026-12-22: the other-plan notice after a payment beside
 * another plan, and the Account screen's button that sells Pro), as
 * plain values with their words. The sdk decides all of it
 * (SubscriptionStateTracker): whether the payment failed notice, the other-plan
 * notice and the trial's status line show, which words they use, and when the
 * reminder is scheduled or canceled. Here its string keys become this app's strings, with
 * the trial's end date and its price in the reader's locale, and its reminder
 * plan becomes calls on the notifications (TrialReminders). Only the sdk's
 * string constants are read here, which the compiler inlines, so the unit
 * tests run without the native sdk.
 */

/** The sdk's PaymentFailedNotice, as the notice shows it. */
data class PaymentFailedSnapshot(
    // the words' key: a free trial's first charge, or a renewal (Sdk.PaymentFailedMessage*)
    val messageKey: String,
    // the failing invoice's page, which Retry payment opens; "" for none
    val retryUrl: String,
    // Pay with crypto shows: this build sells crypto and the balance lists a coin
    val cryptoOffered: Boolean,
)

/** The sdk's OtherPlanNotice, as the notice shows it (OtherPlanNotice.kt). */
data class OtherPlanSnapshot(
    // the words' key: its renewal is off, or it still renews at its store (Sdk.OtherPlanMessage*)
    val messageKey: String,
    // we turned its renewal off: the notice can be closed, and has no action
    val renewalOff: Boolean,
    // the page where it is canceled, which Cancel the other plan opens; "" for none
    val cancelUrl: String,
    // that page is ur.io's Manage Subscription, which opens signed in
    val cancelOnUrIo: Boolean,
)

/** The sdk's BuyProOffer, as the Account screen's button shows it (BuyProOffer.kt). */
data class BuyProSnapshot(
    // what it opens (Sdk.BuyProKind*)
    val kind: String,
    // the button's words (Sdk.BuyProLabel*)
    val labelKey: String,
    // the line under it (Sdk.BuyProNote*); "" for none
    val noteKey: String,
    // only a coin can pay for it
    val cryptoOnly: Boolean,
)

/**
 * The line under the button that buys the yearly and the monthly plan
 * (SubscriptionBalanceViewModel.planNotes), null for none.
 */
data class PlanNotes(
    @StringRes val yearly: Int? = null,
    @StringRes val monthly: Int? = null,
)

/** The sdk's TrialStatus, as the status line and the reminder show it. */
data class TrialStatusSnapshot(
    // when the free trial ends, unix milliseconds
    val endTimeMillis: Long,
    // the store charges priceAmountMicros of priceCurrency (ISO 4217) then
    val hasPrice: Boolean,
    val priceAmountMicros: Long,
    val priceCurrency: String,
    // the status line's key (Sdk.TrialStatusMessage*)
    val messageKey: String,
)

/** The sdk's TrialReminder: the local notification to schedule. */
data class TrialReminderSnapshot(
    // the notification's identifier
    val id: String,
    // when it shows, unix milliseconds
    val fireTimeMillis: Long,
    // the trial it reminds of, for the date and the price
    val trial: TrialStatusSnapshot,
    // the title's key, with {date}, and the body's, with {price} when it names one
    val titleKey: String,
    val bodyKey: String,
)

/** The sdk's TrialReminderPlan: what to do with the reminder now. */
data class TrialReminderPlanSnapshot(
    // Sdk.TrialReminderAction*
    val action: String,
    // the reminder to schedule; null unless the action is schedule
    val reminder: TrialReminderSnapshot?,
    // the reminder to cancel first; "" for none
    val cancelId: String,
)

/** A string resource and the arguments it is formatted with, in their order. */
data class ResourceText(@StringRes val resId: Int, val args: List<String> = emptyList())

/**
 * The words of the subscription state: each sdk key's string in this app,
 * with {date} as the trial's end (date only, medium style) and {price} as its
 * price with the currency, both in the reader's locale. The strings take the
 * placeholders in their declared order, {date} before {price}.
 */
object SubscriptionStateText {

    /**
     * The payment failed notice's words: a free trial's first charge, else a
     * renewal. A build sold through Google Play ([leadsToOtherBilling] false)
     * says what happened alone, and asks for no payment outside of it.
     */
    @StringRes
    fun paymentFailedMessage(messageKey: String, leadsToOtherBilling: Boolean = BUY_DATA_LINK_ALLOWED): Int = when {
        !leadsToOtherBilling -> R.string.site_sub_past_due_title
        messageKey == Sdk.PaymentFailedMessageFirstCharge -> R.string.payment_failed_trial_notice
        // Sdk.PaymentFailedMessageRenewal: the past-due notice as it was
        else -> R.string.payment_past_due_notice
    }

    /** The other-plan notice's words, one sentence per store; null for a key this app has no words for. */
    @StringRes
    fun otherPlanMessage(messageKey: String): Int? = when (messageKey) {
        Sdk.OtherPlanMessageRenewalOff -> R.string.other_plan_renewal_off
        Sdk.OtherPlanMessageRenewsApple -> R.string.other_plan_renews_apple
        Sdk.OtherPlanMessageRenewsGoogle -> R.string.other_plan_renews_google
        Sdk.OtherPlanMessageRenewsCard -> R.string.other_plan_renews_card
        Sdk.OtherPlanMessageRenewsGamma -> R.string.other_plan_renews_gamma
        // after a card payment
        Sdk.OtherPlanCardMessageRenewalOff -> R.string.other_plan_card_renewal_off
        Sdk.OtherPlanCardMessageRenewsApple -> R.string.other_plan_card_renews_apple
        Sdk.OtherPlanCardMessageRenewsGoogle -> R.string.other_plan_card_renews_google
        Sdk.OtherPlanCardMessageRenewsGamma -> R.string.other_plan_card_renews_gamma
        else -> null
    }

    /** The words of the Account screen's button that sells Pro; null for a key this app has no words for. */
    @StringRes
    fun buyProLabel(labelKey: String): Int? = when (labelKey) {
        Sdk.BuyProLabelGetPro -> R.string.get_pro
        Sdk.BuyProLabelRenew -> R.string.pro_ending_renew
        Sdk.BuyProLabelAddYear -> R.string.buy_pro_add_year
        Sdk.BuyProLabelChangeToYearly -> R.string.buy_pro_change_to_yearly
        else -> null
    }

    /** The line under that button, or under the button that buys a plan; null for none. */
    @StringRes
    fun buyProNote(noteKey: String): Int? = when (noteKey) {
        Sdk.BuyProNoteNewYear -> R.string.buy_pro_new_year_note
        Sdk.BuyProNoteDifference -> R.string.buy_pro_difference_note
        // on the plans, under the button that buys a month by card
        Sdk.BuyProNoteNewPlan -> R.string.buy_pro_new_plan_note
        else -> null
    }

    /** The trial's status line; null for a key this app has no words for. */
    fun trialStatus(trial: TrialStatusSnapshot, locale: Locale, timeZone: TimeZone): ResourceText? {
        val date = date(trial.endTimeMillis, locale, timeZone)
        return when (trial.messageKey) {
            Sdk.TrialStatusMessageThenYearly -> withPrice(R.string.trial_status_then_yearly, trial, locale, date)
            Sdk.TrialStatusMessageThenMonthly -> withPrice(R.string.trial_status_then_monthly, trial, locale, date)
            Sdk.TrialStatusMessageRenews -> ResourceText(R.string.trial_status_renews, listOf(date))
            Sdk.TrialStatusMessageNoRenew -> ResourceText(R.string.trial_status_no_renew, listOf(date))
            else -> null
        }
    }

    /** The reminder's title: the day the trial ends. Null for a key this app has no words for. */
    fun reminderTitle(reminder: TrialReminderSnapshot, locale: Locale, timeZone: TimeZone): ResourceText? =
        when (reminder.titleKey) {
            Sdk.TrialReminderTitle -> ResourceText(
                R.string.trial_reminder_title,
                listOf(date(reminder.trial.endTimeMillis, locale, timeZone)),
            )
            else -> null
        }

    /**
     * The reminder's body: what the store charges then, per year or month, or
     * that the plan renews. Null for a key this app has no words for.
     */
    fun reminderBody(reminder: TrialReminderSnapshot, locale: Locale): ResourceText? = when (reminder.bodyKey) {
        Sdk.TrialReminderBodyYearly -> withPrice(R.string.trial_reminder_body_yearly, reminder.trial, locale)
        Sdk.TrialReminderBodyMonthly -> withPrice(R.string.trial_reminder_body_monthly, reminder.trial, locale)
        Sdk.TrialReminderBody -> ResourceText(R.string.trial_reminder_body)
        else -> null
    }

    // words that name the price, after [before]; null without a price, which
    // the sdk never pairs with them
    private fun withPrice(
        @StringRes resId: Int,
        trial: TrialStatusSnapshot,
        locale: Locale,
        vararg before: String,
    ): ResourceText? {
        if (!trial.hasPrice) {
            return null
        }
        return ResourceText(resId, before.toList() + price(trial.priceAmountMicros, trial.priceCurrency, locale))
    }

    /** A day in [timeZone]: the date alone, in the medium style of [locale]. */
    fun date(millis: Long, locale: Locale, timeZone: TimeZone): String {
        val format = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
        format.timeZone = timeZone
        return format.format(Date(millis))
    }

    /**
     * Millionths of [currency]'s unit (39990000 is 39.99) in [locale], with the
     * currency's symbol and minor unit digits, as the plan picker prints its
     * prices (PlanPresentations.currencyFormat). A code this device does not
     * know follows the amount, never another currency's symbol.
     */
    fun price(amountMicros: Long, currency: String, locale: Locale): String {
        val amount = BigDecimal.valueOf(amountMicros, 6)
        if (runCatching { Currency.getInstance(currency) }.isFailure) {
            val format = NumberFormat.getNumberInstance(locale)
            format.minimumFractionDigits = 2
            format.maximumFractionDigits = 2
            return listOf(format.format(amount), currency).joinToString(" ")
        }
        return PlanPresentations.currencyFormat(currency, locale).format(amount)
    }
}

/** The notifications a reminder plan acts on (TrialReminders). */
interface TrialReminderScheduling {
    /** Cancels the reminder [id]: scheduled, or shown. */
    fun cancel(id: String)

    /** Schedules [reminder]. False when notifications are not allowed: nothing is scheduled then. */
    fun schedule(reminder: TrialReminderSnapshot): Boolean
}

/**
 * The app's part of the sdk's reminder plan (TrialReminderPlanFor): cancel
 * CancelId first, then schedule the reminder, schedule none, or leave all as
 * it is.
 */
object TrialReminderPlanning {

    /**
     * Does [plan] with [scheduling]. Returns the id to keep as the reminder
     * scheduled last ("" for none), or null to keep the one kept. A reminder
     * that was not scheduled, because notifications are not allowed, is not
     * kept: the next plan asks for it again, so a permission given later
     * still gets it.
     */
    fun apply(plan: TrialReminderPlanSnapshot, scheduling: TrialReminderScheduling): String? {
        if (plan.cancelId.isNotEmpty()) {
            scheduling.cancel(plan.cancelId)
        }
        return when (plan.action) {
            Sdk.TrialReminderActionSchedule -> plan.reminder?.takeIf { scheduling.schedule(it) }?.id ?: ""
            Sdk.TrialReminderActionCancel -> ""
            // none, and an action this app does not know: the kept one stays,
            // unless the plan canceled it
            else -> if (plan.cancelId.isNotEmpty()) "" else null
        }
    }
}
