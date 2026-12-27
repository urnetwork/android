package com.bringyour.network.ui.bot.files.document

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.ui.kit.KitFormText
import com.bringyour.sdk.Sdk
import java.util.Locale

/** What stands together in a form: one field, or the buttons of which one is on. */
internal data class PdfEntry(val fields: List<PdfField>, val index: Int) {
    val field: PdfField get() = fields.first()
    val key: String get() = "$index:${fields.first().name}"
}

/** The fields in their order, the buttons of one group at the place of the first. */
internal fun pdfEntries(fields: List<PdfField>): List<PdfEntry> {
    val groups = fields.withIndex().filter { it.value.kindId == Sdk.FilePdfFieldRadio }.groupBy { it.value.name }
    return fields.mapIndexedNotNull { index, field ->
        if (field.kindId != Sdk.FilePdfFieldRadio) return@mapIndexedNotNull PdfEntry(listOf(field), index)
        val group = groups.getValue(field.name)
        if (group.first().index == index) PdfEntry(group.map { it.value }, index) else null
    }
}

/** A line drawn with a finger, in the pixels of what it was drawn on. */
internal data class PdfDrawing(val lines: List<List<Offset>>, val color: String, val width: Int) {
    private val all = lines.flatten()
    val left = all.minOf { it.x }
    val top = all.minOf { it.y }
    val across = (all.maxOf { it.x } - left).coerceAtLeast(1f)
    val down = (all.maxOf { it.y } - top).coerceAtLeast(1f)

    /** The lines where they stand in [area] of a page, in its points. */
    fun on(area: PdfArea): List<List<Pair<Double, Double>>> = lines.map { line ->
        line.map { (area.left + (it.x - left) / across * (area.right - area.left)) to (area.top + (it.y - top) / down * (area.bottom - area.top)) }
    }
}

/** Points as the sdk takes them for a page: "12.25,30.5 12.75,31", and ";" where the finger was lifted. */
internal fun pagePoints(lines: List<List<Pair<Double, Double>>>): String =
    lines.joinToString(";") { line -> line.joinToString(" ") { (x, y) -> String.format(Locale.ROOT, "%.2f,%.2f", x, y) } }

/** A drawing on its way onto a page: where it stands until the person puts it there. */
internal data class PdfPlaced(val drawing: PdfDrawing, val page: Int, val area: PdfArea)

/** What the person does with a PDF file. */
@Stable
internal class PdfState(private val actions: DocumentActions) {
    /** On a phone the form stands in place of the pages. */
    var fills by mutableStateOf(false)

    /** The next tap on a page is the place of a note. */
    var notes by mutableStateOf(false)
    var draws by mutableStateOf(false)
    var placed by mutableStateOf<PdfPlaced?>(null)
        private set

    /** Where a note goes, once it is written: a page, and how far across and down. */
    var note by mutableStateOf<Triple<Int, Double, Double>?>(null)

    /** The field to go to in the form, by its place in the file's list. */
    var goal by mutableStateOf<Int?>(null)

    // what is typed in a field and isn't told yet
    private val typing = mutableMapOf<String, PdfFieldText>()

    fun text(field: PdfField): PdfFieldText = typing.getOrPut(field.name) { PdfFieldText(field.name, field.value, actions) }

    fun flush() = typing.values.forEach { it.flush() }

    /** A tap on [page], in its points. */
    fun tap(pdf: PdfUi, page: Int, x: Double, y: Double) {
        val placed = placed
        when {
            placed != null -> pdf.pages.getOrNull(page)?.let { size -> this.placed = placed.copy(page = page, area = around(x, y, placed.area, size)) }
            notes -> {
                notes = false
                note = Triple(page, x, y)
            }
            else -> {
                val index = pdf.fields.indexOfFirst { it.page == page && it.area.has(x, y) }
                if (0 <= index) {
                    goal = index
                    fills = true
                }
            }
        }
    }

    /** [drawing] stands in the middle of [page], two fifths of it wide, to be moved and sized. */
    fun place(drawing: PdfDrawing, page: Int, size: PdfPage) {
        val wide = minOf(size.width * 0.4, size.height * 0.4 * drawing.across / drawing.down)
        val high = wide * drawing.down / drawing.across
        placed = PdfPlaced(drawing, page, around(size.width / 2, size.height / 2, PdfArea(0.0, 0.0, wide, high), size))
    }

    fun move(x: Double, y: Double, size: PdfPage) {
        val held = placed ?: return
        placed = held.copy(area = around((held.area.left + held.area.right) / 2 + x, (held.area.top + held.area.bottom) / 2 + y, held.area, size))
    }

    /** Makes it larger by its lower corner, in its own form. */
    fun size(x: Double, size: PdfPage) {
        val held = placed ?: return
        val form = held.drawing.down / held.drawing.across
        val most = minOf(size.width - held.area.left, (size.height - held.area.top) / form)
        val wide = (held.area.right - held.area.left + x).coerceIn(minOf(LEAST, most), most)
        placed = held.copy(area = held.area.copy(right = held.area.left + wide, bottom = held.area.top + wide * form))
    }

    fun drop() {
        placed = null
    }

    fun put() {
        val held = placed ?: return
        placed = null
        actions.addDrawing(held.page, held.drawing.color, held.drawing.width.toDouble(), pagePoints(held.drawing.on(held.area)))
    }

    private fun around(x: Double, y: Double, area: PdfArea, size: PdfPage): PdfArea {
        val wide = area.right - area.left
        val high = area.bottom - area.top
        val left = (x - wide / 2).coerceIn(0.0, maxOf(0.0, size.width - wide))
        val top = (y - high / 2).coerceIn(0.0, maxOf(0.0, size.height - high))
        return PdfArea(left, top, left + wide, top + high)
    }

    private companion object {
        // a drawing narrower than this can't be held any more, in points
        const val LEAST = 24.0
    }
}

/** What is typed in a field of a form. The file is written anew for each change, so the sdk hears of it as the typing rests. */
@Stable
internal class PdfFieldText(private val name: String, held: String, private val actions: DocumentActions) {
    private val words = KitFormText(held)
    private var told = held
    val field: TextFieldValue get() = words.field

    fun type(next: TextFieldValue, most: Int) {
        if (0 < most && most < next.text.length && words.field.text.length < next.text.length) return
        words.type(next) {}
    }

    /** What the sdk holds, which may be from before the last letters. */
    fun hear(held: String) {
        words.hear(held)
        if (words.field.text == held) told = held
    }

    fun flush() {
        val text = words.field.text
        if (text == told) return
        told = text
        actions.fillField(name, text)
    }

    /** One of the choices was taken. */
    fun choose(text: String) {
        words.type(TextFieldValue(text)) {}
        flush()
    }
}
