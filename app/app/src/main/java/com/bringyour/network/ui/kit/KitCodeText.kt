package com.bringyour.network.ui.kit

import android.graphics.Paint
import android.graphics.Typeface
import android.icu.text.BreakIterator
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import java.util.Locale

/** A line that goes on: [at] is the first character of the next line, and [inWord] is true where the break is inside a word. */
internal data class KitCodeBreak(val at: Int, val inWord: Boolean)

/**
 * Where a text a person decides on goes on in a next line. It wraps between
 * words, and inside a word only where the word is longer than a line. No line
 * ends after a slash that begins a path: "rm -rf /a /" above "srv/web" would
 * read as another command. [widths] has one width per character of [text],
 * zero for one that belongs to the character before it; [between] says where
 * a script without spaces may wrap.
 */
internal fun kitCodeBreaks(text: String, widths: FloatArray, room: Float, between: (Int) -> Boolean = { false }): List<KitCodeBreak> {
    val breaks = mutableListOf<KitCodeBreak>()
    var start = 0
    while (start < text.length) {
        val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        var from = start
        while (true) {
            var at = from
            var width = 0f
            var word = -1
            var part = -1
            var letter = -1
            var begun = false
            while (at < end && (text[at].isWhitespace() || width + widths[at] <= room)) {
                width += widths[at]
                if (!text[at].isWhitespace()) begun = true
                at++
                // a line of nothing but its indent says nothing
                if (at == end || !begun || widths[at] == 0f || text[at].isWhitespace() || endsAtFirstSlash(text, start, at)) continue
                letter = at
                if (text[at - 1].isWhitespace() || between(at)) word = at else if (text[at - 1] == '/') part = at
            }
            // spaces at the end of a line need no room of their own
            if (at == end) break
            // where not even one character fits, one stands there all the same
            val next = listOf(word, part, letter).firstOrNull { from < it }
                ?: (at + 1..end).first { it == end || 0f < widths[it] && !endsAtFirstSlash(text, start, it) }
            if (next == end) break
            breaks += KitCodeBreak(next, inWord = next != word)
            from = next
        }
        start = end + 1
    }
    return breaks
}

/** True where a line that ends before [at] would end with "/", "~/", "./" or "../" and its path would stand on the next line. */
private fun endsAtFirstSlash(text: String, start: Int, at: Int): Boolean {
    if (text[at - 1] != '/' || at == text.length || text[at].isWhitespace()) return false
    var i = at - 1
    while (start <= i && text[i] in "/.~") i--
    return i < start || text[i].isWhitespace() || text[i] in WORD_BEGINS_AFTER
}

private const val WORD_BEGINS_AFTER = "\"'`=:,;(){}[]<>|&"

/**
 * The exact text a person decides on, copies or types: a command, a path, a
 * key or what an agent wants to send (mmm/DESIGNSTYLE.md "Code"). A line that
 * goes on has a small arrow at its end, and where a word goes on the next line
 * begins with one. The arrows stand in the margin of the caller, [KitSpace.m]
 * wide, and are no part of the text: what is selected and copied is [text].
 */
