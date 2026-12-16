package com.bringyour.network.ui.support

import java.io.IOException
import java.io.OutputStream

/** Only the complete encoding and its format leave the picker. */
internal class SupportImageEncoding(val bytes: ByteArray, val extension: String)

/** Try PNG first, then each JPEG quality, reusing one bounded buffer for this screenshot. */
internal fun encodeSupportImage(
    settings: SupportScreenSettings,
    png: (OutputStream) -> Boolean,
    jpeg: (Int, OutputStream) -> Boolean,
): SupportImageEncoding? {
    if (settings.imageMaxByteCount <= 0) return null
    val buffer = ByteArray(settings.imageMaxByteCount)

    fun attempt(extension: String, compress: (OutputStream) -> Boolean): SupportImageEncoding? {
        val out = SupportImageOutput(buffer)
        try {
            if (!compress(out)) return null
        } catch (_: ImageTooLarge) {
            return null
        }
        // The codec can swallow a failed write and still report success.
        if (out.overflowed || out.size == 0) return null
        val bytes = if (out.size == buffer.size) buffer else buffer.copyOf(out.size)
        return SupportImageEncoding(bytes, extension)
    }

    attempt("png", png)?.let { return it }
    for (quality in settings.imageJpegQualities) {
        attempt("jpg") { jpeg(quality, it) }?.let { return it }
    }
    return null
}

private class ImageTooLarge : IOException()

/** Refuse a whole write before copying any of it. Overflow invalidates this attempt permanently. */
private class SupportImageOutput(private val buffer: ByteArray) : OutputStream() {
    var size = 0
        private set
    var overflowed = false
        private set

    override fun write(value: Int) {
        requireSpace(1)
        buffer[size++] = value.toByte()
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        if (offset < 0 || length < 0 || length > bytes.size - offset) {
            throw IndexOutOfBoundsException()
        }
        requireSpace(length)
        bytes.copyInto(buffer, size, offset, offset + length)
        size += length
    }

    private fun requireSpace(length: Int) {
        if (overflowed || length > buffer.size - size) {
            overflowed = true
            throw ImageTooLarge()
        }
    }
}
