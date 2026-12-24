package com.bringyour.network.ui.stats

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stats view models' readings as they make them now, read from the
 * sources: the view models need the process lifecycle and the sdk's device,
 * which these JVM tests do not have; the readings' behavior is
 * ThroughputOpenOffMainTest's (openLiveReadings), ConflatedSnapshotTest's,
 * BlockActionsReaderTest's and DnsDeviceReportsTest's. BlockActionsViewModel,
 * DnsLookupsViewModel and DnsSettingsViewModel read sdk lists over JNI (the
 * local traffic window and the split rules, up to about 200 dns lookups, the
 * dns picks and their presets) at their creation or open and at each report,
 * on the main thread (Play Android vitals: anr-eb145c6b, the main thread in
 * BlockActionViewController.getBlockStats under BlockActionsViewModel's
 * openLiveUpdates; factury crash/android A12). Every reading is now made off
 * the main thread and published on it, as the throughput screen's are.
 */
class StatsReadsOffMainWiringTest {
    companion object {
        private const val STATS = "src/main/java/com/bringyour/network/ui/stats/"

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
        private fun normalized(name: String): String =
            moduleFile(STATS + name).readText()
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

        /** Every occurrence of `call` in `source` is in `inside`, a part of it. */
        private fun assertOnlyIn(call: String, source: String, inside: String) {
            assertTrue("no `$call` in its reading", 0 < count(call, inside))
            assertEquals("`$call` outside its reading", count(call, inside), count(call, source))
        }
    }

    /** The traffic window and its counts are read off the main thread, at the open and at each report. */
    @Test
    fun theBlockActionsAreReadOffTheMainThread() {
        val viewModel = normalized("BlockActionsViewModel.kt")
        val open = body(viewModel, "private fun openLiveUpdates(")
        assertTrue(open, open.contains("liveSnapshot = openLiveReadings( scope = viewModelScope, readContext = Dispatchers.Default, read = { readLive(vc, reader) }, publish = { publishLive(it) },"))
        assertTrue(open, open.contains("start = { vc.start() },"))
        // a burst asks for the rows, the counts and the slow tick for a reading
        assertTrue(open, open.contains("reader.askRows() request()"))
        assertTrue(open, open.contains("subs.add(vc.addBlockActionStatsListener { request() })"))
        assertTrue(open, open.contains("reader.askExits() liveSnapshot?.request()"))
        assertFalse("the open reads on the main thread", open.contains("refreshRows()") || open.contains("refreshExits()"))
        // the window and its counts are read only by the reading
        val readLive = body(viewModel, "private fun readLive(")
        assertOnlyIn("vc.blockStats", viewModel, readLive)
        assertTrue(readLive, readLive.contains("reader.read()"))
        assertOnlyIn("vc.blockActions", viewModel, body(viewModel, "private fun readBlockActions("))
        // its declaration and its one call, the reading's
        assertEquals(2, count("readLive(", viewModel))
    }

    /**
     * The split rules and app rules are read off the main thread: the sdk's
     * controllers' snapshots, at their open and at each report.
     */
    @Test
    fun theSplitRulesAreReadOffTheMainThread() {
        val viewModel = normalized("BlockActionsViewModel.kt")
        assertTrue(viewModel.contains("private val splitRulesSnapshot = ConflatedSnapshot( scope = viewModelScope, readContext = Dispatchers.Default, read = { readSplitRules() }, publish = { splitRules = it }, )"))
        assertTrue(viewModel.contains("private val appSplitSnapshot = ConflatedSnapshot( scope = viewModelScope, readContext = Dispatchers.Default, read = { readAppSplit() }, publish = { appSplit = it }, )"))
        assertOnlyIn("splitRulesVc?.snapshot", viewModel, body(viewModel, "private fun readSplitRules("))
        assertOnlyIn("appSplitVc?.snapshot", viewModel, body(viewModel, "private fun readAppSplit("))
        val open = body(viewModel, "private fun openSplitRules(")
        assertTrue(open, open.contains("splitRulesSnapshot.request()"))
        assertTrue(open, open.contains("appSplitSnapshot.request()"))
        // each report asks for a reading, and nothing else reads them
        assertTrue(open, open.contains("override fun splitRulesChanged(snapshot: SplitRulesSnapshot?) { splitRulesSnapshot.request() }"))
        assertTrue(open, open.contains("override fun appSplitChanged(snapshot: AppSplitSnapshot?) { appSplitSnapshot.request() }"))
    }

