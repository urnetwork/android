package com.bringyour.network.ui.bot.files.document

import com.bringyour.network.ui.bot.files.BotFileEdit
import com.bringyour.network.ui.bot.files.BotFileScreenModel
import com.bringyour.network.ui.kit.sdkValues

/** Which cells: from a row and a column on. */
internal data class GridPlace(val row: Int, val column: Int, val rowCount: Int = 1, val columnCount: Int = 1)

/** What a person does to a document, one call for each act. They run off the main thread, in their order. */
internal interface DocumentActions {
    /** How many acts were given so far. What was read after fewer is older than the person's last act. */
    val sent: Long get() = 0

    fun showSource(on: Boolean) = Unit
    fun editRow(rowId: Long, edit: BotFileEdit) = Unit
    fun editTableCell(rowId: Long, row: Int, column: Int, edit: BotFileEdit) = Unit
    fun joinRow(rowId: Long) = Unit

    /** Puts [text] in place of all from [from] to [to], over rows: the last one's rest joins the first. "" takes it out. */
    fun editRows(from: PageSpot, to: PageSpot, text: String) = Unit

    /** Where the person writes, [row] and [column] -1 outside of a table. */
    fun selectRow(rowId: Long, row: Int, column: Int, start: Int, end: Int) = Unit
    fun styleSelection(kindId: String, on: Boolean) = Unit

    /** "" takes the link off. */
    fun linkSelection(address: String) = Unit
    fun setRowKind(rowId: Long, kindId: String, level: Int) = Unit
    fun indentRow(rowId: Long, deeper: Boolean) = Unit
    fun checkRow(rowId: Long, on: Boolean) = Unit
    fun addRow(afterRowId: Long, kindId: String, level: Int) = Unit
    fun removeRow(rowId: Long) = Unit

    /** Puts a row in before [row], or takes it out. */
    fun changeTableRow(rowId: Long, row: Int, add: Boolean) = Unit
    fun changeTableColumn(rowId: Long, column: Int, add: Boolean) = Unit

    fun chooseCell(row: Int, column: Int) = Unit

    /** An Sdk.FileMove* value. Which cell that is, the sdk knows. */
    fun moveCell(directionId: String) = Unit
    fun setCell(row: Int, column: Int, text: String) = Unit
    fun pasteCells(row: Int, column: Int, text: String) = Unit
    fun clearCells(place: GridPlace) = Unit
    fun changeRows(row: Int, count: Int, add: Boolean) = Unit
    fun changeColumns(column: Int, count: Int, add: Boolean) = Unit
    fun chooseSheet(id: Long) = Unit
    fun addSheet(name: String) = Unit
    fun renameSheet(id: Long, name: String) = Unit
    fun removeSheet(id: Long) = Unit

    fun turnPicture(right: Boolean) = Unit
    fun cropPicture(left: Int, top: Int, right: Int, bottom: Int) = Unit

    /** [points] as "12,30 14,31", in pixels of the picture as it is shown. */
    fun markPicture(kindId: String, color: String, width: Int, points: String) = Unit
    fun blurPicture(left: Int, top: Int, right: Int, bottom: Int) = Unit

    /** The picture as a PNG file, or nothing where the system can't read it either. */
    fun putPicture(content: ByteArray) = Unit

    fun fillField(name: String, text: String) = Unit
    fun putWords(content: ByteArray) = Unit
    fun addNote(page: Int, left: Double, top: Double, text: String) = Unit
    fun addDrawing(page: Int, color: String, width: Double, points: String) = Unit
    fun removeAdded(id: Long) = Unit

    fun openElsewhere() = Unit
    fun bringBack() = Unit
}

/** What was read of a document, after [acts] of the person's acts. */
internal class DocumentRead<T>(val acts: Long, val value: T)

/** What is read of a document as it comes into sight, in one line with the acts. null when it is no longer this member's. */
internal interface DocumentReads {
    /** Rows of a page. One of [held] is taken again while its revision stands. */
    suspend fun rows(from: Int, count: Int, held: Map<Long, PageRow> = emptyMap()): DocumentRead<List<PageRow>>? = null
    suspend fun cells(places: List<GridPlace>): DocumentRead<List<GridRow>>? = null

    /** A picture in a page, by its key. */
    suspend fun picture(key: String): ByteArray? = null

    /** The whole file, with the person's changes where it is a PDF file. */
    suspend fun file(): ByteArray? = null
    suspend fun copyCells(place: GridPlace): String? = null

    /** What is selected in a page as a text, rows out of sight among it. */
    suspend fun copyRows(from: PageSpot, to: PageSpot): String? = null
}

/** The sdk's editor for the document's parts. */
internal class DocumentModel(private val model: BotFileScreenModel) : DocumentActions, DocumentReads {
    override val sent: Long get() = model.sent

