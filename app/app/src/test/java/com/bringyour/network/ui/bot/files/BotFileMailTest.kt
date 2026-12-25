package com.bringyour.network.ui.bot.files

import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The line that says which email a file was found by (UI-155). */
class BotFileMailTest {
    private fun bold(line: String, words: String, vararg marks: IntRange) =
        markedWords(line, words, marks.toList()).let { marked ->
            marked.spanStyles.filter { it.item.fontWeight == FontWeight.Bold }.map { marked.text.substring(it.start, it.end) }
        }

    @Test
    fun whatWasSearchedForIsBoldWhereverTheLanguagePutsTheWords() {
        assertEquals(listOf("hotel"), bold("Dana wrote “the hotel by the river” on Dec 14", "the hotel by the river", 4 until 9))
        assertEquals(listOf("hotel", "river"), bold("14. Dez.: „the hotel by the river“ von Dana", "the hotel by the river", 4 until 9, 17 until 22))
    }

    // the sender's name stands before the words, and can be made of the same ones
    @Test
    fun theSendersNameIsNeverBold() {
        val marked = markedWords("river wrote “river”", "river", listOf(0 until 5))
        assertEquals(listOf(13), marked.spanStyles.filter { it.item.fontWeight == FontWeight.Bold }.map { it.start })
    }

    @Test
    fun marksThatDontFitTheWordsAreLeftOut() {
        assertEquals(listOf<String>(), bold("Dana wrote “hi” on Dec 14", "hi", 1 until 40, -3 until 1))
    }

    @Test
    fun aMailIsNeverPrinted() {
        assertFalse(BotFileMail("m1", own = false, from = "Dana", words = "the hotel", marks = listOf(), atMillis = 1).toString().contains("hotel"))
    }
}
