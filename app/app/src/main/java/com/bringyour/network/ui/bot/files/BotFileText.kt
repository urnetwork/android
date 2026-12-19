package com.bringyour.network.ui.bot.files

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The input method owns composing spans. Only a committed value can
 * become a checkpoint, a save or a history entry.
 */
@Composable
internal fun BotFileText(ui: BotFileUi, model: BotFileScreenModel, modifier: Modifier) {
    val revision = ui.revision ?: return
    var value by remember(revision.session) { mutableStateOf(TextFieldValue(ui.text, TextRange(ui.cursor))) }
    var layout by remember(revision.session) { mutableStateOf<TextLayoutResult?>(null) }
    val scroll = rememberScrollState()
    val matchLength = if (ui.matches > 0) ui.query.length else 0
    LaunchedEffect(ui.text, ui.cursor, ui.query, ui.matches) {
        if (value.composition != null) return@LaunchedEffect
        if (value.text != ui.text || value.selection.start != ui.cursor || matchLength > 0) {
            value = TextFieldValue(ui.text, TextRange(ui.cursor, (ui.cursor + matchLength).coerceAtMost(ui.text.length)))
        }
    }
    LaunchedEffect(value.selection, layout, scroll.viewportSize) {
        val result = layout ?: return@LaunchedEffect
        if (result.layoutInput.text.text != value.text || scroll.viewportSize == 0) return@LaunchedEffect
        val cursor = result.getCursorRect(value.selection.end)
        if (cursor.top < scroll.value || cursor.bottom > scroll.value + scroll.viewportSize) {
            scroll.scrollTo((cursor.top.toInt() - scroll.viewportSize / 2).coerceIn(0, scroll.maxValue))
        }
    }
    val ink = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val size = with(LocalDensity.current) { 12.sp.toPx() }
    val paint = remember(ink, size) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            color = ink
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
    }
    val text = value.text
    val starts = remember(text) { botFileLines(text) }
    val gutter = with(LocalDensity.current) { paint.measureText(starts.size.toString()).toDp() + 12.dp }
    BasicTextField(
        value = value,
        onValueChange = { next ->
            value = next
            if (next.composition == null) model.edit(next.text, next.selection.start)
        },
        modifier = modifier.fillMaxWidth().verticalScroll(scroll).drawWithContent {
            drawContent()
            val result = layout ?: return@drawWithContent
            if (result.layoutInput.text.text != text) return@drawWithContent
            val top = scroll.value.toFloat()
            val first = result.getLineForVerticalPosition(top)
            val last = result.getLineForVerticalPosition(top + scroll.viewportSize)
            for (line in first..last) {
                val index = starts.binarySearch(result.getLineStart(line))
                if (index < 0) continue
                drawContext.canvas.nativeCanvas.drawText(
                    (index + 1).toString(), gutter.toPx() - 8.dp.toPx(), result.getLineBaseline(line), paint,
                )
            }
        }.padding(start = gutter),
        onTextLayout = { layout = it },
        readOnly = ui.busy || !ui.editable,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
        ),
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = FontFamily.Monospace,
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    )
}
