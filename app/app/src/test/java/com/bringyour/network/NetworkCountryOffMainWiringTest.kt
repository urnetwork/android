package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The network country's binder reads and sdk report, as the application makes
 * them now, read from the sources: the application needs a system server,
 * which these JVM tests do not have; the follower's behavior is
 * NetworkCountryOffMainTest's. The default network callback is delivered on
 * the network country's own thread and reports through the follower, the
 * reporter's only other caller is the startup, and the whitelist probe's reads
 * go through the follower too (Play Android vitals: anr-836ce065, the main
 * thread in getNetworkCountryIso under the callback's onCapabilitiesChanged;
 * anr-db6f8e58, in Sdk.setNetworkCountryCode; factury crash/android A18).
 */
class NetworkCountryOffMainWiringTest {
    companion object {
        private const val MAIN_APPLICATION = "src/main/java/com/bringyour/network/MainApplication.kt"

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

        private fun count(text: String, source: String): Int =
            Regex(Regex.escape(text)).findAll(source).count()
    }

    /**
     * The callback is registered with the network country's handler, on a
     * thread of its own, and its deliveries and the current network's report
     * go through the follower.
     */
    @Test
    fun theNetworkCountryCallbackIsDeliveredAndReportedOffTheMainThread() {
        val application = normalized(MAIN_APPLICATION)
        val add = body(application, "private fun addNetworkCountryCallback(")
        assertFalse("the callback is still delivered on the main looper", add.contains("Handler(mainLooper)"))
        assertFalse("the callback still reads and reports on its caller's thread", add.contains("networkCountryReporter."))
        assertTrue(add, add.contains("networkCountry.follow { runCatching { connectivityManager.registerDefaultNetworkCallback(callback, networkCountryHandler) }"))
        assertEquals(2, count("networkCountry.defaultNetworkChanged(", add))
        assertTrue(application.contains("private val networkCountryHandler by lazy { Handler(HandlerThread(NETWORK_COUNTRY_THREAD_NAME).apply { start() }.looper) }"))
        assertTrue(application.contains("countryThread = { work -> networkCountryHandler.post(work) },"))
        assertTrue(application.contains("@Volatile private var networkCountryCallback: ConnectivityManager.NetworkCallback? = null"))
    }

    /**
     * The reporter is called directly only by the startup, on the startup
     * thread before the spaces are built, and the country is read only by the
     * reporter's and the follower's reads.
     */
    @Test
    fun theStartupIsTheReportersOnlyOtherCaller() {
        val application = normalized(MAIN_APPLICATION)
        assertEquals(1, count("networkCountryReporter.defaultNetworkChanged(", application))
        val startup = body(application, "private fun prepareSdkStartup(")
        assertTrue(startup.contains("networkCountryReporter.defaultNetworkChanged(isActiveNetworkCellular())"))
        assertTrue(application.contains("reporter = networkCountryReporter,"))
        assertEquals(1, count(".networkCountryIso", application))
        assertTrue(application.contains("private fun readNetworkCountryIso(): String? = runCatching { getSystemService(TelephonyManager::class.java)?.networkCountryIso }.getOrNull()"))
        // the startup's call, the follower's read and the declaration
        assertEquals(3, count("isActiveNetworkCellular()", application))
    }

    /** A failed connect's whitelist probe reads the data path and the country through the follower. */
    @Test
    fun theWhitelistProbesReadsGoThroughTheFollower() {
        val application = normalized(MAIN_APPLICATION)
        val probe = body(application, "fun maybeRunWhitelistProbe(")
        assertTrue(probe, probe.contains("networkCountry.connectFailed { cellular, countryIso -> runCatching { whitelistProbe.maybeRun(cellular, countryIso, connectFailed = true) }"))
        assertFalse("the probe still reads the data path on its caller's thread", probe.contains("isActiveNetworkCellular()"))
        assertFalse("the probe still reads the country on its caller's thread", probe.contains("networkCountryIso"))
    }
}
