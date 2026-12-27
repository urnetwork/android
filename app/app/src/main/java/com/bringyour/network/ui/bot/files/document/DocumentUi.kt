package com.bringyour.network.ui.bot.files.document

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.programs.strings
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.FileDocument
import com.bringyour.sdk.FileGrid
import com.bringyour.sdk.FileGridCell
import com.bringyour.sdk.FileGridRow
import com.bringyour.sdk.FileMark
import com.bringyour.sdk.FilePage
import com.bringyour.sdk.FilePageCell
import com.bringyour.sdk.FilePageRow
import com.bringyour.sdk.FilePdf
import com.bringyour.sdk.FilePdfAdded
import com.bringyour.sdk.FilePdfField
import com.bringyour.sdk.FilePicture
import com.bringyour.sdk.FilePictureMark

/**
 * An open file that is more than plain text (sdk, file_document_view.go), without its rows and cells, which are read
 * as they come into sight ([DocumentReads]). All words of a file are untrusted, and a place in a text is in UTF-16.
 */
@Immutable
internal data class DocumentUi(
    // Sdk.FileDocument* values: what the file is, and how it is drawn now
    val kindId: String,
    val showsId: String,
    val canShowSource: Boolean = false,
    val revision: Long = 0,
    val page: PageUi? = null,
    val grid: GridUi? = null,
    val picture: PictureUi? = null,
    val pdf: PdfUi? = null,
    // why it can only be read, "" when it can be changed
    val readOnlyId: String = "",
    // what stays in the file and isn't shown
    val keptIds: List<String> = emptyList(),
    val found: FoundUi? = null,
    val byteCount: Long = 0,
    val canOpenElsewhere: Boolean = false,
    // an Sdk.FileElsewhere* value, "" for no copy in another app, and the copy to hand over once
    val elsewhereId: String = "",
    val elsewherePath: String = "",
    val mediaType: String = "",
)

/** Where Find stands: a row of a page, a cell of its table or of a grid, or a page of a PDF file. The app goes there when [revision] rises. */
@Immutable
internal data class FoundUi(
    val rowId: Long = 0,
    val rowIndex: Int = 0,
    val row: Int = -1,
    val column: Int = -1,
    val start: Int = 0,
    val end: Int = 0,
    val page: Int = -1,
    val revision: Long = 0,
)

/** A page without its rows. The app goes to [focusRowId] when [focusRevision] rises. */
@Immutable
internal data class PageUi(
    val rowCount: Int,
    val focusRowId: Long = 0,
    val focusRow: Int = 0,
    val focusAt: Int = 0,
    val focusRevision: Long = 0,
    // what stands where the person writes
    val selectedRowId: Long = 0,
    val selectedKindId: String = "",
    val selectedLevel: Int = 0,
    val styleIds: List<String> = emptyList(),
    val selectedLink: String = "",
    val canUnderline: Boolean = false,
    val canIndent: Boolean = false,
    val canOutdent: Boolean = false,
)

/** A piece of a text: an Sdk.FileMark* value, and where a link leads or which picture stands there. */
@Immutable
internal data class MarkUi(val kindId: String, val start: Int, val end: Int, val target: String = "")

@Immutable
internal data class PageCell(
    val row: Int,
    val column: Int,
    val text: String,
    // 0 for one that another stands over
    val columnCount: Int = 1,
    val marks: List<MarkUi> = emptyList(),
    val canEdit: Boolean = true,
)

@Immutable
internal data class PageRow(
    val id: Long,
    val revision: Long = 0,
    // an Sdk.FileRow* value
    val kindId: String,
    val text: String = "",
    val marks: List<MarkUi> = emptyList(),
    val level: Int = 0,
    val indent: Int = 0,
    val quote: Int = 0,
    val label: String = "",
    val isChecked: Boolean = false,
    // "", center or right
    val alignId: String = "",
    val language: String = "",
    val cells: List<PageCell> = emptyList(),
    val rowCount: Int = 0,
    val columnCount: Int = 0,
    // "" for a picture that isn't in the file, whose address is [target]
    val pictureKey: String = "",
    val target: String = "",
    val words: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val keptId: String = "",
    val canEdit: Boolean = true,
)

@Immutable
internal data class SheetUi(val id: Long, val name: String)

/** A column's name, and how many letters wide it is. */
@Immutable
internal data class ColumnUi(val name: String, val width: Double, val isHidden: Boolean = false)

/** A table or a workbook's sheet, without its cells. */
@Immutable
internal data class GridUi(
    val sheets: List<SheetUi> = emptyList(),
    val sheetId: Long = 0,
    val rowCount: Int,
    val columnCount: Int,
    val filledRowCount: Int = rowCount,
    val filledColumnCount: Int = columnCount,
    val frozenRowCount: Int = 0,
    val frozenColumnCount: Int = 0,
    val columns: List<ColumnUi>,
    // the chosen cell, its name, what was typed in it and what its formula gives
    val row: Int = 0,
    val column: Int = 0,
    val cell: String = "",
    val input: String = "",
    val result: String = "",
    val oldCount: Int = 0,
    val canChangeRows: Boolean = false,
    val canChangeColumns: Boolean = false,
    val canChangeSheets: Boolean = false,
)

