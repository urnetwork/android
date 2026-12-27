package com.bringyour.network.ui.bot.files.document

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.ui.bot.files.botFileEdit
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.CursorColor
import com.bringyour.network.ui.theme.MediumOverlay
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk
import kotlin.math.roundToInt

/** What a page's texts are drawn with. */
@Immutable
internal data class PageInk(val accent: Color, val quiet: Color, val ground: Color, val found: Color)

@Composable
internal fun pageInk() = PageInk(BlueMedium, TextMuted, MediumOverlay, BlueMedium.copy(alpha = 0.35f))

/** A picture in a line of text, and how large it is drawn, in pixels. */
@Immutable
internal class InlinePicture(val image: ImageBitmap, val size: IntSize)

// a letter that stands for a picture or for what isn't shown, and the one drawn in its place: as wide as asked, at a line's end too
private const val OBJECT = '\uFFFC'
private const val ROOM = '\u2007'

// a line is as high as the letters' font asks for, which is more than their size
private const val LINE_OF_SIZE = 1.2f

// how wide a selected row's end is drawn, and the cursor where something can be put
private val BREAK_WIDTH = 6.dp
private val CURSOR = 2.dp

/**
 * A text with its marks, letter for letter, so a place in it is the sdk's
 * place. [marks] are those of [marked], the sdk's text; what the person typed
 * since moves them along.
 */
internal fun pageMarked(
    text: String,
    marked: String,
    marks: List<MarkUi>,
    ink: PageInk,
    found: IntRange? = null,
    roomOf: (MarkUi) -> SpanStyle = { SpanStyle() },
    onLink: ((String) -> Unit)? = null,
): AnnotatedString = buildAnnotatedString {
    append(text.replace(OBJECT, ROOM).replace(LINE_BREAK, '\n'))
    for (mark in movedMarks(marked, text, marks)) {
        when (mark.kindId) {
            Sdk.FileMarkBold -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), mark.start, mark.end)
            Sdk.FileMarkItalic -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), mark.start, mark.end)
            Sdk.FileMarkCode -> addStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = ink.ground), mark.start, mark.end)
            Sdk.FileMarkKept -> addStyle(SpanStyle(color = ink.quiet, background = ink.ground), mark.start, mark.end)
            Sdk.FileMarkPicture -> addStyle(roomOf(mark), mark.start, mark.end)
            Sdk.FileMarkLink -> {
                addStyle(SpanStyle(color = ink.accent), mark.start, mark.end)
                if (onLink != null && mark.target.isNotEmpty()) {
                    addLink(LinkAnnotation.Clickable("link") { onLink(mark.target) }, mark.start, mark.end)
                }
            }
        }
    }
    // a piece has one decoration: a link that is struck out has both lines
    for ((range, decoration) in decorations(movedMarks(marked, text, marks))) addStyle(SpanStyle(textDecoration = decoration), range.first, range.last)
    if (found != null && found.first < found.last && found.last <= text.length) addStyle(SpanStyle(background = ink.found), found.first, found.last)
}

private fun decorations(marks: List<MarkUi>): List<Pair<IntRange, TextDecoration>> {
    val lined = marks.filter { it.kindId == Sdk.FileMarkStrike || it.kindId == Sdk.FileMarkUnderline || it.kindId == Sdk.FileMarkLink }
    val edges = lined.flatMap { listOf(it.start, it.end) }.distinct().sorted()
    return edges.zipWithNext().mapNotNull { (from, to) ->
        val over = lined.filter { it.start <= from && to <= it.end }
        val lines = buildList {
            if (over.any { it.kindId != Sdk.FileMarkStrike }) add(TextDecoration.Underline)
            if (over.any { it.kindId == Sdk.FileMarkStrike }) add(TextDecoration.LineThrough)
        }
        if (lines.isEmpty()) null else from..to to TextDecoration.combine(lines)
    }
}

/** [marks] of [marked] where they stand in [text], which the person typed on in. */
internal fun movedMarks(marked: String, text: String, marks: List<MarkUi>): List<MarkUi> {
    val edit = botFileEdit(marked, text) ?: return marks
    val more = edit.text.length - (edit.end - edit.start)
    return marks.mapNotNull { mark ->
        val start = if (mark.start < edit.end) minOf(mark.start, edit.start) else mark.start + more
        val end = if (mark.end < edit.end) minOf(mark.end, edit.start) else mark.end + more
        if (start < end && end <= text.length) mark.copy(start = start, end = end) else null
    }
}

