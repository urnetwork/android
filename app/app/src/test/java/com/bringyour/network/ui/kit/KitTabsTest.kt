package com.bringyour.network.ui.kit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tabs go on to the next stop of four columns. With the platform's own stops,
 * 20 pixels apart, the indent of a changed line went lost behind its sign:
 * "+return n < maxCount" for a line that is indented.
 */
class KitTabsTest {
    /** Each tab's column span in [text], with characters ten pixels wide. */
    private fun columns(text: String): List<Pair<Int, Int>> {
        val widths = FloatArray(text.length) { if (text[it] == '\t') 3f else 10f }
        val tabs = kitTabs(text, widths, 40f, 15f)
        // the widths that lines are broken by are those that are drawn
        for (tab in tabs) assertEquals(widths[tab.start], kotlin.math.ceil(tab.ems * 15f), 0.001f)
        return tabs.map { tab ->
            val line = text.lastIndexOf('\n', tab.start - 1) + 1
            val from = (line until tab.start).sumOf { widths[it].toInt() }
            from / 10 to (from + (tab.start until tab.end).sumOf { widths[it].toInt() }) / 10
        }
    }

    @Test
    fun anIndentAfterTheSignOfALineCanBeSeen() {
        assertEquals(listOf(1 to 4), columns("+\treturn n < maxCount"))
        assertEquals(listOf(1 to 8), columns("+\t\treturn true"))
        // and a line that has none begins right after its sign
        assertEquals(listOf(1 to 4, 1 to 8), columns("-func f() {\n-\tif x {\n-\t\ty()\n-}"))
    }

    @Test
    fun aTabInALineGoesToTheNextStop() {
        assertEquals(listOf(0 to 4, 7 to 8, 9 to 12), columns("\tabc\tx\ty"))
        // one that stands at a stop goes on to the next
        assertEquals(listOf(4 to 8), columns("abcd\tx"))
    }

    @Test
    fun aTabBeforeTheEndOfALineTakesNoRoom() {
        assertEquals(listOf(3 to 3, 3 to 3, 0 to 0), columns("abc\t\nabc\t \n\t"))
    }

    @Test
    fun aTextWithoutTabsKeepsItsWidths() {
        val widths = floatArrayOf(10f, 11f, 12f)
        assertTrue(kitTabs("a b", widths, 40f, 15f).isEmpty())
        assertArrayEquals(floatArrayOf(10f, 11f, 12f), widths, 0f)
    }
}
