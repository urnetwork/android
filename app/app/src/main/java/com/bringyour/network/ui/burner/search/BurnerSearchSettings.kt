package com.bringyour.network.ui.burner.search

import com.bringyour.network.ui.burner.BurnerMailSettings

/**
 * What Burner's search (B5) is held to (QD-702: no limit is a constant). Its
 * defaults are [default]'s alone.
 */
data class BurnerSearchSettings(
    // how the screen holds the sdk's mail, and how a message reads in a row
    val mail: BurnerMailSettings,
    // how long typing rests before the search runs: 300 ms
    val typingRestMillis: Long,
    // the longest text the field takes: 512 characters. The core takes at
    // most 512 bytes and 16 terms once it has normalized a query (§16.10),
    // and refuses more
    val textMaxCharCount: Int,
    // the hits asked for at a time: 50, §18.5's page
    val pageCount: Int,
    // the most results held in memory for one search
    val resultMaxCount: Int,
    // where recent messages landed, read once as the screen opens, whatever
    // is searched for (I-19): 500 at a time, at most 8 times, or back 62 days,
    // past the two buckets a phone keeps (R-MAIL-17's 30 to 60 days)
    val landingPageCount: Int,
    val landingPageMaxCount: Int,
    val landingDayCount: Int,
    // the categories whose name or sites match, shown above the mail: 3
    val categoryMaxCount: Int,
    // the time ranges offered: the last 7, 30 and 365 days
    val weekDayCount: Int,
    val monthDayCount: Int,
    val yearDayCount: Int,
    // how often the indexers are read again while the screen shows, since
    // the sdk tells no change of them (AN-54): each minute
    val indexerRefreshMillis: Long,
) {
    companion object {
        fun default() = BurnerSearchSettings(
            mail = BurnerMailSettings.default(),
            typingRestMillis = 300,
            textMaxCharCount = 512,
            pageCount = 50,
            resultMaxCount = 500,
            landingPageCount = 500,
            landingPageMaxCount = 8,
            landingDayCount = 62,
            categoryMaxCount = 3,
            weekDayCount = 7,
            monthDayCount = 30,
            yearDayCount = 365,
            indexerRefreshMillis = 60_000,
        )
    }
}
