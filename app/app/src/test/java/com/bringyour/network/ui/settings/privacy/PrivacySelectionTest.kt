package com.bringyour.network.ui.settings.privacy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Only the visible selected range reaches a preview. */
class PrivacySelectionTest {
    @Test
    fun forwardAndReverseSelectionsPreserveUnicode() {
        val expected = "démo🪴".toByteArray()
        val source = "X𝄞démo🪴Y"
        assertArrayEquals(expected, selectedBytes(source, 3, 9))
        assertArrayEquals(expected, selectedBytes(source, 9, 3))
    }

    @Test
    fun emptyMissingAndTruncatedRangesDoNotSubmit() {
        val source = "x𝄞z"
        assertNull(selectedBytes(source, 0, 0))
        assertNull(selectedBytes(source, -1, 3))
        assertNull(selectedBytes(source, 2, 3))
        assertNull(selectedBytes(source, 0, 2))
        assertNull(selectedBytes(source, 0, 5))
    }
}