    /** The dns lookups are read off the main thread, at the open, a burst and a scroll to or from the top. */
    @Test
    fun theDnsLookupsAreReadOffTheMainThread() {
        val viewModel = normalized("DnsLookupsViewModel.kt")
        val open = body(viewModel, "private fun openLiveUpdates(")
        assertTrue(open, open.contains("liveSnapshot = openLiveReadings( scope = viewModelScope, readContext = Dispatchers.Default, read = { reader.read() }, publish = { publish(it) },"))
        assertTrue(open, open.contains("start = { vc.setAtTop(atTop) vc.start() },"))
        assertTrue(open, open.contains("delay(DNS_LOOKUPS_COALESCE_MILLIS) request()"))
        assertTrue(body(viewModel, "fun setAtTop(").contains("liveSnapshot?.request()"))
        // the list is read only by the reader
        val reader = body(viewModel, "private class DnsLookupsReader(")
        assertOnlyIn("vc.dnsLookups", viewModel, reader)
        assertOnlyIn("vc.pendingCount()", viewModel, reader)
        assertOnlyIn("Sdk.describeDnsLookup(", viewModel, reader)
    }

    /** The dns settings, picks and status are read off the main thread: at the creation, a device change, a report, an edit and the count's poll. */
    @Test
    fun theDnsSettingsAreReadOffTheMainThread() {
        val viewModel = normalized("DnsSettingsViewModel.kt")
        assertTrue(viewModel.contains("private val settingsSnapshot = ConflatedSnapshot( scope = viewModelScope, readContext = Dispatchers.Default, read = { readSettings() }, publish = { publish(it) }, )"))
        assertTrue(viewModel.contains("private val statusSnapshot = ConflatedSnapshot( scope = viewModelScope, readContext = Dispatchers.Default, read = { readStatus() }, publish = { status = it }, )"))
        val readSettings = body(viewModel, "private fun readSettings(")
        assertOnlyIn("Sdk.getDnsPicks(", viewModel, readSettings)
        assertOnlyIn("Sdk.describeDnsResolverSettings(", viewModel, readSettings)
        assertOnlyIn("Sdk.getRegionalDnsServers(", viewModel, body(viewModel, "private fun readRegionalServers("))
        assertOnlyIn(".connectLocation", viewModel, readSettings)
        // the status alone, for the poll
        assertTrue(body(viewModel, "fun refreshBlockedCount(").contains("statusSnapshot.request()"))
        assertTrue(body(viewModel, "private fun readStatus(").contains("statusUi(currentSdkSettings(), device?.dnsResolverStatus, selectionPresetId)"))
        // each of them asks for a reading, never reads
        assertTrue(body(viewModel, "init ").contains("settingsSnapshot.request()"))
        assertTrue(body(viewModel, "private fun update(").contains("settingsSnapshot.request()"))
        assertTrue(body(viewModel, "private fun applySettings(").contains("settingsSnapshot.request()"))
        assertEquals(2, count("readSettings()", viewModel))
        assertEquals(2, count("readStatus()", viewModel))
        // the country is the reading's, not a getter that asks the device
        assertTrue(viewModel.contains("var connectedCountryCode by mutableStateOf<String?>(null) private set"))
        assertTrue(viewModel.contains("var connectedCountryName by mutableStateOf<String?>(null) private set"))
    }
}
