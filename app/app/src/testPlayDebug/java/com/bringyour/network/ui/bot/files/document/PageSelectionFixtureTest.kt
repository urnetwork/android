package com.bringyour.network.ui.bot.files.document

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextLayoutResult
import com.bringyour.network.R
import com.bringyour.network.ui.bot.files.BotFileRefusal
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A selection over several rows of a page is cut, deleted, copied, pasted over and typed over, with the bar and with the keys. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
// a place in a text is measured as a phone does
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h1600dp", shadows = [ShadowKeys::class])
class PageSelectionFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val file by lazy { StandingFile(compose, "plan.md") }
    private val rows = listOf(
        PageRow(1, kindId = Sdk.FileRowHeading, text = "Garden", level = 1),
        PageRow(2, kindId = Sdk.FileRowText, text = "Read the notes first"),
        PageRow(3, kindId = Sdk.FileRowCheck, text = "Water the plants"),
        PageRow(4, kindId = Sdk.FileRowTable, rowCount = 1, columnCount = 1, cells = listOf(PageCell(0, 0, "Seeds"))),
        PageRow(5, kindId = Sdk.FileRowText, text = "Then rest"),
    )
    private val page = PageUi(rowCount = rows.size)
    private val clipboard get() = file.application.getSystemService(ClipboardManager::class.java)

    @Before
    fun open() {
        file.reads.rows = rows
        file.open()
    }

    private fun show(page: PageUi = this.page, refusal: BotFileRefusal? = null, change: (DocumentUi) -> DocumentUi = { it }) =
        file.show(change(DocumentUi(Sdk.FileDocumentMarkdown, Sdk.FileDocumentShowsPage, page = page)), refusal)

    private fun assertAsked(vararg expected: String) = file.assertAsked(*expected)

    /** Where the letter at [at] of a row stands in the window. */
    private fun letter(text: String, at: Int): Offset {
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts) }
        return node.positionInRoot + layouts.single().getBoundingBox(at).center
    }

    /** A finger that stays at one place, goes on to another and is lifted. */
    private fun select(from: Offset, to: Offset = from) {
        compose.onRoot().performTouchInput {
            down(from)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveTo(to)
            up()
        }
        compose.waitForIdle()
    }

    /** From "the" in the second row to "the" in the third. */
    private fun selectTwoRows() = select(letter("Read the notes first", 6), letter("Water the plants", 7))

    private fun key(key: Key, with: Key? = null) {
        compose.onRoot().performKeyInput { if (with == null) pressKey(key) else withKeyDown(with) { pressKey(key) } }
        compose.waitForIdle()
    }

    private fun field() = compose.onNode(hasSetTextAction())

    @Test
    fun twoRowsAreCutAndThePersonGoesOnWhereTheyWere() {
        show()
        selectTwoRows()
        // to select is no change, and brings no keyboard
        assertAsked()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        file.button(R.string.file_doc_cut).performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf(PageSpot(2, 1, 5) to PageSpot(3, 2, 9)), file.reads.copiedRows)
            assertEquals("copied rows", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        }
        assertAsked("edit rows 2,5..3,9 ")
        file.reads.rows = listOf(rows[0], rows[1].copy(text = "Read  plants")) + rows.drop(3)
        show(page.copy(rowCount = 4, focusRowId = 2, focusRow = 1, focusAt = 5, focusRevision = 1))
        file.button(R.string.file_doc_cut).assertDoesNotExist()
        field().assertIsFocused().assert(hasText("Read  plants"))
        assertAsked("select 2 5..5")
    }

    @Test
    fun theBarDeletesCopiesAndPastes() {
        show()
        selectTwoRows()
        file.button(R.string.file_doc_copy).performClick()
        compose.waitForIdle()
        assertAsked()
        compose.runOnIdle {
            assertEquals(1, file.reads.copiedRows.size)
            clipboard.setPrimaryClip(ClipData.newPlainText("", "one\ntwo"))
        }
        file.button(R.string.file_doc_paste).performClick()
        compose.waitForIdle()
        assertAsked("edit rows 2,5..3,9 one\\ntwo")
        // refused: it is said, and all is selected as it was
        show(refusal = BotFileRefusal(file.asked.sent, "kept"))
        compose.onNodeWithText(file.words(R.string.file_doc_refused_kept)).assertExists()
        file.button(R.string.file_doc_delete).performClick()
        assertAsked("edit rows 2,5..3,9 ")
    }

    @Test
    fun aTableBetweenOrAtTheEndGoesWhole() {
        show()
        select(letter("Water the plants", 15), letter("Then rest", 1))
        file.button(R.string.file_doc_delete).performClick()
        assertAsked("edit rows 3,10..5,4 ")
        show(refusal = BotFileRefusal(file.asked.sent, "shape"))
        select(letter("Water the plants", 15), letter("Seeds", 2))
        file.button(R.string.file_doc_delete).performClick()
        assertAsked("edit rows 3,10..4,1 ")
    }

    @Test
    fun theKeysDoWhatTheBarDoes() {
        show()
        compose.onNodeWithText("Garden").begin()
        assertAsked("select 1 6..6")
        key(Key.DirectionRight, Key.ShiftLeft)
        key(Key.DirectionRight, Key.ShiftLeft)
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        val refuse = { show(refusal = BotFileRefusal(file.asked.sent, "shape")) }
        key(Key.Backspace)
        assertAsked("edit rows 1,6..2,1 ")
        refuse()
        key(Key.Delete)
        assertAsked("edit rows 1,6..2,1 ")
        refuse()
        key(Key.H)
        assertAsked("edit rows 1,6..2,1 h")
        refuse()
        key(Key.Enter)
        assertAsked("edit rows 1,6..2,1 \\n")
        refuse()
        compose.runOnIdle { clipboard.setPrimaryClip(ClipData.newPlainText("", "one")) }
        key(Key.V, Key.CtrlLeft)
        assertAsked("edit rows 1,6..2,1 one")
        refuse()
        key(Key.C, Key.CtrlLeft)
        assertAsked()
        key(Key.X, Key.CtrlLeft)
        assertAsked("edit rows 1,6..2,1 ")
        refuse()
        // without Shift an arrow ends it, at the end it points to
        key(Key.DirectionRight)
        field().assertIsFocused().assert(hasText("Read the notes first"))
        assertAsked("select 2 1..1")
    }

    /** No row was written in: the letters of a keyboard on the table go over the selection all the same. */
    @Test
    fun aKeyTypesOverWhatAFingerSelected() {
        show()
        selectTwoRows()
        key(Key.H)
        key(Key.I)
        assertAsked("edit rows 2,5..3,9 h")
        file.reads.rows = listOf(rows[0], rows[1].copy(text = "Read h plants")) + rows.drop(3)
        show(page.copy(rowCount = 4, focusRowId = 2, focusRow = 1, focusAt = 6, focusRevision = 1))
        field().assert(hasText("Read hi plants"))
        assertAsked("select 2 6..6", "edit 2 6..6 i", "select 2 7..7")
    }

    @Test
    fun allOfThePageIsSelectedOnceAllOfTheRowIs() {
        show()
        compose.onNodeWithText("Garden").begin()
        key(Key.A, Key.CtrlLeft)
        assertAsked("select 1 6..6", "select 1 0..6")
        key(Key.A, Key.CtrlLeft)
        key(Key.Delete)
        assertAsked("edit rows 1,0..5,9 ")
    }

    @Test
    fun aMouseSelectsOverTheRowsEnds() {
        show()
        val from = letter("Read the notes first", 5)
        val to = letter("Water the plants", 6)
        compose.onRoot().performMouseInput {
            moveTo(from)
            press()
            moveTo(from + Offset(10f, 0f))
            moveTo(to)
            release()
        }
        compose.waitForIdle()
        key(Key.Delete)
        val asked = compose.runOnIdle { file.asked.take() }
        // a place is at the nearer side of a letter
        assertEquals(1, asked.size)
        assertEquals(true, Regex("edit rows 2,[56]\\.\\.3,[67] ").matches(asked.single()))
    }

    /** A screen reader selects a row by what its long press does, and the tools are for it. */
    @Test
    fun aRowThatIsSelectedHasTheTools() {
        show()
        compose.onNodeWithText("Water the plants").performSemanticsAction(SemanticsActions.OnLongClick)
        assertAsked("select 3 0..16")
        file.tool(R.string.file_doc_style_bold).performScrollTo().performClick()
        assertAsked("style bold true")
        file.button(R.string.file_doc_delete).performClick()
        assertAsked("edit rows 3,0..3,16 ")
    }

    @Test
    fun aFileThatCanOnlyBeReadIsCopiedAndNothingElse() {
        show { it.copy(readOnlyId = "signed") }
        selectTwoRows()
        file.button(R.string.file_doc_cut).assertDoesNotExist()
        file.button(R.string.file_doc_paste).assertDoesNotExist()
        file.button(R.string.file_doc_delete).assertDoesNotExist()
        file.button(R.string.file_doc_copy).performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, file.reads.copiedRows.size) }
        key(Key.Delete)
        key(Key.H)
        assertAsked()
        // a tap ends it
        val away = letter("Then rest", 6)
        compose.onRoot().performTouchInput { click(away) }
        file.button(R.string.file_doc_copy).assertDoesNotExist()
    }
}
