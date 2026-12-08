package com.bringyour.network.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hotspot proxy screen's edits shown at once (the notify on join switch)
 * against the controller's readings, now made off the main thread
 * (HotspotProxyEdits, factury crash/android A12): a reading that started
 * before the edit would show the switch as it was, so it is not published;
 * the reading asked after the edit is.
 */
class HotspotProxyEditsTest {
    @Test
    fun aReadingWithNoEditSinceIsPublished() {
        val edits = HotspotProxyEdits()
        assertTrue(edits.current(edits.take()))
    }

    @Test
    fun aReadingThatStartedBeforeAnEditIsNotPublished() {
        val edits = HotspotProxyEdits()
        val before = edits.take()
        edits.edited()
        assertFalse(edits.current(before))
        // the reading the edit asks for
        assertTrue(edits.current(edits.take()))
    }

    @Test
    fun everyEditSinceTheReadingStartedCounts() {
        val edits = HotspotProxyEdits()
        val reading = edits.take()
        edits.edited()
        edits.edited()
        assertFalse(edits.current(reading))
        val after = edits.take()
        assertTrue(edits.current(after))
        edits.edited()
        assertFalse(edits.current(after))
    }
}