@Immutable
internal data class GridCell(
    val row: Int,
    val column: Int,
    // as it is shown: the sdk has given a number its form
    val text: String,
    val alignId: String = "",
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isError: Boolean = false,
    // a result from before the person's change
    val isOld: Boolean = false,
    // more than 1 for one that stands over others, 0 for one that another stands over
    val rowCount: Int = 1,
    val columnCount: Int = 1,
)

@Immutable
internal data class GridRow(val row: Int, val isHidden: Boolean = false, val cells: List<GridCell> = emptyList())

/** What the person put on a picture, in the pixels of the picture as it is shown. */
@Immutable
internal data class PictureMark(val kindId: String, val color: String, val width: Int, val points: List<Int>)

/** The file's own picture upright, turned to the right [turnCount] times, moved by [left] and [top], cut to [width] by [height]. */
@Immutable
internal data class PictureUi(
    val width: Int,
    val height: Int,
    val turnCount: Int = 0,
    val left: Int = 0,
    val top: Int = 0,
    val fullWidth: Int = width,
    val fullHeight: Int = height,
    val marks: List<PictureMark> = emptyList(),
    val hasLocation: Boolean = false,
    val savesAs: String = "",
    val needsOpening: Boolean = false,
    val fileRevision: Long = 0,
    // what a line can be drawn with
    val colors: List<String> = emptyList(),
    val widths: List<Int> = emptyList(),
)

@Immutable
internal data class PdfField(
    val name: String,
    val label: String = "",
    // an Sdk.FilePdfField* value
    val kindId: String,
    val page: Int = 0,
    val area: PdfArea = PdfArea(),
    val value: String = "",
    val onValue: String = "",
    val options: List<String> = emptyList(),
    val isLong: Boolean = false,
    val isSecret: Boolean = false,
    val isRequired: Boolean = false,
    val maxLength: Int = 0,
    val canEdit: Boolean = true,
    val canTypeAny: Boolean = false,
)

/** A place on a page of a PDF file, in points from its top left. */
@Immutable
internal data class PdfArea(val left: Double = 0.0, val top: Double = 0.0, val right: Double = 0.0, val bottom: Double = 0.0) {
    fun has(x: Double, y: Double) = x in left..right && y in top..bottom
}

@Immutable
internal data class PdfPage(val width: Double, val height: Double)

/** A note or a drawing that isn't saved yet. The drawing is in the page itself. */
@Immutable
internal data class PdfAdded(
    val id: Long,
    val isNote: Boolean,
    val text: String = "",
    val page: Int = 0,
    val area: PdfArea = PdfArea(),
)

/** Words that the form's own letters can't write, for the app to paint. */
@Immutable
internal data class PdfWords(val text: String, val isLong: Boolean, val width: Int, val height: Int, val size: Int)

@Immutable
internal data class PdfUi(
    val pages: List<PdfPage>,
    val fields: List<PdfField> = emptyList(),
    val added: List<PdfAdded> = emptyList(),
    val words: PdfWords? = null,
    val fileRevision: Long = 0,
    // what a drawing can be made with, the widths in points
    val colors: List<String> = emptyList(),
    val widths: List<Int> = emptyList(),
)

internal fun FileDocument.toUi() = DocumentUi(
    kindId = kindId,
    showsId = showsId,
    canShowSource = canShowSource,
    revision = revision,
    page = page?.toUi(),
    grid = grid?.toUi(),
    picture = picture?.toUi(),
    pdf = pdf?.toUi(),
    readOnlyId = readOnlyId,
    keptIds = keptIds?.strings().orEmpty(),
    found = found?.let {
        FoundUi(it.rowId, it.rowIndex.toInt(), it.row.toInt(), it.column.toInt(), it.start.toInt(), it.end.toInt(), it.page.toInt(), it.revision)
    },
    byteCount = byteCount,
    canOpenElsewhere = canOpenElsewhere,
    elsewhereId = elsewhereId,
    elsewherePath = elsewherePath,
    mediaType = mediaType,
)

private fun FilePage.toUi() = PageUi(
    rowCount = rowCount.toInt(),
    focusRowId = focusRowId,
    focusRow = focusRow.toInt(),
    focusAt = focusAt.toInt(),
    focusRevision = focusRevision,
    selectedRowId = selectedRowId,
    selectedKindId = selectedKindId,
    selectedLevel = selectedLevel.toInt(),
    styleIds = styleIds?.strings().orEmpty(),
    selectedLink = selectedLink,
    canUnderline = canUnderline,
    canIndent = canIndent,
    canOutdent = canOutdent,
)

