package com.bringyour.network.ui.upgrade

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app's web views, by their source, keep their pages' console messages out
 * of the device's log. A web view writes each to it with the page's address, unless
 * its chrome client takes them, and the pay page's address has the payment's client
 * secret in its query. The page that builds and runs Go apps can say anything there.
 */
class PayPageConsoleTest {

    @Test
    fun everyWebViewTakesItsPagesConsoleMessages() {
        val views = File("src").listFiles()!!
            .filter { !it.name.startsWith("test") && !it.name.startsWith("androidTest") }
            .flatMap { folder -> folder.walk().filter { it.extension == "kt" && WEB_VIEW in it.readText() } }
        // each with the client of its own that takes them
        val quiet = mapOf("PayPageWebView.kt" to "QuietChromeClient", "GoAppWebView.kt" to "SilentChrome")
        assertEquals(quiet.keys, views.map { it.name }.toSet())
        for (view in views) {
            val code = view.readText()
            val client = quiet.getValue(view.name)
            assertTrue(
                view.name,
                Regex("""class $client : WebChromeClient\(\) \{\s+(?://[^\n]*\s+)*override fun onConsoleMessage\(\w+: ConsoleMessage\??\): Boolean = true\s""") in code,
            )
            assertEquals(view.name, WEB_VIEW.findAll(code).count(), Regex("""webChromeClient = (?:object : )?$client\(\)""").findAll(code).count())
        }
    }

    private companion object {
        val WEB_VIEW = Regex("""(?<![\w.])(?<!class )WebView\(""")
    }
}
