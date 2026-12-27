package com.bringyour.network.ui.bot.files.document

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.sdk.Sdk
import kotlin.math.abs

/** The cells that are held: those in sight and one screen around them. One that isn't among them is empty. */
internal class GridCells(rows: List<GridRow> = emptyList()) {
    private val cells = HashMap<Long, GridCell>().apply { rows.forEach { row -> row.cells.forEach { put(key(it.row, it.column), it) } } }
    val hidden: Set<Int> = rows.filter { it.isHidden }.map { it.row }.toSet()

    /** Cells that stand over others. */
    val wide: List<GridCell> = cells.values.filter { 1 < it.rowCount || 1 < it.columnCount }

    fun at(row: Int, column: Int): GridCell? = cells[key(row, column)]

    private fun key(row: Int, column: Int) = row.toLong() shl 32 or column.toLong()
}

/**
 * What the person types into a cell, in the line over the grid or in the cell
 * itself. It is the sdk's once they leave it. It is [floating] while the sdk
 * still says which cell a Return or a Tab went to.
 */
@Stable
internal class GridEntry(row: Int, column: Int, val inCell: Boolean, held: String, value: TextFieldValue, floating: Boolean) {
    var value by mutableStateOf(value)
    var floating by mutableStateOf(floating)
        private set
    var row = row
        private set
    var column = column
        private set
    var held = held
        private set

    // the cell's own field has the keys
    var focused = false

    fun place(row: Int, column: Int, held: String) {
        this.row = row
        this.column = column
        this.held = held
        floating = false
    }

    fun append(letters: String) {
        val text = value.text + letters
        value = TextFieldValue(text, TextRange(text.length))
    }
}

/** The cells to read for those from [first] to [last] in sight, of [count]: a screen more on both sides, moved on by screens. */
internal fun cellsWanted(first: Int, last: Int, count: Int): IntRange {
    val screen = (last - first + 1).coerceAtLeast(8)
    val from = ((first / screen - 1) * screen).coerceAtLeast(0)
    return from until minOf((last / screen + 2) * screen, count).coerceAtLeast(from)
}

/**
 * Where the person is on a sheet: the chosen cell, those selected from it on,
 * and what they type. Which cell a Return goes to the sdk says a moment
 * later; what is typed and pressed meanwhile waits for it, in its order.
 */
@Stable
internal class GridState(private val actions: DocumentActions) {
    var cells by mutableStateOf(GridCells())
        private set
    var row by mutableStateOf(0)
        private set
    var column by mutableStateOf(0)
        private set

    /** What Copy and Clear are for: the chosen cell, or a block of cells with it at a corner. */
    var range by mutableStateOf(GridPlace(0, 0))
        private set
    var entry by mutableStateOf<GridEntry?>(null)
        private set

    /** The line over the grid has the keyboard, which stays as another cell is tapped. */
    var writesLine = false

    private var sheetId: Long? = null

    // what stands in the chosen cell, as it was typed
    private var input = ""

    // the act that chooses a cell and isn't answered yet, and what was done since
    private var act = 0L
    var isWaiting by mutableStateOf(false)
        private set
    private val later = ArrayDeque<() -> Unit>()

    // the corner across from the chosen cell
    private var toRow = 0
    private var toColumn = 0

    fun hold(rows: List<GridRow>) {
        cells = GridCells(rows)
    }

    /** [grid] as it stands after [acts] acts. One from before the person's last act chooses no cell. */
    fun turn(grid: GridUi, acts: Long) {
        if (acts < act) return
        isWaiting = false
        input = grid.input
        if (grid.sheetId != sheetId) entry = null
        if (grid.sheetId != sheetId || grid.row != row || grid.column != column) at(grid.row, grid.column)
        sheetId = grid.sheetId
        while (!isWaiting && later.isNotEmpty()) later.removeFirst()()
        if (!isWaiting) entry?.takeIf { it.floating }?.place(row, column, input)
    }

    fun choose(row: Int, column: Int) {
        commit()
        if (!isWaiting && row == this.row && column == this.column && range == GridPlace(row, column)) return
        once {
            at(row, column)
            actions.chooseCell(row, column)
            awaitCell()
        }
    }

    /** An Sdk.FileMove* value. */
    fun move(directionId: String) {
        commit()
        once {
            actions.moveCell(directionId)
            awaitCell()
        }
    }

    /** Selects from the chosen cell to this one. */
    fun extendTo(row: Int, column: Int) {
        toRow = row
        toColumn = column
        range = GridPlace(minOf(this.row, row), minOf(this.column, column), abs(this.row - row) + 1, abs(this.column - column) + 1)
    }

    fun extendBy(rows: Int, columns: Int, grid: GridUi) =
        extendTo((toRow + rows).coerceIn(0, (grid.rowCount - 1).coerceAtLeast(0)), (toColumn + columns).coerceIn(0, (grid.columnCount - 1).coerceAtLeast(0)))

