package com.bringyour.network.ui.bot.files.document

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.ui.bot.files.BotFileEdit
import com.bringyour.network.ui.bot.files.botFileEdit
import com.bringyour.sdk.Sdk

/** The rows of a page that are held: those in sight and some around them. */
internal class PageRows(val from: Int = 0, val rows: List<PageRow> = emptyList()) {
    val byId: Map<Long, PageRow> = rows.associateBy { it.id }
    val end: Int get() = from + rows.size
    private val places = rows.withIndex().associate { (at, row) -> row.id to from + at }

    fun at(index: Int): PageRow? = rows.getOrNull(index - from)
    fun indexOf(id: Long): Int = places[id] ?: -1
}

/** The kinds of rows that a person writes in. */
internal val PageRow.isText: Boolean
    get() = when (kindId) {
        Sdk.FileRowTable, Sdk.FileRowPicture, Sdk.FileRowLine, Sdk.FileRowKept -> false
        else -> true
    }

/**
 * Where the person is on a page, and what is held of it. One row is a field
 * at a time; the others are words. What is selected over rows is the page's
 * own: no row is a field then, and the sdk puts what is typed in its place.
 */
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

    /** What is selected, over one row or more. */
    var chosen by mutableStateOf<PageRange?>(null)
        private set

    /** What is typed over the selection, after a break that a Backspace can take off, as in a row's field. */
    var over by mutableStateOf(NOTHING_TYPED)
        private set

    /** The keyboard was up as the selection began, and stays. */
    var overKeyboard by mutableStateOf(false)
        private set

    /** The act that put something in place of the selection, until the sdk says where the person is now, or that it did nothing. */
    private var replaced by mutableLongStateOf(0L)
    private var replacedWith = ""
    private var chosenActs = 0L

    /** What is typed goes over the selection, or after what was put there. */
    val takesOver: Boolean get() = chosen != null || replaced != 0L

    /** The tools for letters have something to act on. */
    val writes: Boolean get() = typing != null || (place != null && chosen?.let { !it.isEmpty && !it.head.whole } == true)

    val shown = PageShown()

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
        if (replaced == 0L && chosenActs <= read.acts) chosen?.let { range -> range.among(rows).let { if (it == null) unchoose() else chosen = it } }
        reach(read.acts)
    }

    /** [page] as it stands after [acts] acts. True when the sdk sent the person to another place, [PageUi.focusRow]. */
    fun turn(page: PageUi, acts: Long): Boolean {
        this.page = page
        val before = focusRevision
        focusRevision = page.focusRevision
        // a file that is just opened sends nobody anywhere
        if (before == null || page.focusRevision <= before) {
            // the act did nothing: all is selected as it was
            if (replaced in 1..acts) forgetOver()
            return false
        }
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
        val typed = typing?.ahead ?: aheadOver()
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
        chosen = null
        forgetOver()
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

    /** Selects from [anchor] to [head]. While a finger still moves the end, [settle] waits. */
    fun choose(anchor: PageSpot, head: PageSpot) {
        if (chosen == null) {
            overKeyboard = typing != null
            forgetOver()
        }
        typing?.end()
        typing = null
        chosenActs = actions.sent
        val range = PageRange.between(anchor, head)
        chosen = range
        // the tools are for one row, and don't come and go under a moving finger
        place = place?.takeIf { range.isOneRow && it == PagePlace(range.head.rowId) }
    }

    /** Selects all of a row. False when it isn't held. */
    fun chooseRow(id: Long): Boolean {
        val row = rows.byId[id] ?: return false
        val spot = PageSpot(row.id, rows.indexOf(row.id), 0, row.isWhole)
        choose(spot, spot.copy(at = row.lastSpot))
        settle()
        return true
    }

    /** The selection stands: within one row the tools act on it. */
    fun settle() {
        val range = chosen ?: return
        val row = rows.byId[range.head.rowId] ?: return
        if (!range.isOneRow) return
        place = PagePlace(row.id)
        if (range.head.whole) actions.selectRow(row.id, -1, -1, 0, if (row.isText) row.text.length else 0) else actions.selectRow(row.id, -1, -1, range.start.at, range.end.at)
        chosenActs = actions.sent
    }

    /** Nothing is selected any more. */
    fun unchoose() {
        if (chosen == null) return
        chosen = null
        place = null
        forgetOver()
    }

    /** Puts [text] in place of what is selected, "" to take it out. The sdk joins the rows and says where the person is then. */
    fun replace(text: String) = replace(text, "")

    private fun replace(text: String, typed: String) {
        val range = chosen ?: return
        if (replaced != 0L || (range.isEmpty && text.isEmpty())) return
        actions.editRows(range.start, range.end, text)
        replaced = actions.sent
        replacedWith = typed
    }

    /** What stands in the field that waits for letters while something is selected. */
    fun typeOver(next: TextFieldValue) {
        if (!takesOver) return
        val before = over.text
        // a Backspace where nothing was typed took the break
        over = if (next.text.startsWith(BREAK)) next else TextFieldValue(BREAK + next.text, TextRange(BREAK.length + next.text.length))
        if (next.text.isEmpty() && before == BREAK) return replace("")
        val typed = over.text.substring(BREAK.length)
        if (typed.isNotEmpty()) replace(typed, typed)
    }

    /** The same for the letters of a key. */
    fun typeOver(letters: String) = typeOver(TextFieldValue(over.text + letters, TextRange(over.text.length + letters.length)))

    /** What was typed after the letters that the sdk has put over the selection, from the place it says on. */
    private fun aheadOver(): BotFileEdit? {
        if (replaced == 0L) return null
        val now = over.text.substring(BREAK.length)
        // the place is in the last row of what was put there
        val rowAt = replacedWith.lastIndexOf('\n') + 1
        if (!now.startsWith(replacedWith.substring(0, rowAt))) return null
        val had = replacedWith.substring(rowAt)
        return botFileEdit(had, now.substring(rowAt))?.let { BotFileEdit(it.start - had.length, it.end - had.length, it.text) }
    }

    private fun forgetOver() {
        replaced = 0
        replacedWith = ""
        over = NOTHING_TYPED
    }

    /** Nothing is written in: the keyboard goes. */
    fun leave() {
        typing?.end()
        typing = null
        chosen = null
        place = null
        forgetOver()
    }

    fun flush() {
        typing?.flush()
    }

    private fun textAt(place: PagePlace): String? {
        val row = rows.byId[place.rowId] ?: return null
        if (place.row < 0) return row.text
        return row.cells.firstOrNull { it.row == place.row && it.column == place.column }?.text
    }

    private companion object {
        const val BREAK = "\n"
        val NOTHING_TYPED = TextFieldValue(BREAK, TextRange(BREAK.length))
    }
}
