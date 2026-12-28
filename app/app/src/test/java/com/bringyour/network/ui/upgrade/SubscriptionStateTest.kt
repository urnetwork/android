package com.bringyour.network.ui.upgrade

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

/**
 * The subscription state's words and the trial reminder plan's part on Android
 * (SubscriptionState.kt, owner 2026-11-30): the sdk's keys become this app's
 * strings with the trial's end date and its price in the reader's locale, and
 * the sdk's reminder plan becomes cancels and schedules. Plain values; no
 * device, sdk, network or clock.
 */
class SubscriptionStateTest {

    private val utc = TimeZone.getTimeZone("UTC")

    // 2026-12-03T12:00:00Z
    private val endTimeMillis = 1_796_299_200_000L

    private fun trial(messageKey: String, hasPrice: Boolean = true) = TrialStatusSnapshot(
        endTimeMillis = endTimeMillis,
        hasPrice = hasPrice,
        priceAmountMicros = if (hasPrice) 39_990_000L else 0L,
        priceCurrency = if (hasPrice) "USD" else "",
        messageKey = messageKey,
    )

    private fun reminder(id: String, bodyKey: String = Sdk.TrialReminderBodyYearly) = TrialReminderSnapshot(
        id = id,
        fireTimeMillis = endTimeMillis - 2 * 24 * 60 * 60 * 1000L,
        trial = trial(Sdk.TrialStatusMessageThenYearly),
        titleKey = Sdk.TrialReminderTitle,
        bodyKey = bodyKey,
    )

    // what a plan did to the notifications, in order
    private class RecordingScheduling(private val allowed: Boolean) : TrialReminderScheduling {
        val calls = mutableListOf<String>()

        override fun cancel(id: String) {
            calls.add("cancel $id")
        }

        override fun schedule(reminder: TrialReminderSnapshot): Boolean {
            calls.add("schedule ${reminder.id}")
            return allowed
        }
    }

    @Test
    fun thePriceIsTheMicrosInTheCurrency() {
        assertEquals("$39.99", SubscriptionStateText.price(39_990_000L, "USD", Locale.US))
        // the currency's minor unit digits, as the plan picker prints them
        assertEquals("$40.00", SubscriptionStateText.price(40_000_000L, "USD", Locale.US))
        val yen = SubscriptionStateText.price(4_500_000_000L, "JPY", Locale.US)
        assertTrue(yen, yen.contains("4,500"))
        assertFalse(yen, yen.contains("."))
        // the amount in the reader's locale
        val euros = SubscriptionStateText.price(39_990_000L, "EUR", Locale.GERMANY)
        assertTrue(euros, euros.contains("39,99"))
        assertTrue(euros, euros.contains("€"))
    }

    @Test
    fun aCurrencyTheDeviceDoesNotKnowFollowsTheAmount() {
        // never another currency's symbol
        assertEquals("39.99 QQQ", SubscriptionStateText.price(39_990_000L, "QQQ", Locale.US))
    }

    @Test
    fun theDateIsTheDayAloneInTheMediumStyle() {
        assertEquals("Dec 3, 2026", SubscriptionStateText.date(endTimeMillis, Locale.US, utc))
    }

    @Test
    fun theStatusLineIsTheSdksKeyWithTheDateAndThePrice() {
        val date = "Dec 3, 2026"
        assertEquals(
            ResourceText(R.string.trial_status_then_yearly, listOf(date, "$39.99")),
            SubscriptionStateText.trialStatus(trial(Sdk.TrialStatusMessageThenYearly), Locale.US, utc),
        )
        assertEquals(
            ResourceText(R.string.trial_status_then_monthly, listOf(date, "$39.99")),
            SubscriptionStateText.trialStatus(trial(Sdk.TrialStatusMessageThenMonthly), Locale.US, utc),
        )
        // the date alone where the words name no price
        assertEquals(
            ResourceText(R.string.trial_status_renews, listOf(date)),
            SubscriptionStateText.trialStatus(trial(Sdk.TrialStatusMessageRenews, hasPrice = false), Locale.US, utc),
        )
        assertEquals(
            ResourceText(R.string.trial_status_no_renew, listOf(date)),
            SubscriptionStateText.trialStatus(trial(Sdk.TrialStatusMessageNoRenew), Locale.US, utc),
        )
    }

