package com.bringyour.network

import com.bringyour.network.ui.connect.ConnectCommands
import com.bringyour.network.ui.connect.StartConnect
import com.bringyour.network.ui.connect.StartGate
import com.bringyour.network.ui.connect.StartGateValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The user's traffic is held from the Connect tap (connect CODESTYLE,
 * "Connected apps hold traffic until a provider is available"), also while
 * the sdk's start gate reads a stale balance for up to 5 s. Before, the
 * connect screen showed Connecting while nothing started and nothing held
 * the traffic, and with the kill switch off it went out on the ordinary
 * route until the gate answered and the tunnel came up.
 *
 * These run the app's real StartConnect and ConnectCommands with a gate and a
 * command queue the test answers and runs, and decide the VPN service and its
 * tunnel with the functions MainApplication.reconcileVpnService and
 * MainService.reconcilePfd decide them with (vpnServiceWanted,
 * connectTunnelIntent, vpnTunnelStep). [Phone] keeps the rest: the sdk
 * device's destination, route local and provide, the system stop, and what
 * the service has up. [Phone.userPacket] says where a packet of the user's
 * goes, by the sdk's send path (DeviceLocal.sendPacket: the remote client
 * with a destination, else the local user nat while route local is on, else
 * dropped). Nothing waits on time.
 */
class ConnectStartHoldTest {

    /** The sdk's start gate, holding a start until [decide] (StartConnectTest's). */
    private class HeldGate : StartGate {
        var checks = 0
        private var pending: ((String) -> Unit)? = null

        override fun admitConnect(gesture: String, onAnswer: (String) -> Unit): String {
            end()
            checks += 1
            pending = onAnswer
            return StartGateValues.WAITING
        }

        override fun cancelStartWait() {
            end()
        }

        fun decide(blocked: Boolean) {
            val onAnswer = pending
            pending = null
            onAnswer?.invoke(if (blocked) StartGateValues.BLOCKED else StartGateValues.ADMITTED)
        }

        private fun end() {
            val onAnswer = pending
            pending = null
            onAnswer?.invoke(StartGateValues.ENDED)
        }
    }

    /** The sdk's start gate with a fresh balance: it answers at once. */
    private class AtOnceGate(private val admission: String) : StartGate {
        override fun admitConnect(gesture: String, onAnswer: (String) -> Unit): String = admission
        override fun cancelStartWait() {}
    }

    private class HeldQueue {
        private val queued = ArrayDeque<Runnable>()
        fun execute(runnable: Runnable) = queued.addLast(runnable)
        fun runAll() {
            while (queued.isNotEmpty()) queued.removeFirst().run()
        }
    }

    /** Where a packet of the user's goes. */
    private enum class Route {
        /** No tunnel takes it: the device's own connection, outside URnetwork. */
        ORDINARY,
        /** Captured and unread in the held interface. */
        HELD,
        /** Captured, read, and dropped by the device (route local off, no destination). */
        DROPPED,
        /** Captured and sent to the destination's providers. */
        TUNNEL,
    }

    /** The VPN service's tunnel as MainService keeps it. */
    private data class Tunnel(
        val applied: VpnPacketFlowConfiguration?,
        val packetFlowActive: Boolean,
        val heldUp: Boolean,
    )

