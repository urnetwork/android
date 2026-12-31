package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The welcome over the main screens, read from the source: composition needs a
 * device, which these JVM tests do not have. Its full-screen image is decoded
 * as the overlay is composed, on the main thread, and only the start right
 * after a sign-in shows it. Every other start composes none of it (Play Android
 * vitals, 2026-12-28: the main thread in ImageDecoder under
 * WelcomeAnimatedMainOverlay in the first composition; factury crash/android
 * A29).
 */
class WelcomeOverlayWiringTest {
    companion object {
        private const val OVERLAY =
            "src/main/java/com/bringyour/network/ui/components/overlays/WelcomeAnimatedMainOverlay.kt"
        private const val IMAGE = "ImageBitmap.imageResource("

        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start higher up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        /** Source text without comments, each whitespace run one space. */
        private fun normalized(path: String): String =
            moduleFile(path).readText()
                .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
                .lines()
                .joinToString(" ") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }
                .replace(Regex("""\s+"""), " ")

        /** The block that opens at the first brace from `from`, with its braces. */
        private fun block(source: String, from: Int): String {
            val open = source.indexOf('{', from)
            var depth = 0
            for (i in open until source.length) {
                when (source[i]) {
                    '{' -> depth += 1
                    '}' -> depth -= 1
                }
                if (depth == 0) return source.substring(open, i + 1)
            }
            throw AssertionError("unterminated block")
        }
    }

    @Test
    fun onlyTheStartAfterASignInComposesTheWelcome() {
        val source = normalized(OVERLAY)
        val outerAt = source.indexOf("fun WelcomeAnimatedMainOverlay( animateIn: Boolean, )")
        val overlayAt = source.indexOf("fun WelcomeAnimatedMainOverlay( isVisible: Boolean,")
        assertTrue("the overlay's two composables", 0 <= outerAt && outerAt < overlayAt)

        // the image is decoded by the composable that draws it, nowhere else
        val outer = block(source, outerAt)
        assertEquals(source.indexOf(IMAGE), source.lastIndexOf(IMAGE))
        assertFalse(outer, outer.contains(IMAGE))
        assertTrue(block(source, overlayAt).contains(IMAGE))

        // and that one is composed once, after a sign-in only
        val shown = "if (animateIn && !overlayClosed) "
        val shownAt = outer.indexOf(shown)
        assertTrue("the welcome is composed on every start: $outer", 0 <= shownAt)
        val call = "WelcomeAnimatedMainOverlay("
        assertEquals(outer.indexOf(call), outer.lastIndexOf(call))
        assertTrue(outer, block(outer, shownAt).contains(call))
    }
}
