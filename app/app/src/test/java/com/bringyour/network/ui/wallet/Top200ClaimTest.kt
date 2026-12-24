package com.bringyour.network.ui.wallet

import com.bringyour.network.R
import com.bringyour.network.ui.leaderboard.ProtocolLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Top 200 claim's words (top200ClaimWords) with what each takes, the one
 * notification's rules (Top200Reminder), and which tile shows a spot. Every id
 * having its words is read from the source by test-top200-claim_test.go.
 */
class Top200ClaimTest {

    private val dateText: (Long) -> String = { "at $it" }

    private fun words(id: String, claim: Top200ClaimUi = Top200ClaimUi()) = top200ClaimWords(id, claim, dateText)

    @Test
    fun theTextsTakeWhatTheSnapshotSaysTheyTake() {
        val claim = Top200ClaimUi(
            dateMillis = 7,
            deviceDateMillis = 8,
            amountText = "0.000512",
            soldText = "5 SN25α",
            receivedText = "0.0139 TAO",
            ready = 2,
            chosen = 6,
            bound = 1,
        )
        assertEquals(SnapshotWords.Line(R.string.top200_claim_window_body, listOf("at 7")), words("top200_claim_window_body", claim))
        // this device's date is its own, never the claim's
        assertEquals(SnapshotWords.Line(R.string.top200_claim_device_joining, listOf("at 8")), words("top200_claim_device_joining", claim))
        assertEquals(SnapshotWords.Line(R.string.top200_claim_device_left, listOf("at 8")), words("top200_claim_device_left", claim))
        assertEquals(SnapshotWords.Line(R.string.top200_claim_funds_body, listOf("0.000512")), words("top200_claim_funds_body", claim))
        assertEquals(
            SnapshotWords.Line(R.string.top200_claim_convert_all_body, listOf("5 SN25α", "0.0139 TAO", "0.000512")),
            words("top200_claim_convert_all_body", claim),
        )
        assertEquals(SnapshotWords.Line(R.string.top200_claim_devices_body, listOf(2L, 6L)), words("top200_claim_devices_body", claim))
        assertEquals(SnapshotWords.Counted(R.plurals.top200_claim_done_body, 1), words("top200_claim_done_body", claim))
        assertEquals(SnapshotWords.Line(R.string.claim_your_spot), words("claim_your_spot", claim))
    }

    @Test
    fun anEmptyOrUnknownIdDrawsNothing() {
        assertNull(words(""))
        assertNull(words("top200_claim_of_a_later_sdk"))
    }

    @Test
    fun onlyATileThatOffersOrHoldsASpotShowsOne() {
        val projected = Top200TileState.Projected(
            position = 143,
            margin = 0.2,
            label = ProtocolLabel.ESTIMATE,
            bindingOpen = true,
            borderline = false,
        )
        assertTrue(top200TileShowsSpot(projected))
        assertFalse(top200TileShowsSpot(projected.copy(bindingOpen = false)))
        assertFalse(top200TileShowsSpot(Top200TileState.Hidden))
        assertTrue(
            top200TileShowsSpot(
                Top200TileState.Claimed(position = 180, margin = 0.04, label = null, fleets = listOf(), bindingOpen = false, nearLine = false)
            )
        )
    }

    // ---- the one notification

    private class FakePlatform : Top200ReminderPlatform {
        override var scheduledAtMillis = 0L
        val calls = mutableListOf<String>()
        override fun schedule(atMillis: Long) {
            calls.add("schedule $atMillis")
        }
        override fun cancel() {
            calls.add("cancel")
        }
        fun takeCalls(): List<String> = calls.toList().also { calls.clear() }
    }

    private val platform = FakePlatform()

    // a new one each time, as after a restart: what it knows is kept with the app
    private val reminder get() = Top200Reminder(platform)

    @Test
    fun thereIsOneNotificationForTheMomentSaidLast() {
        reminder.apply(known = true, atMillis = 100)
        assertEquals(listOf("cancel", "schedule 100"), platform.takeCalls())
        assertTrue(reminder.isScheduled(100))

        // every snapshot says it again: neither scheduled nor posted twice
        reminder.apply(known = true, atMillis = 100)
        assertEquals(listOf<String>(), platform.takeCalls())

        // a later moment replaces it, shown or not, and the earlier work posts nothing
        reminder.apply(known = true, atMillis = 200)
        assertEquals(listOf("cancel", "schedule 200"), platform.takeCalls())
        assertFalse(reminder.isScheduled(100))
        assertTrue(reminder.isScheduled(200))

        // 0 takes it back
        reminder.apply(known = true, atMillis = 0)
        assertEquals(listOf("cancel"), platform.takeCalls())
        assertFalse(reminder.isScheduled(200))
        assertFalse(reminder.isScheduled(0))
    }

    @Test
    fun aSnapshotThatDoesNotKnowLeavesItAlone() {
        reminder.apply(known = true, atMillis = 100)
        platform.takeCalls()
        reminder.apply(known = false, atMillis = 0)
        reminder.apply(known = false, atMillis = 300)
        assertEquals(listOf<String>(), platform.takeCalls())
        assertTrue(reminder.isScheduled(100))
    }

    @Test
    fun aSignOutTakesItBackAndTheSameClaimGetsItAgain() {
        reminder.apply(known = true, atMillis = 100)
        platform.takeCalls()
        reminder.withdraw()
        assertEquals(listOf("cancel"), platform.takeCalls())
        assertFalse(reminder.isScheduled(100))
        reminder.apply(known = true, atMillis = 100)
        assertEquals(listOf("cancel", "schedule 100"), platform.takeCalls())
    }
}