private fun FileMark.toUi() = MarkUi(kindId, start.toInt(), end.toInt(), target)

private fun FilePageCell.toUi() = PageCell(
    row.toInt(), column.toInt(), text, columnCount.toInt(), marks?.let { sdkValues(it.len(), it::get, FileMark::toUi) }.orEmpty(), canEdit,
)

internal fun FilePageRow.toUi() = PageRow(
    id = id,
    revision = revision,
    kindId = kindId,
    text = text,
    marks = marks?.let { sdkValues(it.len(), it::get, FileMark::toUi) }.orEmpty(),
    level = level.toInt(),
    indent = indent.toInt(),
    quote = quote.toInt(),
    label = label,
    isChecked = isChecked,
    alignId = alignId,
    language = language,
    cells = cells?.let { sdkValues(it.len(), it::get, FilePageCell::toUi) }.orEmpty(),
    rowCount = rowCount.toInt(),
    columnCount = columnCount.toInt(),
    pictureKey = pictureKey,
    target = target,
    words = words,
    width = width.toInt(),
    height = height.toInt(),
    keptId = keptId,
    canEdit = canEdit,
)

private fun FileGrid.toUi() = GridUi(
    sheets = sheets?.let { all -> sdkValues(all.len(), all::get) { SheetUi(it.id, it.name) } }.orEmpty(),
    sheetId = sheetId,
    rowCount = rowCount.toInt(),
    columnCount = columnCount.toInt(),
    filledRowCount = filledRowCount.toInt(),
    filledColumnCount = filledColumnCount.toInt(),
    frozenRowCount = frozenRowCount.toInt(),
    frozenColumnCount = frozenColumnCount.toInt(),
    columns = columns?.let { all -> sdkValues(all.len(), all::get) { ColumnUi(it.name, it.width, it.isHidden) } }.orEmpty(),
    row = row.toInt(),
    column = column.toInt(),
    cell = cell,
    input = input,
    result = result,
    oldCount = oldCount.toInt(),
    canChangeRows = canChangeRows,
    canChangeColumns = canChangeColumns,
    canChangeSheets = canChangeSheets,
)

internal fun FileGridRow.toUi(): GridRow {
    val at = row.toInt()
    return GridRow(at, isHidden, cells?.let { all -> sdkValues(all.len(), all::get) { it.toUi(at) } }.orEmpty())
}

private fun FileGridCell.toUi(row: Int) =
    GridCell(row, column.toInt(), text, alignId, isBold, isItalic, isError, isOld, rowCount.toInt(), columnCount.toInt())

private fun FilePicture.toUi() = PictureUi(
    width = width.toInt(),
    height = height.toInt(),
    turnCount = turnCount.toInt(),
    left = left.toInt(),
    top = top.toInt(),
    fullWidth = fullWidth.toInt(),
    fullHeight = fullHeight.toInt(),
    marks = marks?.let { sdkValues(it.len(), it::get, FilePictureMark::toUi) }.orEmpty(),
    hasLocation = hasLocation,
    savesAs = savesAs,
    needsOpening = needsOpening,
    fileRevision = fileRevision,
    colors = colors?.strings().orEmpty(),
    widths = widths?.let { all -> sdkValues(all.len(), all::get) { it.toInt() } }.orEmpty(),
)

private fun FilePictureMark.toUi() =
    PictureMark(kindId, color, width.toInt(), points?.let { all -> sdkValues(all.len(), all::get) { it.toInt() } }.orEmpty())

private fun FilePdf.toUi() = PdfUi(
    pages = pages?.let { all -> sdkValues(all.len(), all::get) { PdfPage(it.width, it.height) } }.orEmpty(),
    fields = fields?.let { sdkValues(it.len(), it::get, FilePdfField::toUi) }.orEmpty(),
    added = added?.let { sdkValues(it.len(), it::get, FilePdfAdded::toUi) }.orEmpty(),
    words = words?.let { PdfWords(it.text, it.isLong, it.width.toInt(), it.height.toInt(), it.size.toInt()) },
    fileRevision = fileRevision,
    colors = colors?.strings().orEmpty(),
    widths = widths?.let { all -> sdkValues(all.len(), all::get) { it.toInt() } }.orEmpty(),
)

private fun FilePdfField.toUi() = PdfField(
    name = name,
    label = label,
    kindId = kindId,
    page = page.toInt(),
    area = PdfArea(left, top, right, bottom),
    value = value,
    onValue = onValue,
    options = options?.strings().orEmpty(),
    isLong = isLong,
    isSecret = isSecret,
    isRequired = isRequired,
    maxLength = maxLength.toInt(),
    canEdit = canEdit,
    canTypeAny = canTypeAny,
)

private fun FilePdfAdded.toUi() = PdfAdded(id, isNote, text, page.toInt(), PdfArea(left, top, right, bottom))
