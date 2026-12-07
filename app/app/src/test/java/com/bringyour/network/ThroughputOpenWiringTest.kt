package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The throughput screen's opening reading, as the view model asks it now,
 * read from the sources: the view model needs the process lifecycle and the
 * sdk's device, which these JVM tests do not have; the open's behavior is
 * ThroughputOpenOffMainTest's. openLiveUpdates reads nothing itself and asks
 * the opening reading through openLiveReadings (Play Android vitals: ANRs in
 * the reading under openLiveUpdates, anr-cf75e2bc, anr-a2dff037; factury
 * crash/android A12), and every chart drawn from the view model is keyed on
 * the reading its screen's first frame was drawn without (chartKey), so that
 * reading lands in place as the one made on the main thread did.
 */
class ThroughputOpenWiringTest {
    companion object {
        private const val VIEW_MODEL = "src/main/java/com/bringyour/network/ui/stats/ThroughputViewModel.kt"
        private val CHART_SCREENS = listOf(
            "src/main/java/com/bringyour/network/ui/stats/ConnectStatsTiles.kt",
            "src/main/java/com/bringyour/network/ui/stats/ConnectStatsSections.kt",
            "src/main/java/com/bringyour/network/ui/stats/ProviderStatsSection.kt",
        )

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

    /** The open reads nothing on its thread: every reading, the opening one too, is asked of openLiveReadings. */
    @Test
    fun theOpenAsksItsReadingOffTheMainThread() {
        val viewModel = normalized(VIEW_MODEL)
        val open = body(viewModel, "private fun openLiveUpdates(")
        assertTrue(open, open.contains("liveSnapshot = openLiveReadings( scope = viewModelScope, readContext = Dispatchers.Default, read = { readSnapshot(device, vc) }, publish = { publish(it) },"))
        assertTrue(open, open.contains("start = { vc.start() },"))
        assertFalse("the open still publishes a reading it made itself", open.contains("publish(readSnapshot("))
        // the reading's only call is the snapshot's read, beside its declaration
        assertEquals(2, count("readSnapshot(", viewModel))
        // each report asks for a reading, as the opening one is asked
        assertTrue(open, open.contains("subs.add(vc.addThroughputListener { request() })"))
        assertEquals(7, count("{ request() }", open))
    }

    /** The reading asked as the view model was created moves the charts' key once, as it lands. */
    @Test
    fun theCreationsReadingMovesTheChartKeyOnce() {
        val viewModel = normalized(VIEW_MODEL)
        assertTrue(viewModel.contains("var chartKey by mutableIntStateOf(0) private set"))
        assertTrue(viewModel.contains("creationReadingPending = controllerOwner.controller != null }"))
        val publish = body(viewModel, "private fun publish(")
        assertTrue(publish, publish.startsWith("{ if (creationReadingPending) { creationReadingPending = false chartKey += 1 }"))
        assertEquals(1, count("chartKey += 1", viewModel))
    }

    /** Every chart a screen draws from the view model is keyed on the charts' key. */
    @Test
    fun theScreensKeyTheirChartsOnTheChartKey() {
        for (path in CHART_SCREENS) {
            val screen = normalized(path)
            val charts = count("TransferChart(", screen) + count("TransportDistributionBar(", screen)
            val keyed = count("key(throughputViewModel.chartKey) { TransferChart(", screen) +
                count("key(throughputViewModel.chartKey) { TransportDistributionBar(", screen)
            assertTrue(path, 0 < charts)
            assertEquals(path, charts, keyed)
        }
    }
}
