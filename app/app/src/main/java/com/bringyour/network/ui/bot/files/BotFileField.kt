package com.bringyour.network.ui.bot.files

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextPrimary
import kotlin.math.roundToInt

/** What the person changed: [text] in place of what is from [start] to [end], in UTF-16. */
internal data class BotFileEdit(val start: Int, val end: Int, val text: String)

/** The one change that makes [next] of [held], null for none. It never parts the two halves of a character. */
internal fun botFileEdit(held: String, next: String): BotFileEdit? {
    if (held == next) return null
    val most = minOf(held.length, next.length)
    var start = 0
    while (start < most && held[start] == next[start]) start += 1
    if (0 < start && held[start - 1].isHighSurrogate()) start -= 1
    var same = 0
    while (same < most - start && held[held.length - 1 - same] == next[next.length - 1 - same]) same += 1
    if (0 < same && held[held.length - same].isLowSurrogate()) same -= 1
    return BotFileEdit(start, held.length - same, next.substring(start, next.length - same))
}

/**
 * The text as the person has it, a frame or more ahead of the sdk. What they
 * type goes to the sdk as the range it changed; the sdk's own text comes back
 * only when it is another one (an undo, a merge, a file opened).
 */
internal class BotFileTyping(private val send: (revision: Long, edit: BotFileEdit, cursor: Int) -> Unit) {
    var value by mutableStateOf(TextFieldValue())
        private set
    private var revision = -1L

    // what the sdk has
    private var sent = ""

    fun take(text: BotFileText) {
        if (text.revision == revision) return
        revision = text.revision
        sent = text.text
        value = TextFieldValue(text.text, TextRange(text.cursor))
    }

    /** Selects a match, unless the keyboard is in the middle of a word. */
    fun select(start: Int, end: Int) {
        if (value.composition == null) value = value.copy(selection = TextRange(start, minOf(end, value.text.length)))
    }

    fun type(next: TextFieldValue) {
        value = next
        // a word the keyboard still composes is no change yet
        if (next.composition == null) flush()
    }

    /** Sends what was typed, a word the keyboard still composes with it: before Save, Undo and Back. */
    fun flush() {
        val edit = botFileEdit(sent, value.text) ?: return
        sent = value.text
        send(revision, edit, value.selection.end)
    }
}

/** The file's text with its line numbers. */
@Composable
internal fun BotFileField(typing: BotFileTyping, ui: BotFileUi, modifier: Modifier) {
    var layout by remember(typing) { mutableStateOf<TextLayoutResult?>(null) }
    val scroll = rememberScrollState()
    val value = typing.value
    // a match the sdk went to
    LaunchedEffect(typing, ui.find, ui.cursor, ui.matchCount) {
        if (ui.find.isNotEmpty() && 0 < ui.matchCount) typing.select(ui.cursor, ui.cursor + ui.find.length)
    }
    val density = LocalDensity.current
    val faint = TextFaint
    val paint = remember(density, faint) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = with(density) { KitType.code.fontSize.toPx() }
            color = faint.toArgb()
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
    }
    val tabs = remember(paint) {
        val column = paint.measureText("0")
        BotFileTabsShown { shown, from, to -> (paint.measureText(shown, from, to) / column).roundToInt() }
    }
    LaunchedEffect(value.selection, layout, scroll.viewportSize) {
        val result = layout ?: return@LaunchedEffect
        val shown = tabs.filter(value.annotatedString)
        if (result.layoutInput.text.text != shown.text.text || scroll.viewportSize == 0) return@LaunchedEffect
        val cursor = result.getCursorRect(shown.offsetMapping.originalToTransformed(value.selection.end))
        if (cursor.top < scroll.value || scroll.value + scroll.viewportSize < cursor.bottom) {
            scroll.scrollTo((cursor.top.toInt() - scroll.viewportSize / 2).coerceIn(0, scroll.maxValue))
        }
    }
    val text = value.annotatedString
    val starts = remember(text.text) { botFileLines(text.text) }
    val gutter = with(density) { paint.measureText(starts.size.toString()).toDp() } + KitSpace.m
    BasicTextField(
        value = value,
        onValueChange = typing::type,
        modifier = modifier.fillMaxWidth().verticalScroll(scroll).drawWithContent {
            drawContent()
            val result = layout ?: return@drawWithContent
            val shown = tabs.filter(text)
            if (result.layoutInput.text.text != shown.text.text) return@drawWithContent
            val top = scroll.value.toFloat()
            val first = result.getLineForVerticalPosition(top)
            val last = result.getLineForVerticalPosition(top + scroll.viewportSize)
            for (line in first..last) {
                // a line that wraps has its number beside its first part alone
                val index = starts.binarySearch(shown.offsetMapping.transformedToOriginal(result.getLineStart(line)))
                if (index < 0) continue
                drawContext.canvas.nativeCanvas.drawText(
                    (index + 1).toString(), (gutter - KitSpace.s).toPx(), result.getLineBaseline(line), paint,
                )
            }
        }.padding(start = gutter),
        onTextLayout = { layout = it },
        visualTransformation = tabs,
        readOnly = !ui.editable,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        textStyle = KitType.code.copy(color = TextPrimary),
        cursorBrush = SolidColor(BlueMedium),
    )
}

/** Where each line starts, the empty last one with them, in UTF-16. */
internal fun botFileLines(text: String): IntArray {
    var count = 1
    for (character in text) if (character == '\n') count += 1
    val starts = IntArray(count)
    var line = 1
    for (index in text.indices) if (text[index] == '\n') {
        starts[line] = index + 1
        line += 1
    }
    return starts
}
