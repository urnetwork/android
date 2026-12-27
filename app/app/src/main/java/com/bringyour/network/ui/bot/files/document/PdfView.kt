package com.bringyour.network.ui.bot.files.document

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material3.Icon
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.InkOnBright
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.OnAccent
import com.bringyour.network.ui.theme.WhiteFill
import com.bringyour.sdk.Sdk
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val FORM_WIDTH = 360.dp
private val PAGES_WIDTH = 900.dp
private const val PAGES_ZOOM = 4f

/** A PDF file: its pages, and beside them or, on a phone, in their place the fields as a form. */
@Composable
internal fun PdfView(
    pdf: PdfUi,
    found: FoundUi?,
    state: PdfState,
    list: LazyListState,
    reads: DocumentReads,
    actions: DocumentActions,
    canEdit: Boolean,
    wide: Boolean,
    // what stands where the system can't draw the pages
    facts: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var drawer by remember { mutableStateOf<PdfDrawer?>(null) }
    var fails by remember { mutableStateOf(false) }
    LaunchedEffect(reads, pdf.fileRevision) {
        val next = reads.file()?.let { PdfDrawer.open(context, it) }
        fails = next == null
        drawer?.close()
        drawer = next
    }
    DisposableEffect(Unit) { onDispose { drawer?.close() } }
    LaunchedEffect(pdf.words) { pdf.words?.let { words -> actions.putWords(withContext(Dispatchers.Default) { paintWords(words) }) } }
    LaunchedEffect(found?.revision) { if (found != null && 0 <= found.page) list.scrollToItem(found.page) }
    val pages = @Composable { inner: Modifier ->
        if (fails) Box(inner) { facts() } else PdfPages(pdf, drawer, found, state, list, actions, canEdit, inner)
    }
    val hasForm = pdf.fields.isNotEmpty() || pdf.added.isNotEmpty()
    when {
        wide && hasForm -> Row(modifier) {
            pages(Modifier.weight(1f).fillMaxHeight())
            VerticalDivider(thickness = KitSpace.hairline, color = MainBorderBase)
            PdfForm(pdf, state, actions, canEdit, Modifier.width(FORM_WIDTH).fillMaxHeight())
        }
        !wide && state.fills -> PdfForm(pdf, state, actions, canEdit, modifier)
        else -> pages(modifier)
    }
}

/** The pages one under the other. Two fingers make them larger. */
@Composable
private fun PdfPages(
    pdf: PdfUi,
    drawer: PdfDrawer?,
    found: FoundUi?,
    state: PdfState,
    list: LazyListState,
    actions: DocumentActions,
    canEdit: Boolean,
    modifier: Modifier,
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    // the pages are drawn sharp again once the fingers are up
    var drawn by remember { mutableFloatStateOf(1f) }
    val across = rememberScrollState()
    val scope = rememberCoroutineScope()
    var asked by remember { mutableStateOf<PdfAdded?>(null) }
    BoxWithConstraints(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } < 2) continue
                    val before = zoom
                    zoom = (zoom * event.calculateZoom()).coerceIn(1f, PAGES_ZOOM)
                    val larger = zoom / before
                    val middle = event.calculateCentroid(useCurrent = true)
                    val pan = event.calculatePan()
                    // what lies under the fingers stays under them
                    val toX = (across.value + middle.x) * larger - middle.x - pan.x
                    list.dispatchRawDelta((list.firstVisibleItemScrollOffset + middle.y) * (larger - 1) - pan.y)
                    scope.launch { across.scrollTo(toX.roundToInt().coerceAtLeast(0)) }
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                drawn = zoom
            }
        },
    ) {
        val room = maxWidth
        val fit = minOf(room, PAGES_WIDTH)
        val width = fit * zoom
        Box(Modifier.fillMaxSize().horizontalScroll(across)) {
            LazyColumn(
                Modifier.width(maxOf(room, width)).fillMaxHeight(),
                list,
                contentPadding = PaddingValues(vertical = KitSpace.s),
                verticalArrangement = Arrangement.spacedBy(KitSpace.s),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(pdf.pages.size) { index ->
                    PdfPageView(index, pdf, drawer, width, fit * drawn, found?.page == index, state, canEdit) { asked = it }
                }
            }
        }
    }
    asked?.let { added ->
        KitConfirm(
            title = stringResource(if (added.isNote) R.string.file_doc_note else R.string.file_doc_sign),
            body = untrusted(added.text),
            confirm = KitAction(stringResource(R.string.remove), danger = true) {
                asked = null
                actions.removeAdded(added.id)
            },
            onDismiss = { asked = null },
        )
    }
}

