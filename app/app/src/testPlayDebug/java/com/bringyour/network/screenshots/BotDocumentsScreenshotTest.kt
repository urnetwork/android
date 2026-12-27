package com.bringyour.network.screenshots

import android.app.Application
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.files.BotFile
import com.bringyour.network.ui.bot.files.BotFileActions
import com.bringyour.network.ui.bot.files.BotFileChange
import com.bringyour.network.ui.bot.files.BotFileFrame
import com.bringyour.network.ui.bot.files.BotFileShown
import com.bringyour.network.ui.bot.files.BotFileUi
import com.bringyour.network.ui.bot.files.document.AskedDocument
import com.bringyour.network.ui.bot.files.document.ColumnUi
import com.bringyour.network.ui.bot.files.document.DocumentUi
import com.bringyour.network.ui.bot.files.document.GridCell
import com.bringyour.network.ui.bot.files.document.GridUi
import com.bringyour.network.ui.bot.files.document.MarkUi
import com.bringyour.network.ui.bot.files.document.PageCell
import com.bringyour.network.ui.bot.files.document.PageRow
import com.bringyour.network.ui.bot.files.document.PageUi
import com.bringyour.network.ui.bot.files.document.PdfArea
import com.bringyour.network.ui.bot.files.document.PdfField
import com.bringyour.network.ui.bot.files.document.PdfPage
import com.bringyour.network.ui.bot.files.document.PdfUi
import com.bringyour.network.ui.bot.files.document.PictureMark
import com.bringyour.network.ui.bot.files.document.PictureUi
import com.bringyour.network.ui.bot.files.document.SheetUi
import com.bringyour.network.ui.bot.files.document.StandingReads
import com.bringyour.network.ui.bot.files.document.begin
import com.bringyour.network.ui.bot.files.document.png
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

private const val LARGEST_FONT_SCALE = 2.0f
private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

/**
 * The file screen for more than text, over fixed state: a page that is
 * written in, a workbook, a picture with marks, a PDF file's form and a file
 * that nothing here draws. The system's own drawing of a PDF page isn't there
 * on a test's machine: its pages are white. What the state means is the sdk's
 * tests' to cover.
 */
