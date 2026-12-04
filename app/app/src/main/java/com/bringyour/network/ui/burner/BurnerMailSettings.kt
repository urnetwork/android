package com.bringyour.network.ui.burner

/**
 * What the mail screens (B3, B4, B12, B20) are held to (QD-702: no limit is a
 * constant). Their defaults are [default]'s alone.
 */
data class BurnerMailSettings(
    // how the screens hold the sdk's mail, and the counts they share with
    // Burner's home
    val home: BurnerHomeSettings,
    // the messages asked for at a time: 50, the core's own page
    val pageCount: Int,
    // the most messages read again at once when the mail changes: 300. What
    // the person scrolled to past them keeps what it last showed
    val rereadMaxCount: Int,
    // how close to the end of what is loaded the next page is asked for: 10
    val loadAheadCount: Int,
    // the pages with none of a list's mail that are read one after another
    // before the person is asked to go on: 4, each a bounded read of the
    // mailbox
    val emptyPageMaxCount: Int,
    // the days that read as this week: 7
    val weekDayCount: Int,
    // the filter's score for certain: 1,000, since the core scores in
    // thousandths
    val spamScoreWhole: Int,
    // how long a notice of a change, with its undo, shows: 6 s, longer where
    // the person's accessibility settings ask for it
    val noticeMillis: Long,
    // the longest address on the web a tap opens: 2,048 characters
    val linkMaxCharCount: Int,
    // the colors behind a sender's initial: 8
    val senderColorCount: Int,
) {
    companion object {
        fun default() = BurnerMailSettings(
            home = BurnerHomeSettings.default(),
            pageCount = 50,
            rereadMaxCount = 300,
            loadAheadCount = 10,
            emptyPageMaxCount = 4,
            weekDayCount = 7,
            spamScoreWhole = 1_000,
            noticeMillis = 6_000,
            linkMaxCharCount = 2_048,
            senderColorCount = 8,
        )
    }
}

/**
 * How Burner splits a wide window (BurnerPanes.kt). Its defaults are
 * [default]'s alone; the widths two panes keep are the app's own
 * (AdaptiveLayout.kt).
 */
data class BurnerPaneSettings(
    // the narrowest window that shows all three: 1,040 dp, the rail beside a
    // home and a list of 300 dp each and a message of 360 dp
    val threePaneMinWidthDp: Float,
    // the home's width in three panes
    val homeWidthDp: Float,
    // the list's share of what the home leaves, and its bounds
    val listFraction: Float,
    val listMinWidthDp: Float,
    val listMaxWidthDp: Float,
) {
    companion object {
        fun default() = BurnerPaneSettings(
            threePaneMinWidthDp = 1_040f,
            homeWidthDp = 300f,
            listFraction = 0.4f,
            listMinWidthDp = 300f,
            listMaxWidthDp = 400f,
        )
    }
}
