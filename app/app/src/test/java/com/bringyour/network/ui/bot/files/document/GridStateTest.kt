package com.bringyour.network.ui.bot.files.document

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The chosen cell and what is typed in it: the sdk says where a key goes, and nothing typed meanwhile lands in another cell. */
class GridStateTest {
    private val asked = AskedDocument()
    private val state = GridState(asked)

    private fun grid(row: Int = 0, column: Int = 0, input: String = "", sheetId: Long = 1) =
        GridUi(sheetId = sheetId, rowCount = 20, columnCount = 5, columns = List(5) { ColumnUi(('A' + it).toString(), 8.0) }, row = row, column = column, input = input)

    private fun words(text: String) = TextFieldValue(text, TextRange(text.length))

    @Test
    fun aTapChoosesACellOnce() {
        state.turn(grid(), 0)
        state.choose(2, 1)
        assertEquals(listOf("choose 2,1"), asked.take())
        // the sheet from before the tap
        state.turn(grid(), 0)
        assertEquals(2 to 1, state.row to state.column)
        assertTrue(state.isWaiting)
        state.turn(grid(2, 1, "=A1"), asked.sent)
        assertFalse(state.isWaiting)
        state.choose(2, 1)
        assertEquals(emptyList<String>(), asked.take())
    }

    @Test
    fun whatWasTypedGoesIntoItsCellAsItIsLeft() {
        state.turn(grid(input = "12"), 0)
        state.type(words("12.5"))
        assertEquals(emptyList<String>(), asked.take())
        state.choose(1, 0)
        assertEquals(listOf("set 0,0 12.5", "choose 1,0"), asked.take())
        state.turn(grid(1, 0, "7"), asked.sent)
        // the same text is no change
        state.type(words("7"))
        state.commit()
        assertEquals(emptyList<String>(), asked.take())
        state.type(words("8"))
        state.cancel()
        state.commit()
        assertEquals(emptyList<String>(), asked.take())
    }

    @Test
    fun whatIsTypedRightAfterReturnGoesIntoTheNextCell() {
        state.turn(grid(input = "1"), 0)
        state.write("2")
        state.move(Sdk.FileMoveBelow)
        state.write("3")
        assertTrue(state.entry!!.floating)
        state.move(Sdk.FileMoveBelow)
        state.write("4")
        assertEquals(listOf("set 0,0 2", "move below"), asked.take())
        state.turn(grid(1, 0, "10"), asked.sent)
        assertEquals(listOf("set 1,0 3", "move below"), asked.take())
        assertTrue(state.entry!!.floating)
        state.turn(grid(2, 0, "20"), asked.sent)
        assertFalse(state.entry!!.floating)
        assertEquals("4", state.entry!!.value.text)
        // Save comes after it
        state.commit()
        state.once { asked.showSource(true) }
        assertEquals(listOf("set 2,0 4", "source true"), asked.take())
    }

    @Test
    fun saveWaitsForACellThatIsStillLookedFor() {
        state.turn(grid(), 0)
        state.move(Sdk.FileMoveNext)
        state.write("5")
        state.commit()
        state.once { asked.showSource(false) }
        assertEquals(listOf("move next"), asked.take())
        state.turn(grid(0, 1), asked.sent)
        assertEquals(listOf("set 0,1 5", "source false"), asked.take())
    }

    @Test
    fun aSelectionStartsAtTheChosenCellAndStaysInTheSheet() {
        state.turn(grid(3, 2), 0)
        state.extendTo(1, 4)
        assertEquals(GridPlace(1, 2, 3, 3), state.range)
        assertEquals(3 to 2, state.row to state.column)
        state.extendBy(-5, 5, grid(3, 2))
        assertEquals(GridPlace(0, 2, 4, 3), state.range)
        assertTrue(state.narrow())
        assertEquals(GridPlace(3, 2), state.range)
        assertFalse(state.narrow())
        assertEquals(emptyList<String>(), asked.take())
    }

    @Test
    fun anotherSheetTakesNoTextOfTheLast() {
        state.turn(grid(), 0)
        state.type(words("lost?"))
        // the tap on a sheet's name commits first; this one came from an undo
        state.turn(grid(sheetId = 2), 0)
        assertNull(state.entry)
    }

    @Test
    fun cellsAreHeldByTheirPlace() {
        state.hold(
            listOf(
                GridRow(4, cells = listOf(GridCell(4, 1, "x"), GridCell(4, 2, "wide", rowCount = 2, columnCount = 2), GridCell(4, 3, "", rowCount = 0, columnCount = 0))),
                GridRow(6, isHidden = true),
            ),
        )
        assertEquals("x", state.cells.at(4, 1)?.text)
        assertNull(state.cells.at(4, 0))
        assertEquals(setOf(6), state.cells.hidden)
        assertEquals(listOf("wide"), state.cells.wide.map { it.text })
    }

    @Test
    fun oneScreenAroundWhatIsInSightIsRead() {
        assertEquals(0 until 20, cellsWanted(0, 9, 1_000))
        assertEquals(90 until 120, cellsWanted(100, 109, 1_000))
        assertEquals(0 until 5, cellsWanted(0, 3, 5))
        assertEquals(0, cellsWanted(0, 0, 0).count())
    }

    @Test
    fun columnsStandWhereTheirWidthsPutThem() {
        val columns = listOf(10.0, 20.0, 30.0, 40.0).mapIndexed { at, width -> ColumnUi("$at", width, isHidden = at == 2) }
        val measure = GridMeasure(columns, { it.width.toInt() }, frozen = 1, room = 50)
        assertEquals(1, measure.frozen)
        assertEquals(10, measure.frozenWidth)
        assertEquals(30, measure.start(2))
        assertEquals(0, measure.width(2))
        assertEquals(70, measure.start(4))
        // one over a hidden column and the next
        assertEquals(60, measure.width(1, 3))
        assertEquals(0, measure.at(9f))
        assertEquals(1, measure.at(10f))
        // never one that nobody sees
        assertEquals(3, measure.at(30f))
        assertEquals(3, measure.at(500f))
        assertEquals(20f, measure.most(40))
        assertEquals(1..3, measure.inSight(0f, 40))
        assertEquals(3..3, measure.inSight(20f, 40))
        // columns that would take the whole room don't stay
        assertEquals(0, GridMeasure(columns, { it.width.toInt() }, frozen = 2, room = 50).frozen)
    }
}
