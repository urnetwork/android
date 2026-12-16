package com.bringyour.network.ui.bot.limit

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** T23's words (DESIGN-COMPUTE §30.9): the plan's name and when its limit resets. */
class PlanLimitPresentationTest {

    private val zone = ZoneId.of("America/Chicago")

    private fun limit(provider: String) = PlanLimit("limit-1", provider, 0, "", null)

    @Test
    fun aPlanIsNamedForItsCompany() {
        assertEquals("ChatGPT", planLimitName(limit("chatgpt")))
        assertEquals("Grok", planLimitName(limit("grok")))
    }

    @Test
    fun theResetIsATimeTodayOrADayAndATimeLater() {
        // 2026-12-15 15:00 in Chicago
        val now = Instant.parse("2026-12-15T21:00:00Z").toEpochMilli()
        val tonight = Instant.parse("2026-12-16T03:30:00Z")
        val tomorrow = Instant.parse("2026-12-16T15:30:00Z")
        assertEquals(
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.US).format(tonight.atZone(zone)),
            planLimitResetWords(tonight.toEpochMilli(), now, zone, Locale.US),
        )
        assertEquals(
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.US).format(tomorrow.atZone(zone)),
            planLimitResetWords(tomorrow.toEpochMilli(), now, zone, Locale.US),
        )
        // the day is the person's: 07:00Z is the next day in Chicago and the same afternoon in Tokyo
        val tokyo = ZoneId.of("Asia/Tokyo")
        val late = Instant.parse("2026-12-16T05:00:00Z").toEpochMilli()
        val soon = Instant.parse("2026-12-16T07:00:00Z")
        assertEquals(
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.JAPAN).format(soon.atZone(tokyo)),
            planLimitResetWords(soon.toEpochMilli(), late, tokyo, Locale.JAPAN),
        )
        assertEquals(
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.US).format(soon.atZone(zone)),
            planLimitResetWords(soon.toEpochMilli(), late, zone, Locale.US),
        )
    }

    @Test
    fun noTimeFromTheCompanyIsNoWords() {
        assertNull(planLimitResetWords(0, 1_797_000_000_000, zone, Locale.US))
    }
}