@Composable
private fun PdfPageView(
    index: Int,
    pdf: PdfUi,
    drawer: PdfDrawer?,
    width: Dp,
    drawnWidth: Dp,
    isFound: Boolean,
    state: PdfState,
    canEdit: Boolean,
    onAdded: (PdfAdded) -> Unit,
) {
    val page = pdf.pages[index]
    val density = LocalDensity.current
    val pixels = with(density) { drawnWidth.roundToPx() }
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(drawer, pixels) { drawer?.draw(index, pixels)?.let { picture = it.asImageBitmap() } }
    // a point of the page in dp
    val point = width.value / page.width.coerceAtLeast(1.0).toFloat()
    val measurer = rememberTextMeasurer()
    val name = "${index + 1} / ${pdf.pages.size}"
    val pdfNow by rememberUpdatedState(pdf)
    val pointNow by rememberUpdatedState(point)
    // a tap means something here: a note's place, or where a drawing goes
    val waits = canEdit && (state.notes || state.placed != null)
    Box(
        Modifier
            .width(width)
            .aspectRatio((page.width / page.height.coerceAtLeast(1.0)).toFloat().coerceIn(0.05f, 20f))
            .background(WhiteFill)
            .then(if (isFound) Modifier.border(KitSpace.segment, BlueMedium) else Modifier)
            .pointerInput(index, canEdit) {
                if (canEdit) detectTapGestures { at -> state.tap(pdfNow, index, (at.x / this.density / pointNow).toDouble(), (at.y / this.density / pointNow).toDouble()) }
            }
            .semantics {
                contentDescription = name
                // a screen reader has no finger's place: the middle, and a drawing is moved from there
                if (waits) onClick {
                    state.tap(pdfNow, index, page.width / 2, page.height / 2)
                    true
                }
            },
    ) {
        picture?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        if (!pdfDrawsNotesAndFields) {
            Canvas(Modifier.fillMaxSize()) { pdf.fields.forEach { if (it.page == index) drawField(it, point * this.density, measurer) } }
        }
        pdf.added.filter { it.page == index }.forEach { added -> AddedMark(added, point) { onAdded(added) } }
        state.placed?.takeIf { it.page == index }?.let { Placed(it, page, point, state) }
    }
}

