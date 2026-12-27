package com.bringyour.network.ui.bot.files.document

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.bringyour.sdk.Sdk
import java.text.BreakIterator
import kotlin.math.roundToInt

/** Rows that a selection has whole or not at all: all that is no text, and code. */
internal val PageRow.isWhole: Boolean get() = !isText || kindId == Sdk.FileRowCode || kindId == Sdk.FileRowSource

/** The last place in a row. A row that is only selected [isWhole] has two: before it and after it. */
internal val PageRow.lastSpot: Int get() = if (isWhole) 1 else text.length

/** A place in a page: in the text of the row at [index], or before (0) and after (1) one that is only selected [whole]. */
internal data class PageSpot(val rowId: Long, val index: Int, val at: Int, val whole: Boolean = false) : Comparable<PageSpot> {
    override fun compareTo(other: PageSpot) = compareValuesBy(this, other, { it.index }, { it.at })
}

/** What is selected in a page, over one row or more: from where the person began, [anchor], to where they are, [head]. */
internal data class PageRange(val anchor: PageSpot, val head: PageSpot) {
    val start: PageSpot get() = minOf(anchor, head)
    val end: PageSpot get() = maxOf(anchor, head)
    val isEmpty: Boolean get() = anchor == head
    val isOneRow: Boolean get() = anchor.rowId == head.rowId

    /** What is selected of the row at [index], whose last place is [last]. null for nothing. */
    fun within(index: Int, last: Int): IntRange? {
        if (index !in start.index..end.index) return null
        val from = if (index == start.index) start.at.coerceIn(0, last) else 0
        return from..(if (index == end.index) end.at.coerceIn(from, last) else last)
    }

    /** The same among [rows] as they were read now. null when a row that it began or ended in is gone. */
    fun among(rows: PageRows): PageRange? = PageRange(anchor.among(rows) ?: return null, head.among(rows) ?: return null)

    companion object {
        /** From [anchor] to [head], with the rows that only go whole at either end. */
        fun between(anchor: PageSpot, head: PageSpot): PageRange {
            if (anchor.rowId == head.rowId) return if (anchor.whole) PageRange(anchor.copy(at = 0), head.copy(at = 1)) else PageRange(anchor, head)
            val down = anchor.index < head.index
            return PageRange(
                if (anchor.whole) anchor.copy(at = if (down) 0 else 1) else anchor,
                if (head.whole) head.copy(at = if (down) 1 else 0) else head,
            )
        }
    }
}

private fun PageSpot.among(rows: PageRows): PageSpot? {
    val row = rows.byId[rowId]
    if (row != null) return PageSpot(rowId, rows.indexOf(rowId), at.coerceIn(0, row.lastSpot), row.isWhole)
    // a row out of sight isn't held; one that isn't where it was is gone
    return takeIf { index !in rows.from until rows.end }
}

/** How a row's text is drawn, and where. */
@Stable
internal class ShownText {
    var layout by mutableStateOf<TextLayoutResult?>(null)
    var place: LayoutCoordinates? = null
}

/** A key that moves the end of a selection. */
internal enum class PageArrow { Left, Right, Up, Down, LineStart, LineEnd }

/** The texts of the rows in sight. */
internal class PageShown {
    private val texts = mutableStateMapOf<Long, ShownText>()

    fun put(rowId: Long, text: ShownText) {
        texts[rowId] = text
    }

    fun drop(rowId: Long, text: ShownText) {
        if (texts[rowId] === text) texts.remove(rowId)
    }

    fun of(rowId: Long): ShownText? = texts[rowId]

    /** The word at [at] in a row, empty where there is none. */
    fun word(rowId: Long, at: Int): IntRange {
        val layout = of(rowId)?.layout ?: return at..at
        val text = layout.layoutInput.text
        if (text.isEmpty()) return 0..0
        val word = layout.getWordBoundary(at.coerceIn(0, text.length))
        return if (text.substring(word.start, word.end).isBlank()) at..at else word.start..word.end
    }
}

