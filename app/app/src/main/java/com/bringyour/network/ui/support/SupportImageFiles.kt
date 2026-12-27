package com.bringyour.network.ui.support

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.File
import java.util.UUID
import kotlin.math.max

/**
 * The images the photo picker answers, made into what is sent: each decoded
 * and encoded again into [directory], so what goes is the picture the person
 * sees and nothing else of the file, neither its name nor where it was taken.
 * A PNG, which keeps a screen's text sharp, or a JPEG where the PNG is past
 * the bound.
 */
internal class SupportImageFiles(
    private val resolver: ContentResolver,
    val directory: File,
    private val settings: SupportImageSettings,
) {
    // those copied since the start, which a message may name a moment later
    private val copied = mutableSetOf<String>()

    /** The copy of the picture at [uri], under a name of the app's own; null for one that can't be read or made small enough. */
    fun copy(uri: String): File? = runCatching {
        val bitmap = decode(Uri.parse(uri)) ?: return null
        try {
            val image = encodeSupportImage(
                settings,
                png = { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) },
                jpeg = { quality, out -> bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out) },
            ) ?: return null
            directory.mkdirs()
            val file = File(directory, "screenshot-${UUID.randomUUID().toString().take(8)}.${image.extension}")
            synchronized(copied) { copied += file.absolutePath }
            file.also { it.writeBytes(image.bytes) }
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()

    /** Deletes every copy but the [named] ones, by their path or their name here, and those no message has had the time to name. */
    fun sweep(named: Set<String>) {
        val kept = named.map { directory.resolve(it).absolutePath }.toSet()
        directory.listFiles().orEmpty().forEach { file ->
            val path = file.absolutePath
            val keeps = path in kept || synchronized(copied) { path in copied }
            if (!keeps) runCatching { file.delete() }
        }
        synchronized(copied) { copied -= kept }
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

/** The picture at [path] decoded small; null where it cannot be. */
internal fun supportThumbnail(path: String, maxEdge: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    val options = BitmapFactory.Options().apply {
        inSampleSize = supportImageSample(bounds.outWidth, bounds.outHeight, maxEdge)
    }
    BitmapFactory.decodeFile(path, options)
}.getOrNull()
