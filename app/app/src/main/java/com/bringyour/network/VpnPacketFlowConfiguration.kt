package com.bringyour.network

/**
 * Complete material state used to establish an Android VPN packet flow.
 *
 * Keeping the desired and applied states as immutable snapshots prevents a
 * listener from marking a DNS, split, address, or connectivity change applied
 * before Builder.establish() has actually succeeded.
 */
internal data class VpnPacketFlowConfiguration(
    val offline: Boolean,
    val connected: Boolean,
    // killSwitch = !device.routeLocal ("Allow local traffic when disconnected").
    // When on, the tunnel must capture/block even without an exit: that is the
    // feature, not a bug. connectRequested = device.connectEnabled: when the
    // user wants their own traffic tunneled, never escape on a transient
    // provider dip (intent does not flap; liveness does).
    val killSwitch: Boolean,
    val connectRequested: Boolean,
    val includedAppIds: Set<String>,
    val excludedAppIds: Set<String>,
    val dnsIpv4s: List<String>,
    val clientIpv4: String?,
    // the IPv6 half of the tunnel: its DNS servers and interface address, from
    // the sdk device like the IPv4 ones. null when the sdk handed back no
    // usable address; the builder then falls back to a documentation address
    // so the family still fails closed rather than leaking
    val dnsIpv6s: List<String>,
    val clientIpv6: String?,
    val ipv6Policy: VpnIpv6Policy = VpnIpv6Policy.CAPTURE,
    // The user's connect is held before the device has its destination
    // (connectTunnelIntent): the interface is established in its capture mode
    // and no packet flow reads it, so every captured packet waits unread in
    // it. A flow would hand them to a device with no destination, which sends
    // them out on the local route while route local is on. Once the device
    // has its destination the flow starts on this same interface
    // (vpnTunnelStep), with no second establish.
    val held: Boolean = false,
    // The uids of the included and excluded apps. Android resolves the names
    // to uids when the interface is established: an app removed and installed
    // again has the same name and a new uid, which that interface doesn't
    // know, so it is another configuration.
    val appUids: Map<String, Int> = emptyMap(),
    // the network's own devices and services, as "address/length" prefixes of
    // both families from the sdk (DeviceLocal.getBridgeRoutes). They have
    // private and shared addresses, which the tunnel otherwise leaves on the
    // native network. Empty in a network without Sidecar
    val bridgeRoutes: List<String> = emptyList(),
)

/**
 * The tunnel's part of the user's connect (connect CODESTYLE, "Connected apps
 * hold traffic until a provider is available": capture starts at Connect).
 * [connectRequested] goes to [VpnPacketFlowConfiguration.connectRequested]
 * and [held] to [VpnPacketFlowConfiguration.held].
 */
internal data class ConnectTunnelIntent(
    val connectRequested: Boolean,
    val held: Boolean,
)

/**
 * Decides [ConnectTunnelIntent]. Pure, so it is unit-testable without an
 * Android runtime.
 *
 * - `captureRequested`: a connect the user made that the device does not
 *   have yet: a start waiting on the sdk's start gate while it reads a stale
 *   balance (StartConnect.waiting), or a connect queued and not yet run
 *   (ConnectCommands.connectQueued).
 * - `connectEnabled`: the device has its destination (DeviceLocal's send
 *   route has its remote client), so the packets it is handed go to it.
 * - `killSwitch`: route local is off.
 *
 * With no destination the device sends a packet out on the local route while
 * route local is on (sdk DeviceLocal.sendPacket's local user nat), so with the
 * kill switch off a requested connect is held: the capture mode with no packet
 * flow. With the kill switch on the device drops those packets itself, and the
 * tunnel stays the one the kill switch already runs.
 */
internal fun connectTunnelIntent(
    captureRequested: Boolean,
    connectEnabled: Boolean,
    killSwitch: Boolean,
): ConnectTunnelIntent {
    val held = captureRequested && !connectEnabled && !killSwitch
    return ConnectTunnelIntent(connectRequested = connectEnabled || held, held = held)
}

