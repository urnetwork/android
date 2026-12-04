package com.bringyour.network.ui.support

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.bringyour.network.sidecar.executeOrDrop
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import kotlin.math.max

/**
 * The images the photo picker answers, made into what is sent: each decoded
 * and encoded again, so what goes is the picture the person sees and nothing
 * else of the file, neither its name nor where it was taken. A PNG, which
 * keeps a screen's text sharp, or a JPEG where the PNG is past the bound.
 */
internal class SupportImageFiles(
    private val resolver: ContentResolver,
    private val worker: ExecutorService,
    private val settings: SupportScreenSettings,
) : SupportImageReader {
    private var readCount = 0

    override fun read(uris: List<String>, answer: (List<SupportImage?>) -> Unit) {
        worker.executeOrDrop {
            answer(uris.map { uri -> runCatching { readOne(Uri.parse(uri)) }.getOrNull() })
        }
    }

    private fun readOne(uri: Uri): SupportImage? {
        val bitmap = decode(uri) ?: return null
        try {
            return encode(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private fun decode(uri: Uri): Bitmap? {
        if (Build.VERSION_CODES.P <= Build.VERSION.SDK_INT) {
            // turned as the file says it stands
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = supportImageScale(info.size.width, info.size.height, settings.imageMaxEdgePixelCount)
                decoder.setTargetSize(scale.width, scale.height)
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = supportImageSample(bounds.outWidth, bounds.outHeight, settings.imageMaxEdgePixelCount)
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun encode(bitmap: Bitmap): SupportImage? {
        encode(bitmap, Bitmap.CompressFormat.PNG, 100)?.let { return named(it, "png") }
        for (quality in settings.imageJpegQualities) {
            encode(bitmap, Bitmap.CompressFormat.JPEG, quality)?.let { return named(it, "jpg") }
        }
        return null
    }

    // the bytes, or null past the bound
    private fun encode(bitmap: Bitmap, format: Bitmap.CompressFormat, quality: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        if (!bitmap.compress(format, quality, out) || settings.imageMaxByteCount < out.size()) {
            return null
        }
        return out.toByteArray()
    }

    // a name of the app's own, never the file's
    private fun named(bytes: ByteArray, extension: String): SupportImage {
        val number = synchronized(this) {
            readCount += 1
            readCount
        }
        return SupportImage(name = "screenshot-$number.$extension", bytes = bytes)
    }
}

/** A size in pixels. */
internal data class SupportImageSize(val width: Int, val height: Int)

/** [width] by [height] scaled down so its longest side is at most [maxEdge], and never up. */
internal fun supportImageScale(width: Int, height: Int, maxEdge: Int): SupportImageSize {
    val edge = max(width, height)
    if (edge <= maxEdge) {
        return SupportImageSize(width, height)
    }
    return SupportImageSize(
        width = max(1, (width.toLong() * maxEdge / edge).toInt()),
        height = max(1, (height.toLong() * maxEdge / edge).toInt()),
    )
}

/** The power of two to sample a [width] by [height] image by, so its longest side is at most [maxEdge]. */
internal fun supportImageSample(width: Int, height: Int, maxEdge: Int): Int {
    var sample = 1
    while (maxEdge < max(width, height) / sample) {
        sample *= 2
    }
    return sample
}

/** [image] decoded small, for its thumbnail; null where it cannot be. */
internal fun supportThumbnail(image: SupportImage, maxEdge: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size, bounds)
    val options = BitmapFactory.Options().apply {
        inSampleSize = supportImageSample(bounds.outWidth, bounds.outHeight, maxEdge)
    }
    BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size, options)
}.getOrNull()
