package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The VPN start path's binder calls as the app makes them, read from the
 * sources: the service and the application need a device and a system
 * server, which these JVM tests do not have; the behavior is
 * VpnStartQueueTest's.
 *
 * MainService's public entry points (onStartCommand, requestTunnelReconcile,
 * rebuildTunnelNow, onDeviceAvailable, retainAlwaysOnWithoutDevice, stop)
 * reach the tunnel's Builder.establish() only through reconcilePfd, updatePfd
 * and establishAlwaysOnGuard: updatePfd hands it to the VPN start queue and
 * applies its answer on the main thread, the stop closes what an establish in
 * flight returns, and the guard supersedes a tunnel in flight and still
 * establishes on the main thread. MainApplication's start and reconnect, and
 * every flavor's MainActivity, ask VpnService.prepare on the queue (Play
 * Android vitals, 60 days to 12-05: ANRs with the main thread in
 * establishVpn under MainService.updatePfd and in prepareVpn under
 * MainApplication.startVpnService; factury crash/android A7).
 */
class VpnStartOffMainWiringTest {
    companion object {
        private const val MAIN_SERVICE = "src/main/java/com/bringyour/network/MainService.kt"
        private const val MAIN_APPLICATION = "src/main/java/com/bringyour/network/MainApplication.kt"

        // the main screen of every flavor (play, github, solana_dapp, ethos_dapp)
        private val MAIN_ACTIVITIES = listOf("google", "ungoogle", "solana_dapp", "ethos_dapp")
            .map { "src/$it/java/com/bringyour/network/MainActivity.kt" }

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

        private fun count(source: String, text: String): Int =
            Regex(Regex.escape(text)).findAll(source).count()
    }

    /**
     * updatePfd hands the builder's configuration and its establish() to the
     * start queue, so the main thread neither reads the sdk's routes nor
     * waits on the package manager; the answer is applied by
     * applyEstablishedTunnel. No other tunnel establish is left in the service.
     */
    @Test
    fun theTunnelsEstablishRunsOnTheStartQueue() {
        val service = normalized(MAIN_SERVICE)
        val updatePfd = body(service, "private fun updatePfd(")
        val queued = block(updatePfd, updatePfd.indexOf('{', updatePfd.indexOf("tunnelEstablish.establish( key = configuration, establish = {")))
        assertTrue(queued, queued.startsWith("{ configureVpnTunnel( builder = VpnServiceTunnelBuilder(builder), configuration = configuration,"))
        assertTrue(queued, queued.endsWith("builder.establish() }"))
        assertTrue(updatePfd.contains("$queued, ) { answer -> applyEstablishedTunnel(device, configuration, ipv6Report, answer) }"))
        // nothing of the configuration is left on the main thread
        for (call in listOf("configureVpnTunnel(", "sdkStringListToList(", "Sdk.")) {
            assertEquals(call, count(queued, call), count(updatePfd, call))
        }
        assertEquals(1, count(updatePfd, "builder.establish()"))
        // the service's establishes: the tunnel's on the queue, the guard's under the queue's lock
        assertEquals(2, count(service, "builder.establish()"))
        assertTrue(service.contains("vpnStartQueue.establishOnCaller { builder.establish() }"))
    }

    /**
     * The answer is applied as updatePfd applied it before, on the main
     * thread: a packet flow on the new descriptor, then the replaced flow,
     * guard and held descriptors closed; a device that changed meanwhile
     * holds the new interface for its replacement.
     */
    @Test
    fun theAnswerIsAppliedAsBefore() {
        val apply = body(normalized(MAIN_SERVICE), "private fun applyEstablishedTunnel(")
        val swap = apply.indexOf("packetFlow = replacementPacketFlow")
        assertTrue(apply.indexOf("createPacketFlow(device, descriptor,") in 0 until swap)
        assertTrue(swap < apply.indexOf("replacedGuard?.close()"))
        assertTrue(apply.indexOf("replacedPacketFlow?.close()") < apply.indexOf("tunnelEstablish.closeSuperseded()"))
        assertTrue(apply.contains("if (app.device !== device) { answer.getOrNull()?.let { tunnelEstablish.hold(it) } reconcilePfd() return }"))
        for (reason in listOf("builder-establish-exception", "builder-establish-null", "packet-flow-create-exception")) {
            assertTrue("no retry for $reason", apply.contains("\"$reason\""))
        }
    }

