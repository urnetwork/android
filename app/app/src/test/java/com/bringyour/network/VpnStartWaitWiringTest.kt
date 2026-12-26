package com.bringyour.network

import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where MainApplication says that the user's VPN waits for them to open the
 * app, read from the sources: the application needs a device, which these JVM
 * tests do not have; the behavior is VpnStartWaitTest's. A start Android
 * refuses in the background, one it never delivers, a stopped service and a
 * start that needs the connection request all ended with no main screen to go
 * on in, and nothing said so.
 */
class VpnStartWaitWiringTest {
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
    }

    private val application by lazy { normalized(MAIN_APPLICATION) }

    /** A refused start (the catch) and one never delivered (the watchdog) both come here. */
    @Test
    fun aStartThatDidNotHappenIsChecked() {
        val didNotStart = body(application, "fun vpnServiceDidNotStart(")
        assertTrue(didNotStart, didNotStart.endsWith("checkVpnStartWait() }"))
        val launch = body(application, "private fun launchVpnService(")
        assertTrue(launch, launch.contains("scheduleVpnStartAdoptionWatchdog() } catch (e: Exception) {"))
        assertTrue(launch, launch.contains("vpnServiceDidNotStart(null)"))
        assertTrue(body(application, "private fun scheduleVpnStartAdoptionWatchdog(").contains("vpnServiceDidNotStart(null)"))
    }

    /**
     * A stopped service schedules a retry, which finds no main screen in the
     * background. Checked later: after a long run the retry does not wait, and
     * Android may be starting an Always-on service again.
     */
    @Test
    fun aRetryWithNoMainScreenIsChecked() {
        val schedule = body(application, "private fun scheduleVpnStartRetry(")
        assertTrue(
            schedule,
            schedule.contains("{ mainHandler.postDelayed({ checkVpnStartWait() }, VPN_START_WAIT_CHECK_DELAY_MILLIS) return@Runnable }"),
        )
        assertTrue(body(application, "fun vpnServiceDidStop(").contains("scheduleVpnStartRetry()"))
    }

    /** No main screen shows Android's connection request: checked once the tile had time to open the app. */
    @Test
    fun aStartThatNeedsTheConnectionRequestIsChecked() {
        val launch = body(application, "private fun launchVpnService(")
        assertTrue(
            launch,
            launch.contains("vpnRequestStartListener?.invoke() mainHandler.postDelayed({ checkVpnStartWait() }, VPN_START_WAIT_CHECK_DELAY_MILLIS)"),
        )
    }

    /** The notice goes when the service runs, a main screen starts, or the VPN is not wanted. */
    @Test
    fun theNoticeIsWithdrawnWhenTheWaitIsOver() {
        assertTrue(body(application, "fun vpnServiceDidEnterForeground(").contains("vpnStartWaitNotice.over()"))
        assertTrue(body(application, "private fun stopVpnService(").contains("vpnStartWaitNotice.over()"))
        assertTrue(
            application.contains("var vpnRequestStartListener: (() -> Unit)? = null set(value) { field = value if (value != null) { vpnStartWaitNotice.over() } }"),
        )
    }

    /** The user's disconnect ends the wait, also when provide or the kill switch still wants the VPN. */
    @Test
    fun aDisconnectWithdrawsTheNoticeWhateverElseWantsTheVpn() {
        val reconcile = body(application, "private fun reconcileVpnService(")
        val withdrawn = reconcile.indexOf("if (!connectEnabled) { vpnStartWaitNotice.over() }")
        assertTrue(reconcile, 0 <= withdrawn)
        assertTrue(reconcile, withdrawn < reconcile.indexOf("if (wanted) { startVpnService() }"))
    }

    /** A service whose promotion fails in a new process comes before the startup: checked after it. */
    @Test
    fun aCheckBeforeTheStartupRunsAfterIt() {
        val check = body(application, "private fun checkVpnStartWait(")
        assertTrue(
            check,
            check.startsWith("{ whenApplicationStateReady(null) { val current = device ?: return@whenApplicationStateReady vpnStartWaitNotice.check("),
        )
    }

    /** The facts are the application's own, each read as the check runs. */
    @Test
    fun theCheckReadsTheStartAsItIs() {
        val check = body(application, "private fun checkVpnStartWait(")
        for (fact in listOf(
            "retryRequested = vpnRequestStart,",
            "connectRequested = connectCommands.connectRequested(",
            "systemAlwaysOn = systemAlwaysOnVpn,",
            "serviceActive = serviceActive,",
            "startPending = vpnStartPending,",
            "mainScreenStarted = vpnRequestStartListener != null,",
        )) {
            assertTrue("checkVpnStartWait lacks `$fact`", check.contains(fact))
        }
    }
}
