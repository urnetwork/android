package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The host's copy of a core event: its kind and generation, and only the
 * fields the event sets, under the sdk's JSON names.
 */
class SidecarHostEventTest {

    @Test
    fun onlyTheFieldsTheEventSetsAreKept() {
        val event = sidecarHostEventOf(
            kind = "mail_send",
            generation = 3,
            values = listOf(
                SidecarHostEvent.FIELD_SEND_ID to "0a0b0c0d-0e0f-4a1b-8c2d-3e4f5a6b7c8d",
                SidecarHostEvent.FIELD_STATE to "",
                SidecarHostEvent.FIELD_REPO_ID to null,
                SidecarHostEvent.FIELD_COUNT to sidecarEventNumber(0),
            ),
        )

        assertEquals("mail_send", event.kind)
        assertEquals(3L, event.generation)
        assertEquals(
            mapOf(SidecarHostEvent.FIELD_SEND_ID to "0a0b0c0d-0e0f-4a1b-8c2d-3e4f5a6b7c8d"),
            event.fields,
        )
    }

    @Test
    fun aKindTheAppDoesNotKnowIsPassedAlong() {
        val event = sidecarHostEventOf(
            kind = "a_newer_alarm",
            generation = 1,
            values = listOf(SidecarHostEvent.FIELD_REPO_ID to "9d8c7b6a-5f4e-4d3c-8b2a-1f0e9d8c7b6a"),
        )
        assertEquals("a_newer_alarm", event.kind)
        assertEquals("9d8c7b6a-5f4e-4d3c-8b2a-1f0e9d8c7b6a", event.fields[SidecarHostEvent.FIELD_REPO_ID])
    }

    @Test
    fun theFirstValueOfANameWins() {
        val event = sidecarHostEventOf(
            kind = SidecarHostEvent.KIND_STATE,
            generation = 2,
            values = listOf(
                SidecarHostEvent.FIELD_STATE to "online",
                SidecarHostEvent.FIELD_STATE to "offline",
            ),
        )
        assertEquals("online", event.fields[SidecarHostEvent.FIELD_STATE])
    }

    @Test
    fun aZeroNumberIsUnset() {
        assertNull(sidecarEventNumber(0))
        assertEquals("1733212800000", sidecarEventNumber(1733212800000))
        assertEquals("-1", sidecarEventNumber(-1))
    }
}
