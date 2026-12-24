package com.bringyour.network.ui.upgrade

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pay page's web views, by their source, keep their pages' console messages out
 * of the device's log. A web view writes each to it with the page's address, unless
 * its chrome client takes them, and the pay page's address has the payment's client
 * secret in its query.
 */
class PayPageConsoleTest {

    @Test
    fun everyWebViewTakesItsPagesConsoleMessages() {
        val views = File("src").listFiles()!!
            .filter { !it.name.startsWith("test") && !it.name.startsWith("androidTest") }
            .flatMap { folder -> folder.walk().filter { it.extension == "kt" && WEB_VIEW in it.readText() } }
        assertEquals(listOf("PayPageWebView.kt"), views.map { it.name })
        val code = views.single().readText()
        assertTrue(
            Regex("""class QuietChromeClient : WebChromeClient\(\) \{\s+override fun onConsoleMessage\(consoleMessage: ConsoleMessage\?\): Boolean = true\s""") in code
        )
        assertEquals(WEB_VIEW.findAll(code).count(), Regex("""webChromeClient = object : QuietChromeClient\(\)""").findAll(code).count())
    }

    private companion object {
        val WEB_VIEW = Regex("""(?<![\w.])WebView\(""")
    }
}
