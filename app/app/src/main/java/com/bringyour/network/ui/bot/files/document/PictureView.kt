package com.bringyour.network.ui.bot.files.document

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowOutward
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.ControlOutline
import com.bringyour.network.ui.theme.OnAccent
import com.bringyour.network.ui.theme.ShadowKey
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The file's own picture, whole and so blurred that nothing in it can be read. */
internal class PictureBase(val image: ImageBitmap, val blurred: ImageBitmap)

private const val BLURRED_SIDE = 40

internal fun pictureBase(bitmap: Bitmap): PictureBase {
    // halved again and again, so each of the few pixels left is the middle of all it stands for
    var small = bitmap
    while (BLURRED_SIDE < maxOf(small.width, small.height)) {
        small = Bitmap.createScaledBitmap(small, (small.width / 2).coerceAtLeast(1), (small.height / 2).coerceAtLeast(1), true)
    }
    return PictureBase(bitmap.asImageBitmap(), small.asImageBitmap())
}

/** A picture with what the person puts on it. Its tools ([PictureTools]) stand under it on a phone and over it in a wide window. */
@Composable
internal fun PictureView(
    document: DocumentUi,
    picture: PictureUi,
    acts: Long,
    state: PictureState,
    reads: DocumentReads,
    actions: DocumentActions,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(picture, acts) { state.turn(picture, acts) }
    var base by remember { mutableStateOf<PictureBase?>(null) }
    var waits by remember { mutableStateOf(true) }
    LaunchedEffect(reads, picture.fileRevision, picture.needsOpening) {
        waits = true
        val content = reads.file()
        if (picture.needsOpening) {
            // the system reads what the shared code can't; what it gives comes back as the next revision
            if (content != null) actions.putPicture(withContext(Dispatchers.Default) { pngOf(content) })
            return@LaunchedEffect
        }
        base = withContext(Dispatchers.Default) { content?.let(::decodePicture)?.let(::pictureBase) }
        waits = false
    }
    Column(modifier) {
        val name = stringResource(R.string.file_doc_row_picture)
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = KitSpace.s), contentAlignment = Alignment.Center) {
            val drawn = base
            when {
                drawn != null -> PictureCanvas(picture, drawn, state, Modifier.fillMaxSize().semantics { contentDescription = name })
                waits -> KitSpinner(name)
                else -> KitNote(name)
            }
        }
        if (picture.hasLocation) KitNote(stringResource(R.string.file_doc_location))
        KeptRow(document.keptIds)
    }
}