    private class Phone(
        gate: StartGate,
        var killSwitch: Boolean = false,
        var provideEnabled: Boolean = false,
        var systemStopped: Boolean = false,
    ) {
        val device = Any()
        // the sdk device: its destination is set by a connect command it runs
        var connectEnabled = false
        var connectFails = false
        // the sdk device's offline state, which MainApplication's network
        // callback sets
        var offline = false
        // runs inside a connect command, before the destination applies
        var duringConnect: () -> Unit = {}
        val queue = HeldQueue()
        private var stallCheck: Runnable? = null
        val commands = ConnectCommands(
            execute = queue::execute,
            postMain = { it.run() },
            postMainDelayed = { runnable, _ -> stallCheck = runnable },
        )
        val start = StartConnect(gate = { gate }, postMain = { it() }, render = {})
        var upgradeScreens = 0

        // the service and its tunnel
        var serviceRunning = false
        var tunnel = Tunnel(applied = null, packetFlowActive = false, heldUp = false)
        var establishes = 0
        var heldFlowStarts = 0

        init {
            // MainApplication: each change of the capture request reconciles
            commands.addListener { reconcile() }
            start.addListener { reconcile() }
            reconcile()
        }

        fun connectCaptureRequested(): Boolean = start.waiting || commands.connectQueued(device)

        /** MainService.desiredTunnelConfiguration, for a phone with the sdk's tunnel addresses. */
        fun desiredConfiguration(): VpnPacketFlowConfiguration {
            val intent = connectTunnelIntent(
                captureRequested = connectCaptureRequested(),
                connectEnabled = connectEnabled,
                killSwitch = killSwitch,
            )
            return VpnPacketFlowConfiguration(
                offline = offline,
                connected = false,
                killSwitch = killSwitch,
                connectRequested = intent.connectRequested,
                includedAppIds = emptySet(),
                excludedAppIds = emptySet(),
                dnsIpv4s = listOf("65.49.70.65"),
                clientIpv4 = "10.79.2.150",
                dnsIpv6s = listOf("2001:db8::65:49:70:65"),
                clientIpv6 = "fd00:7572:6e65:1::2",
                held = intent.held,
            )
        }

        /** MainApplication.reconcileVpnService, then MainService.reconcilePfd. */
        fun reconcile() {
            val connectRequested = commands.pending(device) ?: connectEnabled
            // the sdk's VpnServiceRequired (vpn_system_stop.go), which the app asks
            val deviceRequiresVpn = !systemStopped && (provideEnabled || connectRequested || killSwitch)
            val wanted = vpnServiceWanted(
                systemAlwaysOn = false,
                connectCaptureRequested = connectCaptureRequested(),
                deviceRequiresVpn = deviceRequiresVpn,
            )
            if (!wanted) {
                serviceRunning = false
                tunnel = Tunnel(applied = null, packetFlowActive = false, heldUp = false)
                return
            }
            serviceRunning = true
            val desired = desiredConfiguration()
            when (vpnTunnelStep(tunnel.packetFlowActive, tunnel.heldUp, tunnel.applied, desired)) {
                VpnTunnelStep.ESTABLISH -> {
                    establishes += 1
                    tunnel = Tunnel(applied = desired, packetFlowActive = !desired.held, heldUp = desired.held)
                }
                VpnTunnelStep.START_HELD_FLOW -> {
                    heldFlowStarts += 1
                    tunnel = Tunnel(applied = desired, packetFlowActive = true, heldUp = false)
                }
                VpnTunnelStep.NONE -> {}
            }
        }

        /** The sdk's connect listener: the service reconciles on the destination change. */
        fun runCommands() {
            queue.runAll()
            reconcile()
        }

        /**
         * The phone's networks go or come back. [beforeTheServiceKnows] runs
         * before the callback reaches the service.
         */
        fun network(available: Boolean, beforeTheServiceKnows: () -> Unit = {}) {
            beforeTheServiceKnows()
            offline = !available
            reconcile()
        }

        fun stallPasses() {
            stallCheck?.run()
            stallCheck = null
        }

        /** A surface's Connect or Disconnect, through the start gate, as QuickConnect and the connect screen make it. */
        fun tap(connect: Boolean) {
            start.request(
                connectEnabled = commands.pending(device) ?: connectEnabled,
                connect = connect,
                gesture = StartGateValues.GESTURE_CONNECT_BUTTON,
                apply = { blocked ->
                    if (blocked) {
                        upgradeScreens += 1
                    } else {
                        commands.run(device, connect) {
                            if (connect) duringConnect()
                            if (connect && connectFails) error("the destination did not apply")
                            connectEnabled = connect
                        }
                    }
                    Unit
                },
                ended = {},
                onResult = {},
            )
        }

        fun userPacket(): Route {
            val applied = tunnel.applied
            if (!serviceRunning || applied == null || applied.packetFlowMode == VpnPacketFlowMode.ESCAPE) {
                return Route.ORDINARY
            }
            if (tunnel.heldUp) return Route.HELD
            return when {
                connectEnabled -> Route.TUNNEL
                // the device's local user nat sends it out with no destination
                !killSwitch -> Route.ORDINARY
                else -> Route.DROPPED
            }
        }

        /** Everything a Connect that the gate refuses must leave as it found it. */
        fun snapshot(): List<Any?> = listOf(
            serviceRunning, tunnel, killSwitch, provideEnabled, systemStopped, connectEnabled,
            commands.pending(device), start.waiting, userPacket(),
        )
    }

