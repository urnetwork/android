package com.bringyour.network.ui.bot.files.document

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a person types in a row of a page: the sdk hears the range that changed, and a row's text is the sdk's again once it answered. */
class DocumentTypingTest {
    private val asked = AskedDocument()

    // a row's field starts with a break that nobody sees, so that a Backspace at its start reaches the app
    private fun row(text: String, at: Int) = DocumentTyping(PagePlace(7), text, at, joinable = true, actions = asked).also {
        it.flush()
        asked.take()
    }

    private fun DocumentTyping.field(text: String, at: Int, composition: TextRange? = null) = type(TextFieldValue("\n" + text, TextRange(at + 1), composition))

    @Test
    fun aLetterIsTheRangeItReplacedAndThenThePlace() {
        val typing = row("abc", 3)
        assertEquals("abc", typing.text)
        typing.field("abcd", 4)
        assertEquals(listOf("edit 7 3..3 d", "select 7 4..4"), asked.take())
        typing.type(typing.value.copy(selection = TextRange(2, 4)))
        assertEquals(listOf("select 7 1..3"), asked.take())
    }

    @Test
    fun theHiddenBreakIsNeverSelected() {
        val typing = row("abc", 0)
        typing.type(typing.value.copy(selection = TextRange(0, 4)))
        assertEquals(TextRange(1, 4), typing.value.selection)
        assertEquals(listOf("select 7 0..3"), asked.take())
    }

    @Test
    fun aComposedWordWaitsUntilItIsWholeOrAsked() {
        val typing = row("", 0)
        typing.field("ne", 2, TextRange(1, 3))
        assertEquals(emptyList<String>(), asked.take())
        typing.flush()
        assertEquals(listOf("edit 7 0..0 ne", "select 7 2..2"), asked.take())
    }

    @Test
    fun backspaceAtTheStartJoinsTheRowWithTheOneBefore() {
        val typing = row("abc", 0)
        // what a keyboard does to the hidden break
        typing.type(TextFieldValue("abc", TextRange(0)))
        assertEquals(listOf("join 7"), asked.take())
        assertEquals("abc", typing.text)
    }

    @Test
    fun aTextWrittenWholeByAServiceIsAnEdit() {
        val typing = row("abc", 0)
        typing.type(TextFieldValue("xyz", TextRange(3)))
        assertEquals("xyz", typing.text)
        assertEquals(listOf("edit 7 0..3 xyz", "select 7 3..3"), asked.take())
    }

    @Test
    fun returnIsAnEditOfItsOwnAfterTheWordThatItEnds() {
        val typing = row("helo", 4)
        typing.field("hello\n", 6)
        assertEquals(listOf("edit 7 3..4 lo", "edit 7 5..5 \\n"), asked.take())
    }

    @Test
    fun lettersAfterReturnWaitForTheRowThatTheSdkMakes() {
        val typing = row("abc", 2)
        typing.field("ab\nc", 3)
        assertEquals(listOf("edit 7 2..2 \\n"), asked.take())
        typing.field("ab\nXc", 4)
        assertEquals(emptyList<String>(), asked.take())
        // read before the Return ran
        typing.take("abc", acts = 0)
        assertEquals("ab\nXc", typing.text)
        typing.take("ab", asked.sent)
        assertEquals("ab", typing.text)
        assertEquals("X", typing.ahead?.text)
    }

    @Test
    fun aBreakThatStaysInTheRowKeepsWhatWasTypedAfterIt() {
        val typing = row("abc", 2)
        typing.field("ab\nc", 3)
        typing.field("ab\nXc", 4)
        asked.take()
        typing.take("ab\nc", asked.sent)
        assertEquals("ab\nXc", typing.text)
        assertEquals(listOf("edit 7 3..3 X", "select 7 4..4"), asked.take())
        assertEquals(null, typing.ahead)
    }

    @Test
    fun aRefusedChangeIsTakenBackAndAnOldReadIsNot() {
        val typing = row("abc", 3)
        typing.field("abcd", 4)
        typing.take("abc", acts = 0)
        assertEquals("abcd", typing.text)
        typing.take("abc", asked.sent)
        assertEquals("abc", typing.text)
        assertEquals(TextRange(4), typing.value.selection)
    }

    @Test
    fun aFieldThatWasLeftTakesNothingMore() {
        val typing = row("abc", 3)
        typing.field("abcd", 4, TextRange(1, 5))
        typing.end()
        assertEquals(listOf("edit 7 3..3 d", "select 7 4..4"), asked.take())
        typing.field("abcde", 5)
        assertEquals("abcd", typing.text)
        assertEquals(emptyList<String>(), asked.take())
    }

    @Test
    fun aCellOfATableHasItsPlaceAndNoRowBeforeIt() {
        val typing = DocumentTyping(PagePlace(7, 1, 2), "abc", 0, joinable = false, actions = asked)
        typing.type(TextFieldValue("xabc", TextRange(1)))
        assertEquals(listOf("edit 7 1,2 0..0 x", "select 7 1,2 1..1"), asked.take())
        assertEquals("xabc", typing.value.text)
    }
}
