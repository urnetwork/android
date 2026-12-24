package com.bringyour.network.ui.burner.mail

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What Trash says of messages that stay past their 30 days: the table of every app (PORTING.md's, tp-net). */
class MailTrashWordsTest {

    private fun here(state: String) = mailTrashWords(MailTrash(state))
    private fun named(state: String) = mailTrashWords(MailTrash(state, elsewhere = true, deviceName = "Desk"))
    private fun unnamed(state: String) = mailTrashWords(MailTrash(state, elsewhere = true))

    @Test
    fun aClockAndAConnectionAreADevicesOwn() {
        assertEquals(R.string.burner_trash_clock, here(Sdk.SidecarMailTrashClock))
        assertEquals(R.string.burner_trash_clock_device, named(Sdk.SidecarMailTrashClock))
        assertEquals(R.string.burner_trash_clock_other, unnamed(Sdk.SidecarMailTrashClock))
        assertEquals(R.string.burner_trash_offline, here(Sdk.SidecarMailTrashOffline))
        assertEquals(R.string.burner_trash_offline_device, named(Sdk.SidecarMailTrashOffline))
        assertEquals(R.string.burner_trash_offline_other, unnamed(Sdk.SidecarMailTrashOffline))
    }

    @Test
    fun theOtherReasonsReadTheSameEverywhere() {
        val words = mapOf(
            Sdk.SidecarMailTrashBusy to R.string.burner_trash_busy,
            Sdk.SidecarMailTrashQueued to R.string.burner_trash_queued,
            Sdk.SidecarMailTrashUnreadable to R.string.burner_trash_unreadable,
            Sdk.SidecarMailTrashFailed to R.string.burner_trash_failed,
            "new_state" to R.string.burner_trash_failed,
        )
        for ((state, id) in words) {
            assertEquals(state, listOf(id, id, id), listOf(here(state), named(state), unnamed(state)))
        }
    }

    @Test
    fun anEmptiedTrashSaysNoReason() {
        assertNull(here(Sdk.SidecarMailTrashEmptied))
        assertNull(named(Sdk.SidecarMailTrashEmptied))
    }
}
