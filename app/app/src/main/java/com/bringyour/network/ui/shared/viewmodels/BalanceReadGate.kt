package com.bringyour.network.ui.shared.viewmodels

/**
 * The subscription balance read in flight and its deadline
 * (SubscriptionBalanceViewModel.fetchSubscriptionBalance). The same rule as
 * the sdk's SubscriptionBalanceViewController, which this view model does not
 * read through, and the desktop apps' BalanceReadGate.
 *
 * One read is in flight at a time; a caller that asks meanwhile shares it. The
 * view model used to mark it with a flag that only the read's answer cleared,
 * so a read whose answer never came back (a callback the sdk dropped) kept
 * every later read out, both polls and Try again included, and the balance
 * figures loaded for the session (monitor alert 213).
 *
 * Now each read has a number and a deadline, [DEADLINE_MILLIS]: a read still
 * out at its deadline is given up as failed, so the figures show the failure
 * with Try again and the next read may start. Its answer can still arrive: a
 * balance is applied when it is newer than any applied, and a failure is
 * dropped, since the deadline already said so. Pure, for the jvm unit tests.
 */
class BalanceReadGate {

    /** What the view model does with a read's answer. */
    enum class Answer {
        /** The read in flight answered, or a balance newer than any applied. */
        Apply,

        /** A failure of a read given up at its deadline, or an older balance. */
        Drop,
    }

    private var lastBegun = 0L
    private var inFlightRead = 0L
    private var lastApplied = 0L

    /** A read starts: its number, or 0 while one is in flight, whose answer serves this caller too. */
    @Synchronized
    fun begin(): Long {
        if (inFlightRead != 0L) return 0L
        lastBegun += 1
        inFlightRead = lastBegun
        return inFlightRead
    }

    val inFlight: Boolean
        @Synchronized get() = inFlightRead != 0L

    /**
     * Read [read]'s deadline passed. True when it was still in flight: it is
     * given up as failed, and the next read may begin. False once it answered.
     */
    @Synchronized
    fun expire(read: Long): Boolean {
        if (read == 0L || read != inFlightRead) return false
        inFlightRead = 0L
        return true
    }

    /** Read [read] answered, [ok] with a balance. */
    @Synchronized
    fun answered(read: Long, ok: Boolean): Answer {
        val current = read != 0L && read == inFlightRead
        if (current) inFlightRead = 0L
        if (!ok) return if (current) Answer.Apply else Answer.Drop
        if (read <= lastApplied) return Answer.Drop
        lastApplied = read
        return Answer.Apply
    }

    companion object {
        /** How long a balance read may go unanswered before it counts as failed: 20 s and then a verdict. */
        const val DEADLINE_MILLIS = 20_000L
    }
}
