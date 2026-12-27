package com.bringyour.network.ui.bot.files.document

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.withKeyDown
import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A workbook: the chosen cell and its line, what is selected and done to it, rows, columns and sheets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h1600dp")
class GridFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val file by lazy { StandingFile(compose, "costs.xlsx") }

    private val grid = GridUi(
        sheets = listOf(SheetUi(1, "Costs"), SheetUi(2, "Plan")), sheetId = 1, rowCount = 50, columnCount = 5, filledRowCount = 4, filledColumnCount = 3,
        columns = List(5) { ColumnUi(('A' + it).toString(), 8.0) }, cell = "A1", input = "Rent",
        canChangeRows = true, canChangeColumns = true, canChangeSheets = true,
    )

    @Before
    fun open() {
        file.reads.cells = listOf(
            GridCell(0, 0, "Rent"), GridCell(0, 1, "1,240", alignId = "right"),
            GridCell(1, 0, "Food"), GridCell(1, 1, "310", alignId = "right"), GridCell(2, 1, "#DIV/0!", isError = true),
        )
        file.open()
    }

    private fun show(grid: GridUi = this.grid, change: (DocumentUi) -> DocumentUi = { it }) =
        file.show(change(DocumentUi(Sdk.FileDocumentWorkbook, Sdk.FileDocumentShowsGrid, grid = grid)))

    /** A cell by its name and its text, as a screen reader says it. */
    private fun cell(name: String) = compose.onNode(hasContentDescription(name) and hasClickAction() and !hasSetTextAction())
    private fun line(name: String) = compose.onNode(hasContentDescription(file.words(R.string.file_doc_cell, name)) and hasSetTextAction())
    private fun entry(words: String) = compose.onNode(hasText(words) and hasClickAction())
    private fun assertAsked(vararg expected: String) = file.assertAsked(*expected)

    private val clipboard get() = file.application.getSystemService(ClipboardManager::class.java)

    @Test
    fun aTapChoosesACellAndTheLineWritesInIt() {
        show()
        cell("A1, Rent").assertIsSelected()
        cell("B2, 310").performTouchInput { click() }
        assertAsked("choose 1,1")
        show(grid.copy(row = 1, column = 1, cell = "B2", input = "=B1/4", result = "310"))
        cell("B2, 310").assertIsSelected()
        compose.onNodeWithText("= 310").assertExists()
        line("B2").assert(hasText("=B1/4")).performTextReplacement("=B1/2")
        // nothing is written before the person is done
        assertAsked()
        line("B2").performImeAction()
        assertAsked("set 1,1 =B1/2", "move below")
        show(grid.copy(row = 2, column = 1, cell = "B3", input = "=B1/0", result = "#DIV/0!"))
        // the keyboard stays, and the next text is for the next cell
        line("B3").assertIsFocused().performTextReplacement("5")
        cell("A2, Food").performTouchInput { click() }
        assertAsked("set 2,1 5", "choose 1,0")
    }

    @Test
    fun aLongPressAndADragSelectAndTheMenuIsForAllOfThem() {
        show()
        cell("B2, 310").performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(Offset(width.toFloat(), height.toFloat()))
            up()
        }
        entry(file.words(R.string.clear)).performClick()
        assertAsked("choose 1,1", "clear 1,1 2x2")
        cell("B2, 310").performTouchInput { longClick() }
        entry(file.words(R.string.file_doc_copy)).performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf(GridPlace(1, 1, 2, 2)), file.reads.copied)
            assertEquals("copied", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        }
        assertAsked()
    }

    @Test
    fun aRowAndAColumnHaveTheirMenuAtTheirNames() {
        show()
        cell("2").performTouchInput { longClick() }
        entry(file.words(R.string.file_doc_row_above)).performClick()
        assertAsked("choose 1,0", "rows 1 1 true")
        show(grid.copy(row = 1, cell = "A2", input = "Food"))
        cell("C").performTouchInput { longClick() }
        entry(file.words(R.string.file_doc_column_after)).performClick()
        assertAsked("choose 0,2", "columns 3 1 true")
    }

    @Test
    fun aSheetIsChosenNamedAndTakenOffAfterAQuestion() {
        show()
        entry("Plan").performClick()
        assertAsked("sheet 2")
        entry("Plan").performTouchInput { longClick() }
        entry(file.words(R.string.file_doc_sheet_remove)).performClick()
        compose.onNodeWithText(file.words(R.string.file_doc_sheet_remove_title, "Plan")).assertExists()
        assertAsked()
        entry(file.words(R.string.file_doc_sheet_remove)).performClick()
        assertAsked("remove sheet 2")
        file.tool(R.string.file_doc_sheet_add).performClick()
        compose.onNode(hasSetTextAction() and !hasContentDescription(file.words(R.string.file_doc_cell, "A1"))).performTextInput("Extra")
        entry(file.words(R.string.done)).performClick()
        assertAsked("add sheet Extra")
    }

    /** With keys and a mouse the cell itself is written in. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "en-rUS-w1280dp-h1600dp")
    fun keysMoveWriteAndPaste() {
        show()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertAsked("move right")
        show(grid.copy(column = 1, cell = "B1", input = "1240"))
        compose.onRoot().performKeyInput { pressKey(Key.Seven) }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction() and hasContentDescription("B1")).assertIsFocused().assert(hasText("7"))
        compose.onRoot().performKeyInput { pressKey(Key.Enter) }
        assertAsked("set 0,1 7", "move below")
        show(grid.copy(row = 1, column = 1, cell = "B2", input = "310"))
        compose.runOnIdle { clipboard.setPrimaryClip(ClipData.newPlainText("", "a\tb")) }
        compose.onRoot().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.V) } }
        compose.waitForIdle()
        assertAsked("paste 1,1 a\tb")
        compose.onRoot().performKeyInput {
            withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionDown) }
            pressKey(Key.Delete)
        }
        assertAsked("clear 1,1 2x1")
        cell("A1, Rent").performMouseInput { rightClick() }
        entry(file.words(R.string.file_doc_paste)).assertExists()
    }

    @Test
    fun aSheetThatCanOnlyBeReadIsCopiedAndNothingElse() {
        show(grid.copy(oldCount = 3)) { it.copy(readOnlyId = "too_large") }
        compose.onNodeWithText(file.words(R.string.file_doc_read_only_too_large)).assertExists()
        compose.onNodeWithText(file.words(R.string.file_doc_old_results)).assertExists()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        file.tool(R.string.file_doc_sheet_add).assertDoesNotExist()
        cell("B2, 310").performTouchInput { longClick() }
        entry(file.words(R.string.file_doc_copy)).assertExists()
        entry(file.words(R.string.file_doc_paste)).assertDoesNotExist()
        entry(file.words(R.string.clear)).assertDoesNotExist()
    }

    /** A cell over others is one cell, and the sdk knows whose place a tap in it is. */
    @Test
    fun aCellOverOthersIsDrawnOnce() {
        file.reads.cells = listOf(
            GridCell(0, 0, "Title", rowCount = 1, columnCount = 3), GridCell(0, 1, "", rowCount = 0, columnCount = 0), GridCell(0, 2, "", rowCount = 0, columnCount = 0),
        )
        show()
        val wide = cell("A1, Title").fetchSemanticsNode().size.width
        val one = cell("A2").fetchSemanticsNode().size.width
        assertEquals(3 * one, wide)
        cell("B1").assertDoesNotExist()
    }
}
