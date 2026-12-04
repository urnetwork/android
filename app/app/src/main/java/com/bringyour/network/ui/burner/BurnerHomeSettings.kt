package com.bringyour.network.ui.burner

/**
 * What Burner's home is held to (QD-702: no limit is a constant). Its
 * defaults are [default]'s alone.
 */
data class BurnerHomeSettings(
    // how long typing rests before a name is checked: 400 ms, about a check a
    // word, since each check reads the network's addresses
    val checkDelayMillis: Long,
    // the longest name before the @ the app suggests: 64, the sdk's own bound
    val localPartMaxCharCount: Int,
    // the sdk's mail attaches a moment after the Sidecar opens, and no call
    // says when (AN-51): tried again each second, 10 times, before the screen
    // says mail is not ready
    val mailRetryMillis: Long,
    val mailRetryMaxCount: Int,
    // how often the indexer's line is read again while the screen shows,
    // since the sdk tells no change of it (AN-54): each minute
    val statusRefreshMillis: Long,
    // how long a code from a message counts as live: 10 minutes, since the
    // sdk gives it no expiry
    val mailCodeLiveMillis: Long,
    // the soonest the codes are read again after an answer: 1 s, so a clock
    // that disagrees with the sdk's never makes the screen read without rest
    val codeRereadMinMillis: Long,
    // how long after a failed read of the codes they are read again: 15 s
    val codeRetryMillis: Long,
    // how often a code's countdown is drawn again: 1 s
    val codeTickMillis: Long,
    // how long a code's chip says it was copied: 2 s
    val copiedShownMillis: Long,
    // the live codes on one category's row: 3
    val categoryCodeMaxCount: Int,
    // the sites named on one category's row: 2, the rest counted
    val categorySiteMaxCount: Int,
    // the people named on one group's row, you among them: 3, the rest counted
    val groupPeopleMaxCount: Int,
    // the largest unread count shown: past it the count reads "999+"
    val unreadMaxCount: Int,
) {
    companion object {
        fun default() = BurnerHomeSettings(
            checkDelayMillis = 400,
            localPartMaxCharCount = 64,
            mailRetryMillis = 1_000,
            mailRetryMaxCount = 10,
            statusRefreshMillis = 60_000,
            mailCodeLiveMillis = 10 * 60_000,
            codeRereadMinMillis = 1_000,
            codeRetryMillis = 15_000,
            codeTickMillis = 1_000,
            copiedShownMillis = 2_000,
            categoryCodeMaxCount = 3,
            categorySiteMaxCount = 2,
            groupPeopleMaxCount = 3,
            unreadMaxCount = 999,
        )
    }
}
