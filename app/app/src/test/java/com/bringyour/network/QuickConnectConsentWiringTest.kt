package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The quick connect surfaces' consent check as QuickConnect makes it, read
 * from the sources: QuickConnect needs the application and a device, which
 * these JVM tests do not have; the check's behavior is
 * QuickConnectConsentTest's. A connect's result (the Quick Settings tile's
 * tap, a launcher shortcut's or a widget's request through the trampoline)
 * waits for VpnService.prepare asked on the VPN start queue, and every
 * other result is answered at once, as before. Before, both of QuickConnect's
 * prepare checks ran on the main thread (Play Android vitals: the main thread
 * in IVpnManager.prepareVpn; factury crash/android A7).
 *
 * Also every VpnService.prepare the app ships, in every flavor: each is asked
 * on the VPN start queue. The debug build's adb rig receiver
 * (FlightGateDebugReceiver) is not shipped and runs its sdk calls on the
 * receiver's thread by design.
 */
class QuickConnectConsentWiringTest {
    companion object {
        private const val QUICK_CONNECT = "src/main/java/com/bringyour/network/QuickConnect.kt"

        // the source sets of the shipped app (main, its flavors and their shared sets)
        private val SHIPPED_SOURCE_SETS = listOf(
            "main", "github", "ungoogle", "webPay", "cryptoPay", "play", "google",
            "solana_dapp", "ethos_dapp", "stripeSheet",
        )

        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start higher up
        private fun moduleFile(path: String): File? =
            listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.exists() }

        /** Source text without comments, each whitespace run one space. */
        private fun normalizedText(text: String): String =
            text
                .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
                .lines()
                .joinToString(" ") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }
                .replace(Regex("""\s+"""), " ")

        private fun normalized(path: String): String {
            val file = moduleFile(path)
            assertNotNull("$path not found", file)
            return normalizedText(file!!.readText())
        }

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

    /** A connect's result waits for prepare on the VPN start queue; QuickConnect asks it nowhere else. */
    @Test
    fun theConnectsConsentIsAskedOnTheStartQueue() {
        val quickConnect = normalized(QUICK_CONNECT)
        assertEquals("QuickConnect's prepare checks", 1, count(quickConnect, "VpnService.prepare("))
        val check = body(quickConnect, "private fun afterConsentCheck(")
        assertTrue(
            check,
            check.contains(
                "askQuickConnectConsent( queue = app.vpnStartQueue, prepare = { VpnService.prepare(app) }, " +
                    "onFailure = { e -> android.util.Log.e(",
            ),
        )
        assertTrue(check, check.contains("onResult = onResult, )"))
    }

    /**
     * The request answers as before: a connect with the consent check, after
     * its command is made; a disconnect, an upgrade, no device, and a start
     * the sdk's gate ended (a newer connect, a disconnect, a sign out) at once.
     */
    @Test
    fun theRequestAnswersAsBefore() {
        val quickConnect = normalized(QUICK_CONNECT)
        val request = body(quickConnect, "fun setConnected(")
        assertTrue(request, request.startsWith("{ val device = app.device ?: return onResult(Result.NEEDS_APP)"))
        assertTrue(request, request.contains("gesture = com.bringyour.network.ui.connect.StartGateValues.GESTURE_TRAY,"))
        assertTrue(request, request.contains("ended = { now(Result.APPLIED) },"))
        assertTrue(request, request.contains("onResult = { answer -> answer.deliver(onResult) },"))
        val apply = body(quickConnect, "private fun apply(")
        assertTrue(apply, apply.startsWith("{ val device = app.device ?: return now(Result.NEEDS_APP)"))
        assertTrue(
            apply,
            apply.contains(
                "com.bringyour.network.ui.connect.QuickConnectStep.NONE -> " +
                    "return if (connect) afterConsentCheck(app) else now(Result.APPLIED)",
            ),
        )
        assertTrue(apply, apply.contains("app.startConnectBlocked(device.connectLocation) return now(Result.NEEDS_UPGRADE)"))
        val command = apply.indexOf("app.connectCommands.runOnDevice(connectDevice, connect)")
        assertTrue(apply, 0 <= command)
        assertTrue(
            apply,
            command < apply.indexOf("return if (connect) afterConsentCheck(app) else now(Result.APPLIED) }"),
        )
        assertTrue(quickConnect.contains("private fun now(result: Result) = Answer { onResult -> onResult(result) }"))
    }

    /** Every VpnService.prepare the shipped app makes is asked on the VPN start queue, never on the caller's thread. */
    @Test
    fun everyShippedPrepareIsAskedOnTheStartQueue() {
        val onQueue = listOf(
            // MainApplication's start and reconnect
            "private val vpnStartPrepare = VpnPrepareCheck(vpnStartQueue) { VpnService.prepare(this) }",
            // every flavor's MainActivity, the consent intent
            "askVpnConsent( queue = app.vpnStartQueue, prepare = { VpnService.prepare(this) },",
            // the quick connect surfaces
            "askQuickConnectConsent( queue = app.vpnStartQueue, prepare = { VpnService.prepare(app) },",
        )
        val offQueue = mutableListOf<String>()
        var found = 0
        for (sourceSet in SHIPPED_SOURCE_SETS) {
            val root = moduleFile("src/$sourceSet") ?: continue
            root.walkTopDown()
                .filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
                .forEach { file ->
                    val source = normalizedText(file.readText())
                    val prepares = count(source, "VpnService.prepare(")
                    val queued = onQueue.sumOf { count(source, it) }
                    found += prepares
                    if (prepares != queued) offQueue += "src/$sourceSet/${file.relativeTo(root).path}: $prepares, $queued on the queue"
                }
        }
        assertEquals("prepares off the VPN start queue", listOf<String>(), offQueue)
        // MainApplication, four MainActivity flavors and QuickConnect
        assertEquals(6, found)
    }
}