    @Test
    fun aStatusLineThisAppCannotWordShowsNothing() {
        assertNull(SubscriptionStateText.trialStatus(trial("trial_status_from_a_newer_sdk"), Locale.US, utc))
        // a priced key without a price, which the sdk never sends: no line with a hole in it
        assertNull(SubscriptionStateText.trialStatus(trial(Sdk.TrialStatusMessageThenYearly, hasPrice = false), Locale.US, utc))
    }

    @Test
    fun theReminderIsTheSdksKeysWithTheDateAndThePrice() {
        assertEquals(
            ResourceText(R.string.trial_reminder_title, listOf("Dec 3, 2026")),
            SubscriptionStateText.reminderTitle(reminder("trial-1"), Locale.US, utc),
        )
        assertEquals(
            ResourceText(R.string.trial_reminder_body_yearly, listOf("$39.99")),
            SubscriptionStateText.reminderBody(reminder("trial-1", Sdk.TrialReminderBodyYearly), Locale.US),
        )
        assertEquals(
            ResourceText(R.string.trial_reminder_body_monthly, listOf("$39.99")),
            SubscriptionStateText.reminderBody(reminder("trial-1", Sdk.TrialReminderBodyMonthly), Locale.US),
        )
        assertEquals(
            ResourceText(R.string.trial_reminder_body),
            SubscriptionStateText.reminderBody(reminder("trial-1", Sdk.TrialReminderBody), Locale.US),
        )
        assertNull(SubscriptionStateText.reminderBody(reminder("trial-1", "trial_reminder_from_a_newer_sdk"), Locale.US))
    }

    @Test
    fun theNoticeIsTheFirstChargesOrARenewals() {
        fun words(key: String) = SubscriptionStateText.paymentFailedMessage(key, leadsToOtherBilling = true)
        assertEquals(R.string.payment_failed_trial_notice, words(Sdk.PaymentFailedMessageFirstCharge))
        assertEquals(R.string.payment_past_due_notice, words(Sdk.PaymentFailedMessageRenewal))
        assertEquals(R.string.payment_past_due_notice, words(""))
    }

    @Test
    fun aStoresBuildSaysOnlyThatThePaymentFailed() {
        for (key in listOf(Sdk.PaymentFailedMessageFirstCharge, Sdk.PaymentFailedMessageRenewal, "")) {
            assertEquals(R.string.site_sub_past_due_title, SubscriptionStateText.paymentFailedMessage(key, leadsToOtherBilling = false))
        }
    }

    @Test
    fun theOtherPlansNoticeIsASentencePerStore() {
        for ((key, resId) in listOf(
            Sdk.OtherPlanMessageRenewalOff to R.string.other_plan_renewal_off,
            Sdk.OtherPlanMessageRenewsApple to R.string.other_plan_renews_apple,
            Sdk.OtherPlanMessageRenewsGoogle to R.string.other_plan_renews_google,
            Sdk.OtherPlanMessageRenewsCard to R.string.other_plan_renews_card,
            Sdk.OtherPlanMessageRenewsGamma to R.string.other_plan_renews_gamma,
            Sdk.OtherPlanCardMessageRenewalOff to R.string.other_plan_card_renewal_off,
            Sdk.OtherPlanCardMessageRenewsApple to R.string.other_plan_card_renews_apple,
            Sdk.OtherPlanCardMessageRenewsGoogle to R.string.other_plan_card_renews_google,
            Sdk.OtherPlanCardMessageRenewsGamma to R.string.other_plan_card_renews_gamma,
        )) {
            assertEquals(key, resId, SubscriptionStateText.otherPlanMessage(key))
        }
        // nothing rather than another store's words
        assertNull(SubscriptionStateText.otherPlanMessage("other_plan_from_a_newer_sdk"))
        assertNull(SubscriptionStateText.otherPlanMessage(""))
    }

