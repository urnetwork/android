package com.bringyour.network.ui.bot.files

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The editor's tabs reach the next stop of four columns, and the cursor finds its place in the file's own text. */
class BotFileTabsTest {
    private fun shown(text: String) = BotFileTabsShown { _, from, to -> to - from }.filter(AnnotatedString(text))

    @Test
    fun aTabGoesToTheNextStopOfItsLine() {
        assertEquals("    abc x   y", shown("\tabc\tx\ty").text.text)
        assertEquals("abcd    x", shown("abcd\tx").text.text)
        // the next line counts from its own start
        assertEquals("func f {\n    if x {\n        y()\n    }", shown("func f {\n\tif x {\n\t\ty()\n\t}").text.text)
        assertEquals("no tab", shown("no tab").text.text)
        assertEquals("a   ", shown("a\t").text.text)
    }

    @Test
    fun aWideLetterCountsAsWideAsItIs() {
        val wide = BotFileTabsShown { _, from, to -> 2 * (to - from) }
        assertEquals("\u6f22  x", wide.filter(AnnotatedString("\u6f22\tx")).text.text)
    }

    @Test
    fun everyPlaceOfTheTextIsFoundAgain() {
        val text = "-\treturn 1\n+\t\treturn 2\n\t"
        val shown = shown(text)
        val map = shown.offsetMapping
        var before = -1
        for (offset in 0..text.length) {
            val at = map.originalToTransformed(offset)
            assert(before < at) { "$offset is at $at, after $before" }
            assertEquals(offset, map.transformedToOriginal(at))
            if (offset < text.length && text[offset] != '\t') assertEquals(text[offset], shown.text.text[at])
            before = at
        }
        assertEquals(shown.text.length, map.originalToTransformed(text.length))
        assertEquals(text.length, map.transformedToOriginal(shown.text.length))
    }

    @Test
    fun aTapInsideATabGoesToItsNearerEnd() {
        val map = shown("\tx").offsetMapping
        assertEquals(listOf(0, 0, 1, 1, 1, 2), (0..5).map(map::transformedToOriginal))
    }

    @Test
    fun oneTextIsWorkedOutOnce() {
        val shown = BotFileTabsShown { _, from, to -> to - from }
        assertSame(shown.filter(AnnotatedString("\ta")), shown.filter(AnnotatedString("\ta")))
    }

    @Test
    fun aFileFullOfTabsIsDrawnAsThePlatformDoes() {
        val text = "\ta\n".repeat(5_001)
        assertNull(botFileTabs(text))
        assertEquals(text, shown(text).text.text)
    }
}