@Composable
private fun PictureCanvas(picture: PictureUi, base: PictureBase, state: PictureState, modifier: Modifier) {
    val reach = with(LocalDensity.current) { (KitSpace.target / 2).toPx() }
    val frame = BlueMedium
    val shade = ShadowKey
    Canvas(
        modifier
            .clipToBounds()
            .onSizeChanged { state.place(it.toSize()) }
            .pointerInput(state) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val tool = state.tool
                    val crops = tool == PictureTool.Crop
                    // one finger draws, two move the picture, whatever tool is on
                    var draws = tool != null
                    if (crops) state.takePart(down.position, reach) else if (draws) state.begin(down.position)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val held = event.changes.filter { it.pressed }
                        if (draws && 1 < held.size) {
                            draws = false
                            state.drop()
                        }
                        when {
                            !draws -> state.move(event.calculateCentroid(useCurrent = true).takeIf { it != Offset.Unspecified } ?: down.position, event.calculatePan(), event.calculateZoom())
                            held.isEmpty() -> Unit
                            crops -> state.movePart(held.first().positionChange())
                            else -> {
                                // where the finger was between two frames too
                                held.first().historical.forEach { state.follow(it.position) }
                                state.follow(held.first().position)
                            }
                        }
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    if (draws && !crops) state.end()
                }
            }
            .pointerInput(state) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.first()
                        state.move(change.position, Offset.Zero, if (change.scrollDelta.y < 0) WHEEL else 1 / WHEEL)
                        change.consume()
                    }
                }
            },
    ) {
        val origin = state.origin
        val scale = state.scale
        val size = Size(picture.width.toFloat(), picture.height.toFloat())
        translate(origin.x, origin.y) {
            scale(scale, Offset.Zero) {
                clipRect(0f, 0f, size.width, size.height) {
                    drawPicture(picture, base.image, if (scale < 1f) FilterQuality.Medium else FilterQuality.Low)
                    (picture.marks + listOfNotNull(state.sent?.second, state.markOf(state.points))).forEach { drawMark(picture, base, it) }
                }
            }
            state.part?.let { part ->
                val left = part.left * scale
                val top = part.top * scale
                val right = part.right * scale
                val bottom = part.bottom * scale
                drawRect(shade, Offset.Zero, Size(size.width * scale, top))
                drawRect(shade, Offset(0f, bottom), Size(size.width * scale, size.height * scale - bottom))
                drawRect(shade, Offset(0f, top), Size(left, bottom - top))
                drawRect(shade, Offset(right, top), Size(size.width * scale - right, bottom - top))
                drawRect(frame, Offset(left, top), Size(right - left, bottom - top), style = Stroke(KitSpace.segment.toPx()))
                for (corner in listOf(Offset(left, top), Offset(right, top), Offset(left, bottom), Offset(right, bottom))) {
                    drawCircle(OnAccent, KitSpace.s.toPx(), corner)
                    drawCircle(frame, KitSpace.s.toPx() - KitSpace.segment.toPx(), corner)
                }
            }
        }
    }
}

private const val WHEEL = 1.1f

/** The file's picture as the person turned and cut it, one pixel of it as one of this scope. */
private fun DrawScope.drawPicture(picture: PictureUi, image: ImageBitmap, quality: FilterQuality) {
    val turns = picture.turnCount.mod(4)
    val to = when (turns) {
        1 -> Offset(picture.fullHeight.toFloat(), 0f)
        2 -> Offset(picture.fullWidth.toFloat(), picture.fullHeight.toFloat())
        3 -> Offset(0f, picture.fullWidth.toFloat())
        else -> Offset.Zero
    }
    translate(to.x - picture.left, to.y - picture.top) {
        rotate(90f * turns, Offset.Zero) {
            drawImage(image, dstSize = IntSize(picture.fullWidth, picture.fullHeight), filterQuality = quality)
        }
    }
}

// what lies under a highlight shows through it
private const val HIGHLIGHT = 0.4f
private const val ARROW_ANGLE = PI / 6
private const val ARROW_WIDTHS = 4f

