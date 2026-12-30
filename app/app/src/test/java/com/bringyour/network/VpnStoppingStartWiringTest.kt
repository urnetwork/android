package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where MainService answers a start that reaches it while it is stopping, read
 * from the source: the service needs a device, which these JVM tests do not
 * have; the order of the answer is VpnStoppingStartTest's.
 */
class VpnStoppingStartWiringTest {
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

        private val service = normalized(MAIN_SERVICE)
        private val application = normalized(MAIN_APPLICATION)

        private fun function(signature: String, source: String = service): String {
            val at = source.indexOf(signature)
            assertTrue("$signature not found", 0 <= at)
            return block(source, source.indexOf(" {", at) + 1)
        }

        private val onStartCommand = function("override fun onStartCommand(")
    }

    @Test
    fun aStoppingServiceAnswersTheStartBeforeItDecidesAnythingElse() {
        val stopping = onStartCommand.indexOf("if (stopping) {")
        assertTrue("onStartCommand does not ask whether the service is stopping", 0 <= stopping)
        for (later in listOf("decideDirectBootServiceStart(", "app.isApplicationStateReady", "startCommand(app, command)")) {
            val at = onStartCommand.indexOf(later)
            assertTrue("$later not found", 0 <= at)
            assertTrue("$later comes before the stopping service's answer", stopping < at)
        }
        val answer = block(onStartCommand, onStartCommand.indexOf('{', stopping))
        assertTrue(answer.endsWith("return START_NOT_STICKY }"))
    }

    @Test
    fun theAnswerPromotesStopsForThisStartAndHandsItToTheAppsRetry() {
        val stopping = onStartCommand.indexOf("if (stopping) {")
        assertTrue("onStartCommand does not ask whether the service is stopping", 0 <= stopping)
        val answer = block(onStartCommand, onStartCommand.indexOf('{', stopping))
        for (
            part in listOf(
                "answerStartWhileStopping(",
                "promote = { promoteToForeground(",
                "leaveForeground = ::stopForegroundNotification,",
                "stopForThisStart = { stopSelf(startId) },",
                "startWanted = { start && !stop && app.vpnServiceStartStillWanted() },",
                "handBack = { app.vpnServiceDidNotStart(this) },",
            )
        ) {
            assertTrue("$part not in the stopping service's answer", answer.contains(part))
        }
    }

    @Test
    fun aStopWithdrawsTheStartTheServiceAsksAbout() {
        val stop = function("private fun stopVpnService()", application)
        for (part in listOf("cancelVpnStartRetry()", "vpnRequestStart = false", "vpnStartPending = false")) {
            assertTrue("$part not in stopVpnService", stop.contains(part))
        }
        assertTrue(
            "the service's question does not read the app's start",
            application.contains(
                "fun vpnServiceStartStillWanted(): Boolean = vpnStartStillWanted( " +
                    "startPending = vpnStartPending, " +
                    "vpnRequired = systemAlwaysOnVpn || restoredVpnServiceRequired(), )",
            ),
        )
    }

    @Test
    fun everyInstanceIsPromotedAsItIsCreatedOrAsItAnswersWhileStopping() {
        assertTrue(function("override fun onCreate()").contains("promoteToForeground("))
        // the declaration, onCreate's and the stopping service's
        assertEquals(3, Regex("""\bpromoteToForeground\(""").findAll(service).count())
    }
}
