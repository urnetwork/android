package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app rules' installed apps as the service reads them, from the sources:
 * the service needs a device and a system server, which these JVM tests do not
 * have; the read's behavior is TunnelAppsTest's. Every tunnel check runs on the
 * main thread, and each asked the package manager about every app of the rules,
 * one after another (Play Android vitals, 2026.12.13: an ANR in
 * getApplicationInfo under MainService.reconcilePfd; factury crash/android A26).
 */
class SplitAppsOffMainWiringTest {
    companion object {
        private const val SOURCES = "src/main/java/com/bringyour/network/"

        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start higher up
        private fun source(name: String): String {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + SOURCES + name) }
                .firstOrNull { it.isFile }
            assertNotNull("$name not found", file)
            // without comments, each whitespace run one space
            return file!!.readText()
                .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
                .lines()
                .joinToString(" ") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }
                .replace(Regex("""\s+"""), " ")
        }

        /** Each function's source, from its name to the next function's. */
        private fun functions(source: String): Map<String, String> {
            val starts = Regex("""\bfun (\w+)\(""").findAll(source).toList()
            return starts.withIndex().groupBy({ (_, start) -> start.groupValues[1] }) { (i, start) ->
                source.substring(start.range.last, starts.getOrNull(i + 1)?.range?.first ?: source.length)
            }.mapValues { (_, texts) -> texts.joinToString(" ") }
        }

        private fun assertInOrder(source: String, vararg parts: String) {
            var from = 0
            for (part in parts) {
                val at = source.indexOf(part, from)
                assertTrue("no `$part` after ${source.substring(0, from).takeLast(60)}", 0 <= at)
                from = at + part.length
            }
        }
    }

    /** What a tunnel check calls in the service, to any depth, asks the package manager nothing. */
    @Test
    fun noTunnelCheckReachesThePackageManager() {
        val functions = functions(source("MainService.kt"))
        val reached = linkedMapOf<String, String>()
        val pending = ArrayDeque(listOf("reconcilePfd", "desiredTunnelConfiguration", "applyPinnedAppLookup").map { it to it })
        while (pending.isNotEmpty()) {
            val (name, path) = pending.removeFirst()
            if (name in reached) continue
            reached[name] = path
            val body = functions[name] ?: throw AssertionError("no function $name; update this test")
            functions.keys.filter { it !in reached && Regex("""\b$it\(""").containsMatchIn(body) }
                .forEach { pending.addLast(it to "$path > $it") }
        }
        // the walk follows the service's calls
        assertTrue(reached.keys.toString(), reached.keys.containsAll(listOf("updatePfd", "applyEstablishedTunnel", "establishAlwaysOnGuard")))
        val asking = reached.filterKeys { functions.getValue(it).contains("packageManager") }.values
        assertTrue("asks the package manager on the main thread: $asking", asking.isEmpty())
        // nor does the lookup it makes for the pinned apps
        assertFalse(source("PinnedAppFlowLookup.kt").contains("packageManager"))
    }

    /** The one read is the reader's, which runs it on the VPN start queue. */
    @Test
    fun theInstalledAppsAreReadOnTheStartQueue() {
        val service = source("MainService.kt")
        assertTrue(service.contains("TunnelAppsReader( queue = (application as MainApplication).vpnStartQueue, read = ::readTunnelApps, onRead = ::applyTunnelApps, later = { retry -> Handler(mainLooper).postDelayed(retry, TUNNEL_APPS_RETRY_MILLIS) }, )"))
        assertEquals(2, Regex("readTunnelApps").findAll(service).count())
        assertEquals(1, Regex("""\bpackageManager\b""").findAll(service).count())
        assertTrue(functions(service).getValue("readTunnelApps").contains("installed = installedAppUids(packageManager, sets.appCount)"))
    }

    /** Until the apps are read no tunnel is established; the guard is still decided. */
    @Test
    fun noTunnelIsEstablishedBeforeTheAppsAreRead() {
        val functions = functions(source("MainService.kt"))
        assertInOrder(
            functions.getValue("reconcilePfd"),
            "if (alwaysOnGuardRequired(app, desired)) {",
            "if (desired == null) {",
            "tunnelApps.retry() if (tunnelApps.apps == null) { return }",
            "vpnTunnelStep(",
            "updatePfd(desired)",
        )
        // the other way to an establish, a scheduled retry
        assertInOrder(
            functions.getValue("scheduleTunnelRetry"),
            "if (boundDevice !== retryDevice || configuration == null || tunnelApps.apps == null || bridgeRoutes == null) { cancelTunnelRetry() reconcilePfd() return@Runnable }",
            "updatePfd(configuration)",
        )
        assertInOrder(functions.getValue("applyTunnelApps"), "applyPinnedAppLookup()", "reconcilePfd()")
    }

    /** A new plan, a named package's change and a rule's change each lead to a new answer; a detach drops it. */
    @Test
    fun everyChangeOfTheAppsIsFollowed() {
        val service = source("MainService.kt")
        // registered before the first read, so no change falls between them
        assertInOrder(
            service,
            "registerPackageChangeReceiver()",
            "tunnelApps.apply(enforcement.plan?.let(::splitTunnelAppSetsOf))",
            "tunnelApps.apply(sets) applyTunnelApps()",
            "addBlockActionOverridesChangeListener { Handler(mainLooper).post { if (boundDevice === currentDevice) tunnelApps.rulesChanged() } }",
        )
        assertTrue(functions(service).getValue("onReceive").contains("if (changedPackage != null && !tunnelApps.namesPackage(changedPackage)) { return } tunnelApps.refresh()"))
        // the user's Reconnect reads again, should a broadcast have been missed
        assertInOrder(functions(service).getValue("rebuildTunnelNow"), "attachToCurrentDevice()", "tunnelApps.refresh()", "reconcilePfd()")
        // and a reinstalled app's new uid is another configuration
        assertTrue(functions(service).getValue("desiredTunnelConfiguration").contains("appUids = apps.appUids,"))
        assertTrue(functions(service).getValue("detachDeviceBindings").contains("blockActionOverridesSub?.close() blockActionOverridesSub = null tunnelApps.clear()"))
    }
}