/** What stands in a field, where the system leaves it out. */
private fun DrawScope.drawField(field: PdfField, point: Float, measurer: TextMeasurer) {
    val from = Offset((field.area.left * point).toFloat(), (field.area.top * point).toFloat())
    val size = Size(((field.area.right - field.area.left) * point).toFloat(), ((field.area.bottom - field.area.top) * point).toFloat())
    if (size.width < 1 || size.height < 1 || field.value.isEmpty()) return
    when (field.kindId) {
        Sdk.FilePdfFieldRadio -> if (field.isOn) drawCircle(InkOnBright, minOf(size.width, size.height) / 4, from + Offset(size.width / 2, size.height / 2))
        Sdk.FilePdfFieldCheck -> if (field.isOn) {
            val line = Stroke(minOf(size.width, size.height) / 8, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(pathOf(listOf(Offset(0.2f, 0.55f), Offset(0.42f, 0.78f), Offset(0.8f, 0.25f)).map { from + Offset(it.x * size.width, it.y * size.height) }), InkOnBright, style = line)
        }
        else -> {
            // a field of one line is as high as its letters ask for, and no form has larger ones than this in a long one
            val letters = if (field.isLong) minOf(size.height, LONG_LETTERS * point) else minOf(size.height * 0.7f, MOST_LETTERS * point)
            val text = if (field.isSecret) "•".repeat(field.value.length) else field.value
            val words = measurer.measure(
                text,
                TextStyle(color = InkOnBright, fontSize = (letters / density / fontScale).sp),
                overflow = TextOverflow.Clip,
                softWrap = field.isLong,
                maxLines = if (field.isLong) Int.MAX_VALUE else 1,
                constraints = Constraints(maxWidth = size.width.toInt().coerceAtLeast(1), maxHeight = size.height.toInt().coerceAtLeast(1)),
            )
            drawText(words, topLeft = if (field.isLong) from else from + Offset(0f, (size.height - words.size.height) / 2))
        }
    }
}

private const val LONG_LETTERS = 10f
private const val MOST_LETTERS = 14f

/** A note or a drawing that isn't saved: a tap on it takes it off again. */
@Composable
private fun AddedMark(added: PdfAdded, point: Float, onOpen: () -> Unit) {
    val name = if (added.isNote) untrusted(added.text) else stringResource(R.string.file_doc_sign)
    val wide = ((added.area.right - added.area.left) * point).dp
    val high = ((added.area.bottom - added.area.top) * point).dp
    val spot = Modifier.offset((added.area.left * point).dp, (added.area.top * point).dp)
    Box(
        spot
            .size(if (added.isNote) maxOf(wide, KitSpace.icon) else wide, if (added.isNote) maxOf(high, KitSpace.icon) else high)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics { contentDescription = name },
    ) {
        if (added.isNote && !pdfDrawsNotesAndFields) Icon(Icons.AutoMirrored.Filled.StickyNote2, contentDescription = null, tint = BlueMedium)
    }
}

/** A drawing that is being put on the page: a finger moves it, and its lower corner makes it larger. */
@Composable
private fun Placed(placed: PdfPlaced, page: PdfPage, point: Float, state: PdfState) {
    val pointNow by rememberUpdatedState(point)
    val pageNow by rememberUpdatedState(page)
    val lines = remember(placed.drawing) { placed.drawing.on(PdfArea(0.0, 0.0, 1.0, 1.0)) }
    val wide = ((placed.area.right - placed.area.left) * point).dp
    val high = ((placed.area.bottom - placed.area.top) * point).dp
    val name = stringResource(R.string.file_doc_sign)
    val corner = stringResource(R.string.file_doc_sign_size)
    Box(
        Modifier
            .offset { IntOffset((placed.area.left * point * density).roundToInt(), (placed.area.top * point * density).roundToInt()) }
            .size(wide, high)
            .border(KitSpace.hairline, BlueMedium)
            .semantics { contentDescription = name }
            .pointerInput(Unit) {
                detectDragGestures { change, by ->
                    change.consume()
                    state.move((by.x / density / pointNow).toDouble(), (by.y / density / pointNow).toDouble(), pageNow)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val line = Stroke(placed.drawing.width * point * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
            lines.forEach { points -> drawPath(pathOf(points.map { (x, y) -> Offset((x * size.width).toFloat(), (y * size.height).toFloat()) }), markColor(placed.drawing.color), style = line) }
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(KitSpace.target / 2, KitSpace.target / 2)
                .size(KitSpace.target)
                .semantics { contentDescription = corner }
                .pointerInput(Unit) {
                    detectDragGestures { change, by ->
                        change.consume()
                        state.size((by.x / density / pointNow).toDouble(), pageNow)
                    }
                },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(KitSpace.l).background(BlueMedium, CircleShape).border(KitSpace.segment, OnAccent, CircleShape)) }
    }
}

/** Fill in, Note and Sign, or what a drawing on its way needs. */
@Composable
internal fun PdfTools(pdf: PdfUi, state: PdfState, wide: Boolean) {
    val placed = state.placed
    if (state.notes) KitNote(stringResource(R.string.file_doc_note_place))
    ToolLine {
        when {
            placed != null -> {
                KitButton(KitAction(stringResource(R.string.cancel)) { state.drop() }, KitWeight.Text)
                KitButton(KitAction(stringResource(R.string.file_doc_put)) { state.put() }, KitWeight.Text)
            }
            state.fills && !wide -> KitButton(
                KitAction(stringResource(R.string.done)) {
                    state.flush()
                    state.fills = false
                },
                KitWeight.Text,
            )
            else -> {
                if (!wide && pdf.fields.isNotEmpty()) {
                    KitButton(KitAction(stringResource(R.string.file_doc_fill, pdf.fields.size)) { state.fills = true }, KitWeight.Text)
                }
                ToolSwitch(Icons.AutoMirrored.Filled.StickyNote2, stringResource(R.string.file_doc_note), state.notes) { state.notes = it }
                KitButton(KitAction(stringResource(R.string.file_doc_sign)) { state.draws = true }, KitWeight.Text)
            }
        }
    }
}

/** What PdfTools opened: the text of a note, or the place to draw in. */
@Composable
internal fun PdfSheets(pdf: PdfUi, state: PdfState, actions: DocumentActions, page: () -> Int) {
    state.note?.let { (at, x, y) ->
        TextSheet(
            title = stringResource(R.string.file_doc_note),
            label = stringResource(R.string.file_doc_note_text),
            held = "",
            lines = 6,
            onDone = {
                state.note = null
                actions.addNote(at, x, y, it)
            },
            onDismiss = { state.note = null },
        )
    }
    if (state.draws) {
        SignSheet(
            pdf,
            onDone = { drawing ->
                state.draws = false
                val at = page().coerceIn(0, (pdf.pages.size - 1).coerceAtLeast(0))
                pdf.pages.getOrNull(at)?.let { state.place(drawing, at, it) }
            },
            onDismiss = { state.draws = false },
        )
    }
}

@Composable
private fun SignSheet(pdf: PdfUi, onDone: (PdfDrawing) -> Unit, onDismiss: () -> Unit) {
    var lines by remember { mutableStateOf(emptyList<List<Offset>>()) }
    var color by remember { mutableStateOf(0) }
    var width by remember { mutableStateOf(0) }
    val ink = pdf.colors.getOrNull(color)
    val wide = pdf.widths.getOrNull(width)
    val name = stringResource(R.string.file_doc_sign)
    KitSheet(
        title = name,
        onDismiss = onDismiss,
        foot = {
            KitButton(
                KitAction(stringResource(R.string.done), enabled = lines.isNotEmpty() && ink != null && wide != null) {
                    if (ink != null && wide != null) onDone(PdfDrawing(lines, ink, wide))
                },
                KitWeight.Primary,
                fill = true,
            )
        },
    ) {
        KitNote(stringResource(R.string.file_doc_sign_note), Modifier.padding(bottom = KitSpace.s))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(KitSpace.target * 4)
                .clip(KitShape.group)
                .background(WhiteFill)
                .semantics { contentDescription = name }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        // the sheet under it doesn't move while a finger draws
                        val down = awaitFirstDown()
                        down.consume()
                        lines = lines + listOf(listOf(down.position))
                        do {
                            val event = awaitPointerEvent()
                            val held = event.changes.firstOrNull { it.id == down.id }
                            if (held != null && held.pressed) lines = lines.dropLast(1) + listOf(lines.last() + held.historical.map { it.position } + held.position)
                            event.changes.forEach { it.consume() }
                        } while (held?.pressed == true)
                    }
                },
        ) {
            val line = Stroke((wide ?: 1) * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
            lines.forEach { drawPath(pathOf(it), markColor(ink.orEmpty()), style = line) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Inks(pdf.colors, pdf.widths, color, width, { color = it }, { width = it }) }
            KitButton(KitAction(stringResource(R.string.clear), enabled = lines.isNotEmpty()) { lines = emptyList() }, KitWeight.Text)
        }
    }
}