    @Test
    fun aStartWaitingOnTheGateHoldsTheUsersTraffic() {
        // the kill switch off, nothing provided: the VPN is off before the tap
        val gate = HeldGate()
        val phone = Phone(gate)
        assertFalse(phone.serviceRunning)
        assertEquals(Route.ORDINARY, phone.userPacket())

        phone.tap(connect = true)
        assertEquals(1, gate.checks)
        assertTrue(phone.start.waiting)
        // nothing is connected yet: no command, no destination
        assertNull(phone.commands.pending(phone.device))
        assertFalse(phone.connectEnabled)
        // and the traffic is held, in the capture mode the connect will use
        assertTrue(phone.serviceRunning)
        assertEquals(Route.HELD, phone.userPacket())
        assertEquals(VpnPacketFlowMode.DENYLIST, phone.tunnel.applied?.packetFlowMode)
        assertTrue(phone.tunnel.applied!!.held)
        assertFalse(phone.tunnel.packetFlowActive)
        assertEquals(1, phone.establishes)
    }

    @Test
    fun anAdmittedStartConnectsOnTheHeldInterface() {
        val gate = HeldGate()
        val phone = Phone(gate)
        phone.tap(connect = true)

        gate.decide(blocked = false)
        // the connect is queued before the wait ends, so the hold never lapses
        assertFalse(phone.start.waiting)
        assertEquals(true, phone.commands.pending(phone.device))
        assertEquals(Route.HELD, phone.userPacket())
        assertEquals(1, phone.establishes)

        // the device gets its destination: the packet flow starts on the
        // held interface, with no second establish
        phone.runCommands()
        assertTrue(phone.connectEnabled)
        assertEquals(Route.TUNNEL, phone.userPacket())
        assertEquals(1, phone.establishes)
        assertEquals(1, phone.heldFlowStarts)
        assertFalse(phone.tunnel.applied!!.held)
        assertTrue(phone.tunnel.applied!!.connectRequested)
        assertEquals(0, phone.upgradeScreens)
    }

    @Test
    fun aNetworkThatComesBackFindsTheConnectedTunnelStillCapturing() {
        val phone = Phone(AtOnceGate(StartGateValues.ADMITTED))
        phone.tap(connect = true)
        phone.runCommands()
        assertEquals(Route.TUNNEL, phone.userPacket())
        val establishes = phone.establishes

        phone.network(available = false)
        assertEquals(Route.TUNNEL, phone.userPacket())
        phone.network(available = true) {
            assertEquals(Route.TUNNEL, phone.userPacket())
        }
        assertEquals(Route.TUNNEL, phone.userPacket())
        // and on the same interface throughout
        assertEquals(establishes, phone.establishes)
    }

    @Test
    fun aNetworkThatComesBackFindsTheKillSwitchStillHolding() {
        val phone = Phone(AtOnceGate(StartGateValues.ADMITTED), killSwitch = true)
        assertEquals(Route.DROPPED, phone.userPacket())
        phone.network(available = false)
        phone.network(available = true) {
            assertEquals(Route.DROPPED, phone.userPacket())
        }
        assertEquals(Route.DROPPED, phone.userPacket())
    }

    @Test
    fun aDeviceThatNeverHearsOfANetworkStillCapturesForAConnect() {
        // the device starts offline, until the first network callback
        val gate = HeldGate()
        val phone = Phone(gate)
        phone.offline = true
        phone.tap(connect = true)
        assertEquals(Route.HELD, phone.userPacket())
        gate.decide(blocked = false)
        // the first network callback, while the connect is held
        phone.network(available = true)
        assertEquals(Route.HELD, phone.userPacket())
        phone.runCommands()
        assertEquals(Route.TUNNEL, phone.userPacket())
        assertEquals(1, phone.establishes)
        assertEquals(1, phone.heldFlowStarts)
    }

    @Test
    fun aRefusedStartLeavesThePhoneAsItWasBeforeTheConnect() {
        // each state the VPN can be in before the tap
        val befores = listOf(
            "off" to { gate: StartGate -> Phone(gate) },
            "providing" to { gate: StartGate -> Phone(gate, provideEnabled = true) },
            "kill switch on" to { gate: StartGate -> Phone(gate, killSwitch = true) },
            "kill switch on after a system stop" to { gate: StartGate -> Phone(gate, killSwitch = true, systemStopped = true) },
            "providing after a system stop" to { gate: StartGate -> Phone(gate, provideEnabled = true, systemStopped = true) },
        )
        for ((name, make) in befores) {
            val gate = HeldGate()
            val phone = make(gate)
            val before = phone.snapshot()

            phone.tap(connect = true)
            assertTrue(name, phone.serviceRunning)
            assertTrue(name, phone.userPacket() == Route.HELD || phone.userPacket() == Route.DROPPED)

            gate.decide(blocked = true)
            // the upgrade screen, as before; nothing queued, nothing connected
            assertEquals(name, 1, phone.upgradeScreens)
            assertEquals(name, before, phone.snapshot())
        }
    }