    /** The stop closes what an establish in flight returns, before it detaches the device. */
    @Test
    fun theStopClosesAnEstablishInFlight() {
        val stop = body(normalized(MAIN_SERVICE), "fun stop(")
        val establish = stop.indexOf("tunnelEstablish.stop()")
        assertTrue(stop, 0 <= establish)
        assertTrue(establish < stop.indexOf("detachDeviceBindings(closePacketFlow = true)"))
        // a restricted process has no MainApplication: the stop casts nothing
        assertFalse(stop.contains("application as MainApplication"))
    }

    /**
     * The guard supersedes a tunnel establish in flight, establishes on the
     * main thread under the queue's lock, and closes what the superseded one
     * returned once it is up; with nothing pending it keeps its short path.
     */
    @Test
    fun theGuardSupersedesATunnelInFlightAndEstablishesOnTheMainThread() {
        val guard = body(normalized(MAIN_SERVICE), "private fun establishAlwaysOnGuard(")
        assertTrue(guard.startsWith("{ val tunnelPending = tunnelEstablish.supersede() if (alwaysOnGuardPfd != null && !tunnelPending) {"))
        assertTrue(guard.contains("(application as MainApplication).vpnStartQueue.establishOnCaller { builder.establish() }"))
        assertTrue(guard.indexOf("previous?.close()") < guard.indexOf("tunnelEstablish.closeSuperseded()"))
        val reconcile = body(normalized(MAIN_SERVICE), "private fun reconcilePfd(")
        assertTrue(reconcile.contains("(alwaysOnGuardPfd == null || tunnelEstablish.establishing != null) &&"))
        assertTrue(reconcile.contains("if (tunnelRetryRunnable == null && tunnelEstablish.establishing != desired) { updatePfd(desired) }"))
    }

    /**
     * The application's start and reconnect ask VpnService.prepare on the
     * queue and decide on the main thread with the answer; a stop drops an
     * answer still to come.
     */
    @Test
    fun theApplicationAsksPrepareOnTheStartQueue() {
        val application = normalized(MAIN_APPLICATION)
        assertEquals(1, count(application, "VpnService.prepare("))
        assertTrue(application.contains("private val vpnStartPrepare = VpnPrepareCheck(vpnStartQueue) { VpnService.prepare(this) }"))
        val start = body(application, "fun startVpnService(")
        assertTrue(start.contains("vpnStartPrepare.ask { answer ->"))
        assertTrue(start.contains("launchVpnService(vpnPermissionRequired = consentIntent != null)"))
        val reconnect = body(application, "fun reconnectVpnService(")
        assertTrue(reconnect.contains("vpnStartPrepare.ask { answer ->"))
        assertTrue(reconnect.contains("reconnectVpnServiceWith(vpnPermissionRequired = consentIntent != null)"))
        val stop = body(application, "private fun stopVpnService(")
        assertTrue(stop.contains("vpnStartPrepare.cancel()"))
    }

    /** Every flavor's main screen asks for the consent intent on the queue, and acts on it while started. */
    @Test
    fun everyMainScreenAsksPrepareOnTheStartQueue() {
        for (path in MAIN_ACTIVITIES) {
            val activity = normalized(path)
            assertEquals(path, 1, count(activity, "VpnService.prepare("))
            val prepare = body(activity, "private fun prepareVpnService(")
            assertTrue(path, prepare.contains("askVpnConsent( queue = app.vpnStartQueue, prepare = { VpnService.prepare(this) },"))
            assertTrue(path, prepare.contains("started = { lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) },"))
        }
    }
}
