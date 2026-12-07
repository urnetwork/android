package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.ui.components.WindowFold
import com.bringyour.network.ui.components.WindowRegion
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BotSessionsPresentationTest {
    private val today = LocalDate.of(2026, 12, 7)
    private val zone = ZoneOffset.UTC

    @Test
    fun groupingUsesTheProposedCutoffsAndNeverChangesTheOrder() {
        val rows = (1..101).map { index ->
            val day = today.minusDays((index - 1L) / 3)
            BotSessionMatch(sessionFixtureId(index), null, null, day.atStartOfDay(zone).toInstant().toEpochMilli())
        }
        assertEquals(listOf(BotSessionsGroup(null, rows.take(12))), botSessionsGroups(rows.take(12), today, zone))
        val mid = botSessionsGroups(rows.take(13), today, zone)
        assertEquals(
            listOf(BotSessionsPeriod.Today, BotSessionsPeriod.Yesterday, BotSessionsPeriod.PastWeek),
            mid.map { it.period },
        )
        assertEquals(rows.take(13), mid.flatMap { it.rows })
        assertEquals(BotSessionsPeriod.Earlier, botSessionsGroups(rows.take(100), today, zone).last().period)
        val large = botSessionsGroups(rows, today, zone)
        assertEquals(BotSessionsPeriod.Date(today), large.first().period)
        assertEquals(rows, large.flatMap { it.rows })
    }

    @Test
    fun compactEarlierGroupsOpenOnlyForAnExplicitExpansionOrTheVisibleResizeAnchor() {
        val match = BotSessionMatch(sessionFixtureId(1), null, null, 0)
        val earlier = BotSessionsGroup(BotSessionsPeriod.Earlier, listOf(match))
        val week = earlier.copy(period = BotSessionsPeriod.PastWeek)
        for (group in listOf(earlier, week)) {
            assertFalse(group.showsRows(compact = true, userExpanded = false, anchorGroup = null))
            assertFalse(group.showsRows(compact = true, userExpanded = false, anchorGroup = "other group"))
            assertTrue(group.showsRows(compact = true, userExpanded = true, anchorGroup = null))
            assertTrue(group.showsRows(compact = true, userExpanded = false, anchorGroup = group.key))
            assertTrue(group.showsRows(compact = false, userExpanded = false, anchorGroup = null))
        }
        assertTrue(earlier.copy(period = BotSessionsPeriod.Yesterday)
            .showsRows(compact = true, userExpanded = false, anchorGroup = null))
    }

    @Test
    fun bookAndTabletopKeepTheSearchWithinTheShellContent() {
        val viewport = WindowRegion(80f, 24f, 840f, 720f)
        val book = WindowFold(vertical = true, start = 415f, end = 425f)
        assertEquals(viewport.copy(right = 415f), botSessionsPane(viewport, book, startOnLeft = true))
        assertEquals(viewport.copy(left = 425f), botSessionsPane(viewport, book, startOnLeft = false))
        val tabletop = WindowFold(vertical = false, start = 380f, end = 392f)
        assertEquals(viewport.copy(top = 392f), botSessionsPane(viewport, tabletop, startOnLeft = true))
        val aboveKeyboard = viewport.copy(bottom = 470f)
        assertEquals(aboveKeyboard.copy(bottom = 380f), botSessionsPane(aboveKeyboard, tabletop, startOnLeft = true))
        assertEquals(viewport, botSessionsPane(viewport, book.copy(separating = false), startOnLeft = true))
    }
}
