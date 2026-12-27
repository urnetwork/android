package com.bringyour.network.ui.bot.files.document

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a person is on a page: one row at a time, and where the sdk sends them after Return and Backspace. */
class PageStateTest {
    private val asked = AskedDocument()
    private val state = PageState(asked)

    private fun text(id: Long, text: String, kindId: String = Sdk.FileRowText) = PageRow(id, kindId = kindId, text = text)
    private fun hold(acts: Long, vararg rows: PageRow, from: Int = 0) = state.hold(from, DocumentRead(acts, rows.toList()))

    @Test
    fun aRowThatIsLeftSendsWhatWasTypedInIt() {
        val first = text(1, "one")
        val second = text(2, "two")
        hold(0, first, second)
        state.begin(first, 3)
        state.typing!!.type(TextFieldValue("\nones", TextRange(5), TextRange(1, 5)))
        assertEquals(listOf("select 1 3..3"), asked.take())
        state.begin(second, 0)
        assertEquals(listOf("edit 1 3..3 s", "select 1 4..4", "select 2 0..0"), asked.take())
        assertEquals(PagePlace(2), state.place)
    }

    @Test
    fun afterReturnThePersonIsInTheNewRowWithTheLettersTypedMeanwhile() {
        val row = text(1, "abc")
        hold(0, row)
        assertFalse(state.turn(PageUi(rowCount = 1, focusRevision = 4), 0))
        state.begin(row, 2)
        state.typing!!.type(TextFieldValue("\nab\nc", TextRange(4)))
        state.typing!!.type(TextFieldValue("\nab\nXc", TextRange(5)))
        val acts = asked.sent
        asked.take()

        assertTrue(state.turn(PageUi(rowCount = 2, focusRowId = 2, focusRow = 1, focusAt = 0, focusRevision = 5), acts))
        // rows that were read before the Return ran hold nobody up and move nobody
        hold(acts - 1, row)
        assertEquals(PagePlace(1), state.place)
        hold(acts, text(1, "ab"), text(2, "c"))
        assertEquals(PagePlace(2), state.place)
        assertEquals("Xc", state.typing?.text)
        assertEquals(TextRange(2), state.typing?.value?.selection)
        assertTrue("edit 2 0..0 X" in asked.take())
    }

    @Test
    fun afterBackspaceAtTheStartThePersonIsWhereTheRowsMeet() {
        val first = text(1, "ab")
        val second = text(2, "c")
        hold(0, first, second)
        state.turn(PageUi(rowCount = 2), 0)
        state.begin(second, 0)
        state.typing!!.type(TextFieldValue("c", TextRange(0)))
        assertEquals(listOf("select 2 0..0", "join 2"), asked.take())
        state.turn(PageUi(rowCount = 1, focusRowId = 1, focusAt = 2, focusRevision = 1), asked.sent)
        hold(asked.sent, text(1, "abc"))
        assertEquals(PagePlace(1), state.place)
        assertEquals(TextRange(3), state.typing?.value?.selection)
    }

    @Test
    fun rowsThatCameBeforeThePageAreEnough() {
        state.turn(PageUi(rowCount = 1), 0)
        hold(0, text(1, "a"), text(2, "b"))
        assertTrue(state.turn(PageUi(rowCount = 2, focusRowId = 2, focusRow = 1, focusAt = 1, focusRevision = 1), 0))
        assertEquals(PagePlace(2), state.place)
    }

    @Test
    fun anUndoPutsTheRowsTextBack() {
        val row = text(1, "abc")
        hold(0, row)
        state.begin(row, 3)
        state.typing!!.type(TextFieldValue("\nabcd", TextRange(5)))
        hold(asked.sent, text(1, "abc"))
        assertEquals("abc", state.typing?.text)
    }