/** What MainService does to reach a configuration; see [vpnTunnelStep]. */
internal enum class VpnTunnelStep {
    /** The interface up is the one wanted. */
    NONE,
    /** A new interface: Builder.establish() for the wanted configuration. */
    ESTABLISH,
    /**
     * The held interface is the one wanted, now with its packet flow: the
     * flow starts on it, with no establish.
     */
    START_HELD_FLOW,
}

/**
 * Decides the step from what is up (a packet flow, or a held interface, with
 * the configuration applied) to [desired]. Pure, so it is unit-testable
 * without an Android runtime. A held interface was established with the
 * configuration the connect wants, so when the device gets its destination
 * and nothing else changed but the network going away or coming back
 * ([vpnPacketFlowNeedsRebuild]), the flow starts on it. That saves a second
 * establish on the path from the user's Connect to their traffic flowing.
 */
internal fun vpnTunnelStep(
    packetFlowActive: Boolean,
    heldTunnelUp: Boolean,
    applied: VpnPacketFlowConfiguration?,
    desired: VpnPacketFlowConfiguration,
): VpnTunnelStep = when {
    heldTunnelUp && applied != null && applied.held && !desired.held &&
        applied.packetFlowMode == desired.packetFlowMode &&
        applied.copy(held = false, offline = desired.offline) == desired -> VpnTunnelStep.START_HELD_FLOW
    vpnPacketFlowNeedsRebuild(packetFlowActive || heldTunnelUp, applied, desired) -> VpnTunnelStep.ESTABLISH
    else -> VpnTunnelStep.NONE
}

/**
 * The tunnel is dual-stack: in the capture modes it advertises the IPv6
 * address, the ::/0 route (minus the sdk's local destinations: link-local,
 * unique local and multicast) and the IPv6 DNS servers exactly as it does for
 * IPv4, so IPv6 traffic rides the tunnel and, with the kill switch, fails
 * closed instead of leaking around it. Escape mode adds nothing for either
 * family.
 */
internal enum class VpnIpv6Policy {
    CAPTURE,
}

/**
 * Which routing policy to apply when building the VPN packet flow.
 *
 * ESCAPE keeps the tunnel technically up (so provide stays armed) for this app
 * alone, so no other app is in it: used when the tunnel is up only to provide,
 * with no connect requested and the kill switch off, while the device is
 * offline or has no live provider exit. Other apps are then not captured into
 * a tunnel that has no working egress, which would blackhole their DNS and
 * connectivity.
 */
internal enum class VpnPacketFlowMode {
    ESCAPE,
    PER_APP_ALLOWLIST,
    DENYLIST,
}

/**
 * Decides the routing mode from the tunnel config. Pure, so it is
 * unit-testable without an Android runtime.
 *
 * A requested connect and the kill switch capture with or without a network
 * (connect CODESTYLE, "Tunnel edge cases": with no usable network the session
 * is kept and traffic is held). [offline] changes only a tunnel that nobody
 * asked to capture: it follows Android's network callbacks, which the capture
 * must not depend on.
 */
internal fun vpnPacketFlowMode(
    offline: Boolean,
    connected: Boolean,
    killSwitch: Boolean,
    connectRequested: Boolean,
    includedAppIds: Set<String>,
): VpnPacketFlowMode = when {
    // Escape only when the tunnel is up purely for provide (no kill switch,
    // no connect intent, and no network or no live exit). In every other case
    // the user asked for capture (kill switch) or for their traffic to be held
    // (connect, from the tap: connectTunnelIntent): those must not escape, or
    // they leak to the ISP in the clear.
    !killSwitch && !connectRequested && (offline || !connected) -> VpnPacketFlowMode.ESCAPE
    includedAppIds.isNotEmpty() -> VpnPacketFlowMode.PER_APP_ALLOWLIST
    else -> VpnPacketFlowMode.DENYLIST
}

/** The routing mode this configuration builds; see [vpnPacketFlowMode]. */
internal val VpnPacketFlowConfiguration.packetFlowMode: VpnPacketFlowMode
    get() = vpnPacketFlowMode(
        offline = offline,
        connected = connected,
        killSwitch = killSwitch,
        connectRequested = connectRequested,
        includedAppIds = includedAppIds,
    )

