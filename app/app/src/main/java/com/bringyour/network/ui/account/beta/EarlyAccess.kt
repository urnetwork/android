package com.bringyour.network.ui.account.beta

/*
 * The Burner and Bot beta's state for the signed-in account, as the plan read
 * carries it: `early_access.sidecar` on GET /subscription/balance (the beta
 * handoff's §4.1 "Plan field" and §5; mmm/SIDECAR-BETA.md §2 step 5 and §3
 * "Place in line"). The sdk parses it into its beta snapshot
 * (EarlyAccessSnapshot), which only narrows what the server sent; this is that
 * snapshot as the app's screens and gates read it, with no sdk type in it, so
 * JVM tests build every state by hand (SdkBetaSdk converts).
 *
 * The field is absent while the program is absent or off on the server: then
 * the beta shows nowhere (owner decision Q3, built dark).
 */

/** What the plan read says about the account (the sdk's EarlyAccessView*). */
enum class EarlyAccessView {
    // the plan carries no program: requests are not open (Q3), an older
    // server, or no plan read yet
    HIDDEN,

    // a guest account, which cannot ask (Q18)
    GUEST,

    // not on the list: Request beta
    REQUEST,

    // on the waitlist
    WAITING,

    // on the waitlist while adding people is paused
    PAUSED,

    // in the beta: the only state that turns Burner and Bot on (Q1)
    ADMITTED,
}

/**
 * Why adding people is paused: one of the server's approved keys, never free
 * text (spec §3 "The pause"; G13). A key this build does not know is no reason
 * it may name.
 */
enum class BetaPauseReason(val key: String) {
    CAPACITY("capacity"),
    FIXING("fixing"),
    REVIEW("review");

    companion object {
        fun fromKey(key: String): BetaPauseReason? = entries.firstOrNull { it.key == key }
    }
}

/**
 * The account's place in line (SB-3): 1 plus the waitlisted rows ahead of it,
 * and how many are waiting. Real counts from the server, shown as they come:
 * never rounded, padded or estimated (G3), and no countdown or date is derived
 * from them (G2).
 */
data class BetaPlace(
    val position: Long,
    val waiting: Long,
) {
    /**
     * Where the marker sits on the bar from the front of the line (0) to the
     * newest request (1). Place 1 is the front and the last place the newest.
     */
    val barFraction: Float
        get() = if (waiting <= 1L) {
            0f
        } else {
            ((position - 1L).toFloat() / (waiting - 1L).toFloat()).coerceIn(0f, 1f)
        }

    companion object {
        /**
         * The place to show, or null when the pair does not fit (a count
         * missing, or a waiting count read before the account's own request
         * reached it): then neither figure shows, and neither is adjusted.
         */
        fun of(position: Long, waiting: Long): BetaPlace? =
            if (1L <= position && position <= waiting) BetaPlace(position, waiting) else null
    }
}

/**
 * `early_access.sidecar` for one account, read. The sdk only ever narrows what
 * the server sent: the links only while admitted and only as https addresses,
 * the place only while waitlisted, a pause reason only from the closed set.
 */
data class EarlyAccessState(
    val view: EarlyAccessView,
    // when the account asked, unix milliseconds; 0 when not on the list or unreadable
    val requestTimeMillis: Long = 0L,
    // while waitlisted, when the two counts fit
    val place: BetaPlace? = null,
    // adding is paused, and the reason when it is one this build knows
    val paused: Boolean = false,
    val pauseReason: BetaPauseReason? = null,
    // a member's links, "" for each one not sent; always "" when not admitted
    val testflightUrl: String = "",
    val playUrl: String = "",
    val desktopUrl: String = "",
    // The plan may explicitly select no one today. Preserve zero as a count.
    val dailyAdmit: Long? = null,
) {
    val isAdmitted: Boolean
        get() = view == EarlyAccessView.ADMITTED

    val isWaitlisted: Boolean
        get() = view == EarlyAccessView.WAITING || view == EarlyAccessView.PAUSED

    companion object {
        val HIDDEN = EarlyAccessState(EarlyAccessView.HIDDEN)
    }
}

/** The program the app's beta belongs to (the plan field's key and the routes' `program`). */
const val EARLY_ACCESS_PROGRAM_SIDECAR = "sidecar"
