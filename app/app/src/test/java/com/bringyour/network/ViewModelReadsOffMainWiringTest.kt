package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Six more view models' readings as they make them now, read from the
 * sources: the view models need the process lifecycle and the sdk's device,
 * which these JVM tests do not have; the readings' behavior is
 * ConflatedSnapshotTest's, ThroughputOpenOffMainTest's (openLiveReadings),
 * ConflatedReadCacheTest's and HotspotProxyEditsTest's. NetworkPeersViewModel,
 * HotspotProxyViewModel, SessionsViewModel, ContractStatsViewModel,
 * BlockedRegionsViewModel and ExtenderStatusViewModel read sdk lists over JNI
 * on the main thread at their open and at each report (the A12 class the
 * stats view models were fixed for: Play Android vitals anr-eb145c6b; factury
 * crash/android A12). Every reading is now made off the main thread and
 * published on it; edits and their answers are unchanged. So is
 * AdvancedSettingsViewModel's: the screens drew the Advanced panel's gomobile
 * snapshot, a call over JNI for each value at every redraw; they draw its
 * reading now (AdvancedSettingsReading).
 */
class ViewModelReadsOffMainWiringTest {
    companion object {
        private const val UI = "src/main/java/com/bringyour/network/ui/"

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
            moduleFile(UI + name).readText()
                .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
                .lines()
                .joinToString(" ") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }
                .replace(Regex("""\s+"""), " ")

        /** The index that closes the bracket at `open`, brackets in strings ignored. */
        private fun close(source: String, open: Int): Int {
            val opening = source[open]
            val closing = if (opening == '{') '}' else ')'
            var depth = 0
            var inString = false
            var i = open
            while (i < source.length) {
                val c = source[i]
                when {
                    inString && c == '\\' -> i += 1
                    c == '"' -> inString = !inString
                    !inString && c == opening -> depth += 1
                    !inString && c == closing -> {
                        depth -= 1
                        if (depth == 0) {
                            return i
                        }
                    }
                }
                i += 1
            }
            throw AssertionError("unterminated $opening")
        }

        /** The body of the declaration that starts with `marker`. */
        private fun body(source: String, marker: String): String {
            val at = source.indexOf(marker)
            assertTrue("no `$marker`", 0 <= at)
            val open = source.indexOf('{', at + marker.length)
            return source.substring(open, close(source, open) + 1)
        }

        /** The arguments of the call that starts with `marker`, which ends with its `(`. */
        private fun call(source: String, marker: String): String {
            val at = source.indexOf(marker)
            assertTrue("no `$marker`", 0 <= at)
            val open = at + marker.length - 1
            return source.substring(open, close(source, open) + 1)
        }

        private fun count(text: String, source: String): Int =
            Regex(Regex.escape(text)).findAll(source).count()

