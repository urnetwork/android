package com.bringyour.network.ui.bot.files.document

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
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

private const val PHONE = "en-rUS-w411dp-h1600dp"
private const val TABLET = "en-rUS-w1280dp-h1600dp"

/** A Markdown file as a page: what each touch asks of the sdk, and where the person writes on. */
@RunWith(RobolectricTestRunner::class)
// a place in a text is measured as a phone does
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = PHONE, shadows = [ShadowKeys::class])
class PageFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val file by lazy { StandingFile(compose, "plan.md") }

    private val rows = listOf(
        PageRow(1, kindId = Sdk.FileRowHeading, text = "Garden", level = 1),
        PageRow(2, kindId = Sdk.FileRowText, text = "Read the notes first", marks = listOf(MarkUi(Sdk.FileMarkLink, 9, 14, "https://notes.example/a?b=1"))),
        PageRow(3, kindId = Sdk.FileRowCheck, text = "Water the plants"),
        PageRow(
            4, kindId = Sdk.FileRowTable, rowCount = 2, columnCount = 2,
            cells = listOf(PageCell(0, 0, "What"), PageCell(0, 1, "When"), PageCell(1, 0, "Seeds"), PageCell(1, 1, "May")),
        ),
        PageRow(5, kindId = Sdk.FileRowPicture, words = "A map", target = "https://pictures.example/map.png"),
        PageRow(6, kindId = Sdk.FileRowLine),
    )
    private val page = PageUi(rowCount = rows.size)

    @Before
    fun open() {
        file.reads.rows = rows
        file.open()
    }

    private fun show(page: PageUi = this.page, refusal: BotFileRefusal? = null, change: (DocumentUi) -> DocumentUi = { it }) =
        file.show(change(DocumentUi(Sdk.FileDocumentMarkdown, Sdk.FileDocumentShowsPage, page = page)), refusal)

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun field() = compose.onNode(hasSetTextAction())
    private fun assertAsked(vararg expected: String) = file.assertAsked(*expected)

    @Test
    fun whatIsTypedInARowIsItsEditAndSaveComesAfterIt() {
        show()
        // nothing is a field until it is touched, and no file asks for anything as it opens
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        assertAsked()
        row("Water the plants").begin()
        assertAsked("select 3 16..16")
        field().assertIsFocused().performTextInput(" now")
        assertAsked("edit 3 16..16  now", "select 3 20..20")
        file.button(R.string.save).performClick()
        assertAsked("save")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun afterReturnAndBackspaceThePersonIsWhereTheSdkSaysTheyAre() {
        show()
        row("Water the plants").begin()
        field().performTextInput("\n")
        assertAsked("select 3 16..16", "edit 3 16..16 \\n")
        file.reads.rows = rows.toMutableList().also { it.add(3, PageRow(9, kindId = Sdk.FileRowCheck)) }
        show(page.copy(rowCount = 7, focusRowId = 9, focusRow = 3, focusRevision = 1))
        field().assertIsFocused().assert(hasText(""))
        assertAsked("select 9 0..0")
        field().performKeyInput { pressKey(Key.Backspace) }
        assertAsked("join 9")
        file.reads.rows = rows
        show(page.copy(focusRowId = 3, focusRow = 2, focusAt = 16, focusRevision = 2))
        field().assertIsFocused().assert(hasText("Water the plants"))
        assertAsked("select 3 16..16")
    }

    @Test
    fun aRefusedChangeIsSaidForAWhileAndTheRowIsAsItWas() {
        show()
        row("Garden").begin()
        field().performTextInput("s")
        val act = file.asked.sent
        show(refusal = BotFileRefusal(act, "shape"))
        val why = file.words(R.string.file_doc_refused_shape)
        compose.onNodeWithText(why).assertExists()
        field().assert(hasText("Garden"))
        compose.mainClock.advanceTimeBy(6_100)
        compose.onNodeWithText(why).assertDoesNotExist()
        // the same refusal once more is said once more
        show(refusal = BotFileRefusal(act + 1, "shape"))
        compose.onNodeWithText(why).assertExists()
    }

    @Test
    fun aBoxIsTickedAndSaysWhatItIsFor() {
        show()
        compose.onNode(isToggleable() and SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Water the plants"))).performClick()
        assertAsked("check 3 true")
    }

    /** Addresses in a file are untrusted: a tap shows the whole of it, and nothing was loaded or opened. */
    @Test
    fun anAddressIsShownWholeBeforeAnythingOpens() {
        show()
        compose.onNodeWithText("Read the notes first").performFirstLinkClick()
        compose.onNodeWithText("https://notes.example/a?b=1").assertExists()
        assertAsked()
    }

    @Test
    fun aPictureFromElsewhereIsItsWordsAndItsAddress() {
        show()
        compose.onNodeWithText("A map").assertExists()
        compose.runOnIdle { assertEquals(emptyList<String>(), file.reads.pictures) }
        row("https://pictures.example/map.png").performClick()
        compose.onNodeWithText(file.words(R.string.burner_link_title)).assertExists()
        assertAsked()
    }

    @Test
    fun theToolsAreForTheRowThatIsWrittenIn() {
        show()
        // on a phone they come with the keyboard
        file.tool(R.string.file_doc_style_bold).assertDoesNotExist()
        row("Water the plants").begin()
        show(page.copy(selectedRowId = 3, selectedKindId = Sdk.FileRowCheck, styleIds = listOf(Sdk.FileMarkItalic), canIndent = true))
        assertAsked("select 3 16..16")
        file.tool(R.string.file_doc_style_bold).performScrollTo().performClick()
        file.tool(R.string.file_doc_style_italic).performScrollTo().performClick()
        file.tool(R.string.file_doc_deeper).performScrollTo().performClick()
        file.tool(R.string.file_doc_less_deep).assertIsNotEnabled()
        assertAsked("style bold true", "style italic false", "indent 3 true")
        // underline isn't Markdown's
        file.tool(R.string.file_doc_style_underline).assertDoesNotExist()
        file.button(R.string.file_doc_row_check).performScrollTo().performClick()
        file.button(R.string.file_doc_row_heading, 2).performClick()
        assertAsked("kind 3 heading 2")
        file.tool(R.string.file_doc_add).performScrollTo().performClick()
        file.button(R.string.file_doc_row_table).performClick()
        assertAsked("add 3 table 0")
    }

    @Test
    fun aLineIsChosenWholeAndTakenOff() {
        show()
        // it stands between the picture and the end, and has a name in place of words
        compose.onNode(
            hasClickAction() and SemanticsMatcher.keyNotDefined(SemanticsProperties.Text) and
                SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(file.words(R.string.file_doc_row_line))),
        ).performClick()
        assertAsked("select 6 0..0")
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        file.tool(R.string.remove).performScrollTo().performClick()
        assertAsked("remove 6")
    }

    @Test
    fun aTablesCellIsATextWithItsPlaceAndAMenu() {
        show()
        row("Seeds").begin()
        field().performTextInput("!")
        assertAsked("select 4 1,0 5..5", "edit 4 1,0 5..5 !", "select 4 1,0 6..6")
        file.tool(R.string.file_doc_row_table).performClick()
        file.button(R.string.file_doc_row_below).performClick()
        file.tool(R.string.file_doc_row_table).performClick()
        file.button(R.string.file_doc_column_remove).performClick()
        assertAsked("table row 4 2 true", "table column 4 0 false")
    }

    @Test
    fun aFileThatCanOnlyBeReadSaysWhyAndTakesNothing() {
        show { it.copy(readOnlyId = "signed", keptIds = listOf("comments")) }
        compose.onNodeWithText(file.words(R.string.file_doc_read_only_signed)).assertExists()
        compose.onNodeWithText(file.words(R.string.file_doc_kept, file.words(R.string.file_doc_kept_comments))).assertExists()
        row("Garden").assertDoesNotExist()
        compose.onNode(isToggleable()).assertIsNotEnabled()
        file.tool(R.string.file_doc_add).assertDoesNotExist()
    }

    @Test
    fun thePageIsSwitchedToItsTextAndBack() {
        show { it.copy(canShowSource = true) }
        row(file.words(R.string.file_doc_text)).performClick()
        assertAsked("source true")
        file.show(DocumentUi(Sdk.FileDocumentMarkdown, Sdk.FileDocumentShowsText, canShowSource = true), text = "# Garden")
        field().assert(hasText("# Garden"))
        row(file.words(R.string.file_doc_page)).performClick()
        assertAsked("source false")
    }

    /** With a keyboard the tools are keys, and Undo is told what was typed before it. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = TABLET)
    fun inAWideWindowTheToolsAlwaysStandAndHaveKeys() {
        show(page.copy(selectedKindId = Sdk.FileRowText))
        file.tool(R.string.file_doc_style_bold).assertExists().assertIsNotEnabled()
        row("Garden").begin()
        assertAsked("select 1 6..6")
        field().performKeyInput {
            withKeyDown(Key.CtrlLeft) { pressKey(Key.B) }
            withKeyDown(Key.CtrlLeft) { withKeyDown(Key.ShiftLeft) { pressKey(Key.X) } }
            // underline isn't Markdown's
            withKeyDown(Key.CtrlLeft) { pressKey(Key.U) }
            withKeyDown(Key.CtrlLeft) { pressKey(Key.Z) }
            withKeyDown(Key.CtrlLeft) { withKeyDown(Key.ShiftLeft) { pressKey(Key.Z) } }
            withKeyDown(Key.CtrlLeft) { pressKey(Key.S) }
        }
        assertAsked("style bold true", "style strike true", "undo", "redo", "save")
        field().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.K) } }
        compose.onNodeWithText(file.words(R.string.file_doc_link_address)).assertExists()
    }
}
