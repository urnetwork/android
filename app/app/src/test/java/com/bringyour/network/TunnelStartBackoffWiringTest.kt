package com.bringyour.network

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app's restart pace as the service and the application wire it, read
 * from the sources: they need a device and a system server, which these JVM
 * tests do not have; the pace itself is the sdk's TunnelStartBackoff, tested
 * there (tunnel_start_backoff_test.go).
 *
 * Both restart loops reset their failure counts on every start Android
 * accepted, not when the tunnel had stayed up: MainService's tunnel retry when
 * an establish came up, MainApplication's service start retry when the
 * service was adopted. A tunnel that stopped as it started was retried at the
 * first step, 250 ms and 1 s, forever. Now both wait the one backoff, which
 * the app tells each start, connect and stop; only the user's intent and
 * Reconnect start it over.
 */
class TunnelStartBackoffWiringTest {
    companion object {
        private const val MAIN_SERVICE = "src/main/java/com/bringyour/network/MainService.kt"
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

        /** `first` occurs in `source`, and before `then`. */
        private fun assertBefore(source: String, first: String, then: String) {
            val at = source.indexOf(first)
            assertTrue("no `$first`", 0 <= at)
            assertTrue("`$first` not before `$then`", at < source.indexOf(then, at))
        }
    }

    /** The tunnel's retry waits the backoff, and each stop or failure is noted before it. */
    @Test
    fun theTunnelRetryWaitsTheBackoffAfterEachStop() {
        val service = normalized(MAIN_SERVICE)
        assertFalse("the reset-on-start count is back", service.contains("tunnelRetryFailureCount"))
        val schedule = body(service, "private fun scheduleTunnelRetry(")
        assertTrue(schedule.contains("TunnelRetryKind.CONFIGURATION -> (application as MainApplication).tunnelStartDelayMillis()"))
        // the retry is a start the app makes on its own
        assertBefore(schedule, "TunnelRetryKind.CONFIGURATION -> { app.noteTunnelStart()", "updatePfd(configuration)")

        val apply = body(service, "private fun applyEstablishedTunnel(")
        assertTrue(apply.contains("device.tunnelStarted = false app.noteTunnelStopped() scheduleTunnelRetry( TunnelRetryKind.CONFIGURATION, desiredTunnelConfiguration(), \"packet-flow-ended\","))
        for (reason in listOf("builder-establish-exception", "packet-flow-create-exception", "builder-establish-null")) {
            assertTrue(
                "no stop noted for $reason",
                apply.contains("app.noteTunnelStopped() scheduleTunnelRetry( TunnelRetryKind.CONFIGURATION, configuration, \"$reason\","),
            )
        }
        // connected once its packet flow runs, or its interface holds the
        // user's connect (started once a flow runs on it)
        assertTrue(apply.contains("device.tunnelStarted = !configuration.held app.noteTunnelConnected()"))
    }

    /** The service start retry waits the backoff, and nothing resets it on a start Android accepted. */
    @Test
    fun theServiceStartRetryWaitsTheBackoffAfterEachStop() {
        val application = normalized(MAIN_APPLICATION)
        assertFalse("the reset-on-start count is back", application.contains("vpnStartFailureCount"))
        val schedule = body(application, "private fun scheduleVpnStartRetry(")
        assertTrue(schedule.contains("val delayMillis = tunnelStartDelayMillis()"))

        // a start the app makes on its own waits, before it asks Android anything
        val start = body(application, "fun startVpnService(")
        assertBefore(
            start,
            "if (0 < tunnelStartDelayMillis()) { vpnRequestStart = true scheduleVpnStartRetry() return }",
            "vpnStartPrepare.ask {",
        )
        assertBefore(body(application, "private fun launchVpnService("), "noteTunnelStart()", "ContextCompat.startForegroundService(this, vpnIntent)")

        // an adopted service starts nothing over; its stop is noted before the retry
        val didStart = body(application, "fun vpnServiceDidStart(")
        assertFalse(didStart, didStart.contains("reset", ignoreCase = true))
        assertFalse(didStart, didStart.contains("noteTunnel"))
        assertBefore(body(application, "fun vpnServiceDidStop("), "noteTunnelStopped()", "scheduleVpnStartRetry()")
        assertBefore(body(application, "fun vpnServiceDidNotStart("), "noteTunnelStopped()", "scheduleVpnStartRetry()")
    }

    /** Only the user's intent and Reconnect start the backoff over. */
    @Test
    fun theUsersIntentAndReconnectStartTheBackoffOver() {
        val application = normalized(MAIN_APPLICATION)
        assertBefore(body(application, "fun reconnectVpnService("), "resetTunnelStartBackoff()", "vpnStartPrepare.ask {")
        val reconcile = body(application, "private fun reconcileVpnService(")
        // the user's connect, from the tap: a start waiting on the gate and a connect queued
        assertBefore(reconcile, "noteTunnelStartWanted(wanted, connectRequested = connectEnabled || connectCapture)", "startVpnService()")
        assertTrue(body(application, "private fun stopVpnService(").startsWith("{ noteTunnelStartWanted(wanted = false, connectRequested = false)"))
        // a rebuild of a tunnel that is down is a start, after the caller's reset
        val rebuild = body(normalized(MAIN_SERVICE), "fun rebuildTunnelNow(")
        assertBefore(rebuild, "if (packetFlow?.isActive() != true) app.noteTunnelStart()", "reconcilePfd()")
    }
}