        /** Every `call` in `source` is in the parts given, and at least one is. */
        private fun assertOnlyIn(call: String, source: String, vararg inside: String) {
            val within = inside.sumOf { count(call, it) }
            assertTrue("no `$call` in its reading", 0 < count(call, inside[0]))
            assertEquals("`$call` outside its reading", within, count(call, source))
        }
    }

    @Test
    fun theNetworkPeersAreReadOffTheMainThread() {
        val viewModel = normalized("stats/NetworkPeersViewModel.kt")
        val open = body(viewModel, "private fun openPeerViewController(")
        assertTrue(open, open.contains("liveSnapshot = openLiveReadings( scope = viewModelScope, readContext = Dispatchers.Default, read = { readPeers(device, vc) }, publish = { publish(it) },"))
        assertTrue(open, open.contains("subs.add(vc.addPeersListener { request() })"))
        assertTrue(open, open.contains("subs.add(device.addProvideChangeListener { request() })"))
        assertTrue(open, open.contains("subs.add(device.addProvideSecretKeysListener { request() })"))
        assertTrue(open, open.contains("start = { vc.start() },"))
        val read = body(viewModel, "private fun readPeers(")
        assertOnlyIn("vc.peers", viewModel, read)
        assertOnlyIn("vc.connectedCount", viewModel, read)
        assertOnlyIn("vc.listOff", viewModel, read)
        assertOnlyIn("device.provideSecretKeys", viewModel, read)
        assertOnlyIn("device.provideEnabled", viewModel, read)
    }

    @Test
    fun theHotspotProxyIsReadOffTheMainThread() {
        val viewModel = normalized("settings/HotspotProxyViewModel.kt")
        val open = body(viewModel, "private fun openProxy(")
        assertTrue(open, open.contains("val snapshot = ConflatedSnapshot( scope = viewModelScope, readContext = Dispatchers.Default, read = { readProxy(vc) }, publish = { publish(it) }, )"))
        assertTrue(open, open.contains("vc.addProxyDevicesListener { snapshot.request() }"))
        assertFalse(open, open.contains("update()"))
        val read = body(viewModel, "private fun readProxy(")
        assertOnlyIn("vc.status", viewModel, read)
        assertOnlyIn("hotspotProxyDevicesUi(vc)", viewModel, read)
        // an edit shown at once is never overwritten by a reading made before it
        val notify = body(viewModel, "fun setNotifyOnJoin(")
        assertTrue(notify, notify.indexOf("edits.edited()") < notify.indexOf("devices = devices.copy(notifyOnJoin = notifyOnJoin)"))
        assertTrue(notify, notify.indexOf("vc.setNotifyOnJoin(notifyOnJoin)") < notify.indexOf("liveSnapshot?.request()"))
        assertTrue(body(viewModel, "private fun publish(").startsWith("{ if (!edits.current(reading.edits)) { return }"))
    }

    @Test
    fun theSessionsAreReadOffTheMainThread() {
        val viewModel = normalized("account/SessionsViewModel.kt")
        val controller = body(viewModel, "private class SdkSessionsController(")
        // the snapshot is read in the cache's reads only; the model reads the copy
        assertOnlyIn("sessionsSnapshotFromSdk(controller.snapshot)", viewModel,
            call(controller, "private val cache = ConflatedReadCache("))
        assertTrue(controller, controller.contains("read = { sessionsSnapshotFromSdk(controller.snapshot) }, changed = onChange,"))
        assertTrue(controller, controller.contains("override fun snapshot(): SessionsSnapshot = cache.get()"))
        assertTrue(controller, controller.contains("ClientSessionListener { cache.request() }"))
        assertTrue(controller, controller.contains("init { cache.request() }"))
        assertTrue(viewModel.contains("SdkSessionsController(device.api, reads, onChange)"))
        // an action that lays the rows out before it returns reads them on its own thread
        for (action in listOf("override fun setGroupExpanded(", "override fun showMoreSessions(", "override fun revokeSession(", "override fun revokeOtherSessions(")) {
            assertTrue(action, body(controller, action).contains("cache.readNow()"))
        }
        assertTrue(body(controller, "override fun close(").contains("cache.close()"))
        assertTrue(body(viewModel, "override fun onCleared(").contains("reads.shutdown()"))
    }

    @Test
    fun theContractRowsAreReadOffTheMainThread() {
        val viewModel = normalized("stats/ContractStatsViewModel.kt")
        val open = body(viewModel, "private fun openContractDetailsViewController(")
        assertTrue(open, open.contains("liveSnapshot = openLiveReadings( scope = viewModelScope, readContext = Dispatchers.Default, read = { readRows(vc) }, publish = { publish(it) },"))
        assertTrue(open, open.contains("subs.add(vc.addContractRowsListener { request() })"))
        assertTrue(open, open.contains("start = { vc.start() },"))
        val read = body(viewModel, "private fun readRows(")
        assertOnlyIn("vc.contractRows", viewModel, read)
        assertOnlyIn("vc.pendingCount()", viewModel, read)
    }

    @Test
    fun theBlockedLocationsAreReadOffTheMainThread() {
        val viewModel = normalized("blocked_regions/BlockedRegionsViewModel.kt")
        val init = body(viewModel, "init ")
        assertTrue(init, init.contains("val snapshot = ConflatedSnapshot( scope = viewModelScope, readContext = Dispatchers.Default, read = { readSnapshot(vc) },"))
        assertTrue(init, init.contains("controllerSub = vc.addBlockedLocationsListener { snapshot.request() }"))
        val read = body(viewModel, "private fun readSnapshot(")
        assertOnlyIn("vc.snapshot", viewModel, read)
        assertOnlyIn("snapshot.candidates", viewModel, read)
        assertOnlyIn("snapshot.blockedLocations", viewModel, read)
    }

    @Test
    fun theExtenderStatusIsReadOffTheMainThread() {
        val viewModel = normalized("stats/ExtenderStatusViewModel.kt")
        val open = body(viewModel, "private fun openDeviceSubscription(")
        val reading = call(open, "val snapshot = ConflatedSnapshot(")
        assertTrue(reading, reading.contains("scope = viewModelScope, readContext = Dispatchers.Default,"))
        assertOnlyIn("device.extenderStatus", viewModel, reading)
        assertTrue(reading, reading.contains("device.alwaysUseExtenders"))
        // a report hands its status to the reading, which asks the device for
        // another one only when none was reported: the opening one
        assertTrue(open, open.contains("subs.add(device.addExtenderStatusChangeListener { status -> reportedStatus.set(status) snapshot.request() })"))
        assertTrue(reading, reading.contains("val status = reportedStatus.getAndSet(null) ?: device.extenderStatus"))
        assertTrue(reading, reading.contains("extenderPanelUi(status)"))
        assertFalse(viewModel, viewModel.contains("update(device)"))
    }

    @Test
    fun theAdvancedPanelIsReadOffTheMainThread() {
        val viewModel = normalized("connect/AdvancedSettingsViewModel.kt")
        val open = body(viewModel, "private fun openController(")
        assertTrue(open, open.contains("readings = openLiveReadings( scope = viewModelScope, readContext = Dispatchers.Default, read = { readAdvancedSettings(vc) }, publish = { reading -> if (controller === vc && reading != null) { snapshot = reading } },"))
        assertTrue(open, open.contains("subscribe = { request -> controllerSub = vc.addListener { request() } },"))
        assertTrue(open, open.contains("start = { vc.start() if (carriersWanted) { vc.setCarriersWanted(true) } },"))
        assertTrue(body(viewModel, "private fun closeController(").contains("readings?.close()"))
        // the snapshot, its lists and their items are read in the reading only
        assertFalse(viewModel, viewModel.contains("vc.snapshot"))
        val reading = normalized("connect/AdvancedSettingsReading.kt")
        val read = body(reading, "internal fun readAdvancedSettings(")
        assertOnlyIn("vc.snapshot", reading, read)
        assertOnlyIn("advancedSummaryChips(snapshot.chips)", reading, read)
        assertOnlyIn("advancedCarriers(snapshot.carriers)", reading, read)
        assertOnlyIn("advancedSpeedRows(snapshot.speedRows)", reading, read)
        // the screens draw the reading
        val screen = normalized("connect/AdvancedSettings.kt")
        for (gomobile in listOf("AdvancedSettingsSnapshot", "advancedSummaryChips(", "advancedCarriers(", "advancedSpeedRows(", ".idStr")) {
            assertFalse(gomobile, screen.contains(gomobile))
        }
    }

    @Test
    fun theOptimizeLineIsReadOffTheMainThread() {
        val viewModel = normalized("connect/OptimizeViewModel.kt")
        val open = body(viewModel, "private fun openController(")
        assertTrue(open, open.contains("readings = openLiveReadings( scope = viewModelScope, readContext = Dispatchers.Default, read = { readOptimizeLine(vc) }, publish = { reading -> if (controller === vc && reading != null) { line = reading } },"))
        assertTrue(open, open.contains("subscribe = { request -> controllerSub = vc.addListener { request() } },"))
        assertTrue(body(viewModel, "private fun closeController(").contains("readings?.close()"))
        // the snapshot is read in the reading only
        assertFalse(viewModel, viewModel.contains("vc.snapshot"))
        val reading = normalized("connect/OptimizeLineReading.kt")
        assertEquals(1, reading.split("vc.snapshot").size - 1)
        assertFalse(normalized("connect/OptimizeLine.kt").contains("OptimizeSnapshot"))
    }

    @Test
    fun theProviderLocationsAreReadOffTheMainThread() {
        val viewModel = normalized("connect/providerlocations/ProviderLocationsViewModel.kt")
        val attach = body(viewModel, "private fun attach(")
        assertTrue(attach, attach.contains("val rowsReading = if (controller == null) null else ConflatedSnapshot( scope = viewModelScope, readContext = Dispatchers.Default, read = { readRows(controller) }, publish = { rows -> publishRows(rows) }, )"))
        assertTrue(attach, attach.contains("sub = device?.addConnectedProviderLocationChangeListener { rowsReading?.request() }"))
        assertEquals("{ rowsSnapshot?.request() }", body(viewModel, "fun refresh("))
        // the providers list and their values are read in the reading only
        val read = body(viewModel, "private fun readRows(")
        assertOnlyIn("controller.providerLocations", viewModel, read)
        assertOnlyIn("locations.get(i)", viewModel, read)
        assertTrue(body(viewModel, "override fun onCleared(").contains("rowsSnapshot?.close()"))
    }

    /**
     * The readings that followed (factury crash/android A12's rest): each is
     * opened by openLiveReadings on Dispatchers.Default, and closed with its
     * controller. test-main-thread-sdk-reads_test.go finds the ones to come.
     */
    @Test
    fun theOtherControllersAreReadOffTheMainThread() {
        for ((name, read) in listOf(
            "shared/viewmodels/AccountPointsViewModel.kt" to "read = { readAccountPoints(opened.snapshot) }",
            "shared/viewmodels/ReferralCodeViewModel.kt" to "read = { readReferral(openVc.snapshot) }",
            "shared/viewmodels/PostQuantumIdentityViewModel.kt" to "read = { readIdentities(vc, identicons) }",
            "stats/TransportSettingsViewModel.kt" to "read = { read(device) }",
            "stats/ProviderStatusViewModel.kt" to "read = { ProviderStatusUi.fromSdk(vc) }",
            "account/AccountViewModel.kt" to "read = { vc.networkUser?.let { networkUserUi(it) } }",
            "account/ManageDevicesStore.kt" to "read = { manageDevicesUiFromSdk(opened.snapshot) }",
            "leaderboard/LeaderboardViewModel.kt" to "read = { readList(vc) }",
            "leaderboard/PointsLeaderboardViewModel.kt" to "read = { readState(openVc) }",
        )) {
            val viewModel = normalized(name)
            val reading = call(viewModel, "openLiveReadings(")
            assertTrue(name, reading.contains("readContext = Dispatchers.Default, $read,"))
            assertTrue(name, viewModel.contains("eadings?.close()"))
        }
    }

    /** A reading begun before an edit, or before another sort, is never drawn over it. */
    @Test
    fun anOlderReadingIsNotDrawnOverAnEdit() {
        val transport = normalized("stats/TransportSettingsViewModel.kt")
        assertTrue(body(transport, "private fun publish(reading: TransportReading)").startsWith("{ if (reading.edits != edits) { return }"))
        val apply = body(transport, "fun apply(")
        assertTrue(apply, apply.contains("edits += 1 publish(read(device)) readings?.request()"))
        val points = normalized("leaderboard/PointsLeaderboardViewModel.kt")
        assertTrue(body(points, "private fun showState(").startsWith("{ if (reading.sortAsks != sortAsks) { return }"))
        val sort = body(points, "fun selectSort(")
        assertTrue(sort, sort.contains("this.sort = sort vc?.setSort(sort) sortAsks += 1 readings?.request()"))
    }
}
