package com.bringyour.network.ui.support

import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SupportImageEncodingTest {
    private val settings = SupportScreenSettings.default().copy(imageMaxByteCount = 4)

    @Test
    fun pngAtTheLimitKeepsExactlyTheBytesWritten() {
        val image = encodeSupportImage(
            settings,
            png = { out ->
                val source = byteArrayOf(0, 1, 2, 3, 4)
                out.write(source, 1, 3)
                out.write(0x1ff)
                out.write(source, source.size, 0)
                true
            },
            jpeg = { _, _ -> error("PNG fit") },
        )!!
        assertEquals("png", image.extension)
        assertArrayEquals(byteArrayOf(1, 2, 3, -1), image.bytes)
    }

    @Test
    fun aSingleExtraByteInvalidatesEvenASuccessfulCompression() {
        val image = encodeSupportImage(
            settings.copy(imageJpegQualities = emptyList()),
            png = { out ->
                out.write(ByteArray(settings.imageMaxByteCount))
                assertThrows(IOException::class.java) { out.write(5) }
                true
            },
            jpeg = { _, _ -> error("no JPEG requested") },
        )
        assertNull(image)
    }

    @Test
    fun aRejectedChunkStopsTheAttemptEvenIfASmallerWriteWouldFit() {
        val image = encodeSupportImage(
            settings,
            png = { out ->
                out.write(1)
                assertThrows(IOException::class.java) { out.write(byteArrayOf(2, 3, 4, 5)) }
                assertThrows(IOException::class.java) { out.write(2) }
                true
            },
            jpeg = { _, out ->
                out.write(7)
                true
            },
        )!!
        assertEquals("jpg", image.extension)
        assertArrayEquals(byteArrayOf(7), image.bytes)
    }

    @Test
    fun invalidRangesNeverConsumeTheBudgetOrWrapAround() {
        val image = encodeSupportImage(
            settings,
            png = { out ->
                val source = byteArrayOf(1, 2, 3, 4)
                for ((offset, length) in listOf(
                    -1 to 0, 0 to -1, 5 to 0, 2 to 3, 1 to Int.MAX_VALUE, Int.MAX_VALUE to 1,
                )) {
                    assertThrows(IndexOutOfBoundsException::class.java) { out.write(source, offset, length) }
                }
                out.write(source)
                true
            },
            jpeg = { _, _ -> error("valid PNG after range checks") },
        )!!
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), image.bytes)
    }

    @Test
    fun eachRetryStartsFreshAndStopsAtTheFirstCompleteEncoding() {
        val qualities = mutableListOf<Int>()
        val image = encodeSupportImage(
            settings.copy(imageJpegQualities = listOf(90, 80, 70, 60)),
            png = { out ->
                out.write(ByteArray(settings.imageMaxByteCount + 1))
                error("oversized PNG write returned")
            },
            jpeg = { quality, out ->
                qualities.add(quality)
                out.write(quality)
                if (quality == 90) out.write(ByteArray(settings.imageMaxByteCount))
                quality != 80
            },
        )!!
        assertEquals(listOf(90, 80, 70), qualities)
        assertEquals("jpg", image.extension)
        assertArrayEquals(byteArrayOf(70), image.bytes)
    }

    @Test
    fun noFileWhenEveryAttemptFails() {
        val qualities = mutableListOf<Int>()
        val image = encodeSupportImage(
            settings,
            png = { true }, // no bytes
            jpeg = { quality, out ->
                qualities.add(quality)
                out.write(ByteArray(settings.imageMaxByteCount + 1))
                true
            },
        )
        assertEquals(settings.imageJpegQualities, qualities)
        assertNull(image)
    }

    @Test
    fun aNonPositiveLimitRefusesBeforeCompression() {
        for (limit in listOf(0, -1)) {
            assertNull(encodeSupportImage(
                settings.copy(imageMaxByteCount = limit),
                png = { error("no byte budget") },
                jpeg = { _, _ -> error("no byte budget") },
            ))
        }
    }
}
