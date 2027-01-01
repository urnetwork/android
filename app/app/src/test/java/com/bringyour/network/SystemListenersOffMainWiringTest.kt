package com.bringyour.network

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The device's system listeners as MainApplication registers them now, read
 * from the sources: the application needs a system server, which these JVM
 * tests do not have; the queue's behavior is SystemListenersTest's. Every
 * registration and unregistration of the device's network callbacks, broadcast
 * receivers, telephony callback and thermal listener, and every read of
 * Battery Saver, the charger and Data Saver on their path, is a binder call
 * handed to the system-call queue (systemListeners), never made on the main
 * thread (Play Android vitals, 60 days to 12-08: ANRs with the main thread
 * waiting in a binder transaction under MainApplication's
 * addNetworkPolicyReceiver, addDefaultNetworkTelephonyCallback,
 * addPowerSaveReceiver, addNetworkCallback, addThermalStatusListener and the
 * offline callback's registration, anr-51f433b6, anr-8d05ee14, anr-b7a8330b;
 * factury crash/android A19).
 */
class SystemListenersOffMainWiringTest {
    companion object {
        private const val MAIN_APPLICATION = "src/main/java/com/bringyour/network/MainApplication.kt"
        private const val THERMAL = "src/main/java/com/bringyour/network/ThermalStatusCompat.kt"

        // the binder calls of the device's system listeners and of their reads
        private val BINDER_CALLS = listOf(
            "registerNetworkCallback(",
            "registerBestMatchingNetworkCallback(",
            "registerDefaultNetworkCallback(",
            "unregisterNetworkCallback(",
            "registerTelephonyCallback(",
            "unregisterTelephonyCallback(",
            "registerReceiver(",
            "unregisterReceiver(",
            ".isPowerSaveMode",
            "dataSaverState.",
            "addThermalStatusListener(",
            "removeThermalStatusListener(",
        )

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

        /**
         * The work `receiver` hands to the queue in `source`: the first
         * argument of each register( and read( call, which the queue runs (the
         * trailing lambda answers on the main thread), and each unregister block.
         */
        private fun queued(source: String, receiver: String): List<IntRange> {
            val spans = mutableListOf<IntRange>()
            for (marker in listOf("$receiver.register(", "$receiver.read(")) {
                var at = source.indexOf(marker)
                while (0 <= at) {
                    val open = at + marker.length - 1
                    spans.add(open..close(source, open))
                    at = source.indexOf(marker, at + 1)
                }
            }
            val unregister = "$receiver.unregister {"
            var at = source.indexOf(unregister)
            while (0 <= at) {
                val open = at + unregister.length - 1
                spans.add(open..close(source, open))
                at = source.indexOf(unregister, at + 1)
            }
            return spans
        }

        /**
         * Every binder call in the body of the declaration `marker` is in
         * work it hands `receiver`'s queue, and it hands the queue some.
         */
        private fun assertQueued(source: String, marker: String, receiver: String = "systemListeners") {
            val declaration = body(source, marker)
            val spans = queued(declaration, receiver)
            assertTrue("$marker hands nothing to the queue", spans.isNotEmpty())
            for (call in BINDER_CALLS) {
                var at = declaration.indexOf(call)
                while (0 <= at) {
                    assertTrue(
                        "$marker: `$call` is made on the caller's thread, the main thread",
                        spans.any { at in it },
                    )
                    at = declaration.indexOf(call, at + 1)
                }
            }
        }
    }

    /** The offline, default and provider network callbacks register and unregister on the queue. */
    @Test
    fun theNetworkCallbacksRegisterOnTheQueue() {
        val application = normalized(MAIN_APPLICATION)
        assertQueued(application, "private fun registerOfflineCallback(")
        assertQueued(application, "fun removeOfflineCallback(")
        assertQueued(application, "private fun addDefaultNetworkCallback(")
        assertQueued(application, "fun removeDefaultNetworkCallback(")
        assertQueued(application, "private fun addNetworkCallback(")
        assertQueued(application, "fun removeNetworkCallback(")
        assertTrue(application.contains("private val systemListeners = SystemListeners(systemCallQueue)"))
    }

    /** The cell bar and type callback registers and unregisters on the queue, and drops a late report. */
    @Test
    fun theTelephonyCallbackRegistersOnTheQueue() {
        val application = normalized(MAIN_APPLICATION)
        assertQueued(application, "private fun addDefaultNetworkTelephonyCallback(")
        assertQueued(application, "private fun removeDefaultNetworkTelephonyCallback(")
        val add = body(application, "private fun addDefaultNetworkCallback(")
        assertTrue(add, add.contains("defaultNetworkTelephonyCallback === telephonyCallback &&"))
    }

    /** The Data Saver and power receivers register and unregister on the queue, and drop a late broadcast. */
    @Test
    fun theReceiversRegisterOnTheQueue() {
        val application = normalized(MAIN_APPLICATION)
        assertQueued(application, "private fun addNetworkPolicyReceiver(")
        assertQueued(application, "fun removeNetworkPolicyReceiver(")
        assertQueued(application, "private fun addPowerSaveReceiver(")
        assertQueued(application, "fun removePowerSaveReceiver(")
        val policy = body(application, "private fun addNetworkPolicyReceiver(")
        assertTrue(policy, policy.contains("if (networkPolicyReceiver !== this) return"))
        val power = body(application, "private fun addPowerSaveReceiver(")
        assertTrue(power, power.contains("if (powerSaveReceiver !== this) return"))
    }

    /**
     * The process's own receivers too: the screen's register, and the user
     * unlock's unregister, on the queue. The unlock's registration stays on the
     * main thread, so the unlock can't come before it (anr-929978bc: the main
     * thread in IActivityManager.unregisterReceiver at the unlock).
     */
    @Test
    fun theProcessReceiversRegisterOnTheQueue() {
        val application = normalized(MAIN_APPLICATION)
        assertQueued(application, "private fun addTunnelLifecycleObservers(")
        assertQueued(application, "private fun removeUserUnlockReceiver(")
        val unlock = body(application, "private fun addUserUnlockReceiver(")
        assertTrue(unlock, unlock.contains("if (userUnlockReceiver !== this) return"))
    }

    /** Battery Saver, the charger and Data Saver are read on the queue, never where the facts are composed. */
    @Test
    fun theirReadsAreMadeOnTheQueue() {
        val application = normalized(MAIN_APPLICATION)
        assertQueued(application, "private fun updatePowerFacts(")
        assertQueued(application, "private fun updateDataSaverDegraded(")
        val performance = body(application, "private fun updatePerformanceDegraded(")
        assertFalse("updatePerformanceDegraded asks for Battery Saver", performance.contains(".isPowerSaveMode"))
        // Data Saver's state is asked on the queue only
        val spans = queued(application, "systemListeners")
        var at = application.indexOf("dataSaverState.")
        while (0 <= at) {
            assertTrue("`dataSaverState.` used on the main thread", spans.any { at in it })
            at = application.indexOf("dataSaverState.", at + 1)
        }
    }

    /** The thermal listener is added and removed on the queue, its class kept out of MainApplication. */
    @Test
    fun theThermalListenerRegistersOnTheQueue() {
        val thermal = normalized(THERMAL)
        assertQueued(thermal, "fun register(", receiver = "listeners")
        val application = normalized(MAIN_APPLICATION)
        val add = body(application, "private fun addThermalStatusListener(")
        assertTrue(add, add.contains("Api29ThermalStatusCompat.register( this, systemListeners,"))
    }
}
