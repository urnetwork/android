package com.bringyour.network.ui.bot

/**
 * What the Bot's run screen (T1) is held to (QD-702: no limit is a constant).
 * Its defaults are [default]'s alone.
 *
 * The terminal is a window on the run, held in memory while the screen's
 * Sidecar is open: the run's record is the Harness's (its history, T9), and
 * what an event marks keep: false (a search's results) is never written
 * anywhere by the app.
 */
internal data class BotRunSettings(
    // the entries one session's terminal holds: 400. Past it the oldest go,
    // with a line saying earlier output is not shown here
    val terminalEntryMaxCount: Int,
    // the sessions whose terminals are held while the screen is open: 8, the
    // current one always among them
    val terminalSessionMaxCount: Int,
    // a tool card's output lines shown before Show more: 3, the "few lines"
    // the design collapses a card past (DESIGN-UI.md T1)
    val toolCollapsedLineCount: Int,
    // the output lines a card keeps, its last ones: 200 (sidecar's
    // TerminalToolOutputLineCount keeps fewer on a terminal)
    val toolOutputMaxLineCount: Int,
    // a diff's lines a card keeps: 200
    val diffMaxLineCount: Int,
    // the characters of a tool call's one-line summary: 120, the terminal
    // renderer's TerminalSummaryCharCount
    val toolSummaryMaxCharCount: Int,
    // the characters one assistant block or prompt holds: 64 KiB of text. A
    // longer one keeps its end, the part still being written
    val blockMaxCharCount: Int,
    // the thinking lines shown before they fold: 3, the renderer's
    // TerminalThinkingLineCount
    val thinkingShownLineCount: Int,
    // the search results a web_search card shows: 10
    val searchResultMaxCount: Int,
    // the person's message: 16 KiB of text, past which Send waits
    val promptMaxCharCount: Int,
    // the share of the model's window at which the session pill warns: 90%,
    // the share Q-UI-37 compacts at (the core compacts at its own reserve
    // until AN-14)
    val contextWarnPercent: Int,
    // a plan's size tiers (DESIGN-UI.md "Size tiers", Q-UI-93): through 12
    // steps a plan card shows its whole checklist and the bar a segment for
    // each step; from 13 a card shows only the steps that changed; past 100
    // steps no card shows, and the bar is one
    val workTiers: BotWorkTierSettings,
) {
    companion object {
        fun default() = BotRunSettings(
            terminalEntryMaxCount = 400,
            terminalSessionMaxCount = 8,
            toolCollapsedLineCount = 3,
            toolOutputMaxLineCount = 200,
            diffMaxLineCount = 200,
            toolSummaryMaxCharCount = 120,
            blockMaxCharCount = 64 * 1024,
            thinkingShownLineCount = 3,
            searchResultMaxCount = 10,
            promptMaxCharCount = 16 * 1024,
            contextWarnPercent = 90,
            workTiers = BotWorkTierSettings(),
        )
    }
}