    @Test
    fun theButtonThatSellsProReadsTheSdksWords() {
        for ((key, resId) in mapOf(
            Sdk.BuyProLabelGetPro to R.string.get_pro,
            Sdk.BuyProLabelRenew to R.string.pro_ending_renew,
            Sdk.BuyProLabelAddYear to R.string.buy_pro_add_year,
            Sdk.BuyProLabelChangeToYearly to R.string.buy_pro_change_to_yearly,
        )) {
            assertEquals(key, resId, SubscriptionStateText.buyProLabel(key))
        }
        assertNull(SubscriptionStateText.buyProLabel("a_label_from_a_newer_sdk"))
        assertEquals(R.string.buy_pro_new_year_note, SubscriptionStateText.buyProNote(Sdk.BuyProNoteNewYear))
        assertEquals(R.string.buy_pro_difference_note, SubscriptionStateText.buyProNote(Sdk.BuyProNoteDifference))
        assertEquals(R.string.buy_pro_new_plan_note, SubscriptionStateText.buyProNote(Sdk.BuyProNoteNewPlan))
        assertNull(SubscriptionStateText.buyProNote(""))
    }

    @Test
    fun aScheduleCancelsTheOneBeforeFirstAndKeepsTheNewId() {
        val scheduling = RecordingScheduling(allowed = true)
        val plan = TrialReminderPlanSnapshot(
            action = Sdk.TrialReminderActionSchedule,
            reminder = reminder("trial-2"),
            cancelId = "trial-1",
        )
        assertEquals("trial-2", TrialReminderPlanning.apply(plan, scheduling))
        assertEquals(listOf("cancel trial-1", "schedule trial-2"), scheduling.calls)
    }

    @Test
    fun aScheduleWithoutTheNotificationPermissionKeepsNoneSoTheNextPlanAsksAgain() {
        val scheduling = RecordingScheduling(allowed = false)
        val first = TrialReminderPlanSnapshot(action = Sdk.TrialReminderActionSchedule, reminder = reminder("trial-1"), cancelId = "")
        assertEquals("", TrialReminderPlanning.apply(first, scheduling))
        // one scheduled before is still canceled: it reminds of another end or price
        val moved = TrialReminderPlanSnapshot(action = Sdk.TrialReminderActionSchedule, reminder = reminder("trial-2"), cancelId = "trial-1")
        assertEquals("", TrialReminderPlanning.apply(moved, scheduling))
        assertEquals(listOf("schedule trial-1", "cancel trial-1", "schedule trial-2"), scheduling.calls)
    }

    @Test
    fun aCancelCancelsAndKeepsNone() {
        val scheduling = RecordingScheduling(allowed = true)
        val plan = TrialReminderPlanSnapshot(action = Sdk.TrialReminderActionCancel, reminder = null, cancelId = "trial-1")
        assertEquals("", TrialReminderPlanning.apply(plan, scheduling))
        assertEquals(listOf("cancel trial-1"), scheduling.calls)
    }

    @Test
    fun noneLeavesTheReminderAsItIs() {
        val scheduling = RecordingScheduling(allowed = true)
        for (action in listOf(Sdk.TrialReminderActionNone, "action_from_a_newer_sdk")) {
            val plan = TrialReminderPlanSnapshot(action = action, reminder = null, cancelId = "")
            assertNull(action, TrialReminderPlanning.apply(plan, scheduling))
        }
        assertEquals(emptyList<String>(), scheduling.calls)
    }
}
