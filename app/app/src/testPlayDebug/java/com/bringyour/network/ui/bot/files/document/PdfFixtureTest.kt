package com.bringyour.network.ui.bot.files.document

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TABLET = "en-rUS-w1280dp-h900dp"

/** A PDF file: its fields as a form, a note where it was tapped, and a drawing that is put, moved and taken off. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h1600dp")
class PdfFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val file by lazy { StandingFile(compose, "form.pdf") }

    private val pdf = PdfUi(
        pages = listOf(PdfPage(600.0, 800.0), PdfPage(600.0, 800.0)),
        fields = listOf(
            PdfField("name", label = "Full name", kindId = Sdk.FilePdfFieldText, area = PdfArea(100.0, 100.0, 400.0, 130.0), maxLength = 5, isRequired = true),
            PdfField("agree", kindId = Sdk.FilePdfFieldCheck, onValue = "Yes"),
            PdfField("size", kindId = Sdk.FilePdfFieldRadio, value = "S", onValue = "S"),
            PdfField("size", kindId = Sdk.FilePdfFieldRadio, value = "S", onValue = "L"),
            PdfField("country", kindId = Sdk.FilePdfFieldChoice, value = "North", options = listOf("North", "South")),
            PdfField("sum", kindId = Sdk.FilePdfFieldText, value = "12", canEdit = false),
        ),
        colors = listOf("#000000", "#2060E0"), widths = listOf(1, 2, 4),
    )

    @Before
    fun open() {
        // the pages stay white: the system's own drawing isn't what is looked at here
        file.reads.waits = true
        file.open()
    }

    private fun show(pdf: PdfUi = this.pdf, change: (DocumentUi) -> DocumentUi = { it }) =
        file.show(change(DocumentUi(Sdk.FileDocumentPdf, Sdk.FileDocumentShowsPdf, pdf = pdf)))

    private fun field(label: String) = compose.onNode(hasContentDescription(label) and hasSetTextAction())
    private fun entry(words: String) = compose.onNode(hasText(words) and hasClickAction())
    private fun page(number: Int) = compose.onNodeWithContentDescription("$number / 2")
    private fun assertAsked(vararg expected: String) = file.assertAsked(*expected)

    /** The numbers of the one act that was asked, after its name. */
    private fun askedNumbers(act: String): List<Double> = compose.runOnIdle {
        val said = file.asked.take().single()
        assertTrue(said, said.startsWith("$act "))
        Regex("-?\\d+(\\.\\d+)?").findAll(said.replace(Regex("#\\w+"), "")).map { it.value.toDouble() }.toList()
    }

    @Test
    fun theFormIsFilledInAsTheTypingRests() {
        show()
        file.button(R.string.file_doc_fill, 6).performClick()
        field("Full name *").performTextInput("Ada")
        assertAsked()
        compose.mainClock.advanceTimeBy(500)
        assertAsked("fill name Ada")
        // what the field has no room for isn't taken
        field("Full name *").performTextInput(" Example")
        compose.mainClock.advanceTimeBy(500)
        assertAsked()
        entry("agree").performClick()
        entry("L").performClick()
        entry("North").performClick()
        entry("South").performClick()
        assertAsked("fill agree Yes", "fill size L", "fill country South")
        // what was typed last is told before the form closes
        field("Full name *").performTextInput("n")
        file.button(R.string.done).performClick()
        assertAsked("fill name Adan")
        page(1).assertExists()
    }

    @Test
    fun aTapOnAFieldGoesToItInTheForm() {
        show()
        page(1).performTouchInput { click(Offset(width * 200f / 600, height * 115f / 800)) }
        field("Full name *").assertIsFocused()
        assertAsked()
    }

    @Test
    fun aNoteStandsWhereThePageWasTapped() {
        show()
        file.tool(R.string.file_doc_note).performClick()
        compose.onNodeWithText(file.words(R.string.file_doc_note_place)).assertExists()
        page(1).performTouchInput { click(Offset(width * 150f / 600, height * 600f / 800)) }
        compose.onNodeWithText(file.words(R.string.file_doc_note_place)).assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextInput("Ask")
        file.button(R.string.done).performClick()
        val (page, left, top) = askedNumbers("note")
        assertEquals(0.0, page, 0.0)
        assertEquals(150.0, left, 1.0)
        assertEquals(600.0, top, 1.0)
    }

    @Test
    fun aSignatureIsDrawnMovedAndPut() {
        show()
        file.button(R.string.file_doc_sign).performClick()
        // it is a drawing, and says so
        compose.onNodeWithText(file.words(R.string.file_doc_sign_note)).assertExists()
        val paper = compose.onNode(hasContentDescription(file.words(R.string.file_doc_sign)) and !hasClickAction())
        paper.performTouchInput {
            down(Offset(20f, 20f))
            moveTo(Offset(120f, 70f))
            up()
            down(Offset(20f, 70f))
            moveTo(Offset(120f, 20f))
            up()
        }
        file.button(R.string.done).performClick()
        assertAsked()
        // two fifths of the page wide, in its middle, until it is moved
        paper.performTouchInput {
            down(center)
            moveBy(Offset(0f, 200f))
            moveBy(Offset(0f, 200f))
            up()
        }
        file.button(R.string.file_doc_put).performClick()
        val numbers = askedNumbers("drawing")
        assertEquals(listOf(0.0, 1.0), numbers.take(2))
        val across = numbers.drop(2).filterIndexed { at, _ -> at % 2 == 0 }
        val down = numbers.drop(2).filterIndexed { at, _ -> at % 2 == 1 }
        assertEquals(180.0, across.min(), 1.0)
        assertEquals(420.0, across.max(), 1.0)
        assertEquals(120.0, down.max() - down.min(), 1.0)
        assertTrue(400 < down.average() && down.max() <= 800)
    }

    @Test
    fun whatIsNotSavedIsTakenOff() {
        show(pdf.copy(added = listOf(PdfAdded(5, isNote = true, text = "Ask", area = PdfArea(100.0, 400.0, 120.0, 420.0)))))
        compose.onNode(hasContentDescription("Ask") and hasClickAction()).performClick()
        assertAsked()
        file.button(R.string.remove).performClick()
        assertAsked("take off 5")
    }

    @Test
    fun aFileThatTheSystemCannotDrawHasItsFormAndItsFacts() {
        file.reads.waits = false
        show(pdf.copy(fileRevision = 1)) { it.copy(byteCount = 3_000_000, canOpenElsewhere = true) }
        page(1).assertDoesNotExist()
        file.button(R.string.file_doc_fill, 6).assertExists()
        file.button(R.string.file_doc_elsewhere).performClick()
        assertAsked("elsewhere")
    }

    @Test
    fun wordsThatTheFormHasNoLettersForArePainted() {
        show(pdf.copy(words = PdfWords("Zoë", isLong = false, width = 300, height = 30, size = 20)))
        compose.waitUntil(10_000) { file.asked.sent == 1L }
        assertAsked("words PNG")
    }

    /** In a wide window the form stands beside the pages, and a file that can only be read is filled in nowhere. */
    @Test
    @Config(qualifiers = TABLET)
    fun inAWideWindowTheFormStandsBesideThePages() {
        show()
        page(1).assertExists()
        field("Full name *").performTextInput("Ada")
        file.button(R.string.save).performClick()
        assertAsked("fill name Ada", "save")
        file.button(R.string.file_doc_fill, 6).assertDoesNotExist()
        show { it.copy(readOnlyId = "password") }
        compose.onNodeWithText(file.words(R.string.file_doc_read_only_password)).assertExists()
        field("Full name *").assertDoesNotExist()
        file.tool(R.string.file_doc_note).assertDoesNotExist()
    }
}
