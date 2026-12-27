package com.bringyour.network.ui.bot.files.document

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The longest side of a picture that is held to be drawn: at most 64 MB for one of four to three. */
internal const val PICTURE_SIDE = 4096

// a picture in a page is drawn no wider than the page
private const val PAGE_PICTURE_SIDE = 2048
private const val PAGE_PICTURES_KILOBYTES = 48 * 1024

/**
 * A picture file upright, by its own orientation, with sides of at most
 * [most] pixels, or null where the system can't read it. Its words and what
 * it links to are never looked at.
 */
internal fun decodePicture(content: ByteArray, most: Int = PICTURE_SIDE): Bitmap? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeUpright(content, most) else decodeAndTurn(content, most)
} catch (_: IOException) {
    null
} catch (_: IllegalArgumentException) {
    null
} catch (_: OutOfMemoryError) {
    // a file may say any size
    null
}

@RequiresApi(Build.VERSION_CODES.P)
private fun decodeUpright(content: ByteArray, most: Int): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(content))) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSampleSize(sample(info.size.width, info.size.height, most))
    }

private fun decodeAndTurn(content: ByteArray, most: Int): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(content, 0, content.size, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = sample(options.outWidth, options.outHeight, most)
    val held = BitmapFactory.decodeByteArray(content, 0, content.size, options) ?: return null
    val turn = Matrix()
    when (runCatching { ExifInterface(ByteArrayInputStream(content)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> turn.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> turn.postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> turn.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            turn.postRotate(90f)
            turn.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> turn.postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            turn.postRotate(270f)
            turn.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> turn.postRotate(270f)
    }
    return if (turn.isIdentity) held else Bitmap.createBitmap(held, 0, 0, held.width, held.height, turn, true)
}

/** How many pixels of a side are read as one: a power of two. */
internal fun sample(width: Int, height: Int, most: Int): Int {
    var every = 1
    while (most < maxOf(width, height) / every) every *= 2
    return every
}

/** [content] as a PNG file in its full size, for a kind that the shared code can't read, or nothing where the system can't either. */
internal fun pngOf(content: ByteArray): ByteArray {
    val picture = decodePicture(content, Int.MAX_VALUE) ?: return ByteArray(0)
    return try {
        ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    } catch (_: OutOfMemoryError) {
        ByteArray(0)
    } finally {
        picture.recycle()
    }
}

/** The pictures of a page, read as they come into sight. */
@Stable
internal class PagePictures(private val reads: DocumentReads) {
    private val held = object : LruCache<String, ImageBitmap>(PAGE_PICTURES_KILOBYTES) {
        override fun sizeOf(key: String, value: ImageBitmap) = (value.width * value.height / 256).coerceAtLeast(1)
    }

    fun held(key: String): ImageBitmap? = if (key.isEmpty()) null else held[key]

    suspend fun load(key: String): ImageBitmap? {
        if (key.isEmpty()) return null
        held[key]?.let { return it }
        val content = reads.picture(key) ?: return null
        val picture = withContext(Dispatchers.Default) { decodePicture(content, PAGE_PICTURE_SIDE)?.asImageBitmap() } ?: return null
        held.put(key, picture)
        return picture
    }
}

/** What is known of a picture in a page: it is on its way, it is here, or the system can't draw it. */
internal class PagePicture(val image: ImageBitmap?, val waits: Boolean)

@Composable
internal fun pagePicture(pictures: PagePictures, key: String): State<PagePicture> =
    produceState(PagePicture(pictures.held(key), waits = true), pictures, key) { value = PagePicture(pictures.load(key), waits = false) }
