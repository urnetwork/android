package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The binder calls the app made on its own on the main thread, as the app
 * makes them now, read from the sources: the application and the tile service
 * need a system server, which these JVM tests do not have; the snapshot's
 * behavior is SystemCallsOffMainTest's. The offline callback's registration
 * waits for its snapshot on the system-call queue (A16), and the tile's
 * listening request is made on a thread of its own (A17) (Play Android
 * vitals, 60 days to 12-05: ANRs in getAllNetworks under addOfflineCallback,
 * and in requestTileServiceListeningState under QuickConnectTileService's
 * requestUpdate).
 */
class SystemCallsOffMainWiringTest {
    companion object {
        private const val MAIN_APPLICATION = "src/main/java/com/bringyour/network/MainApplication.kt"
        private const val TILE_SERVICE = "src/main/java/com/bringyour/network/QuickConnectTileService.kt"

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

    /** The offline callback is registered once its snapshot, asked on the queue, answers. */
    @Test
    fun theOfflineCallbackWaitsForItsSnapshotOffTheMainThread() {
        val application = normalized(MAIN_APPLICATION)
        val add = body(application, "private fun addOfflineCallback(")
        assertTrue(add.contains("physicalNetworkRegistration.start(snapshot = { hasPhysicalInternetNetwork(connectivityManager) }) { hasNetwork ->"))
        assertTrue(add.contains("registerOfflineCallback(connectivityManager, callbackDevice, pathRecovery, hasNetwork)"))
        assertFalse("the snapshot is still taken on the main thread", add.contains("if (!hasPhysicalInternetNetwork("))
        assertEquals(1, Regex(Regex.escape("hasPhysicalInternetNetwork(")).findAll(application).count())
        val remove = body(application, "fun removeOfflineCallback(")
        assertTrue(remove.contains("physicalNetworkRegistration.cancel()"))
        assertTrue(application.contains("private val physicalNetworkRegistration = PhysicalNetworkRegistration(systemCallQueue)"))
    }

    /** The tile's listening request is handed to its own thread, never made on the caller's. */
    @Test
    fun theTileListeningRequestIsMadeOffTheCallersThread() {
        val tile = normalized(TILE_SERVICE)
        val request = body(tile, "fun requestUpdate(")
        assertTrue(request, request.contains("listeningRequests.execute { runCatching { requestListeningState(target, ComponentName(target, QuickConnectTileService::class.java)) } }"))
        assertEquals(1, Regex(Regex.escape("requestListeningState(")).findAll(tile).count())
        assertTrue(tile.contains("internal var listeningRequests: Executor = Executors.newSingleThreadExecutor"))
    }
}