internal fun DrawScope.drawMark(picture: PictureUi, base: PictureBase, mark: PictureMark) {
    val points = mark.points.chunked(2).filter { it.size == 2 }.map { (x, y) -> Offset(x.toFloat(), y.toFloat()) }
    if (points.isEmpty()) return
    val from = points.first()
    val to = points.last()
    val color = markColor(mark.color)
    val line = Stroke(mark.width.toFloat(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val low = Offset(minOf(from.x, to.x), minOf(from.y, to.y))
    val size = Size(maxOf(from.x, to.x) - low.x, maxOf(from.y, to.y) - low.y)
    when (mark.kindId) {
        Sdk.FilePictureBlur -> clipRect(low.x, low.y, low.x + size.width, low.y + size.height) { drawPicture(picture, base.blurred, FilterQuality.High) }
        Sdk.FilePictureBox -> drawRect(color, low, size, style = line)
        Sdk.FilePictureArrow -> {
            drawLine(color, from, to, mark.width.toFloat(), StrokeCap.Round)
            val back = atan2(from.y - to.y, from.x - to.x)
            val head = ARROW_WIDTHS * mark.width
            for (side in listOf(-ARROW_ANGLE, ARROW_ANGLE)) {
                val angle = back + side.toFloat()
                drawLine(color, to, to + Offset(cos(angle) * head, sin(angle) * head), mark.width.toFloat(), StrokeCap.Round)
            }
        }
        else -> drawPath(pathOf(points), if (mark.kindId == Sdk.FilePictureHighlight) color.copy(alpha = HIGHLIGHT) else color, style = line)
    }
}

/** One line through [points], a dot for one. */
internal fun pathOf(points: List<Offset>): Path = Path().apply {
    val first = points.firstOrNull() ?: return@apply
    moveTo(first.x, first.y)
    if (points.size == 1) lineTo(first.x + 0.01f, first.y)
    points.drop(1).forEach { lineTo(it.x, it.y) }
}

/** The "#RRGGBB" that the file has for a mark as a color, the same in both themes. */
internal fun markColor(color: String): Color = Color((color.removePrefix("#").toLongOrNull(16) ?: 0L) or 0xFF000000L)

@Composable
internal fun PictureTools(picture: PictureUi, state: PictureState, actions: DocumentActions) {
    val tool = state.tool
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (tool == PictureTool.Blur && picture.marks.none { it.kindId == Sdk.FilePictureBlur }) KitNote(stringResource(R.string.file_doc_blur_note))
        if (tool != null && tool.draws) Inks(picture.colors, picture.widths, state.color, state.width, onColor = { state.color = it }, onWidth = { state.width = it })
        if (tool == PictureTool.Crop) {
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.m)) {
                KitButton(KitAction(stringResource(R.string.cancel)) { state.take(null) }, KitWeight.Text)
                KitButton(KitAction(stringResource(R.string.done)) { state.crop() }, KitWeight.Text)
            }
        }
        ToolLine {
            Tool(Icons.Filled.Rotate90DegreesCcw, stringResource(R.string.file_doc_turn_left)) { actions.turnPicture(false) }
            Tool(Icons.Filled.Rotate90DegreesCw, stringResource(R.string.file_doc_turn_right)) { actions.turnPicture(true) }
            val choose = @Composable { icon: ImageVector, words: Int, next: PictureTool ->
                ToolSwitch(icon, stringResource(words), tool == next) { on -> state.take(if (on) next else null) }
            }
            choose(Icons.Filled.Crop, R.string.file_doc_crop, PictureTool.Crop)
            choose(Icons.Filled.Draw, R.string.file_doc_pen, PictureTool.Pen)
            choose(Icons.Filled.BorderColor, R.string.file_doc_highlight, PictureTool.Highlight)
            choose(Icons.Filled.ArrowOutward, R.string.file_doc_arrow, PictureTool.Arrow)
            choose(Icons.Filled.CropSquare, R.string.file_doc_box, PictureTool.Box)
            choose(Icons.Filled.BlurOn, R.string.file_doc_blur, PictureTool.Blur)
        }
    }
}

/** The colors and the widths that the sdk offers for a line. */
@Composable
internal fun Inks(colors: List<String>, widths: List<Int>, color: Int, width: Int, onColor: (Int) -> Unit, onWidth: (Int) -> Unit) {
    ToolLine {
        colors.forEachIndexed { at, value -> InkChoice(at == color, colorWords(value), { onColor(at) }) { Box(Modifier.size(24.dp).background(markColor(value), CircleShape).border(KitSpace.hairline, ControlOutline, CircleShape)) } }
        widths.forEachIndexed { at, _ -> InkChoice(at == width, widthWords(at), { onWidth(at) }) { Box(Modifier.size((6 + 6 * at).dp).background(TextPrimary, CircleShape)) } }
    }
}

@Composable
private fun InkChoice(chosen: Boolean, words: String, onChoose: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(KitSpace.target)
            .selectable(chosen, role = Role.RadioButton, onClick = onChoose)
            .semantics { contentDescription = words }
            .padding(KitSpace.xs)
            .then(if (chosen) Modifier.border(KitSpace.segment, BlueMedium, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}
