package com.bringyour.network.ui.bot.files

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a person types in a file (T44) reaches the sdk as the range it changed, once, whole characters only. */
class BotFileTypingTest {
    private val sent = mutableListOf<Triple<Long, BotFileEdit, Int>>()
    private val typing = BotFileTyping { revision, edit, cursor -> sent += Triple(revision, edit, cursor) }

    @Test
    fun aChangeIsTheRangeItReplaced() {
        assertEquals(null, botFileEdit("same", "same"))
        assertEquals(BotFileEdit(2, 2, "x"), botFileEdit("abcd", "abxcd"))
        assertEquals(BotFileEdit(1, 3, ""), botFileEdit("abcd", "ad"))
        assertEquals(BotFileEdit(0, 4, "wxyz"), botFileEdit("abcd", "wxyz"))
        // which of two equal letters went is not told by the text, and either is right
        assertEquals("aab", botFileEdit("aaab", "aab")!!.let { "aaab".replaceRange(it.start, it.end, it.text) })
    }

    @Test
    fun aCharacterOfTwoHalvesIsNeverParted() {
        // both begin with the same half
        val grin = "\uD83D\uDE00"
        val smile = "\uD83D\uDE03"
        assertEquals(BotFileEdit(1, 3, smile), botFileEdit("a${grin}b", "a${smile}b"))
        // both end with the same half
        assertEquals(BotFileEdit(1, 3, "\uD83C\uDE00"), botFileEdit("a${grin}b", "a\uD83C\uDE00b"))
    }

    @Test
    fun aComposedWordIsSentOnceItIsWhole() {
        typing.take(BotFileText(1, "go", 2))
        typing.type(TextFieldValue("go n", TextRange(4), composition = TextRange(3, 4)))
        typing.type(TextFieldValue("go no", TextRange(5), composition = TextRange(3, 5)))
        assertEquals(emptyList<Any>(), sent)
        typing.type(TextFieldValue("go now", TextRange(6)))
        assertEquals(listOf(Triple(1L, BotFileEdit(2, 2, " now"), 6)), sent)
    }

    @Test
    fun savingSendsAWordStillBeingComposed() {
        typing.take(BotFileText(1, "go", 2))
        typing.type(TextFieldValue("go n", TextRange(4), composition = TextRange(3, 4)))
        typing.flush()
        typing.flush()
        assertEquals(listOf(Triple(1L, BotFileEdit(2, 2, " n"), 4)), sent)
    }

    @Test
    fun theSdksTextIsTakenOnlyWhenItIsAnotherOne() {
        typing.take(BotFileText(1, "go", 2))
        typing.type(TextFieldValue("gone", TextRange(4)))
        // the state came again, with the text the person has moved on from
        typing.take(BotFileText(1, "go", 2))
        assertEquals("gone", typing.value.text)
        // an undo
        typing.take(BotFileText(2, "go", 1))
        assertEquals("go", typing.value.text)
        assertEquals(TextRange(1), typing.value.selection)
        typing.type(TextFieldValue("got", TextRange(3)))
        assertEquals(Triple(2L, BotFileEdit(2, 2, "t"), 3), sent.last())
    }

    @Test
    fun aMatchIsNotSelectedInTheMiddleOfAWord() {
        typing.take(BotFileText(1, "go on", 0))
        typing.select(3, 9)
        assertEquals(TextRange(3, 5), typing.value.selection)
        typing.type(TextFieldValue("go one", TextRange(6), composition = TextRange(3, 6)))
        typing.select(0, 2)
        assertEquals(TextRange(6), typing.value.selection)
    }

    @Test
    fun everyLineHasItsStart() {
        assertArrayEquals(intArrayOf(0), botFileLines(""))
        assertArrayEquals(intArrayOf(0, 2, 3), botFileLines("a\n\nb"))
        assertArrayEquals(intArrayOf(0, 2), botFileLines("a\n"))
    }
}