    /** The chosen cell alone is selected again. False when it was. */
    fun narrow(): Boolean {
        if (range == GridPlace(row, column)) return false
        at(row, column)
        return true
    }

    /** Typing begins in the chosen cell itself, over what stands in it or, with [typed], in place of it. */
    fun write(typed: String? = null) {
        val text = typed ?: input
        entry = GridEntry(row, column, inCell = true, input, TextFieldValue(text, TextRange(text.length)), floating = isWaiting)
    }

    /** Typing in the line over the grid. */
    fun type(next: TextFieldValue) {
        val writing = entry ?: return run { entry = GridEntry(row, column, inCell = false, input, next, floating = isWaiting) }
        writing.value = next
    }

    /** What was typed goes into its cell. */
    fun commit() {
        val writing = entry ?: return
        entry = null
        once {
            if (writing.floating) writing.place(row, column, input)
            if (writing.value.text != writing.held) actions.setCell(writing.row, writing.column, writing.value.text)
        }
    }

    fun cancel() {
        entry = null
    }

    /** Runs [act] at once, or after what waits for the sdk's cell. */
    fun once(act: () -> Unit) {
        if (isWaiting) later += act else act()
    }

    private fun awaitCell() {
        act = actions.sent
        isWaiting = true
    }

    private fun at(row: Int, column: Int) {
        this.row = row
        this.column = column
        toRow = row
        toColumn = column
        range = GridPlace(row, column)
    }
}

/** Where a sheet's columns stand, in pixels from its first. One that is hidden has no width. */
internal class GridMeasure(columns: List<ColumnUi>, widthOf: (ColumnUi) -> Int, frozen: Int, room: Int) {
    val count = columns.size
    private val starts = IntArray(count + 1).also { all -> columns.forEachIndexed { at, column -> all[at + 1] = all[at] + if (column.isHidden) 0 else widthOf(column) } }

    /** How many stay in sight. Where they'd leave less than half of the room to the others, none does. */
    val frozen = frozen.coerceIn(0, count).takeIf { starts[it] <= room / 2 } ?: 0
    val frozenWidth: Int get() = starts[frozen]

    fun start(column: Int) = starts[column.coerceIn(0, count)]
    fun width(column: Int, columns: Int = 1) = start(column + columns) - start(column)

    /** The column that is [x] from the first one's start. */
    fun at(x: Float): Int {
        var low = 0
        var high = count - 1
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (starts[middle] <= x) low = middle else high = middle - 1
        }
        // the last of those that start there is the one with a width
        while (low < count - 1 && starts[low + 1] == starts[low]) low++
        return low.coerceAtLeast(0)
    }

    /** Those in sight between the frozen ones and the edge, with the sheet moved on by [offset]. */
    fun inSight(offset: Float, room: Int): IntRange {
        if (count <= frozen || room <= 0) return IntRange.EMPTY
        return maxOf(frozen, at(frozenWidth + offset))..at(frozenWidth + offset + room - 1)
    }

    /** How far the sheet can be moved on. */
    fun most(room: Int): Float = (start(count) - frozenWidth - room).coerceAtLeast(0).toFloat()
}

/** How far a sheet is moved on, across. Down it is a list. */
@Stable
internal class GridAcross {
    var offset by mutableFloatStateOf(0f)
        private set
    var most by mutableFloatStateOf(0f)
        private set
    val scroll = ScrollableState { delta ->
        val before = offset
        to(before - delta)
        before - offset
    }

    fun limit(most: Float) {
        this.most = most
        to(offset)
    }

    fun to(next: Float) {
        offset = next.coerceIn(0f, most)
    }
}

/** Moves the sheet until a cell is in sight whole, as far as it has the room. */
internal suspend fun bringCell(row: Int, column: Int, measure: GridMeasure, across: GridAcross, list: LazyListState, frozenRows: Int, room: Int) {
    if (measure.frozen <= column) {
        val start = (measure.start(column) - measure.frozenWidth).toFloat()
        val end = start + measure.width(column)
        if (start < across.offset) across.to(start) else if (across.offset + room < end) across.to(minOf(start, end - room))
    }
    val index = row - frozenRows
    if (index < 0) return
    val shown = list.layoutInfo
    val item = shown.visibleItemsInfo.firstOrNull { it.index == index }
    when {
        item == null -> list.scrollToItem(index, -shown.viewportSize.height / 3)
        item.offset < 0 -> list.scrollToItem(index)
        shown.viewportEndOffset < item.offset + item.size -> list.scrollBy((item.offset + item.size - shown.viewportEndOffset).toFloat())
    }
}

/** Where the arrow keys go. */
internal enum class GridArrow(val directionId: String, val rows: Int, val columns: Int) {
    Up(Sdk.FileMoveUp, -1, 0),
    Down(Sdk.FileMoveDown, 1, 0),
    Left(Sdk.FileMoveLeft, 0, -1),
    Right(Sdk.FileMoveRight, 0, 1),
}
