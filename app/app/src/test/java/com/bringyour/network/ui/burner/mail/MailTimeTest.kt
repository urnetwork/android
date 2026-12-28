package com.bringyour.network.ui.burner.mail

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a mail row says of its time. The table is the inventory's (burner.md, M0.5), which every app tests against. */
class MailTimeTest {
    private class Vector(val zone: String, val now: String, val mail: String, val heading: String, val form: MailTime)

    private val vectors = listOf(
        // no day headings: search, a category, a group
        Vector("UTC", "2026-12-23T11:00", "2026-12-23T10:41", "", MailTime.Time),
        Vector("UTC", "2026-12-23T11:00", "2026-12-23T00:00", "", MailTime.Time),
        Vector("UTC", "2026-12-23T11:00", "2026-12-24T02:00", "", MailTime.Time),
        Vector("UTC", "2026-12-23T11:00", "2026-12-22T23:59", "", MailTime.Weekday),
        Vector("UTC", "2026-12-23T11:00", "2026-12-17T00:00", "", MailTime.Weekday),
        Vector("UTC", "2026-12-23T11:00", "2026-12-16T23:59", "", MailTime.Date),
        Vector("UTC", "2026-12-23T11:00", "2025-12-23T10:41", "", MailTime.Date),
        // the same two moments, each by its own zone's day
        Vector("UTC", "2026-12-22T23:00", "2026-12-22T14:30", "", MailTime.Time),
        Vector("Asia/Tokyo", "2026-12-23T08:00", "2026-12-22T23:30", "", MailTime.Weekday),
        // the clocks went forward this morning
        Vector("America/New_York", "2026-03-08T12:00", "2026-03-02T00:00", "", MailTime.Weekday),
        Vector("America/New_York", "2026-03-08T12:00", "2026-03-01T23:30", "", MailTime.Date),
        // under a day's heading
        Vector("UTC", "2026-12-23T11:00", "2026-12-23T10:41", "today", MailTime.Time),
        Vector("UTC", "2026-12-23T11:00", "2026-12-22T09:00", "yesterday", MailTime.Time),
        Vector("UTC", "2026-12-23T11:00", "2026-12-20T09:00", "week", MailTime.Weekday),
        Vector("UTC", "2026-12-23T11:00", "2026-12-02T09:00", "2026-12", MailTime.Date),
        Vector("UTC", "2026-12-23T11:00", "2025-11-02T09:00", "2025-11", MailTime.Date),
    )

    @Test
    fun aRowSaysTheTimeTheWeekdayOrTheDate() {
        for (vector in vectors) {
            val zone = ZoneId.of(vector.zone)
            fun millis(at: String) = LocalDateTime.parse(at).atZone(zone).toInstant().toEpochMilli()
            assertEquals(
                "${vector.mail} at ${vector.now} in ${vector.zone} under \"${vector.heading}\"",
                vector.form,
                mailTimeOf(millis(vector.mail), vector.heading, millis(vector.now), zone),
            )
        }
    }
}