class BotDocumentsScreenshotTest : ScreenshotTest() {
    private val asked = AskedDocument()
    private val reads = StandingReads { asked.sent }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun page() = drawPage("bot-document-page-compact")

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun pageLargestFont() = drawPage("bot-document-page-large-font-compact")

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun pageRightToLeft() = drawPage("bot-document-page-rtl")

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun pageExpandedLight() = drawPage("bot-document-page-light-expanded", light = true)

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun pageWithRowsSelected() = drawPage("bot-document-page-selected-compact") { selectRows() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun pageWithRowsSelectedRightToLeft() = drawPage("bot-document-page-selected-rtl", light = true) { selectRows() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun sheet() = drawSheet("bot-document-sheet-compact")

    // a sheet lies from the left in every language, and its tools as the language does
    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun sheetRightToLeft() = drawSheet("bot-document-sheet-rtl")

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun sheetExpanded() = drawSheet("bot-document-sheet-expanded")

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun picture() = drawPicture("bot-document-picture-compact") { tool(R.string.file_doc_pen) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun pictureThatIsCut() = drawPicture("bot-document-picture-crop-compact") { tool(R.string.file_doc_crop) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun pictureExpanded() = drawPicture("bot-document-picture-expanded")

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun formOnAPhone() = drawForm("bot-document-form-compact") {
        compose.onNode(hasText(words(R.string.file_doc_fill, form.fields.size)) and hasClickAction()).performClick()
    }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun formExpanded() = drawForm("bot-document-form-expanded")

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun aFileForAnotherApp() = draw(
        "bot-document-facts-compact", "garden-plan.blend",
        DocumentUi(Sdk.FileDocumentOther, Sdk.FileDocumentShowsFacts, byteCount = 3_240_000, canOpenElsewhere = true),
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    private fun words(id: Int, vararg values: Any) = ApplicationProvider.getApplicationContext<Application>().getString(id, *values)

    private fun tool(id: Int) {
        compose.onNode(hasContentDescription(words(id)) and hasClickAction()).performClick()
    }

    private fun draw(name: String, path: String, document: DocumentUi, light: Boolean = false, lines: SemanticsMatcher? = null, first: () -> Unit = {}) {
        if (light) URTheme.colors = LightURColors
        val file = BotFile(path, readOnly = "", stateId = "opened", change = BotFileChange(Sdk.FileEditorByYou, now = true), editByteCount = 0)
        val shown = BotFileShown(
            BotFileUi(
                version = 1, closed = false, path = path, file = file, document = document,
                editable = true, dirty = true, canUndo = true, canSave = true, canDiscard = true, canExport = true, canSearch = true,
            ),
        )
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                BotFileFrame(shown, object : BotFileActions {}, documentActions = asked, reads = reads)
            }
        }
        first()
        compose.captureWindow(name, lines)
    }

    private val rows = listOf(
        PageRow(1, kindId = Sdk.FileRowHeading, text = "Garden in spring", level = 1),
        PageRow(
            2, kindId = Sdk.FileRowText, text = "Start with the beds by the wall. What grew there last year is in the old notes.",
            marks = listOf(MarkUi(Sdk.FileMarkBold, 15, 31), MarkUi(Sdk.FileMarkLink, 69, 78, "https://notes.example/garden")),
        ),
        PageRow(3, kindId = Sdk.FileRowHeading, text = "This week", level = 2),
        PageRow(4, kindId = Sdk.FileRowCheck, text = "Order the seeds", isChecked = true),
        PageRow(5, kindId = Sdk.FileRowCheck, text = "Water the young trees"),
        PageRow(6, kindId = Sdk.FileRowBullet, text = "The two at the gate first", indent = 1),
        PageRow(
            7, kindId = Sdk.FileRowTable, rowCount = 3, columnCount = 3,
            cells = listOf("What", "When", "Bed", "Beans", "May", "2", "Kale", "March", "4").mapIndexed { at, text -> PageCell(at / 3, at % 3, text) },
        ),
        PageRow(8, kindId = Sdk.FileRowText, text = "Rain is better than the hose.", quote = 1),
        PageRow(9, kindId = Sdk.FileRowCode, text = "beds = 6\nwater = beds * 12", language = "python"),
    )

    /** A finger that stays on a word, and goes on to a row under it. */
    private fun selectRows() {
        val middle = { text: String -> compose.onNode(hasText(text) and hasClickAction()).fetchSemanticsNode().boundsInRoot.center }
        val from = middle("This week")
        val to = middle("Water the young trees")
        compose.onAllNodes(isRoot()).onLast().performTouchInput {
            down(from)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveTo(to)
            up()
        }
        compose.waitForIdle()
    }

    /** The person writes in a box's row, on a phone with the tools at hand, or does what [first] does. */
    private fun drawPage(
        name: String,
        light: Boolean = false,
        first: () -> Unit = { compose.onNode(hasText("Water the young trees") and hasClickAction()).begin() },
    ) {
        reads.rows = rows
        val page = PageUi(rowCount = rows.size, selectedRowId = 5, selectedKindId = Sdk.FileRowCheck, styleIds = listOf(Sdk.FileMarkItalic), canIndent = true)
        val lines = rows.filter { it.text.isNotEmpty() }.map { hasText(it.text) }.reduce(SemanticsMatcher::or) and (hasClickAction() or hasSetTextAction())
        draw(name, "garden.md", DocumentUi(Sdk.FileDocumentMarkdown, Sdk.FileDocumentShowsPage, canShowSource = true, page = page), light, lines, first)
    }

    private fun drawSheet(name: String) {
        val names = listOf("Seeds", "Soil", "Tools", "Water", "Fence", "Compost")
        val head = listOf("What", "Planned", "Paid", "Left").mapIndexed { at, text -> GridCell(0, at, text, alignId = if (at == 0) "" else "right", isBold = true) }
        reads.cells = head + names.flatMapIndexed { at, what ->
            val planned = 100 + at * 35
            listOf(GridCell(at + 1, 0, what)) + listOf(planned, planned / 2, planned - planned / 2).mapIndexed { place, value -> GridCell(at + 1, place + 1, "$value.00", alignId = "right", isOld = at == 5 && place == 2) }
        } + GridCell(8, 0, "Shared with the neighbors", columnCount = 3, isItalic = true) + GridCell(8, 3, "#REF!", alignId = "center", isError = true)
        val grid = GridUi(
            sheets = listOf(SheetUi(1, "Spring"), SheetUi(2, "Q2"), SheetUi(3, "Last year")), sheetId = 1, rowCount = 200, columnCount = 8,
            filledRowCount = 9, filledColumnCount = 4, frozenRowCount = 1, frozenColumnCount = 1,
            columns = List(8) { ColumnUi(('A' + it).toString(), 10.0) }, row = 2, column = 3, cell = "D3", input = "=B3-C3", result = "68.00", oldCount = 1,
            canChangeRows = true, canChangeColumns = true, canChangeSheets = true,
        )
        draw(name, "garden-costs.xlsx", DocumentUi(Sdk.FileDocumentWorkbook, Sdk.FileDocumentShowsGrid, grid = grid, keptIds = listOf("charts", "comments")))
    }

    private fun drawPicture(name: String, first: () -> Unit = {}) {
        reads.content = png(1200, 800) { canvas ->
            val paint = Paint()
            canvas.drawColor(Color.rgb(0x9C, 0xC8, 0xE8))
            canvas.drawRect(0f, 520f, 1200f, 800f, paint.apply { color = Color.rgb(0x5A, 0x8F, 0x4E) })
            canvas.drawRect(420f, 300f, 780f, 600f, paint.apply { color = Color.rgb(0xC9, 0x6F, 0x4A) })
            canvas.drawCircle(1000f, 180f, 80f, paint.apply { color = Color.rgb(0xF6, 0xD3, 0x5B) })
        }
        val picture = PictureUi(
            1200, 800, hasLocation = true, colors = listOf("#E02020", "#F0C000", "#20A040", "#2060E0", "#000000", "#FFFFFF"), widths = listOf(6, 12, 24),
            marks = listOf(
                PictureMark(Sdk.FilePictureArrow, "#E02020", 12, listOf(200, 200, 410, 340)),
                PictureMark(Sdk.FilePictureHighlight, "#F0C000", 24, listOf(440, 640, 600, 650, 760, 640)),
                PictureMark(Sdk.FilePictureBlur, "", 0, listOf(520, 420, 680, 600)),
            ),
        )
        draw(name, "house.jpg", DocumentUi(Sdk.FileDocumentPicture, Sdk.FileDocumentShowsPicture, picture = picture)) {
            // it is decoded beside the test's own clock
            val canvas = hasContentDescription(words(R.string.file_doc_row_picture)) and SemanticsMatcher.keyNotDefined(SemanticsProperties.ProgressBarRangeInfo)
            compose.waitUntil(10_000) { compose.onAllNodes(canvas).fetchSemanticsNodes().isNotEmpty() }
            first()
        }
    }

    private val form = PdfUi(
        pages = List(3) { PdfPage(595.0, 842.0) },
        fields = listOf(
            PdfField("name", label = "Name", kindId = Sdk.FilePdfFieldText, area = PdfArea(80.0, 120.0, 400.0, 140.0), value = "Robin Example", isRequired = true),
            PdfField("bed", label = "Bed", kindId = Sdk.FilePdfFieldChoice, value = "North", options = listOf("North", "South")),
            PdfField("size", label = "Size", kindId = Sdk.FilePdfFieldRadio, value = "Small", onValue = "Small"),
            PdfField("size", label = "Size", kindId = Sdk.FilePdfFieldRadio, value = "Small", onValue = "Large"),
            PdfField("rules", label = "I keep the paths clear", kindId = Sdk.FilePdfFieldCheck, value = "Yes", onValue = "Yes"),
            PdfField("more", label = "Anything else", kindId = Sdk.FilePdfFieldText, isLong = true),
        ),
        colors = listOf("#000000", "#2060E0"), widths = listOf(1, 2, 4),
    )

    private fun drawForm(name: String, first: () -> Unit = {}) {
        reads.waits = true
        draw(name, "garden-form.pdf", DocumentUi(Sdk.FileDocumentPdf, Sdk.FileDocumentShowsPdf, pdf = form), first = first)
    }
}
