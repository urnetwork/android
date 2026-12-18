package com.bringyour.network.ui.shared.viewmodels

/**
 * Whether the overlay celebrates a purchase the server confirmed now, or once
 * the screen that must be read first is put away. A coin payment with a
 * refund code ends on a paid confirmation that shows the code, which the
 * buyer must keep (the payment is unlinked from its account once final, and
 * the code is then the only way to a refund): its balance refresh and the
 * server's confirmation run at once, and only the celebration waits for Done.
 * Every other purchase celebrates as it always did.
 *
 * Main-thread confined, as the confirmation is (PurchaseConfirmation).
 */
internal class PurchaseCelebrationHold {
    private var held = false
    private var pending = false

    /** The purchase about to be confirmed shows something to read first: its celebration waits. */
    fun hold() {
        held = true
        pending = false
    }

    /** The server confirmed a purchase: true to celebrate now; false while held, until [release]. */
    fun confirmed(): Boolean {
        if (held) {
            pending = true
            return false
        }
        return true
    }

    /**
     * What held the celebration was put away. True to celebrate now: the
     * server confirmed meanwhile and [celebrate] (Done; not a sign-out, which
     * drops it). A confirmation still to come celebrates as it lands.
     */
    fun release(celebrate: Boolean): Boolean {
        val now = held && pending && celebrate
        held = false
        pending = false
        return now
    }
}
