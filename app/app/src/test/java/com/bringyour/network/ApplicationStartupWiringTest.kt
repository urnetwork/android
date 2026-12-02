package com.bringyour.network

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The startups of a process the system starts, for the VPN service, a boot
 * broadcast or the user's unlock, do not hold the main thread for the sdk's
 * part (Play Android vitals, 60 days to 12-02: "Executing service" ANRs under
 * MainService.onStartCommand, BOOT_COMPLETED ones under StartReceiver, and ANRs
 * under completeDirectBootRestore). They are Android components, so the wiring
 * is read from the source; ApplicationStartupTest runs the order itself.
 */
class ApplicationStartupWiringTest {

    private fun function(path: String, signature: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/" + path) }
            .firstOrNull { it.isFile }
        assertNotNull(path, file)
        val source = file!!.readText()
        val from = source.indexOf(signature)
        assertTrue(signature, 0 <= from)
        return source.substring(from, source.indexOf("\n    }\n", from))
    }

    private val waits = listOf("ensureApplicationStateInitialized()", "awaitApplicationStateReady()", "awaitPrepared()")

    @Test
    fun theVpnServicesStartCommandWaitsWithoutTheMainThread() {
        val command = function("MainService.kt", "    override fun onStartCommand(")
        for (wait in waits) {
            assertFalse(wait, command.contains(wait))
        }
        assertTrue(command, command.contains("if (app.isApplicationStateReady) {\n            return startCommand(app, command)"))
        val deferred = command.substring(command.indexOf("app.whenApplicationStateReady(null) {"))
        // a service that ended meanwhile starts nothing, and a process that
        // dies first has the command delivered again
        assertTrue(deferred, deferred.contains("if (!stopping) startCommand(app, command)"))
        assertTrue(deferred, deferred.contains("return START_REDELIVER_INTENT"))
        // the service begins the startup itself, once it has promoted
        val create = function("MainService.kt", "    override fun onCreate() {")
        assertTrue(create, create.indexOf("promoteToForeground(") < create.indexOf("app.startApplicationState()"))
    }

    @Test
    fun noBootBroadcastWaitsOnTheMainThread() {
        val locked = function("MainApplication.kt", "    fun handleLockedBootCompleted(")
        assertTrue(locked, locked.contains("restoreVpnServiceFromSystemEventWhenReady(source) {}"))
        assertFalse(locked, locked.contains("restoreVpnServiceFromSystemEvent(source)"))
        val receive = function("StartReceiver.kt", "    override fun onReceive(")
        assertTrue(receive, receive.contains("app.restoreVpnServiceFromSystemEventWhenReady(intent.action) {"))
        assertFalse(receive, receive.contains("app.restoreVpnServiceFromSystemEvent("))
    }

    @Test
    fun theUnlockRestoreWaitsWithoutTheMainThread() {
        val restore = function("MainApplication.kt", "    private fun completeDirectBootRestore(")
        for (wait in waits) {
            assertFalse(wait, restore.contains(wait))
        }
        val deferred = restore.substring(restore.indexOf("whenApplicationStateReady(null) {"))
        assertTrue(deferred, deferred.contains("restoreVpnServiceFromSystemEvent(source)"))
        assertTrue(deferred, deferred.contains("service?.get()?.onDeviceAvailable()"))
    }
}
