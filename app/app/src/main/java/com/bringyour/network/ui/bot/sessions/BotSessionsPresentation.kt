package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.ui.components.FOLD_PANE_MIN_DP
import com.bringyour.network.ui.components.WindowFold
import com.bringyour.network.ui.components.WindowRegion
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class BotSessionsPresentationSettings(
    val plainResultLimit: Int = 12,
    val recencyResultLimit: Int = 100,
    val recentDayCount: Long = 7,
)

internal sealed interface BotSessionsPeriod {
    data object Today : BotSessionsPeriod
    data object Yesterday : BotSessionsPeriod
    data object PastWeek : BotSessionsPeriod
    data object Earlier : BotSessionsPeriod
    data class Date(val date: LocalDate) : BotSessionsPeriod
}

internal data class BotSessionsGroup(val period: BotSessionsPeriod?, val rows: List<BotSessionMatch>) {
    val key: String get() = "group:${rows.first().runId}"
    val canCollapse: Boolean get() = period == BotSessionsPeriod.PastWeek || period == BotSessionsPeriod.Earlier

    fun showsRows(compact: Boolean, userExpanded: Boolean, anchorGroup: String?): Boolean =
        !compact || !canCollapse || userExpanded || key == anchorGroup
}

/** Group adjacent runs only, preserving every returned position. */
internal fun botSessionsGroups(
    rows: List<BotSessionMatch>,
    today: LocalDate,
    zone: ZoneId,
    settings: BotSessionsPresentationSettings = BotSessionsPresentationSettings(),
): List<BotSessionsGroup> {
    if (rows.isEmpty()) return emptyList()
    if (rows.size <= settings.plainResultLimit) return listOf(BotSessionsGroup(null, rows))
    val oldestRecentDay = today.minusDays(settings.recentDayCount - 1)
    val yesterday = today.minusDays(1)
    val groups = mutableListOf<BotSessionsGroup>()
    var first = 0
    var period: BotSessionsPeriod? = null
    for ((index, row) in rows.withIndex()) {
        val date = Instant.ofEpochMilli(row.lastMillis).atZone(zone).toLocalDate()
        val nextPeriod = when {
            rows.size > settings.recencyResultLimit || date > today -> BotSessionsPeriod.Date(date)
            date == today -> BotSessionsPeriod.Today
            date == yesterday -> BotSessionsPeriod.Yesterday
            date >= oldestRecentDay -> BotSessionsPeriod.PastWeek
            else -> BotSessionsPeriod.Earlier
        }
        if (nextPeriod == period) continue
        if (index > first) groups.add(BotSessionsGroup(period, rows.subList(first, index)))
        first = index
        period = nextPeriod
    }
    groups.add(BotSessionsGroup(period, rows.subList(first, rows.size)))
    return groups
}

internal fun BotSessionMatch.isSelected(selection: BotSessionsSelection?): Boolean =
    selection != null && runId == selection.runId && agentId == selection.agentId

/** A single pane within the shell's already measured content, leaving its navigation outside. */
internal fun botSessionsPane(
    viewport: WindowRegion,
    fold: WindowFold?,
    startOnLeft: Boolean,
): WindowRegion {
    if (fold == null || !fold.separating) return viewport
    val start = if (fold.vertical) viewport.left else viewport.top
    val end = if (fold.vertical) viewport.right else viewport.bottom
    val before = (fold.start - start).coerceIn(0f, end - start)
    val after = (end - fold.end).coerceIn(0f, end - start)
    val preferBefore = fold.vertical && startOnLeft
    val useBefore = when {
        preferBefore && before >= FOLD_PANE_MIN_DP -> true
        !preferBefore && after >= FOLD_PANE_MIN_DP -> false
        else -> before >= after
    }
    return when {
        fold.vertical && useBefore -> viewport.copy(right = start + before)
        fold.vertical -> viewport.copy(left = end - after)
        useBefore -> viewport.copy(bottom = start + before)
        else -> viewport.copy(top = end - after)
    }
}