    @Test
    fun aRefusedStartDoesNotArmTheKillSwitch() {
        // the kill switch off and nothing running: after the refusal the
        // traffic takes the ordinary route again, with no VPN in its way
        val gate = HeldGate()
        val phone = Phone(gate)
        phone.tap(connect = true)
        gate.decide(blocked = true)
        assertFalse(phone.killSwitch)
        assertFalse(phone.serviceRunning)
        assertEquals(Route.ORDINARY, phone.userPacket())

        // providing: the provide-only tunnel again, which captures nothing
        val providingGate = HeldGate()
        val providing = Phone(providingGate, provideEnabled = true)
        val escape = providing.tunnel
        assertEquals(VpnPacketFlowMode.ESCAPE, escape.applied?.packetFlowMode)
        providing.tap(connect = true)
        assertEquals(Route.HELD, providing.userPacket())
        providingGate.decide(blocked = true)
        assertEquals(escape, providing.tunnel)
        assertEquals(Route.ORDINARY, providing.userPacket())
        assertFalse(providing.killSwitch)
    }

    @Test
    fun withTheKillSwitchOnTheTunnelAlreadyUpIsKept() {
        // the kill switch's capture already holds the traffic: the wait and
        // the refusal establish nothing
        val gate = HeldGate()
        val phone = Phone(gate, killSwitch = true)
        val establishes = phone.establishes
        assertEquals(Route.DROPPED, phone.userPacket())

        phone.tap(connect = true)
        assertEquals(Route.DROPPED, phone.userPacket())
        gate.decide(blocked = false)
        phone.runCommands()
        assertEquals(Route.TUNNEL, phone.userPacket())
        // the connect rebuilt it once, as it did before the hold
        assertEquals(establishes + 1, phone.establishes)
    }

    @Test
    fun theUsersDisconnectDuringTheWaitEndsTheHold() {
        val gate = HeldGate()
        val phone = Phone(gate)
        val before = phone.snapshot()
        phone.tap(connect = true)
        assertEquals(Route.HELD, phone.userPacket())

        // the connecting tile's tap is the user's disconnect
        phone.tap(connect = false)
        phone.runCommands()
        assertEquals(before, phone.snapshot())

        // the gate's later answer connects nothing
        gate.decide(blocked = false)
        phone.runCommands()
        assertEquals(before, phone.snapshot())
    }

    @Test
    fun aStartAdmittedAtOnceIsCapturedBeforeTheDeviceHasItsDestination() {
        // a fresh balance: the connect is queued at the tap, and the tunnel
        // is established while the command applies the destination, not
        // after it (the tap to establish() no longer includes the command)
        val phone = Phone(AtOnceGate(StartGateValues.ADMITTED))
        phone.tap(connect = true)
        assertFalse(phone.connectEnabled)
        assertEquals(1, phone.establishes)
        assertEquals(Route.HELD, phone.userPacket())

        phone.runCommands()
        assertEquals(Route.TUNNEL, phone.userPacket())
        assertEquals(1, phone.establishes)
        assertEquals(1, phone.heldFlowStarts)
    }

    @Test
    fun aConnectThatFailsEndsTheHold() {
        val phone = Phone(AtOnceGate(StartGateValues.ADMITTED))
        val before = phone.snapshot()
        phone.connectFails = true
        phone.tap(connect = true)
        assertEquals(Route.HELD, phone.userPacket())

        phone.runCommands()
        assertEquals(before, phone.snapshot())
    }

    @Test
    fun aStalledConnectStaysHeld() {
        // past the stall bound the surfaces read the sdk again, but the
        // command still runs and the connect is still the user's
        val phone = Phone(AtOnceGate(StartGateValues.ADMITTED))
        var pendingWhileStalled: Boolean? = true
        var routeWhileStalled: Route? = null
        phone.duringConnect = {
            phone.stallPasses()
            pendingWhileStalled = phone.commands.pending(phone.device)
            phone.reconcile()
            routeWhileStalled = phone.userPacket()
        }
        phone.tap(connect = true)
        phone.runCommands()
        assertNull(pendingWhileStalled)
        assertEquals(Route.HELD, routeWhileStalled)
        assertEquals(Route.TUNNEL, phone.userPacket())
    }

    @Test
    fun theTunnelIntent() {
        // nothing asked: the device's connection alone
        assertEquals(ConnectTunnelIntent(connectRequested = false, held = false), connectTunnelIntent(false, false, false))
        assertEquals(ConnectTunnelIntent(connectRequested = true, held = false), connectTunnelIntent(false, true, false))
        // asked, no destination yet: held, with the kill switch off
        assertEquals(ConnectTunnelIntent(connectRequested = true, held = true), connectTunnelIntent(true, false, false))
        // with the kill switch on the device drops the packets itself: the
        // kill switch's tunnel, unchanged
        assertEquals(ConnectTunnelIntent(connectRequested = false, held = false), connectTunnelIntent(true, false, true))
        // the destination is set: the packet flow carries it
        assertEquals(ConnectTunnelIntent(connectRequested = true, held = false), connectTunnelIntent(true, true, false))
        assertEquals(ConnectTunnelIntent(connectRequested = true, held = false), connectTunnelIntent(true, true, true))
    }

