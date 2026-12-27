package com.bringyour.network.ui.bot.files.document

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.RenderParams
import android.os.Build
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

// a page is drawn with at most so many pixels: 32 MB
private const val PAGE_PIXELS = 8_000_000

/** Before Android 15 the system draws neither the notes of a PDF file nor what stands in its fields. */
internal val pdfDrawsNotesAndFields: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

/**
 * The pages of one state of a PDF file, drawn by the system. It draws one
 * page at a time. Links in the file lead nowhere: a page is a picture here.
 */
internal class PdfDrawer private constructor(private val renderer: PdfRenderer) {
    private val one = Dispatchers.IO.limitedParallelism(1)
    @Volatile private var closed = false

    /** The page [width] pixels wide, null where it can't be drawn. */
    suspend fun draw(page: Int, width: Int): Bitmap? = withContext(one) {
        if (closed || page !in 0 until renderer.pageCount || width <= 0) return@withContext null
        try {
            renderer.openPage(page).use { opened ->
                val tall = width.toDouble() * opened.height / opened.width.coerceAtLeast(1)
                val less = sqrt(PAGE_PIXELS / (width * tall)).coerceAtMost(1.0)
                val picture = Bitmap.createBitmap((width * less).toInt().coerceAtLeast(1), (tall * less).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                // paper is white in every theme
                picture.eraseColor(Color.WHITE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    val params = RenderParams.Builder(RenderParams.RENDER_MODE_FOR_DISPLAY)
                        .setRenderFlags(RenderParams.FLAG_RENDER_TEXT_ANNOTATIONS or RenderParams.FLAG_RENDER_HIGHLIGHT_ANNOTATIONS)
                        .build()
                    opened.render(picture, null, null, params)
                } else {
                    opened.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
                picture
            }
        } catch (_: RuntimeException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    fun close() {
        if (closed) return
        closed = true
        // after the page that is being drawn
        CoroutineScope(one).launch { runCatching { renderer.close() } }
    }

    companion object {
        /** null for a file that the system can't draw: a password, a damage. */
        suspend fun open(context: Context, content: ByteArray): PdfDrawer? = withContext(Dispatchers.IO) {
            // the system reads from a file alone. This one has no name any more once it is open
            val file = File(context.cacheDir, "pdf-" + UUID.randomUUID())
            var descriptor: ParcelFileDescriptor? = null
            try {
                file.writeBytes(content)
                descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                file.delete()
                PdfDrawer(PdfRenderer(descriptor))
            } catch (_: IOException) {
                descriptor?.close()
                null
            } catch (_: RuntimeException) {
                descriptor?.close()
                null
            } finally {
                file.delete()
            }
        }
    }
}

// a field on a page asks for no more than this, in pixels
private const val WORDS_SIDE = 4096

/** The words of a field that its form has no letters for, black on nothing, from the top left, as a PNG file. */
internal fun paintWords(words: PdfWords): ByteArray {
    val width = words.width.coerceIn(1, WORDS_SIDE)
    val picture = Bitmap.createBitmap(width, words.height.coerceIn(1, WORDS_SIDE), Bitmap.Config.ARGB_8888)
    val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = words.size.toFloat()
    }
    // a short field has one line, which its edge cuts
    val across = if (words.isLong) width else maxOf(width, Layout.getDesiredWidth(words.text, paint).toInt() + 1)
    StaticLayout.Builder.obtain(words.text, 0, words.text.length, paint, across).setIncludePad(false).build().draw(android.graphics.Canvas(picture))
    return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().also { picture.recycle() }
}
