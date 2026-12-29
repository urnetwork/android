package com.bringyour.network

import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * That the app asks Android about its background restriction and the main
 * screen says it, read from the sources; the behavior is
 * BackgroundRestrictedNoticeTest's. The app never asked: a VPN that ended
 * whenever the app left the front had no reason the user could see.
 */
class BackgroundRestrictedWiringTest {
    companion object {
        private const val MAIN_APPLICATION = "src/main/java/com/bringyour/network/MainApplication.kt"
        private const val UI = "src/main/java/com/bringyour/network/ui"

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

        /** The brace-matched block that opens at `open`, braces in strings ignored. */
        private fun block(source: String, open: Int): String {
            assertTrue("no block", 0 <= open && source[open] == '{')
            var depth = 0
            var inString = false
            var i = open
            while (i < source.length) {
                val c = source[i]
                when {
                    inString && c == '\\' -> i += 1
                    c == '"' -> inString = !inString
                    !inString && c == '{' -> depth += 1
                    !inString && c == '}' -> {
                        depth -= 1
                        if (depth == 0) {
                            return source.substring(open, i + 1)
                        }
                    }
                }
                i += 1
            }
            throw AssertionError("unterminated block")
        }

        /** The body of the declaration that starts with `marker`. */
        private fun body(source: String, marker: String): String {
            val at = source.indexOf(marker)
            assertTrue("no `$marker`", 0 <= at)
            return block(source, source.indexOf('{', at + marker.length))
        }
    }

    /** A binder call, so off the main thread, and compared with the connection at that moment. */
    @Test
    fun theAppAsksAndroidOffTheMainThread() {
        val check = body(normalized(MAIN_APPLICATION), "fun checkBackgroundRestricted(")
        assertTrue(check, check.startsWith("{ if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return systemCallQueue.submit({"))
        assertTrue(check, check.contains("getSystemService(ActivityManager::class.java)).isBackgroundRestricted"))
        assertTrue(check, check.contains("QuickConnect.status(this) == com.bringyour.network.ui.connect.QuickConnectStatus.CONNECTED"))
        assertTrue(check, check.contains("answer.onSuccess { (restricted, connected) -> backgroundRestrictedNotice.check(restricted = restricted, connected = connected) }"))
    }

    /** Each start of the main screens asks, once nothing first-run is over them. */
    @Test
    fun theMainScreensAskAtEachStartAndShowTheNotice() {
        assertTrue(normalized("$UI/MainNavHost.kt").contains("BackgroundRestrictedPrompt( mainReady = postLoginMainNavigationReady("))
        val prompt = body(normalized("$UI/BackgroundRestrictedPrompt.kt"), "fun BackgroundRestrictedPrompt(mainReady: Boolean)")
        for (part in listOf(
            "if (mainReady && event == Lifecycle.Event.ON_START) { app.checkBackgroundRestricted() }",
            "if (!mainReady || !restricted) return",
            "app.backgroundRestrictedNoticeShown()",
            "R.string.background_restricted",
            "appDetailsSettingsIntent(context)",
        )) {
            assertTrue("BackgroundRestrictedPrompt lacks `$part`", prompt.contains(part))
        }
    }
}