    override fun showSource(on: Boolean) = model.act { showSource(on) }
    override fun editRow(rowId: Long, edit: BotFileEdit) = model.act { editRow(rowId, edit.start.toLong(), edit.end.toLong(), edit.text) }
    override fun editTableCell(rowId: Long, row: Int, column: Int, edit: BotFileEdit) =
        model.act { editTableCell(rowId, row.toLong(), column.toLong(), edit.start.toLong(), edit.end.toLong(), edit.text) }
    override fun joinRow(rowId: Long) = model.act { joinRow(rowId) }
    override fun editRows(from: PageSpot, to: PageSpot, text: String) = model.act { editRows(from.rowId, from.at.toLong(), to.rowId, to.at.toLong(), text) }
    override fun selectRow(rowId: Long, row: Int, column: Int, start: Int, end: Int) =
        model.act { selectRow(rowId, row.toLong(), column.toLong(), start.toLong(), end.toLong()) }
    override fun styleSelection(kindId: String, on: Boolean) = model.act { styleSelection(kindId, on) }
    override fun linkSelection(address: String) = model.act { linkSelection(address) }
    override fun setRowKind(rowId: Long, kindId: String, level: Int) = model.act { setRowKind(rowId, kindId, level.toLong()) }
    override fun indentRow(rowId: Long, deeper: Boolean) = model.act { indentRow(rowId, deeper) }
    override fun checkRow(rowId: Long, on: Boolean) = model.act { checkRow(rowId, on) }
    override fun addRow(afterRowId: Long, kindId: String, level: Int) = model.act { addRow(afterRowId, kindId, level.toLong()) }
    override fun removeRow(rowId: Long) = model.act { removeRow(rowId) }
    override fun changeTableRow(rowId: Long, row: Int, add: Boolean) = model.act { changeTableRow(rowId, row.toLong(), add) }
    override fun changeTableColumn(rowId: Long, column: Int, add: Boolean) = model.act { changeTableColumn(rowId, column.toLong(), add) }

    override fun chooseCell(row: Int, column: Int) = model.act { chooseCell(row.toLong(), column.toLong()) }
    override fun moveCell(directionId: String) = model.act { moveCell(directionId) }
    override fun setCell(row: Int, column: Int, text: String) = model.act { setCell(row.toLong(), column.toLong(), text) }
    override fun pasteCells(row: Int, column: Int, text: String) = model.act { pasteCells(row.toLong(), column.toLong(), text) }
    override fun clearCells(place: GridPlace) =
        model.act { clearCells(place.row.toLong(), place.column.toLong(), place.rowCount.toLong(), place.columnCount.toLong()) }
    override fun changeRows(row: Int, count: Int, add: Boolean) = model.act { changeRows(row.toLong(), count.toLong(), add) }
    override fun changeColumns(column: Int, count: Int, add: Boolean) = model.act { changeColumns(column.toLong(), count.toLong(), add) }
    override fun chooseSheet(id: Long) = model.act { chooseSheet(id) }
    override fun addSheet(name: String) = model.act { addSheet(name) }
    override fun renameSheet(id: Long, name: String) = model.act { renameSheet(id, name) }
    override fun removeSheet(id: Long) = model.act { removeSheet(id) }

    override fun turnPicture(right: Boolean) = model.act { turnPicture(right) }
    override fun cropPicture(left: Int, top: Int, right: Int, bottom: Int) =
        model.act { cropPicture(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()) }
    override fun markPicture(kindId: String, color: String, width: Int, points: String) = model.act { markPicture(kindId, color, width.toLong(), points) }
    override fun blurPicture(left: Int, top: Int, right: Int, bottom: Int) =
        model.act { blurPicture(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()) }
    override fun putPicture(content: ByteArray) = model.act { putPicture(content) }

    override fun fillField(name: String, text: String) = model.act { fillField(name, text) }
    override fun putWords(content: ByteArray) = model.act { putWords(content) }
    override fun addNote(page: Int, left: Double, top: Double, text: String) = model.act { addNote(page.toLong(), left, top, text) }
    override fun addDrawing(page: Int, color: String, width: Double, points: String) = model.act { addDrawing(page.toLong(), color, width, points) }
    override fun removeAdded(id: Long) = model.act { removeAdded(id) }

    override fun openElsewhere() = model.act { openElsewhere() }
    override fun bringBack() = model.act { bringBack() }

    override suspend fun rows(from: Int, count: Int, held: Map<Long, PageRow>) = model.ask {
        val rows = getPageRows(from.toLong(), count.toLong())
        sdkValues(rows.len(), rows::get) { row -> held[row.id]?.takeIf { it.revision == row.revision } ?: row.toUi() }
    }

    override suspend fun cells(places: List<GridPlace>) = model.ask {
        places.flatMap { place ->
            val rows = getGridRows(place.row.toLong(), place.rowCount.toLong(), place.column.toLong(), place.columnCount.toLong())
            sdkValues(rows.len(), rows::get) { it.toUi() }
        }
    }

    // these come out of the sdk as nothing where there is none
    override suspend fun picture(key: String): ByteArray? = model.ask<ByteArray?> { getPicture(key) }?.value
    override suspend fun file(): ByteArray? = model.ask<ByteArray?> { file }?.value
    override suspend fun copyCells(place: GridPlace): String? = model.ask<String?> {
        copyCells(place.row.toLong(), place.column.toLong(), place.rowCount.toLong(), place.columnCount.toLong())
    }?.value

    override suspend fun copyRows(from: PageSpot, to: PageSpot): String? = model.ask<String?> { copyRows(from.rowId, from.at.toLong(), to.rowId, to.at.toLong()) }?.value
}