@Composable
internal fun KitCodeText(text: String, modifier: Modifier = Modifier, style: TextStyle = KitType.command, color: Color = TextPrimary) {
    val density = LocalDensity.current
    val locale = LocalConfiguration.current.locales[0]
    val face = LocalFontFamilyResolver.current.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal).value as Typeface
    val widths = remember(text, style, face, density, locale) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            textSize = with(density) { style.fontSize.toPx() }
            textLocale = locale
        }
        FloatArray(text.length).also { all ->
            paint.getTextWidths(text, all)
            // a tab goes on to the next of the platform's stops
            text.forEachIndexed { i, c -> if (c == '\t') all[i] = TAB_STOP }
        }
    }
    val between = remember(text, locale) { scriptBreaks(text, locale) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val room = constraints.maxWidth.toFloat()
        val breaks = remember(widths, room) { kitCodeBreaks(text, widths, room) { it in between } }
        val lines = remember(text, breaks) {
            if (breaks.isEmpty()) AnnotatedString(text) else {
                val starts = listOf(0) + breaks.map { it.at }
                // each line is a paragraph of its own, so that no character is added to break it
                AnnotatedString(text, paragraphStyles = starts.mapIndexed { i, from ->
                    val trim = when (i) {
                        0 -> LineHeightStyle.Trim.FirstLineTop
                        starts.lastIndex -> LineHeightStyle.Trim.LastLineBottom
                        else -> LineHeightStyle.Trim.None
                    }
                    val height = LineHeightStyle(LineHeightStyle.Alignment.Proportional, trim)
                    AnnotatedString.Range(ParagraphStyle(lineHeightStyle = height), from, starts.getOrElse(i + 1) { text.length })
                })
            }
        }
        var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
        val cut = rememberKitLines()
        Text(
            lines,
            style = style,
            color = color,
            onTextLayout = {
                layout = it
                cut?.layout = it
            },
            modifier = Modifier.fillMaxWidth().kitLines(cut).drawBehind {
                val shown = layout ?: return@drawBehind
                if (shown.layoutInput.text.length != text.length) return@drawBehind
                for (mark in breaks) {
                    val line = shown.getLineForOffset(mark.at)
                    val rtl = shown.getParagraphDirection(mark.at) == ResolvedTextDirection.Rtl
                    goesOn(shown.getLineTop(line - 1), shown.getLineBottom(line - 1), atEnd = true, rtl)
                    if (mark.inWord) goesOn(shown.getLineTop(line), shown.getLineBottom(line), atEnd = false, rtl)
                }
            },
        )
    }
}

/** The places where a script without spaces between its words, such as Chinese or Thai, may wrap. */
private fun scriptBreaks(text: String, locale: Locale): Set<Int> {
    if (text.none { FIRST_WITHOUT_SPACES <= it }) return emptySet()
    val places = BreakIterator.getLineInstance(locale).apply { setText(text) }
    return generateSequence(places.next()) { places.next() }.takeWhile { it != BreakIterator.DONE }
        .filter { it < text.length && FIRST_WITHOUT_SPACES <= text[it - 1] && FIRST_WITHOUT_SPACES <= text[it] }.toSet()
}

/** android.text.Layout's tab stops, in pixels. */
private const val TAB_STOP = 20f

/** Thai is the first script of Unicode that is written without spaces. */
private const val FIRST_WITHOUT_SPACES = '\u0E00'

/** The arrow of a line that goes on, in the margin: down and back at its end, down and on where the word begins again. */
private fun DrawScope.goesOn(top: Float, bottom: Float, atEnd: Boolean, rtl: Boolean) {
    val side = 6.dp.toPx()
    val gap = 3.dp.toPx()
    val right = atEnd != rtl
    val x = if (right) size.width + gap else -gap - side
    val y = (top + bottom - side) / 2
    val arrow = Path().apply {
        if (atEnd) {
            moveTo(x + side, y)
            lineTo(x + side, y + side * 0.6f)
            lineTo(x, y + side * 0.6f)
            moveTo(x + side * 0.35f, y + side * 0.25f)
            lineTo(x, y + side * 0.6f)
            lineTo(x + side * 0.35f, y + side * 0.95f)
        } else {
            moveTo(x, y)
            lineTo(x, y + side * 0.6f)
            lineTo(x + side, y + side * 0.6f)
            moveTo(x + side * 0.65f, y + side * 0.25f)
            lineTo(x + side, y + side * 0.6f)
            lineTo(x + side * 0.65f, y + side * 0.95f)
        }
    }
    val stroke = Stroke(1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (rtl) scale(-1f, 1f, Offset(x + side / 2, y)) { drawPath(arrow, TextMuted, style = stroke) } else drawPath(arrow, TextMuted, style = stroke)
}