/**
 * Whether [desired] needs a new interface. The network going away or coming
 * back is no reason for one by itself: the builder reads
 * [VpnPacketFlowConfiguration.offline] only through the mode, so a tunnel that
 * captures before and after stays the interface it is.
 */
internal fun vpnPacketFlowNeedsRebuild(
    packetFlowActive: Boolean,
    applied: VpnPacketFlowConfiguration?,
    desired: VpnPacketFlowConfiguration,
): Boolean {
    if (!packetFlowActive || applied == null) return true
    return applied.packetFlowMode != desired.packetFlowMode ||
        applied.copy(offline = desired.offline) != desired
}

/**
 * Removes Android's unusable DNS-to-self destination. An address assigned by
 * VpnService.Builder.addAddress is installed in the kernel's local table, so a
 * query sent to it never appears on the TUN descriptor. The SDK normally emits
 * a distinct DnsUpgradeMaskAddress; this guard also protects older bindings and
 * a persisted custom mask that collides with the newly assigned address.
 */
internal fun vpnDnsServersForClient(
    clientIpv4: String?,
    deviceDnsIpv4s: List<String>,
    fallbackDnsIpv4s: List<String>,
): List<String> {
    return usableDnsServers(clientIpv4, deviceDnsIpv4s, fallbackDnsIpv4s, ::isIpv4Literal)
}

/**
 * vpnDnsServersForClient for the IPv6 half: only IPv6 literals, never the
 * assigned IPv6 tunnel address.
 */
internal fun vpnDnsServersIpv6ForClient(
    clientIpv6: String?,
    deviceDnsIpv6s: List<String>,
    fallbackDnsIpv6s: List<String>,
): List<String> {
    return usableDnsServers(clientIpv6, deviceDnsIpv6s, fallbackDnsIpv6s, ::isIpv6Literal)
}

private fun usableDnsServers(
    clientAddress: String?,
    deviceDnsServers: List<String>,
    fallbackDnsServers: List<String>,
    isLiteral: (String) -> Boolean,
): List<String> {
    fun usable(addresses: List<String>): List<String> {
        return addresses
            .map(String::trim)
            .filter { isLiteral(it) && it != clientAddress }
            .distinct()
    }

    return usable(deviceDnsServers).ifEmpty {
        usable(fallbackDnsServers)
    }
}

/**
 * Validate the IPv4 tunnel address at the platform boundary so a malformed or
 * future SDK value cannot make VpnService.Builder advertise the wrong family.
 */
internal fun vpnTunnelIpv4Address(address: String?): String? {
    val normalized = address?.trim() ?: return null
    return normalized.takeIf(::isIpv4Literal)
}

/** vpnTunnelIpv4Address for the IPv6 tunnel address: an IPv6 literal, or null. */
internal fun vpnTunnelIpv6Address(address: String?): String? {
    val normalized = address?.trim() ?: return null
    return normalized.takeIf(::isIpv6Literal)
}

/**
 * A native IPv6 literal without a zone: hex groups and colons only, parsed by
 * the platform without any name resolution, which the character check
 * guarantees. An IPv4-mapped address (::ffff:a.b.c.d) parses as IPv4 and is
 * rejected: it is not an address the IPv6 half of the tunnel can carry.
 */
private fun isIpv6Literal(address: String): Boolean {
    if (!address.contains(':') || address.contains('%') || address.contains('[')) {
        return false
    }
    if (!address.all { it == ':' || it == '.' || it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
        return false
    }
    return try {
        java.net.InetAddress.getByName(address) is java.net.Inet6Address
    } catch (_: Exception) {
        false
    }
}

private fun isIpv4Literal(address: String): Boolean {
    val parts = address.split('.', limit = 5)
    return parts.size == 4 && parts.all { part ->
        part.isNotEmpty() &&
            part.all(Char::isDigit) &&
            part.toIntOrNull()?.let { it in 0..255 } == true
    }
}
