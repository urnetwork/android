package com.bringyour.network.ui.upgrade

import androidx.work.Data
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The trial reminder travels through the shared local notification worker as
 * its work's data (TrialReminderNotice.dataOf): every field comes back as it
 * went in, so the reminder posted when due names the same trial, date, price
 * and words the plan scheduled.
 */
class TrialReminderNoticeDataTest {

    @Test
    fun theReminderRoundTripsThroughItsWorkData() {
        val reminder = TrialReminderSnapshot(
            id = "trial-00112233aabbccdd",
            fireTimeMillis = 1_796_000_000_000L,
            trial = TrialStatusSnapshot(
                endTimeMillis = 1_796_172_800_000L,
                hasPrice = true,
                priceAmountMicros = 39_990_000L,
                priceCurrency = "USD",
                messageKey = Sdk.TrialStatusMessageThenYearly,
            ),
            titleKey = Sdk.TrialReminderTitle,
            bodyKey = Sdk.TrialReminderBodyYearly,
        )
        assertEquals(reminder, TrialReminderNotice.reminderOf(TrialReminderNotice.dataOf(reminder)))
    }

    @Test
    fun dataWithoutTheReminderIdPostsNothing() {
        assertNull(TrialReminderNotice.reminderOf(Data.EMPTY))
    }
}