/**
 * Where [arrow] leads from [spot], a whole word on or a letter: into the next
 * row at a row's end. null where the page ends, or where no row is held.
 */
internal fun PageState.moved(spot: PageSpot, arrow: PageArrow, byWord: Boolean = false): PageSpot? {
    val row = rows.byId[spot.rowId] ?: return null
    val layout = if (spot.whole) null else shown.of(spot.rowId)?.layout
    // a row that is written in is ahead of the sdk's
    val text = layout?.layoutInput?.text?.text ?: row.text
    val last = if (spot.whole) 1 else text.length
    val at = spot.at.coerceIn(0, last)
    val line = layout?.getLineForOffset(at) ?: 0
    val across = layout?.getHorizontalPosition(at, true) ?: 0f
    fun beside(down: Boolean, place: (length: Int, drawn: TextLayoutResult?) -> Int): PageSpot? {
        val index = rows.indexOf(row.id) + if (down) 1 else -1
        val next = rows.at(index) ?: return null
        if (next.isWhole) return PageSpot(next.id, index, if (down) 1 else 0, whole = true)
        return PageSpot(next.id, index, place(next.text.length, shown.of(next.id)?.layout).coerceIn(0, next.text.length))
    }
    return when (arrow) {
        PageArrow.Left, PageArrow.Right -> {
            val isLtr = layout?.getParagraphDirection(at) != ResolvedTextDirection.Rtl
            val down = (arrow == PageArrow.Right) == isLtr
            val next = if (spot.whole) null else letterBeside(text, at, down, byWord)
            if (next != null) spot.copy(at = next) else beside(down) { length, _ -> if (down) 0 else length }
        }
        PageArrow.Up, PageArrow.Down -> {
            val down = arrow == PageArrow.Down
            val next = line + if (down) 1 else -1
            if (layout != null && next in 0 until layout.lineCount) {
                spot.copy(at = layout.offsetIn(next, across))
            } else {
                beside(down) { length, drawn -> drawn?.offsetIn(if (down) 0 else drawn.lineCount - 1, across) ?: if (down) 0 else length }
                    // over the page's first line, and under its last one
                    ?: spot.copy(at = if (down) last else 0)
            }
        }
        PageArrow.LineStart -> spot.copy(at = layout?.getLineStart(line) ?: 0)
        PageArrow.LineEnd -> spot.copy(at = layout?.getLineEnd(line, visibleEnd = true) ?: last)
    }
}

private fun TextLayoutResult.offsetIn(line: Int, across: Float): Int =
    getOffsetForPosition(Offset(across, (getLineTop(line) + getLineBottom(line)) / 2))

/** The place one letter or word on, as a person counts them. null at the text's end. */
private fun letterBeside(text: String, at: Int, forward: Boolean, byWord: Boolean): Int? {
    if (at == if (forward) text.length else 0) return null
    val parts = if (byWord) BreakIterator.getWordInstance() else BreakIterator.getCharacterInstance()
    parts.setText(text)
    return if (forward) parts.following(at) else parts.preceding(at)
}

/** Where the bar over a selection stands: above its [start], else under its [end], else in the middle of the [room]. The ends are null out of sight. */
internal fun barPlace(start: Rect?, end: Rect?, bar: IntSize, room: IntSize, side: Int, over: Int, under: Int): IntOffset {
    val inSight = listOfNotNull(start, end)
    val middle = if (inSight.isEmpty()) room.width / 2f else inSight.map { it.center.x }.average().toFloat()
    val left = (middle - bar.width / 2f).roundToInt().coerceIn(side, maxOf(side, room.width - side - bar.width))
    val fits = 0..room.height - bar.height
    val top = start?.let { (it.top - over).roundToInt() - bar.height }?.takeIf { it in fits }
        ?: end?.let { (it.bottom + under).roundToInt() }?.takeIf { it in fits }
        ?: ((room.height - bar.height) / 2)
    return IntOffset(left, top)
}
