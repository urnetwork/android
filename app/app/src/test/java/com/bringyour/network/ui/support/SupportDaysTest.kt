package com.bringyour.network.ui.support

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** The days between the messages of a long conversation. */
class SupportDaysTest {
    private val zone = ZoneId.of("America/Los_Angeles")

    private fun row(key: String, day: Int, hour: Int) = SupportRow(
        key = key, kindId = "message",
        atMillis = ZonedDateTime.of(2026, 11, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli(),
    )

    private fun epochDay(day: Int) = LocalDate.of(2026, 11, day).toEpochDay().toString()

    @Test
    fun eachRowStandsUnderItsDayWhereThePersonIs() {
        // 23:00 there is the next day in UTC
        val rows = supportDays(listOf(row("a", 12, 23), row("b", 13, 1), row("c", 13, 9)), shows = true, zone)
        assertEquals(listOf(epochDay(12), epochDay(13), epochDay(13)), rows.map { it.group })
    }

    @Test
    fun aRowWithNoTimeStandsWithTheOneBeforeIt() {
        val rows = supportDays(listOf(row("a", 12, 9), SupportRow(key = "item", kindId = "item")), shows = true, zone)
        assertEquals(listOf(epochDay(12), epochDay(12)), rows.map { it.group })
    }

    @Test
    fun aShortConversationHasNoDaysAndRowsThatStayAreTheSameValues() {
        val rows = listOf(row("a", 12, 9), row("b", 13, 9))
        supportDays(rows, shows = false, zone).forEachIndexed { index, row -> assertSame(rows[index], row) }
        val days = supportDays(rows, shows = true, zone)
        supportDays(days, shows = true, zone).forEachIndexed { index, row -> assertSame(days[index], row) }
        assertEquals(listOf("", ""), supportDays(days, shows = false, zone).map { it.group })
    }
}
