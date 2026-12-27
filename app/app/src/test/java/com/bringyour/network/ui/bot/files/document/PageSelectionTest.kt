package com.bringyour.network.ui.bot.files.document

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is selected over the rows of a page, and what is put in its place: one act of the sdk, which says where the person is then. */
class PageSelectionTest {
    private val asked = AskedDocument()
    private val state = PageState(asked)
    private val rows = listOf(
        text(1, "abcd"),
        text(2, "ef"),
        PageRow(3, kindId = Sdk.FileRowTable, rowCount = 1, columnCount = 1, cells = listOf(PageCell(0, 0, "x"))),
        text(4, "x = 1", Sdk.FileRowCode),
        text(5, "end"),
    )

    private fun text(id: Long, text: String, kindId: String = Sdk.FileRowText) = PageRow(id, kindId = kindId, text = text)
    private fun hold(acts: Long, rows: List<PageRow> = this.rows) = state.hold(0, DocumentRead(acts, rows))
    private fun spot(id: Long, at: Int) = rows[id.toInt() - 1].let { PageSpot(id, id.toInt() - 1, at, it.isWhole) }

    private fun open(vararg from: Pair<PageSpot, PageSpot>) {
        state.turn(PageUi(rowCount = rows.size, focusRevision = 1), 0)
        hold(0)
        for ((anchor, head) in from) state.choose(anchor, head)
    }

    /** What the sdk says after the act: [rows], and the person at [at] in the row [id]. */
    private fun answer(rows: List<PageRow>, id: Long, at: Int, revision: Long = 2) {
        val index = rows.indexOfFirst { it.id == id }
        assertTrue(state.turn(PageUi(rowCount = rows.size, focusRowId = id, focusRow = index, focusAt = at, focusRevision = revision), asked.sent))
        hold(asked.sent, rows)
    }

    @Test
    fun aTableAndCodeAreSelectedWholeOrNotAtAll() {
        val down = PageRange.between(spot(2, 1), spot(4, 0))
        assertEquals(listOf(null, 1..2, 0..1, 0..1, null), rows.mapIndexed { index, row -> down.within(index, row.lastSpot) })
        // from the table up, the table is in it as well
        val up = PageRange.between(spot(3, 0), spot(1, 2))
        assertEquals(spot(1, 2) to spot(3, 1), up.start to up.end)
        assertEquals(listOf(2..4, 0..2, 0..1, null, null), rows.mapIndexed { index, row -> up.within(index, row.lastSpot) })
        val alone = PageRange.between(spot(4, 1), spot(4, 1))
        assertEquals(spot(4, 0) to spot(4, 1), alone.start to alone.end)
    }

    @Test
    fun whatIsTakenOutStaysSelectedUntilTheSdkSaysWhereThePersonIs() {
        open(spot(2, 1) to spot(1, 2))
        assertNull(state.place)
        state.replace("")
        assertEquals(listOf("edit rows 1,2..2,1 "), asked.take())
        // once is enough
        state.replace("")
        assertEquals(emptyList<String>(), asked.take())
        assertTrue(state.takesOver)
        answer(listOf(text(1, "abf")) + rows.drop(2), 1, 2)
        assertNull(state.chosen)
        assertFalse(state.takesOver)
        assertEquals("abf", state.typing?.text)
        assertEquals(listOf("select 1 2..2"), asked.take())
    }

    /** The first letter goes over the selection; those that come before the sdk has answered go after it. */
    @Test
    fun lettersThatComeFastAllArrive() {
        open(spot(1, 2) to spot(2, 1))
        // a word that the keyboard still composes
        state.typeOver(TextFieldValue("\nh", TextRange(2), TextRange(1, 2)))
        state.typeOver(TextFieldValue("\nhe", TextRange(3), TextRange(1, 3)))
        assertEquals(listOf("edit rows 1,2..2,1 h"), asked.take())
        answer(listOf(text(1, "abhf")) + rows.drop(2), 1, 3)
        assertEquals("abhef", state.typing?.text)
        assertEquals(listOf("select 1 3..3", "edit 1 3..3 e", "select 1 4..4"), asked.take())
    }

