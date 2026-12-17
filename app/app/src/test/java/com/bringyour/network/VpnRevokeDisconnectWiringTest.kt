package com.bringyour.network

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A disconnect in the system VPN settings revokes the VPN (MainService.onRevoke).
 * The service stopped, but the connection stayed enabled, so the tunnel stop
 * reconciled the service and started it again (support inbox 8018). The revoke
 * disconnects the connection on the connect command queue, and the reconcile
 * counts that queued disconnect. Read from the source, since MainService and
 * MainApplication need a device; what a queued command does and what
 * connectRequested reads is DeviceConnectCommandTest's.
 */
class VpnRevokeDisconnectWiringTest {

    private fun source(name: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/$name") }
            .firstOrNull { it.isFile }
        assertNotNull(name, file)
        return file!!.readText()
    }

    private fun function(source: String, signature: String): String {
        val from = source.indexOf(signature)
        assertTrue("missing $signature", 0 <= from)
        return source.substring(from, source.indexOf("\n    }\n", from))
    }

    @Test
    fun theSystemsRevokeDisconnectsBeforeTheServiceStops() {
        val onRevoke = function(source("MainService.kt"), "    override fun onRevoke(")
        val revoked = onRevoke.indexOf("vpnServiceRevoked()")
        assertTrue("onRevoke does not disconnect the connection", 0 <= revoked)
        assertTrue("onRevoke stops before it disconnects", revoked < onRevoke.indexOf("stop()"))
    }

    @Test
    fun theRevokeDisconnectsOnTheQueueEvenWithAlwaysOn() {
        val revoked = function(source("MainApplication.kt"), "    fun vpnServiceRevoked(")
        assertTrue(revoked.contains("connectCommands.runOnDevice(connectDevice, connect = false)"))
        assertFalse("the revoke is ignored with Always-on", revoked.contains("systemAlwaysOnVpn"))
        assertFalse("the revoke changes provide", revoked.contains("provide", ignoreCase = true))
    }

    @Test
    fun theReconcileCountsAQueuedDisconnect() {
        val reconcile = function(source("MainApplication.kt"), "    private fun reconcileVpnService(")
        assertTrue(reconcile.contains("connectCommands.connectRequested("))
        assertFalse("the reconcile reads only the device", reconcile.contains("device.connectEnabled"))
    }

    /**
     * System stop always wins (owner decision 2026-12-17; monitor alerts 221,
     * 209): the revoke records the stop before it disconnects, so the service
     * stop that follows reads it; what the stop decides is the sdk's
     * (vpn_system_stop_test.go). Before, the revoke only cleared the connect,
     * and the kill switch or provide started the service again at once.
     */
    @Test
    fun theRevokeRecordsTheSystemStopBeforeItDisconnects() {
        val revoked = function(source("MainApplication.kt"), "    fun vpnServiceRevoked(")
        val stopped = revoked.indexOf("vpnSystemStop.stop()")
        assertTrue("the revoke records no system stop", 0 <= stopped)
        assertTrue(
            "the revoke records the stop after it disconnects",
            stopped < revoked.indexOf("connectCommands.runOnDevice(connectDevice, connect = false)"),
        )
    }

    /**
     * Every decision that starts or keeps the VPN service asks the sdk's one
     * rule with the stop: the reconcile, after feeding the stop the connect
     * request, and the restored state, which a service stop, a redelivered
     * start, a retry and a boot read. The app's own copy of the rule, which
     * knew nothing of a stop, is gone.
     */
    @Test
    fun everyVpnServiceDecisionAsksTheSdkRuleWithTheSystemStop() {
        val application = source("MainApplication.kt")
        val reconcile = function(application, "    private fun reconcileVpnService(")
        val fed = reconcile.indexOf("vpnSystemStop.connectChanged(connectEnabled)")
        assertTrue("the reconcile does not feed the stop the connect request", 0 <= fed)
        val asked = reconcile.indexOf("Sdk.vpnServiceRequired(provideEnabled, connectEnabled, routeLocal, vpnSystemStop.stopped)")
        assertTrue("the reconcile does not ask the sdk rule with the stop", fed < asked)

        val restored = function(application, "    fun restoredVpnServiceRequired(")
        assertTrue("the restored state ignores the stop", restored.contains("vpnSystemStop.stopped"))
        assertTrue(restored.contains("Sdk.vpnServiceRequired("))

        assertFalse(
            "the app still has its own rule",
            source("VpnServiceStartPolicy.kt").contains("fun vpnServiceRequired("),
        )
    }
}
