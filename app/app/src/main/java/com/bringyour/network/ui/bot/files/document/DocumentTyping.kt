package com.bringyour.network.ui.bot.files.document

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.ui.bot.files.BotFileEdit
import com.bringyour.network.ui.bot.files.botFileEdit

/** Return with Shift: a new line in the same row. */
internal const val LINE_BREAK = '\u2028'

/** Where a person writes: a row of a page, or a cell of a table in it. */
internal data class PagePlace(val rowId: Long, val row: Int = -1, val column: Int = -1)

/**
 * The text of one row or cell as the person has it, a frame or more ahead of
 * the sdk. What they type goes to the sdk as the range it changed. The sdk's
 * own text comes back only when it was read after the last edit sent and is
 * another one: a row that was split, a change refused, an undo, a merge.
 *
 * A row that can be [joinable] with the one before it starts with a line
 * break that the field doesn't show. No keyboard tells an app of a Backspace
 * where there is nothing to delete; this one deletes the break.
 */
@Stable
internal class DocumentTyping(
    val place: PagePlace,
    text: String,
    start: Int,
    end: Int = start,
    joinable: Boolean,
    private val actions: DocumentActions,
) {
    val lead = if (joinable) LEAD.length else 0
    var value by mutableStateOf(field(text, start, end))
        private set
    val text: String get() = value.text.substring(lead)

    /** The cursor's place, across, that Up or Down came from: the field's first layout puts the cursor under it. */
    var comesFrom: PageStep? = null

    // what the sdk has when all that was sent has run, and the act that sent it
    private var told = text
    private var toldRange: IntRange? = null
    private var act = 0L

    // what stood after the break that Return sent, until the sdk says which row the person writes in now
    private var tail: String? = null

    /** What was typed after Return, before the sdk had made the row it belongs to. */
    var ahead: BotFileEdit? = null
        private set

    /** Another row is written in by now. */
    var ended = false
        private set

    fun type(next: TextFieldValue) {
        if (ended) return
        value = if (lead == 0 || next.text.startsWith(LEAD)) {
            next.copy(selection = next.selection.coerceIn(lead, next.text.length))
        } else {
            if (next.text == text && next.selection.end == 0) return join()
            // a screen reader or another service wrote the whole text
            field(next.text, next.selection.start, next.selection.end)
        }
        // a word that the keyboard still composes is no change yet
        if (value.composition == null) flush()
    }

    /** Backspace at the row's start. */
    fun join() {
        flush()
        actions.joinRow(place.rowId)
        act = actions.sent
    }

    /** Puts [words] in place of what is selected. */
    fun insert(words: String) {
        val at = value.selection.min
        type(TextFieldValue(value.text.replaceRange(at, value.selection.max, words), TextRange(at + words.length)))
    }

    /** Selects from [start] to [end], as a place in the row's own text. */
    fun select(start: Int, end: Int = start) {
        value = value.copy(selection = TextRange(lead + start, lead + end).coerceIn(lead, value.text.length), composition = null)
        flush()
    }

    /** Sends what was typed, a word the keyboard still composes with it: before every other act. */
    fun flush() {
        // what is typed after Return belongs to the row that the sdk makes
        if (ended || tail != null) return
        botFileEdit(told, text)?.let { change ->
            told = text
            val breaks = change.text.count { it == '\n' }
            if (breaks == 1 && change.text.endsWith('\n')) {
                // the letters of a word come before the Return that ended it
                val at = change.start + change.text.length - 1
                if (1 < change.text.length) edit(change.copy(text = change.text.dropLast(1)))
                edit(if (1 < change.text.length) BotFileEdit(at, at, "\n") else change)
                if (0 < lead) tail = text.substring(at + 1)
            } else {
                edit(change)
            }
            act = actions.sent
        }
        if (tail == null) tellRange()
    }

    private fun edit(change: BotFileEdit) =
        if (place.row < 0) actions.editRow(place.rowId, change) else actions.editTableCell(place.rowId, place.row, place.column, change)

    private fun tellRange() {
        val range = value.selection.min - lead..value.selection.max - lead
        if (range == toldRange) return
        toldRange = range
        actions.selectRow(place.rowId, place.row, place.column, range.first, range.last)
    }

    /** What the sdk has here after [acts] acts. */
    fun take(text: String, acts: Long) {
        if (acts < act) return
        val before = tail
        tail = null
        if (text == told) {
            // the break stayed in the row, as in code
            if (before != null) flush()
            return
        }
        if (before != null) {
            val split = text == told.substringBefore('\n')
            ahead = if (split) botFileEdit(before, this.text.substringAfter('\n', before)) else null
        }
        told = text
        value = field(text, value.selection.start - lead, value.selection.end - lead)
    }

    /** The person writes elsewhere. */
    fun end() {
        flush()
        ended = true
    }

    private fun field(text: String, start: Int, end: Int): TextFieldValue {
        val whole = if (lead == 0) text else LEAD + text
        return TextFieldValue(whole, TextRange(lead + start, lead + end).coerceIn(lead, whole.length))
    }

    private companion object {
        const val LEAD = "\n"
    }
}

private fun TextRange.coerceIn(least: Int, most: Int) = TextRange(start.coerceIn(least, most), end.coerceIn(least, most))

/** Up or Down from another row: how far across, and whether from above. */
internal class PageStep(val across: Float, val fromAbove: Boolean)
