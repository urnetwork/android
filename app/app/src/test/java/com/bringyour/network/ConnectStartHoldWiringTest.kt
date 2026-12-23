package com.bringyour.network

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hold from the Connect tap as MainApplication and MainService wire it,
 * read from the sources: they need a device, a VPN service and a system
 * server, which these JVM tests do not have. What they decide is
 * ConnectStartHoldTest's (connectTunnelIntent, vpnTunnelStep,
 * vpnServiceWanted, vpnStartHoldOnly); this holds the services to asking
 * those, with the start gate's wait and the queued connect as their input.
 */
class ConnectStartHoldWiringTest {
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

        /** Each of `parts` occurs in `source`, each after the one before it. */
        private fun assertInOrder(where: String, source: String, vararg parts: String) {
            var from = 0
            for (part in parts) {
                val at = source.indexOf(part, from)
                assertTrue("$where lacks `$part` (after the parts before it)", 0 <= at)
                from = at + part.length
            }
        }
    }

    /** The capture request is the start gate's wait and the queued connect, and each change reconciles at once. */
    @Test
    fun theAppCapturesFromTheTap() {
        val application = normalized(MAIN_APPLICATION)
        assertTrue(
            application.contains(
                "internal fun connectCaptureRequested(device: DeviceLocal): Boolean = " +
                    "startConnect.waiting || connectCommands.connectQueued(device)",
            ),
        )
        // the gate's wait and every command change are heard
        assertInOrder(
            "MainApplication's init",
            application,
            "connectCommands.addListener { renderQuickConnect() connectCaptureChanged() }",
            "startConnect.addListener { connectCaptureChanged() }",
        )
        // a change reconciles on the next turn of the main thread, not after
        // the sdk bursts' coalesce, and never after a stop
        val changed = body(application, "private fun connectCaptureChanged(")
        assertFalse(changed, changed.contains("postDelayed"))
        assertInOrder(
            "connectCaptureChanged",
            changed,
            "val generation = vpnServiceUpdateGeneration",
            "mainHandler.post {",
            "if (generation != vpnServiceUpdateGeneration) return@post",
            "val requested = connectCaptureRequested(current)",
            "vpnServiceUpdateGeneration += 1",
            "reconcileVpnService()",
        )
    }

    /** The service runs for the connect from the tap, and its start pace starts over for it. */
    @Test
    fun theReconcileRunsTheServiceForTheCapture() {
        val reconcile = body(normalized(MAIN_APPLICATION), "private fun reconcileVpnService(")
        assertInOrder(
            "reconcileVpnService",
            reconcile,
            "val connectCapture = connectCaptureRequested(device)",
            "vpnSystemStop.connectChanged(connectEnabled)",
            "val wanted = vpnServiceWanted( systemAlwaysOn = systemAlwaysOnVpn, connectCaptureRequested = connectCapture, " +
                "deviceRequiresVpn = Sdk.vpnServiceRequired(provideEnabled, connectEnabled, routeLocal, vpnSystemStop.stopped), )",
            "noteTunnelStartWanted(wanted, connectRequested = connectEnabled || connectCapture)",
            "startVpnService()",
            "stopVpnService()",
        )
    }

    /** A start that only holds the gate's wait shows no VPN consent request; the admitted connect does. */
    @Test
    fun aHoldOnlyStartAsksNoConsent() {
        val launch = body(normalized(MAIN_APPLICATION), "private fun launchVpnService(")
        assertInOrder(
            "launchVpnService",
            launch,
            "VpnServiceLaunchDecision.REQUEST_VPN_PERMISSION -> {",
            "vpnStartHoldOnly( startWaiting = startConnect.waiting, connectRequested = connectRequested, " +
                "systemAlwaysOn = systemAlwaysOnVpn, deviceRequiresVpn = restoredVpnServiceRequired(), )",
            "return",
            "if (!vpnConsentRequests.ask(connectRequested)) {",
            "vpnRequestStart = true",
        )
    }

    /** The tunnel's configuration takes the capture request: held, in the capture mode, before the destination. */
    @Test
    fun theServiceHoldsTheConnectBeforeTheDestination() {
        val service = normalized(MAIN_SERVICE)
        val desired = body(service, "private fun desiredTunnelConfiguration(")
        assertInOrder(
            "desiredTunnelConfiguration",
            desired,
            "killSwitch = app.device?.routeLocal == false,",
            "connectRequested = app.device?.connectEnabled == true,",
            "val connectIntent = connectTunnelIntent( captureRequested = app.device?.let { app.connectCaptureRequested(it) } == true, " +
                "connectEnabled = configuration.connectRequested, killSwitch = configuration.killSwitch, )",
            "return configuration.copy( connectRequested = connectIntent.connectRequested, held = connectIntent.held, )",
        )

        val reconcile = body(service, "private fun reconcilePfd(")
        assertInOrder(
            "reconcilePfd",
            reconcile,
            "vpnTunnelStep( packetFlowActive = packetFlow?.isActive() ?: false, heldTunnelUp = heldTunnelPfd != null, " +
                "applied = appliedTunnelConfiguration, desired = desired, )",
            "VpnTunnelStep.ESTABLISH -> {",
            "updatePfd(desired)",
            "VpnTunnelStep.START_HELD_FLOW -> {",
            "if (tunnelEstablish.establishing == null) { startHeldPacketFlow(desired) }",
        )
        assertFalse(reconcile.contains("vpnPacketFlowNeedsRebuild("))

        // the held interface gets no packet flow, and the flow that starts on
        // it later is the one every tunnel gets
        val apply = body(service, "private fun applyEstablishedTunnel(")
        assertInOrder(
            "applyEstablishedTunnel",
            apply,
            "val replacedHeldTunnel = heldTunnelPfd",
            "val replacementPacketFlow = if (configuration.held) { null } else try { createPacketFlow(",
            "if (heldDescriptor) { heldTunnelPfd = descriptor } else { runCatching { descriptor.close() } }",
            "packetFlow = replacementPacketFlow heldTunnelPfd = if (configuration.held) descriptor else null",
            "replacedGuard?.close() replacedHeldTunnel?.close() replacedPacketFlow?.close()",
            "device.tunnelStarted = !configuration.held app.noteTunnelConnected()",
        )
        val start = body(service, "private fun startHeldPacketFlow(")
        assertInOrder(
            "startHeldPacketFlow",
            start,
            "val descriptor = heldTunnelPfd ?: return",
            "heldTunnelPfd = null",
            "applyEstablishedTunnel( device, configuration, tunnelIpv6Report(configuration), Result.success(descriptor), heldDescriptor = true, )",
        )
    }

    /**
     * A service whose device is bound asks its tunnel's establish before it posts its notification, a call to the
     * system. One that binds it here reads the app rules' installed apps first when the rules name any (TunnelApps):
     * its establish follows that answer, and the notification doesn't wait for it.
     */
    @Test
    fun theServiceAsksTheEstablishBeforeTheNotification() {
        val service = normalized(MAIN_SERVICE)
        val attach = body(service, "private fun attachToCurrentDevice(")
        val bound = attach.substringAfter("if (boundDevice === currentDevice) {").substringBefore("return")
        assertInOrder("attachToCurrentDevice, bound", bound, "reconcilePfd()", "updateForegroundNotification()")
        assertTrue(attach.trimEnd().endsWith("reconcilePfd() updateSlowInternetNotice(notify = false) updateForegroundNotification() }"))
        val command = body(service, "private fun startCommand(")
        assertInOrder(
            "startCommand",
            command,
            "app.vpnServiceDidStart(this, systemStart)",
            "attachToCurrentDevice()",
            "try { updateForegroundNotification() }",
        )
    }

    /** The guard, a stop and a detach close the held interface as they close a packet flow. */
    @Test
    fun theHeldInterfaceClosesWithTheTunnel() {
        val service = normalized(MAIN_SERVICE)
        val guard = body(service, "private fun establishAlwaysOnGuard(")
        assertInOrder(
            "establishAlwaysOnGuard, the guard up already",
            guard,
            "packetFlow?.close() packetFlow = null heldTunnelPfd?.close() heldTunnelPfd = null appliedTunnelConfiguration = null return true",
        )
        assertInOrder(
            "establishAlwaysOnGuard, a new guard",
            guard,
            "val replacedHeldTunnel = heldTunnelPfd",
            "alwaysOnGuardPfd = established",
            "heldTunnelPfd = null",
            "replacedHeldTunnel?.close()",
        )
        val detach = body(service, "private fun detachDeviceBindings(")
        assertInOrder(
            "detachDeviceBindings",
            detach,
            "if (closePacketFlow) { packetFlow?.close() packetFlow = null heldTunnelPfd?.close() heldTunnelPfd = null",
        )
        // a stop detaches with its packet flow
        assertTrue(body(service, "fun stop()").contains("detachDeviceBindings(closePacketFlow = true)"))
    }
}