    private fun configuration(
        connectRequested: Boolean = true,
        held: Boolean = false,
        excludedAppIds: Set<String> = emptySet(),
    ) = VpnPacketFlowConfiguration(
        offline = false,
        connected = false,
        killSwitch = false,
        connectRequested = connectRequested,
        includedAppIds = emptySet(),
        excludedAppIds = excludedAppIds,
        dnsIpv4s = listOf("65.49.70.65"),
        clientIpv4 = "10.79.2.150",
        dnsIpv6s = listOf("2001:db8::65:49:70:65"),
        clientIpv6 = "fd00:7572:6e65:1::2",
        held = held,
    )

    @Test
    fun theTunnelSteps() {
        val held = configuration(held = true)
        val connecting = configuration()
        // nothing up: establish, held or not
        assertEquals(VpnTunnelStep.ESTABLISH, vpnTunnelStep(false, false, null, held))
        assertEquals(VpnTunnelStep.ESTABLISH, vpnTunnelStep(false, false, held, connecting))
        // the held interface, still held
        assertEquals(VpnTunnelStep.NONE, vpnTunnelStep(false, true, held, held))
        // the destination came: the flow starts on the held interface
        assertEquals(VpnTunnelStep.START_HELD_FLOW, vpnTunnelStep(false, true, held, connecting))
        // something else changed with it: a new interface
        assertEquals(
            VpnTunnelStep.ESTABLISH,
            vpnTunnelStep(false, true, held, configuration(excludedAppIds = setOf("com.example.excluded"))),
        )
        // the refusal: the provide-only tunnel again
        assertEquals(VpnTunnelStep.ESTABLISH, vpnTunnelStep(false, true, held, configuration(connectRequested = false)))
        // a flow that runs is held again only by a new interface
        assertEquals(VpnTunnelStep.ESTABLISH, vpnTunnelStep(true, false, connecting, held))
        assertEquals(VpnTunnelStep.NONE, vpnTunnelStep(true, false, connecting, connecting))
        // the held interface is the connect's capture mode, never escape
        assertEquals(VpnPacketFlowMode.DENYLIST, held.packetFlowMode)
    }

    @Test
    fun theServiceRunsForTheConnectFromTheTap() {
        assertFalse(vpnServiceWanted(systemAlwaysOn = false, connectCaptureRequested = false, deviceRequiresVpn = false))
        assertTrue(vpnServiceWanted(systemAlwaysOn = false, connectCaptureRequested = true, deviceRequiresVpn = false))
        assertTrue(vpnServiceWanted(systemAlwaysOn = false, connectCaptureRequested = false, deviceRequiresVpn = true))
        assertTrue(vpnServiceWanted(systemAlwaysOn = true, connectCaptureRequested = false, deviceRequiresVpn = false))
    }

    /**
     * The first connect asks for Android's VPN consent. A start that only
     * holds a wait on the gate does not ask: with no consent nothing can be
     * captured, and a refused start shows the upgrade screen with no VPN
     * request before it. The connect the gate admits asks, as before.
     */
    @Test
    fun aStartThatOnlyHoldsTheWaitAsksNoConsent() {
        assertTrue(vpnStartHoldOnly(startWaiting = true, connectRequested = false, systemAlwaysOn = false, deviceRequiresVpn = false))
        // the admitted connect is queued: it asks
        assertFalse(vpnStartHoldOnly(startWaiting = false, connectRequested = true, systemAlwaysOn = false, deviceRequiresVpn = false))
        assertFalse(vpnStartHoldOnly(startWaiting = true, connectRequested = true, systemAlwaysOn = false, deviceRequiresVpn = false))
        // the app's own starts ask as they did
        assertFalse(vpnStartHoldOnly(startWaiting = true, connectRequested = false, systemAlwaysOn = false, deviceRequiresVpn = true))
        assertFalse(vpnStartHoldOnly(startWaiting = true, connectRequested = false, systemAlwaysOn = true, deviceRequiresVpn = false))
        assertFalse(vpnStartHoldOnly(startWaiting = false, connectRequested = false, systemAlwaysOn = false, deviceRequiresVpn = true))
    }
}