    @Test
    fun upAndDownGoOverWhatIsNoText() {
        val rows = arrayOf(text(1, "one"), PageRow(2, kindId = Sdk.FileRowLine), text(3, "three").copy(canEdit = false), text(4, "four"))
        hold(0, *rows)
        state.begin(rows[0], 1)
        assertFalse(state.step(down = false, across = 12f))
        assertTrue(state.step(down = true, across = 12f))
        assertEquals(PagePlace(4), state.place)
        assertEquals(12f, state.typing?.comesFrom?.across)
        assertFalse(state.step(down = true, across = 12f))
        assertTrue(state.step(down = false, across = 12f))
        assertEquals(PagePlace(1), state.place)
    }

    @Test
    fun tabGoesThroughATablesCells() {
        val cells = listOf(PageCell(0, 0, "a"), PageCell(0, 1, "", columnCount = 0), PageCell(1, 0, "b", canEdit = false), PageCell(1, 1, "cd"))
        val table = PageRow(5, kindId = Sdk.FileRowTable, cells = cells, rowCount = 2, columnCount = 2)
        hold(0, table)
        state.begin(table, 0, cells[0])
        assertTrue(state.stepCell(back = false))
        assertEquals(PagePlace(5, 1, 1), state.place)
        assertFalse(state.stepCell(back = false))
        assertTrue(state.stepCell(back = true))
        assertEquals(PagePlace(5, 0, 0), state.place)
        assertEquals(listOf("select 5 0,0 0..0", "select 5 1,1 2..2", "select 5 0,0 1..1"), asked.take())
    }

    @Test
    fun tabMakesAListDeeperOnlyWhereTheSdkSaysSo() {
        val item = text(1, "item", Sdk.FileRowBullet)
        val code = text(2, "code", Sdk.FileRowCode)
        hold(0, item, code)
        state.begin(item, 0)
        state.turn(PageUi(rowCount = 2, canIndent = false), asked.sent)
        asked.take()
        // the key is taken all the same: focus never leaves a list by it
        assertTrue(state.indent(deeper = true))
        assertEquals(emptyList<String>(), asked.take())
        state.turn(PageUi(rowCount = 2, canIndent = true), asked.sent)
        assertTrue(state.indent(deeper = true))
        assertEquals(listOf("indent 1 true"), asked.take())
        state.begin(code, 0)
        assertFalse(state.indent(deeper = true))
    }

    @Test
    fun aPictureOrALineIsChosenWhole() {
        val line = PageRow(3, kindId = Sdk.FileRowLine)
        hold(0, line)
        state.begin(line, 0)
        assertEquals(PagePlace(3), state.place)
        assertNull(state.typing)
        assertEquals(listOf("select 3 0..0"), asked.take())
        state.leave()
        assertNull(state.place)
    }

    @Test
    fun onlyRowsInSightAndSomeAroundThemAreHeld() {
        assertEquals(0 until 75, rowsWanted(0, 20, 10_000))
        assertEquals(950 until 1_075, rowsWanted(1_000, 1_020, 10_000))
        // a few rows on, the same ones are held
        assertEquals(rowsWanted(1_000, 1_020, 10_000), rowsWanted(1_010, 1_024, 10_000))
        assertEquals(0 until 12, rowsWanted(0, 11, 12))
        assertEquals(0, rowsWanted(0, 0, 0).count())
        hold(0, text(30, "a"), text(31, "b"), from = 30)
        assertNull(state.rows.at(29))
        assertEquals(31L, state.rows.at(31)?.id)
        assertEquals(31, state.rows.indexOf(31))
    }

    @Test
    fun marksMoveWithWhatIsTyped() {
        val bold = listOf(MarkUi(Sdk.FileMarkBold, 2, 5))
        fun after(text: String) = movedMarks("abcdefg", text, bold).map { it.start to it.end }
        assertEquals(listOf(2 to 5), after("abcdefg"))
        assertEquals(listOf(3 to 6), after("Xabcdefg"))
        assertEquals(listOf(2 to 6), after("abcXdefg"))
        assertEquals(listOf(2 to 6), after("abcdeXfg"))
        assertEquals(listOf(2 to 5), after("abcdefgX"))
        assertEquals(emptyList<Pair<Int, Int>>(), after("abfg"))
    }
}
