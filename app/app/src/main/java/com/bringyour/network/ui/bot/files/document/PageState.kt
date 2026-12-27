package com.bringyour.network.ui.bot.files.document

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.sdk.Sdk

/** The rows of a page that are held: those in sight and some around them. */
internal class PageRows(val from: Int = 0, val rows: List<PageRow> = emptyList()) {
    val byId: Map<Long, PageRow> = rows.associateBy { it.id }
    val end: Int get() = from + rows.size

    fun at(index: Int): PageRow? = rows.getOrNull(index - from)
    fun indexOf(id: Long): Int = rows.indexOfFirst { it.id == id }.let { if (it < 0) it else from + it }
}

/** The kinds of rows that a person writes in. */
internal val PageRow.isText: Boolean
    get() = when (kindId) {
        Sdk.FileRowTable, Sdk.FileRowPicture, Sdk.FileRowLine, Sdk.FileRowKept -> false
        else -> true
    }

/** Where the person is on a page, and what is held of it. One row is a field at a time; the others are words. */
@Stable
internal class PageState(private val actions: DocumentActions) {
    var rows by mutableStateOf(PageRows())
        private set

    /** The row that the tools are for. */
    var place by mutableStateOf<PagePlace?>(null)
        private set

    /** Its text, null where it is no text: a picture, a line. */
    var typing by mutableStateOf<DocumentTyping?>(null)
        private set

    /** The page as it was drawn last: the tools read it. */
    var page by mutableStateOf<PageUi?>(null)
        private set

    // where the sdk sends the person, until a read that is new enough has the row
    private var goal: PageUi? = null
    private var goalActs = 0L
    private var focusRevision: Long? = null

    // how new the held rows are
    private var heldActs = -1L

    fun hold(from: Int, read: DocumentRead<List<PageRow>>) {
        rows = PageRows(from, read.value)
        heldActs = read.acts
        typing?.let { writing -> textAt(writing.place)?.let { writing.take(it, read.acts) } }
        reach(read.acts)
    }

    /** [page] as it stands after [acts] acts. True when the sdk sent the person to another place, [PageUi.focusRow]. */
    fun turn(page: PageUi, acts: Long): Boolean {
        this.page = page
        val before = focusRevision
        focusRevision = page.focusRevision
        // a file that is just opened sends nobody anywhere
        if (before == null || page.focusRevision <= before) return false
        goal = page
        goalActs = acts
        // the rows may have come before the page did
        reach(heldActs)
        return true
    }

    private fun reach(acts: Long) {
        val to = goal ?: return
        if (acts < goalActs) return
        val row = rows.byId[to.focusRowId] ?: return
        goal = null
        val typed = typing?.ahead
        begin(row, to.focusAt)
        if (typed != null) typing?.let {
            it.select(to.focusAt + typed.start, to.focusAt + typed.end)
            it.insert(typed.text)
        }
    }

    /** The person writes in [row] from here on, or in a [cell] of it. */
    fun begin(row: PageRow, at: Int, cell: PageCell? = null, step: PageStep? = null) {
        val next = PagePlace(row.id, cell?.row ?: -1, cell?.column ?: -1)
        val writing = typing
        if (writing != null && writing.place == next) return writing.select(at)
        writing?.end()
        place = next
        typing = if (cell != null || row.isText) {
            DocumentTyping(next, cell?.text ?: row.text, at, joinable = cell == null, actions = actions).also {
                it.comesFrom = step
                it.flush()
            }
        } else {
            actions.selectRow(row.id, -1, -1, 0, 0)
            null
        }
    }

    /** Up or Down over the edge of a row. False where there is no row to write in. */
    fun step(down: Boolean, across: Float, atEnd: Boolean = !down): Boolean {
        val now = place ?: return false
        if (0 <= now.row) return false
        val index = rows.indexOf(now.rowId)
        if (index < 0) return false
        val range = if (down) index + 1 until rows.end else (rows.from until index).reversed()
        val next = range.firstNotNullOfOrNull { at -> rows.at(at)?.takeIf { it.isText && it.canEdit } } ?: return false
        begin(next, if (atEnd) next.text.length else 0, step = PageStep(across, down).takeIf { across.isFinite() })
        return true
    }

    /** Tab in a table: its next cell that can be written in, or the one before. */
    fun stepCell(back: Boolean): Boolean {
        val now = place ?: return false
        val row = rows.byId[now.rowId] ?: return false
        val cells = row.cells.filter { it.canEdit && 0 < it.columnCount }
        val index = cells.indexOfFirst { it.row == now.row && it.column == now.column }
        val next = cells.getOrNull(index + if (back) -1 else 1)
        if (index < 0 || next == null) return false
        begin(row, next.text.length, next)
        return true
    }

    /** Tab: a list's row goes deeper or less deep. False where Tab is a letter, as in code. */
    fun indent(deeper: Boolean): Boolean {
        val now = place ?: return false
        if (rows.byId[now.rowId]?.kindId == Sdk.FileRowCode) return false
        flush()
        if (if (deeper) page?.canIndent == true else page?.canOutdent == true) actions.indentRow(now.rowId, deeper)
        return true
    }

    /** Nothing is written in: the keyboard goes. */
    fun leave() {
        typing?.end()
        typing = null
        place = null
    }

    fun flush() {
        typing?.flush()
    }

    private fun textAt(place: PagePlace): String? {
        val row = rows.byId[place.rowId] ?: return null
        if (place.row < 0) return row.text
        return row.cells.firstOrNull { it.row == place.row && it.column == place.column }?.text
    }
}