/** The room for a picture of [size] in a line: one letter, stretched to its width. */
internal fun pictureRoom(size: IntSize, style: TextStyle, measurer: TextMeasurer, density: Float, fontScale: Float): SpanStyle {
    val fontSize = (size.height / LINE_OF_SIZE / density / fontScale).coerceAtLeast(1f).sp
    val advance = measurer.measure(ROOM.toString() + ROOM, style.copy(fontSize = fontSize)).let { it.getHorizontalPosition(1, true) }
    return SpanStyle(fontSize = fontSize, textGeometricTransform = TextGeometricTransform(scaleX = if (0f < advance) size.width / advance else 1f))
}

/**
 * One text of a page: words, until the person taps them; then a field, with
 * the cursor where they tapped. What is selected over rows is the page's; a
 * tap on a link asks before it opens.
 */
@Composable
internal fun PageText(
    state: PageState,
    place: PagePlace,
    text: String,
    marks: List<MarkUi>,
    style: TextStyle,
    ink: PageInk,
    canEdit: Boolean,
    pictures: Map<String, InlinePicture>,
    onLink: (String) -> Unit,
    onBegin: (at: Int) -> Unit,
    modifier: Modifier = Modifier,
    found: IntRange? = null,
    isCode: Boolean = false,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val shownStyle = if (marks.none { it.kindId == Sdk.FileMarkPicture }) style else style.copy(lineHeightStyle = pictureLines)
    val rooms = remember(marks, pictures, style, density) {
        marks.filter { it.kindId == Sdk.FileMarkPicture }.associate { mark ->
            mark.target to (pictures[mark.target]?.let { pictureRoom(it.size, style, measurer, density.density, density.fontScale) } ?: SpanStyle(background = ink.ground))
        }
    }
    val roomOf = { mark: MarkUi -> rooms[mark.target] ?: SpanStyle() }
    val shown = remember(state) { ShownText() }
    val isRow = place.row < 0
    if (isRow) DisposableEffect(shown, place) {
        state.shown.put(place.rowId, shown)
        onDispose { state.shown.drop(place.rowId, shown) }
    }
    val chosenColor = LocalTextSelectionColors.current.backgroundColor
    val drawn = modifier
        .drawWithContent {
            val drawnLayout = shown.layout
            // code is selected whole, with its ground
            if (drawnLayout != null && isRow && !isCode) drawChosen(drawnLayout, state.chosen, state.rows.indexOf(place.rowId), chosenColor)
            drawContent()
            drawnLayout?.let { drawPictures(it, marks, pictures) }
        }
        .onPlaced { shown.place = it }
    val own = state.typing?.takeIf { it.place == place && canEdit }
    // the field that is left stays until the next one has the keyboard, which so never closes between two rows
    var kept by remember { mutableStateOf<DocumentTyping?>(null) }
    val typing = own ?: kept
    if (typing == null) {
        val words = remember(text, marks, ink, found, rooms) { pageMarked(text, text, marks, ink, found, roomOf, onLink) }
        val begin by rememberUpdatedState(onBegin)
        val isLink by rememberUpdatedState { at: Offset ->
            shown.layout?.getOffsetForPosition(at)?.let { place -> marks.any { it.kindId == Sdk.FileMarkLink && place in it.start until it.end } } == true
        }
        val taps = if (!canEdit) {
            Modifier
        } else {
            Modifier
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // a mouse's button is the selection's as well, which goes on only if the mouse moves
                        if (down.isConsumed && (down.type != PointerType.Mouse || isLink(down.position))) return@awaitEachGesture
                        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                        // a long press selects words
                        if (down.type != PointerType.Mouse && viewConfiguration.longPressTimeoutMillis <= up.uptimeMillis - down.uptimeMillis) return@awaitEachGesture
                        up.consume()
                        begin(shown.layout?.getOffsetForPosition(up.position) ?: 0)
                    }
                }
                .semantics {
                    onClick {
                        begin(text.length)
                        true
                    }
                }
        }
        // the page sees a finger that stays; this is for a screen reader
        val holds = if (isRow) Modifier.semantics { onLongClick { state.chooseRow(place.rowId) } } else Modifier
        BasicText(words, drawn.then(taps).then(holds), shownStyle, onTextLayout = { shown.layout = it }, softWrap = !isCode)
        return
    }
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(own) {
        if (own != null) {
            kept = own
            requester.requestFocus()
        } else if (!focused) {
            kept = null
        }
    }
    val transformation = remember(typing, text, marks, ink, found, rooms) {
        VisualTransformation { whole ->
            TransformedText(pageMarked(whole.text.substring(typing.lead), text, marks, ink, found, roomOf), LeadMapping(typing.lead))
        }
    }
    val touches = LocalViewConfiguration.current
    // in a row a long press is the page's: it goes on into the next one
    val patience = if (isRow && !isCode) remember(touches) { NoLongPress(touches) } else touches
    DisableSelection {
        CompositionLocalProvider(LocalViewConfiguration provides patience) {
            BasicTextField(
                value = typing.value,
                onValueChange = typing::type,
                modifier = drawn
                    .focusRequester(requester)
                    .onFocusChanged {
                        if (focused && !it.isFocused) {
                            typing.flush()
                            if (own == null) kept = null
                        }
                        focused = it.isFocused
                    }
                    .onPreviewKeyEvent { event -> pageKey(event, state, typing, shown.layout) },
                onTextLayout = { result ->
                    shown.layout = result
                    typing.comesFrom?.let { step ->
                        typing.comesFrom = null
                        typing.select(result.getOffsetForPosition(Offset(step.across, if (step.fromAbove) 0f else result.size.height.toFloat())))
                    }
                },
                visualTransformation = transformation,
                textStyle = shownStyle,
                cursorBrush = SolidColor(CursorColor),
                keyboardOptions = if (isCode) {
                    KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)
                } else {
                    KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                },
            )
        }
    }
}