    @Test
    fun returnOverASelectionBeginsARowAndALetterAfterItIsInThatRow() {
        open(spot(1, 2) to spot(2, 1))
        state.typeOver("\n")
        state.typeOver("x")
        assertEquals(listOf("edit rows 1,2..2,1 \\n"), asked.take())
        answer(listOf(text(1, "ab"), text(2, "f")) + rows.drop(2), 2, 0)
        assertEquals("xf", state.typing?.text)
        assertEquals(PagePlace(2), state.place)
    }

    @Test
    fun aBackspaceOfAnyKeyboardTakesItOut() {
        open(spot(1, 2) to spot(2, 1))
        state.typeOver(TextFieldValue(""))
        assertEquals(listOf("edit rows 1,2..2,1 "), asked.take())
        assertEquals("\n", state.over.text)
    }

    /** What is kept of the file can't go: the act does nothing, and all is selected as it was. */
    @Test
    fun afterARefusalTheSelectionStands() {
        open(spot(1, 2) to spot(2, 1))
        val range = state.chosen
        state.typeOver("h")
        assertFalse(state.turn(PageUi(rowCount = rows.size, focusRevision = 1), asked.sent))
        hold(asked.sent)
        assertEquals(range, state.chosen)
        assertEquals("\n", state.over.text)
        asked.take()
        state.replace("")
        assertEquals(listOf("edit rows 1,2..2,1 "), asked.take())
    }

    @Test
    fun aSelectionInOneRowIsForItsTools() {
        open()
        state.begin(rows[0], 4)
        state.choose(spot(1, 1), spot(1, 3))
        state.settle()
        assertEquals(listOf("select 1 4..4", "select 1 1..3"), asked.take())
        assertEquals(PagePlace(1), state.place)
        assertTrue(state.writes)
        assertTrue(state.overKeyboard)
        // over two rows there is nothing for them
        state.choose(spot(1, 1), spot(2, 1))
        assertFalse(state.writes)
    }

    @Test
    fun whoeverElseTakesARowAwayEndsTheSelection() {
        open(spot(1, 2) to spot(2, 1))
        // a row that others put in before moves it along
        hold(asked.sent, listOf(text(9, "new")) + rows)
        assertEquals(1 to 2, state.chosen?.let { it.start.index to it.end.index })
        hold(asked.sent, rows.drop(1))
        assertNull(state.chosen)
    }

    @Test
    fun backEndsTheSelectionAndNothingElse() {
        val document = DocumentState(asked)
        assertFalse(document.stepBack())
        document.page.hold(0, DocumentRead(0, rows))
        assertTrue(document.page.chooseRow(2))
        assertTrue(document.stepBack())
        assertNull(document.page.chosen)
        assertFalse(document.stepBack())
    }

    @Test
    fun theArrowsGoOverTheRowsEnds() {
        open()
        assertEquals(spot(2, 0), state.moved(spot(1, 4), PageArrow.Right))
        assertEquals(spot(1, 4), state.moved(spot(2, 0), PageArrow.Left))
        assertEquals(spot(3, 1), state.moved(spot(2, 2), PageArrow.Right))
        assertEquals(spot(2, 2), state.moved(spot(3, 0), PageArrow.Left))
        assertEquals(spot(5, 0), state.moved(spot(4, 1), PageArrow.Down))
        assertNull(state.moved(spot(1, 0), PageArrow.Left))
        assertEquals(spot(1, 0), state.moved(spot(1, 3), PageArrow.Up))
        // a letter of two parts is one
        hold(0, listOf(text(1, "a\uD83C\uDF3Bb")))
        assertEquals(3, state.moved(PageSpot(1, 0, 1), PageArrow.Right)?.at)
        assertEquals(1, state.moved(PageSpot(1, 0, 3), PageArrow.Left)?.at)
    }

    @Test
    fun theBarStandsWhereItHidesNothing() {
        val bar = IntSize(200, 48)
        val room = IntSize(400, 600)
        val place = { start: Rect?, end: Rect? -> barPlace(start, end, bar, room, side = 16, over = 8, under = 28) }
        assertEquals(IntOffset(50, 144), place(Rect(100f, 200f, 100f, 220f), Rect(200f, 300f, 200f, 320f)))
        // no room over it, and beside the edge
        assertEquals(IntOffset(16, 348), place(Rect(0f, 20f, 0f, 40f), Rect(20f, 300f, 20f, 320f)))
        // it goes from over the page to under it
        assertEquals(IntOffset(100, 276), place(null, null))
    }
}
