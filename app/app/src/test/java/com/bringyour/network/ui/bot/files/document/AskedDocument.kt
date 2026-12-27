package com.bringyour.network.ui.bot.files.document

import com.bringyour.network.ui.bot.files.BotFileEdit

/** What was asked of the sdk's editor, one line for each act, as "edit 7 0..0 a". */
internal class AskedDocument : DocumentActions {
    private val asked = mutableListOf<String>()
    override var sent = 0L
        private set

    /** All acts since the last look. */
    fun take(): List<String> = asked.toList().also { asked.clear() }

    /** Something asked of the file itself meanwhile, in the same order: Save, Undo. */
    fun also(what: String) {
        asked += what
    }

    private fun say(vararg words: Any) {
        sent += 1
        asked += words.joinToString(" ").replace("\n", "\\n").replace(LINE_BREAK.toString(), "\\l")
    }

    private fun said(edit: BotFileEdit) = "${edit.start}..${edit.end} ${edit.text}"

    override fun showSource(on: Boolean) = say("source", on)
    override fun editRow(rowId: Long, edit: BotFileEdit) = say("edit", rowId, said(edit))
    override fun editTableCell(rowId: Long, row: Int, column: Int, edit: BotFileEdit) = say("edit", rowId, "$row,$column", said(edit))
    override fun joinRow(rowId: Long) = say("join", rowId)
    override fun editRows(from: PageSpot, to: PageSpot, text: String) = say("edit rows", "${from.rowId},${from.at}..${to.rowId},${to.at}", text)
    override fun selectRow(rowId: Long, row: Int, column: Int, start: Int, end: Int) =
        if (row < 0) say("select", rowId, "$start..$end") else say("select", rowId, "$row,$column", "$start..$end")
    override fun styleSelection(kindId: String, on: Boolean) = say("style", kindId, on)
    override fun linkSelection(address: String) = say("link", address)
    override fun setRowKind(rowId: Long, kindId: String, level: Int) = say("kind", rowId, kindId, level)
    override fun indentRow(rowId: Long, deeper: Boolean) = say("indent", rowId, deeper)
    override fun checkRow(rowId: Long, on: Boolean) = say("check", rowId, on)
    override fun addRow(afterRowId: Long, kindId: String, level: Int) = say("add", afterRowId, kindId, level)
    override fun removeRow(rowId: Long) = say("remove", rowId)
    override fun changeTableRow(rowId: Long, row: Int, add: Boolean) = say("table row", rowId, row, add)
    override fun changeTableColumn(rowId: Long, column: Int, add: Boolean) = say("table column", rowId, column, add)

    override fun chooseCell(row: Int, column: Int) = say("choose", "$row,$column")
    override fun moveCell(directionId: String) = say("move", directionId)
    override fun setCell(row: Int, column: Int, text: String) = say("set", "$row,$column", text)
    override fun pasteCells(row: Int, column: Int, text: String) = say("paste", "$row,$column", text)
    override fun clearCells(place: GridPlace) = say("clear", "${place.row},${place.column}", "${place.rowCount}x${place.columnCount}")
    override fun changeRows(row: Int, count: Int, add: Boolean) = say("rows", row, count, add)
    override fun changeColumns(column: Int, count: Int, add: Boolean) = say("columns", column, count, add)
    override fun chooseSheet(id: Long) = say("sheet", id)
    override fun addSheet(name: String) = say("add sheet", name)
    override fun renameSheet(id: Long, name: String) = say("rename sheet", id, name)
    override fun removeSheet(id: Long) = say("remove sheet", id)

    override fun turnPicture(right: Boolean) = say("turn", right)
    override fun cropPicture(left: Int, top: Int, right: Int, bottom: Int) = say("crop", left, top, right, bottom)
    override fun markPicture(kindId: String, color: String, width: Int, points: String) = say("mark", kindId, color, width, points)
    override fun blurPicture(left: Int, top: Int, right: Int, bottom: Int) = say("blur", left, top, right, bottom)
    override fun putPicture(content: ByteArray) = say("picture", if (content.isEmpty()) "none" else "PNG")

    override fun fillField(name: String, text: String) = say("fill", name, text)
    override fun putWords(content: ByteArray) = say("words", if (content.isEmpty()) "none" else "PNG")
    override fun addNote(page: Int, left: Double, top: Double, text: String) = say("note", page, left, top, text)
    override fun addDrawing(page: Int, color: String, width: Double, points: String) = say("drawing", page, color, width, points)
    override fun removeAdded(id: Long) = say("take off", id)

    override fun openElsewhere() = say("elsewhere")
    override fun bringBack() = say("bring back")
}
