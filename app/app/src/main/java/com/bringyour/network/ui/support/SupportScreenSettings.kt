package com.bringyour.network.ui.support

/**
 * What the Support tab is held to (QD-702: no limit is a constant). Its
 * defaults are [default]'s alone.
 *
 * The sdk checks every message against its own bounds, whatever the app let
 * through (SupportSettings; DESIGN-COMPUTE §28.7, §28.14). The bounds here
 * keep the phone from loading what the sdk would refuse.
 */
data class SupportScreenSettings(
    // screenshots on one message: 3, the sdk's FileMaxCount
    val imageMaxCount: Int,
    // one screenshot's bytes as sent: 2 MiB. The sdk takes 10 MiB a file, but
    // its Send takes every file as base64 in one JSON string, which costs the
    // phone several times the file's size in memory while it sends (AN-39)
    val imageMaxByteCount: Int,
    // a screenshot's longest side as sent, in pixels: 3,200, a tall phone
    // screen's own, so its text stays readable
    val imageMaxEdgePixelCount: Int,
    // the JPEG qualities tried in order where a PNG passes imageMaxByteCount
    val imageJpegQualities: List<Int>,
    // a thumbnail's longest side, in pixels
    val thumbnailEdgePixelCount: Int,
    // the tab badge's largest number; past it the badge says "99+"
    val badgeMaxCount: Int,
    // the longest fixed_in shown as a version: 32 characters. A longer one
    // shows as Fixed alone
    val fixedInMaxCharCount: Int,
    // the texts sent from this screen that are kept to show while their
    // messages wait in the sdk's outbox: 50, the sdk's OutboxDeviceMaxCount
    val sentTextMaxCount: Int,
    // between two looks at an erasure of the person's own record that the
    // device could not finish at once, in milliseconds: 5 s, while it shows
    val eraseProgressMillis: Long,
) {
    companion object {
        fun default() = SupportScreenSettings(
            imageMaxCount = 3,
            imageMaxByteCount = 2 * 1024 * 1024,
            imageMaxEdgePixelCount = 3_200,
            imageJpegQualities = listOf(92, 80, 65),
            thumbnailEdgePixelCount = 320,
            badgeMaxCount = 99,
            fixedInMaxCharCount = 32,
            sentTextMaxCount = 50,
            eraseProgressMillis = 5_000,
        )
    }
}
