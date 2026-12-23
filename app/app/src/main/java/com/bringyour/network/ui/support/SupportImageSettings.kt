package com.bringyour.network.ui.support

/**
 * How a picture is made before it goes to support. The sdk checks every file
 * against its own bounds (DESIGN-COMPUTE §28.7, §28.14); these keep it small.
 */
data class SupportImageSettings(
    // one picture's bytes as sent: 2 MiB. The sdk takes 10 MiB a file
    val imageMaxByteCount: Int,
    // its longest side as sent, in pixels: 3,200, a tall phone screen's own, so its text stays readable
    val imageMaxEdgePixelCount: Int,
    // the JPEG qualities tried in order where a PNG passes imageMaxByteCount
    val imageJpegQualities: List<Int>,
    // a thumbnail's longest side, in pixels
    val thumbnailEdgePixelCount: Int,
) {
    companion object {
        fun default() = SupportImageSettings(
            imageMaxByteCount = 2 * 1024 * 1024,
            imageMaxEdgePixelCount = 3_200,
            imageJpegQualities = listOf(92, 80, 65),
            thumbnailEdgePixelCount = 320,
        )
    }
}
