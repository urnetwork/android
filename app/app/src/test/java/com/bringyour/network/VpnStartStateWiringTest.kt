package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The consent's answer and the system's Always-on as the app acts on them,
 * read from the sources: the activities and the application need a device
 * and a system server, which these JVM tests do not have; the behavior is
 * VpnStartStateTest's. Every flavor's MainActivity hands a declined
 * connection request to MainApplication.vpnPermissionDeclined, which clears
 * the connect as a Disconnect and records the decline; the start shows the
 * request only when VpnConsentRequests allows it. Always-on's reconnect and
 * the refusal of a Disconnect wait for Android's answer on the VPN start
 * queue (confirmSystemAlwaysOnVpn), also asked when the app comes back to the
 * foreground, and nothing but the service's start and stop sets the flag
 * (device checks vpn-consent and always-on).
 */
class VpnStartStateWiringTest {
    companion object {
        private const val MAIN_APPLICATION = "src/main/java/com/bringyour/network/MainApplication.kt"
        private const val MAIN_SERVICE = "src/main/java/com/bringyour/network/MainService.kt"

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
    }

    /** Every flavor's main screen hands a declined request to the application. */
    @Test
    fun everyMainScreenHandsADeclineToTheApplication() {
        for (path in MAIN_ACTIVITIES) {
            val activity = normalized(path)
            val launcher = body(activity, "vpnLauncher = registerForActivityResult(")
            assertTrue(path, launcher.contains("if (result.resultCode == RESULT_OK) { app.whenApplicationStateReady(this) { app.startVpnService() } } else { app.whenApplicationStateReady(this) { app.vpnPermissionDeclined(byAndroid = unseen) } }"))
        }
    }

    /**
     * Every flavor's main screen shows Android's request through the
     * application's one VpnConsentLaunch, while the app still wants it, and
     * lets the next start show it once it is answered or can no longer be.
     */
    @Test
    fun everyMainScreenShowsOneRequestAtATime() {
        val application = normalized(MAIN_APPLICATION)
        assertTrue(application.contains("internal val vpnConsentLaunch = VpnConsentLaunch()"))
        for (path in MAIN_ACTIVITIES) {
            val activity = normalized(path)
            val prepare = body(activity, "private fun prepareVpnService(")
            for (part in listOf(
                "wanted = { app.vpnRequestStart },",
                "consentLaunch = app.vpnConsentLaunch,",
                "launch = { intent -> checkNotNull(vpnLauncher) { \"no VPN consent launcher\" }.launch(intent) },",
                "start = { app.startVpnService() },",
            )) {
                assertTrue("$path lacks `$part`", prepare.contains(part))
            }
            assertFalse(path, activity.contains("vpnLauncher?.launch("))
            val launcher = body(activity, "vpnLauncher = registerForActivityResult(")
            assertTrue(path, launcher.startsWith("{ result -> val unseen = app.vpnConsentLaunch.answered() if (result.resultCode == RESULT_OK) {"))
            val destroy = body(activity, "override fun onDestroy(")
            assertTrue(path, destroy.contains("if (isFinishing) { (application as MainApplication).vpnConsentLaunch.answered() }"))
        }
    }

    /** A decline clears the connect as a Disconnect and is recorded; the start asks only when allowed. */
    @Test
    fun aDeclineClearsTheConnectAndTheStartAsksOnlyWhenAllowed() {
        val application = normalized(MAIN_APPLICATION)
        val declined = body(application, "fun vpnPermissionDeclined(")
        for (step in listOf(
            "vpnConsentRequests.declined(byAndroid)",
            "vpnRequestStart = false",
            "connectCommands.runOnDevice(connectDevice, connect = false)",
            "updateVpnService()",
        )) {
            assertTrue("vpnPermissionDeclined lacks `$step`", declined.contains(step))
        }
        val launch = body(application, "private fun launchVpnService(")
        val ask = launch.indexOf("if (!vpnConsentRequests.ask(connectRequested)) {")
        assertTrue(ask in 0 until launch.indexOf("vpnRequestStart = true"))
    }

    /** The main screens tell the user when Android declined the request itself. */
    @Test
    fun theMainScreensSayThatAndroidDeclinedTheRequest() {
        val application = normalized(MAIN_APPLICATION)
        assertTrue(application.contains("val vpnBlockedByAndroid: kotlinx.coroutines.flow.StateFlow<Boolean> = vpnConsentRequests.blockedByAndroid"))
        val main = "src/main/java/com/bringyour/network/ui"
        assertTrue(normalized("$main/MainNavHost.kt").contains(" VpnBlockedByAndroidPrompt() "))
        val prompt = body(normalized("$main/VpnBlockedByAndroidPrompt.kt"), "fun VpnBlockedByAndroidPrompt(")
        assertTrue(prompt.contains("val blocked by app.vpnBlockedByAndroid.collectAsState() if (!blocked) return"))
        assertTrue(prompt.contains("R.string.vpn_blocked_by_android"))
    }

    /** Always-on's reconnect and the refusal of a Disconnect wait for Android's answer on the queue. */
    @Test
    fun alwaysOnIsAskedOfAndroidBeforeTheAppActsOnIt() {
        val application = normalized(MAIN_APPLICATION)
        val ensure = body(application, "private fun ensureAlwaysOnConnected(")
        val confirm = ensure.indexOf("confirmSystemAlwaysOnVpn { alwaysOn -> if (!alwaysOn || device !== current || current.connectEnabled) {")
        assertTrue(ensure, 0 <= confirm)
        assertTrue(confirm < ensure.indexOf("connectCommands.runOnDevice("))
        val disconnect = body(application, "fun disconnectVpnConnection(")
        assertTrue(disconnect.contains("if (systemAlwaysOnVpn) { confirmSystemAlwaysOnVpn { alwaysOn -> if (alwaysOn) {"))
        assertTrue(disconnect.contains("} else { disconnectVpnConnection(source) }"))
        val confirmBody = body(application, "private fun confirmSystemAlwaysOnVpn(then: (Boolean) -> Unit = {})")
        assertTrue(confirmBody.contains("systemAlwaysOnState.confirm(askAndroid = { running?.systemAlwaysOnNow() })"))
        assertTrue(confirmBody.contains("service?.get()?.requestTunnelReconcile(\"always-on-off\") updateVpnService()"))
        // back in the foreground, from Settings
        val foreground = body(application, "override fun onStart(owner: LifecycleOwner)")
        assertTrue(foreground.contains("confirmSystemAlwaysOnVpn()"))
        // only the service's start and stop set it
        assertFalse(application.contains("systemAlwaysOnVpn ="))
        assertEquals(2, Regex("""systemAlwaysOnState\.started\(""").findAll(application).count())
        assertEquals(1, Regex("""systemAlwaysOnState\.stopped\(\)""").findAll(application).count())
        val service = normalized(MAIN_SERVICE)
        assertTrue(service.contains("fun systemAlwaysOnNow(): Boolean? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) runCatching { isAlwaysOn }.getOrNull() else null"))
    }
}