// a line with a picture in it is as high as the picture
private val pictureLines = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None, LineHeightStyle.Mode.Minimum)

/** A text without the break that a row starts with. */
private class LeadMapping(private val lead: Int) : OffsetMapping {
    override fun originalToTransformed(offset: Int) = (offset - lead).coerceAtLeast(0)
    override fun transformedToOriginal(offset: Int) = offset + lead
}

/** Leaves a long press to who is around. */
private class NoLongPress(held: ViewConfiguration) : ViewConfiguration by held {
    // a day: no finger stays so long
    override val longPressTimeoutMillis: Long get() = 86_400_000
}

/** What of the row at [index] is selected, and the break after it as a little more. A place where nothing is selected is a cursor. */
private fun DrawScope.drawChosen(layout: TextLayoutResult, chosen: PageRange?, index: Int, color: Color) {
    val length = layout.layoutInput.text.length
    val part = chosen?.within(index, length) ?: return
    if (chosen.isEmpty) return drawRect(CursorColor, layout.getCursorRect(part.first).topLeft, Size(CURSOR.toPx(), layout.getCursorRect(part.first).height))
    drawPath(layout.getPathForRange(part.first, part.last), color)
    if (index < chosen.end.index) {
        val end = layout.getCursorRect(length)
        val wide = BREAK_WIDTH.toPx()
        val left = if (layout.getParagraphDirection(length) == ResolvedTextDirection.Rtl) end.left - wide else end.left
        drawRect(color, Offset(left, end.top), Size(wide, end.height))
    }
}

/** The keys that a row has beside its field's own: between rows, deeper and less deep, and a new line in the row. */
private fun pageKey(event: KeyEvent, state: PageState, typing: DocumentTyping, layout: TextLayoutResult?): Boolean {
    if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isMetaPressed) return false
    val selection = typing.value.selection
    val at = selection.end - typing.lead
    val line = layout?.takeIf { selection.collapsed && at <= it.layoutInput.text.length }?.getLineForOffset(at)
    val across = layout?.takeIf { line != null }?.getHorizontalPosition(at, true) ?: Float.NaN
    val inCell = 0 <= typing.place.row
    return when (event.key) {
        Key.Enter, Key.NumPadEnter -> event.isShiftPressed && !inCell && true.also { typing.insert(LINE_BREAK.toString()) }
        Key.Tab -> if (inCell) state.stepCell(event.isShiftPressed) else state.indent(!event.isShiftPressed)
        Key.Backspace -> selection.collapsed && at == 0 && !inCell && true.also { typing.join() }
        Key.DirectionUp -> !event.isShiftPressed && line == 0 && state.step(down = false, across)
        Key.DirectionDown -> !event.isShiftPressed && line != null && line == layout.lineCount - 1 && state.step(down = true, across)
        else -> false
    }
}

private fun ContentDrawScope.drawPictures(layout: TextLayoutResult, marks: List<MarkUi>, pictures: Map<String, InlinePicture>) {
    for (mark in marks) {
        val picture = if (mark.kindId == Sdk.FileMarkPicture) pictures[mark.target] ?: continue else continue
        if (layout.layoutInput.text.length <= mark.start || layout.layoutInput.text.text[mark.start] != ROOM) continue
        val box = layout.getBoundingBox(mark.start)
        drawImage(
            picture.image,
            dstOffset = IntOffset(box.left.roundToInt(), (box.top + (box.height - picture.size.height) / 2).roundToInt()),
            dstSize = picture.size,
            filterQuality = FilterQuality.Medium,
        )
    }
}
