package com.bringyour.network.autofill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.ui.burner.BurnerSchedule
import com.bringyour.network.ui.burner.BurnerTimer

/** One page of a list, and what asks the sdk for the page after it: "" at the list's end. */
internal data class AutofillPage<out T>(val rows: List<T>, val cursor: String)

/** A chooser's list as it is drawn. */
internal data class AutofillList<out T>(
    val rows: List<T>,
    // what the person typed
    val query: String = "",
    // there is a search field: the list was longer than a page, or is the whole vault
    val search: Boolean = false,
    // there are rows after these
    val more: Boolean = false,
    // a page is on its way
    val busy: Boolean = false,
    // the last page asked for could not be read
    val failed: Boolean = false,
)

/**
 * A chooser's list that the sdk narrows and pages: the rows read so far for
 * what the person typed. No list is too long for it, and none is filtered
 * here. Main-thread confined; it has no clock or thread of its own.
 *
 * Typing asks once the person pauses, and drops what an earlier question
 * still answers. A page with no rows and more after it asks for the next one
 * by itself: the sdk stops a page after so many entries, found or not.
 */
internal class AutofillPager<T>(
    private val idOf: (T) -> Any,
    // reads one page and answers once on the main thread, null where it could not be read
    private val read: (query: String, cursor: String, answer: (AutofillPage<T>?) -> Unit) -> Unit,
    private val schedule: BurnerSchedule,
    private val settings: AutofillSettings,
) {
    var list: AutofillList<T> by mutableStateOf(AutofillList(emptyList()))
        private set

    // where the page last asked for starts, and where the one after it does
    private var asked = ""
    private var next = ""

    // counts up at each question and at the end: an earlier one's answer is dropped
    private var generation = 0L
    private var timer: BurnerTimer? = null
    private var closed = false

    /** Shows the first page, which its owner read. */
    fun start(first: AutofillPage<T>, search: Boolean) {
        next = first.cursor
        list = AutofillList(first.rows, search = search, more = next.isNotEmpty())
    }

    /** The person typed. */
    fun search(typed: String) {
        val query = typed.take(settings.maxSearchChars)
        if (closed || query == list.query) {
            return
        }
        generation += 1
        timer?.cancel()
        list = list.copy(query = query, busy = true, failed = false)
        timer = schedule(settings.searchWaitMillis) { ask("") }
    }

    /** The list's end came into view. */
    fun more() {
        if (!closed && list.more && !list.busy && !list.failed) {
            ask(next)
        }
    }

    /** Asks again for the page that could not be read. */
    fun retry() {
        if (!closed && list.failed) {
            ask(asked)
        }
    }

    /** Nothing more is asked, and nothing late is taken. */
    fun close() {
        closed = true
        generation += 1
        timer?.cancel()
        timer = null
    }

    private fun ask(cursor: String) {
        if (closed) {
            return
        }
        generation += 1
        val askedGeneration = generation
        asked = cursor
        list = list.copy(busy = true, failed = false)
        read(list.query, cursor) { page ->
            if (askedGeneration == generation) {
                take(page)
            }
        }
    }

    private fun take(page: AutofillPage<T>?) {
        // rows of other words never stand under these
        val before = if (asked.isEmpty()) emptyList() else list.rows
        if (page == null) {
            list = list.copy(rows = before, more = false, busy = false, failed = true)
            return
        }
        next = page.cursor
        list = list.copy(rows = (before + page.rows).distinctBy(idOf), more = next.isNotEmpty(), busy = false)
        if (page.rows.isEmpty() && next.isNotEmpty()) {
            ask(next)
        }
    }
}
