package com.bringyour.network.ui.bot.files

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.bringyour.network.ui.kit.TAB_COLUMNS

/**
 * The tabs of a file's text as the field draws them: each as the spaces up to
 * the next stop of [TAB_COLUMNS]. [at] is where each stands in the text and
 * [columns] how many spaces it has.
 */
internal class BotFileTabs(private val at: IntArray, private val columns: IntArray) : OffsetMapping {
    // how many characters more than the text the field has before each tab, and at last after all of them
    private val more = IntArray(at.size + 1).also { for (i in at.indices) it[i + 1] = it[i] + columns[i] - 1 }

    override fun originalToTransformed(offset: Int): Int {
        val next = at.binarySearch(offset)
        return offset + more[if (next < 0) -next - 1 else next]
    }

    override fun transformedToOriginal(offset: Int): Int {
        // the last tab that starts at or before it
        var low = 0
        var high = at.size
        while (low < high) {
            val middle = (low + high) / 2
            if (at[middle] + more[middle] <= offset) low = middle + 1 else high = middle
        }
        if (low == 0) return offset
        val tab = low - 1
        val into = offset - at[tab] - more[tab]
        // a tap inside a tab goes to its nearer end
        return if (into < columns[tab]) at[tab] + if (2 * into < columns[tab]) 0 else 1 else offset - more[low]
    }

    fun shown(text: String): String = buildString(text.length + more.last()) {
        var from = 0
        for (i in at.indices) {
            append(text, from, at[i])
            repeat(columns[i]) { append(' ') }
            from = at[i] + 1
        }
        append(text, from, text.length)
    }
}

/** The tabs of [text]. [width] says how many columns the text from one place to another takes; null for more than [most]. */
internal fun botFileTabs(text: String, most: Int = MOST_TABS, width: (from: Int, to: Int) -> Int = { from, to -> to - from }): BotFileTabs? {
    val count = text.count { it == '\t' }
    if (most < count) return null
    val at = IntArray(count)
    val columns = IntArray(count)
    // the line's column so far, and what of it is counted
    var column = 0
    var counted = 0
    var i = -1
    for (tab in 0 until count) {
        i = text.indexOf('\t', i + 1)
        var line = i
        while (counted < line && text[line - 1] != '\n') line--
        if (counted < line) {
            column = 0
            counted = line
        }
        if (counted < i) column += width(counted, i)
        at[tab] = i
        columns[tab] = TAB_COLUMNS - column % TAB_COLUMNS
        column += columns[tab]
        counted = i + 1
    }
    return BotFileTabs(at, columns)
}

/**
 * Tabs that reach the next stop of four columns. The platform's own stops are
 * 20 pixels apart, which is about one letter. The field draws spaces for a tab,
 * while its text keeps the tab, so what is typed, copied and saved is the
 * file's own.
 */
internal class BotFileTabsShown(private val width: (text: String, from: Int, to: Int) -> Int) : VisualTransformation {
    private var last: Pair<String, TransformedText>? = null

    override fun filter(text: AnnotatedString): TransformedText {
        last?.let { (of, shown) -> if (of == text.text) return shown }
        // where there are too many the platform's narrow ones have to do: every change draws all of them again
        val tabs = if ('\t' in text.text) botFileTabs(text.text) { from, to -> width(text.text, from, to) } else null
        val shown = if (tabs == null) TransformedText(text, OffsetMapping.Identity) else TransformedText(AnnotatedString(tabs.shown(text.text)), tabs)
        last = text.text to shown
        return shown
    }
}

private const val MOST_TABS = 5_000
