package com.bringyour.network.ui.bot.files.document

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.bringyour.sdk.Sdk
import kotlin.math.hypot
import kotlin.math.roundToInt

/** What a finger does to a picture. Without one it moves it. */
internal enum class PictureTool(val kindId: String) {
    Crop(""),
    Pen(Sdk.FilePicturePen),
    Highlight(Sdk.FilePictureHighlight),
    Arrow(Sdk.FilePictureArrow),
    Box(Sdk.FilePictureBox),
    Blur(Sdk.FilePictureBlur);

    /** It draws with a color and a width. */
    val draws: Boolean get() = this != Crop && this != Blur

    /** It follows the finger; the others go from where it came down to where it is. */
    val follows: Boolean get() = this == Pen || this == Highlight
}

/** A part of a picture, in its pixels. */
internal data class PicturePart(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/** The part between two points, inside a picture of [width] by [height]. */
internal fun partOf(from: Offset, to: Offset, width: Int, height: Int) = PicturePart(
    minOf(from.x, to.x).roundToInt().coerceIn(0, width),
    minOf(from.y, to.y).roundToInt().coerceIn(0, height),
    maxOf(from.x, to.x).roundToInt().coerceIn(0, width),
    maxOf(from.y, to.y).roundToInt().coerceIn(0, height),
)

/** Points as the sdk takes them for a picture: "12,30 14,31". */
internal fun pixels(points: List<Offset>): String = points.joinToString(" ") { "${it.x.roundToInt()},${it.y.roundToInt()}" }

private const val ZOOM_MOST = 8f

/** How a picture lies in its place, and what is being done to it: all in the pixels of the picture as it is shown. */
@Stable
internal class PictureState(private val actions: DocumentActions) {
    var tool by mutableStateOf<PictureTool?>(null)
        private set
    var color by mutableIntStateOf(0)
    var width by mutableIntStateOf(0)
    var zoom by mutableFloatStateOf(1f)
        private set
    private var pan by mutableStateOf(Offset.Zero)
    private var room by mutableStateOf(Size.Zero)
    private var picture by mutableStateOf(PictureUi(0, 0))

    /** The line under the finger. */
    var points by mutableStateOf(emptyList<Offset>())
        private set

    /** What Crop leaves. */
    var part by mutableStateOf<PicturePart?>(null)
        private set

    /** A mark stays as it was drawn until the sdk has it. */
    var sent by mutableStateOf<Pair<Long, PictureMark>?>(null)
        private set

    fun turn(picture: PictureUi, acts: Long) {
        val before = this.picture
        this.picture = picture
        if (picture.width != before.width || picture.height != before.height) {
            zoom = 1f
            pan = Offset.Zero
            if (part != null) part = whole()
        }
        sent?.let { if (it.first <= acts) sent = null }
    }

    fun place(room: Size) {
        this.room = room
        pan = kept(pan)
    }

    /** How large a pixel of the picture is drawn. */
    val scale: Float
        get() = if (picture.width <= 0 || picture.height <= 0 || room.isEmpty()) 1f else minOf(room.width / picture.width, room.height / picture.height) * zoom

    /** Where the picture's top left is drawn. */
    val origin: Offset get() = Offset((room.width - picture.width * scale) / 2, (room.height - picture.height * scale) / 2) + pan

    fun toPicture(at: Offset): Offset = ((at - origin) / scale).let { Offset(it.x.coerceIn(0f, picture.width.toFloat()), it.y.coerceIn(0f, picture.height.toFloat())) }

    /** Makes the picture larger around [center], and moves it. */
    fun move(center: Offset, by: Offset, larger: Float) {
        val before = zoom
        zoom = (zoom * larger).coerceIn(1f, ZOOM_MOST)
        // what lies under the fingers stays under them
        val middle = Offset(room.width / 2, room.height / 2)
        pan = kept((pan - (center - middle)) * (zoom / before) + (center - middle) + by)
    }

    // a picture that is larger than its place covers it, and a smaller one stays in the middle
    private fun kept(pan: Offset): Offset {
        val across = ((picture.width * scale - room.width) / 2).coerceAtLeast(0f)
        val down = ((picture.height * scale - room.height) / 2).coerceAtLeast(0f)
        return Offset(pan.x.coerceIn(-across, across), pan.y.coerceIn(-down, down))
    }

    fun take(tool: PictureTool?) {
        this.tool = tool
        points = emptyList()
        part = if (tool == PictureTool.Crop) whole() else null
    }

    private fun whole() = PicturePart(0, 0, picture.width, picture.height)

    fun begin(at: Offset) {
        points = listOf(toPicture(at))
    }

    fun follow(at: Offset) {
        val next = toPicture(at)
        val last = points.lastOrNull() ?: return
        if (tool?.follows != true) {
            points = listOf(points.first(), next)
        } else if (1f <= hypot(next.x - last.x, next.y - last.y) * scale) {
            points = points + next
        }
    }

    fun drop() {
        points = emptyList()
    }

    /** The finger went up: what it drew is put on the picture. */
    fun end() {
        val drawn = points
        points = emptyList()
        val tool = tool ?: return
        if (tool == PictureTool.Blur || tool == PictureTool.Box || tool == PictureTool.Arrow) {
            // a tap is no box
            if (drawn.size < 2 || hypot(drawn.last().x - drawn.first().x, drawn.last().y - drawn.first().y) * scale < TAP) return
        }
        val mark = markOf(drawn) ?: return
        if (tool == PictureTool.Blur) {
            val part = partOf(drawn.first(), drawn.last(), picture.width, picture.height)
            if (part.width == 0 || part.height == 0) return
            actions.blurPicture(part.left, part.top, part.right, part.bottom)
        } else {
            actions.markPicture(mark.kindId, mark.color, mark.width, pixels(drawn))
        }
        sent = actions.sent to mark
    }

    /** What [drawn] looks like on the picture. */
    fun markOf(drawn: List<Offset>): PictureMark? {
        val tool = tool ?: return null
        if (drawn.isEmpty() || tool == PictureTool.Crop) return null
        val color = picture.colors.getOrNull(color)
        val width = picture.widths.getOrNull(width)
        if (tool.draws && (color == null || width == null)) return null
        return PictureMark(tool.kindId, color.orEmpty(), width ?: 0, drawn.flatMap { listOf(it.x.roundToInt(), it.y.roundToInt()) })
    }

    // which corner of the part is held (across and down, -1 or 1), or 0 and 0 for all of it
    private var corner: Pair<Int, Int>? = null

    fun takePart(at: Offset, reach: Float) {
        val part = part ?: return
        val on = { x: Int, y: Int -> origin + Offset(x * scale, y * scale) }
        val corners = listOf(
            (-1 to -1) to on(part.left, part.top), (1 to -1) to on(part.right, part.top),
            (-1 to 1) to on(part.left, part.bottom), (1 to 1) to on(part.right, part.bottom),
        )
        val near = corners.minBy { (it.second - at).getDistance() }
        val inside = toPicture(at).let { it.x.roundToInt() in part.left..part.right && it.y.roundToInt() in part.top..part.bottom }
        corner = if ((near.second - at).getDistance() <= reach) near.first else if (inside) 0 to 0 else null
    }

    fun movePart(by: Offset) {
        val part = part ?: return
        val (across, down) = corner ?: return
        val x = (by.x / scale).roundToInt()
        val y = (by.y / scale).roundToInt()
        val least = (TAP / scale).roundToInt().coerceIn(1, maxOf(1, minOf(picture.width, picture.height)))
        this.part = if (across == 0 && down == 0) {
            val toX = x.coerceIn(-part.left, picture.width - part.right)
            val toY = y.coerceIn(-part.top, picture.height - part.bottom)
            PicturePart(part.left + toX, part.top + toY, part.right + toX, part.bottom + toY)
        } else {
            PicturePart(
                if (across < 0) (part.left + x).coerceIn(0, maxOf(0, part.right - least)) else part.left,
                if (down < 0) (part.top + y).coerceIn(0, maxOf(0, part.bottom - least)) else part.top,
                if (0 < across) (part.right + x).coerceIn(minOf(part.left + least, picture.width), picture.width) else part.right,
                if (0 < down) (part.bottom + y).coerceIn(minOf(part.top + least, picture.height), picture.height) else part.bottom,
            )
        }
    }

    fun crop() {
        val part = part ?: return
        take(null)
        if (part.width < picture.width || part.height < picture.height) actions.cropPicture(part.left, part.top, part.right, part.bottom)
    }

    private companion object {
        // the least that is drawn on purpose, in pixels of the screen
        const val TAP = 24f
    }
}
