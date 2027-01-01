package com.bringyour.network

import android.net.Network
import android.os.Build
import java.net.InetAddress

/*
 * The tunnel's VpnService.Builder configuration as pure functions: everything
 * MainService asks of the builder before establish(), for the packet flow
 * (configureVpnTunnel) and for the Always-on sign-in guard
 * (configureVpnAlwaysOnGuard). They call the builder through VpnTunnelBuilder,
 * which MainService adapts 1:1 onto the real VpnService.Builder, so the JVM
 * tests run the same code against a builder that records every call. No
 * Android runtime and no sdk call is made here: the sdk's route lists, the
 * MTU and the IPv6 prefix length come in as values, and the API level is the
 * caller's Build.VERSION.SDK_INT.
 *
 * The routes come from the sdk's one list of local destinations the tunnel
 * never captures (sdk tunnel_local_routes.go): the private networks, the
 * shared address space, link-local, multicast and broadcast of both families
 * stay on the native network in every capturing mode and in the Always-on
 * guard, so the lan (router, printers, casting, a nas) stays reachable. DNS is
 * unaffected: the sdk's resolver stand-ins and the guard's documentation
 * resolvers are inside the capture routes.
 */

// The pre-unlock guard has no exit and never hands packets to the sdk, so it
// must not load gomobile merely to ask for the normal data tunnel MTU. 1280 is
// conservative for IPv4 and the IPv6 minimum.
internal const val ALWAYS_ON_GUARD_MTU = 1280

/**
 * IPv4 used to establish the tunnel when the sdk has not handed back a tunnel
 * address, so a tunnel is always built (fail-closed). TEST-NET-1
 * (192.0.2.0/24) is reserved documentation space. With capture routes it is a
 * blocking blackhole; with no routes (escape) it routes nothing.
 */
internal const val ESCAPE_FALLBACK_ADDRESS = "192.0.2.1"

/**
 * The IPv6 counterpart of ESCAPE_FALLBACK_ADDRESS: used when the sdk has not
 * handed back an IPv6 tunnel address, so the IPv6 half is always built too.
 * 2001:db8::/32 is reserved documentation space (RFC 3849). With the capture
 * route it is a blocking blackhole for IPv6; in escape mode no IPv6 address is
 * added at all.
 */
internal const val ESCAPE_FALLBACK_ADDRESS_IPV6 = "2001:db8::1"

/** An address family, as VpnService.Builder.allowFamily takes it (AF_INET, AF_INET6). */
internal enum class VpnAddressFamily {
    IPV4,
    IPV6,
}

/**
 * The VpnService.Builder methods the tunnel uses, one for one. excludeRoute
 * takes the prefix's address and length; the adapter builds the IpPrefix.
 * addAllowedApplication and addDisallowedApplication throw
 * PackageManager.NameNotFoundException for a package that is not installed,
 * as the builder does.
 */
internal interface VpnTunnelBuilder {
    fun setSession(session: String)
    fun setMtu(mtu: Int)
    fun setBlocking(blocking: Boolean)
    fun setUnderlyingNetworks(networks: Array<Network>?)
    fun addAllowedApplication(packageName: String)
    fun addDisallowedApplication(packageName: String)
    /** API 29+ */
    fun setMetered(metered: Boolean)
    fun allowFamily(family: VpnAddressFamily)
    fun addAddress(address: String, prefixLength: Int)
    fun addDnsServer(address: String)
    fun addRoute(address: String, prefixLength: Int)
    fun addRoute(address: InetAddress, prefixLength: Int)
    /** API 33+ */
    fun excludeRoute(address: InetAddress, prefixLength: Int)
}

/**
 * The sdk's route lists the tunnel installs, as "address/length" prefixes in
 * the sdk's order: Sdk.getTunnelExcludedRoutesIpv4 (API 33+, excluded from the
 * default route), Sdk.getTunnelCaptureRoutesIpv4 (below 33, its exact
 * complement) and Sdk.getTunnelCaptureRoutesIpv6 (every API). IPv6 takes the
 * capture routes everywhere, so the sdk's excluded IPv6 list is not needed.
 */
internal data class VpnTunnelRouteLists(
    val excludedRoutesIpv4: List<String>,
    val captureRoutesIpv4: List<String>,
    val captureRoutesIpv6: List<String>,
)

/**
 * Configures the packet flow's builder for one configuration. ESCAPE (up
 * purely for provide, offline or with no live exit) keeps the tunnel
 * established for the tunnel owner alone and adds no routes, no DNS and no
 * IPv6 address, so Android points nothing at it: every app (the tunnel owner
 * included) keeps its native network and DNS. Every other mode captures both
 * families and installs the tunnel's DNS.
 */
internal fun configureVpnTunnel(
    builder: VpnTunnelBuilder,
    configuration: VpnPacketFlowConfiguration,
    apiLevel: Int,
    mtu: Int,
    ipv4PrefixLength: Int,
    ipv6PrefixLength: Int,
    routes: VpnTunnelRouteLists,
    packageName: String,
) {
    builder.setSession("URnetwork")
    // Matches connect's provider packetizer and keeps one encrypted tunnel
    // packet within H3's single-DATAGRAM payload ceiling.
    builder.setMtu(mtu)
    builder.setBlocking(false)
    builder.setUnderlyingNetworks(null)

    // Routing mode is a pure decision so the fail-closed/escape path is
    // unit-testable without an Android runtime. The owner is the one app
    // inside the ESCAPE tunnel: MainApplication tracks the physical default
    // with a VPN-blind callback, not the per-app default. The same mode
    // decides whether Always-on holds its guard instead.
    val mode = configuration.packetFlowMode
    when (mode) {
        VpnPacketFlowMode.ESCAPE -> {
            // the owner alone: with no app rule every app is in the tunnel,
            // and Android then refuses an app that ties its connection to one
            // network (Network.bindSocket, bindProcessToNetwork), with or
            // without a route here. Wireless Android Auto ties its connection
            // to the car's Wi-Fi that way, as apps for cameras and home
            // devices do. Routes and DNS below are only for non-escape modes,
            // so nothing is captured
            builder.addAllowedApplication(packageName)
        }
        VpnPacketFlowMode.PER_APP_ALLOWLIST -> {
            // per-app inclusions take precedence: allowlist mode, only the
            // included apps use the tunnel. tunnelAppsOf sanitizes the VPN
            // owner before this mode decision, so a stale self-only rule
            // cannot create an empty Android UID set.
            var allowsAnApp = false
            for (includedPackageName in configuration.includedAppIds) {
                try {
                    builder.addAllowedApplication(includedPackageName)
                    allowsAnApp = true
                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                }
            }
            // every included app was removed since the installed apps were
            // read: the empty set puts every app in the tunnel until the next
            // read, and the tunnel owner must stay out of its own tunnel
            if (!allowsAnApp) builder.addDisallowedApplication(packageName)
        }
        VpnPacketFlowMode.DENYLIST -> {
            // denylist mode: everything not the tunnel owner uses the tunnel,
            // except the plan's bypass apps (the user's, and the defaults the
            // sdk added as rules)
            builder.addDisallowedApplication(packageName)
            for (excludedPackageName in configuration.excludedAppIds) {
                try {
                    builder.addDisallowedApplication(excludedPackageName)
                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                }
            }
        }
    }
    if (apiLevel >= Build.VERSION_CODES.Q) {
        builder.setMetered(false)
    }

    when (configuration.ipv6Policy) {
        VpnIpv6Policy.CAPTURE -> {
            // For CAPTURE modes (allowlist/denylist): the IPv6 half is
            // configured below exactly like the IPv4 half (address, ::/0
            // minus the local scopes, DNS), so IPv6 rides the tunnel and
            // fails closed with the kill switch. The ESCAPE path adds no IPv6
            // address or route: every app keeps its native IPv6.
        }
    }

    val isEscape = mode == VpnPacketFlowMode.ESCAPE
    // Always establish a tunnel, even when the sdk has not handed back a
    // tunnel address. Without an address builder.establish() throws and the
    // catch retains the previous interface, or with no prior interface leaves
    // no TUN at all. For a kill-switch or connected state that fails open
    // (traffic to the ISP in the clear). A fixed documentation address (the
    // class the always-on guard uses) is the fail-closed fallback: with
    // capture routes it is a blocking blackhole; with no routes (escape) it
    // routes nothing.
    val tunnelAddress = configuration.clientIpv4 ?: ESCAPE_FALLBACK_ADDRESS
    val tunnelAddressIpv6 = configuration.clientIpv6 ?: ESCAPE_FALLBACK_ADDRESS_IPV6
    if (isEscape) {
        // Escaping: allow both families. The owner is in scope, so without
        // allowFamily(AF_INET6) the unconfigured IPv6 family would be blocked
        // for it. IPv4 address only, no IPv6 address, no routes, no DNS:
        // Android routes nothing into it and every app keeps its native
        // network and DNS.
        builder.allowFamily(VpnAddressFamily.IPV4)
        builder.allowFamily(VpnAddressFamily.IPV6)
    } else {
        // Capturing: both families are configured on the tunnel below.
        builder.allowFamily(VpnAddressFamily.IPV4)
        builder.allowFamily(VpnAddressFamily.IPV6)
    }
    builder.addAddress(tunnelAddress, ipv4PrefixLength)
    if (!isEscape) {
        // DNS from the sdk device (see MainService's tunnelDnsServers). It must
        // be a distinct address routed through the TUN: Android locally
        // terminates packets addressed to the tunnel address before PacketFlow
        // can hand them to UpgradeMux.
        for (dnsIpv4 in configuration.dnsIpv4s) {
            builder.addDnsServer(dnsIpv4)
        }
        // the IPv6 half: the sdk's ULA tunnel address on its /64, and the IPv6
        // DNS stand-in, distinct from the address for the same
        // local-termination reason as IPv4
        builder.addAddress(tunnelAddressIpv6, ipv6PrefixLength)
        for (dnsIpv6 in configuration.dnsIpv6s) {
            builder.addDnsServer(dnsIpv6)
        }
        addVpnRoutes(builder, apiLevel, routes)
        // the network's own devices, each inside a local destination that is
        // left out above: the more specific route is the one Android takes,
        // and of two for the same prefix the last. A prefix that isn't one is
        // left out, since it must not cost the whole tunnel
        for (prefix in configuration.bridgeRoutes) {
            val route = try {
                vpnRoute(prefix)
            } catch (_: IllegalArgumentException) {
                continue
            }
            builder.addRoute(route.inetAddress(), route.prefixLength)
        }
    }
}

/**
 * Configures the Always-on authentication guard's builder. Android can start
 * an Always-on VPN before the user has signed in (or keep it selected after
 * logout); the guard is a real dual-stack interface with a documentation
 * resolver and no exit, so internet traffic is intentionally fail-closed until
 * a device is restored. Its routes are the capturing modes' routes, on the
 * same per-API mechanism, so the local network (the sdk's local destinations,
 * the shared address space included) stays reachable while signed out (owner
 * decision, 2026-12-05). The guard's resolvers are inside the capture routes.
 * The VPN app itself is excluded so sign-in and provider discovery can recover
 * the session.
 *
 * The guard also runs before first unlock, where no sdk object may be loaded,
 * so it reads nothing from the sdk: MainService passes the compiled copy of
 * the sdk's lists (VpnLocalRoutes).
 */
internal fun configureVpnAlwaysOnGuard(
    builder: VpnTunnelBuilder,
    apiLevel: Int,
    packageName: String,
    routes: VpnTunnelRouteLists,
) {
    builder.setSession("URnetwork — sign in required")
    builder.setMtu(ALWAYS_ON_GUARD_MTU)
    builder.setBlocking(false)
    builder.setUnderlyingNetworks(null)
    builder.addDisallowedApplication(packageName)
    builder.addAddress("192.0.2.1", 32)
    builder.addDnsServer("192.0.2.2")
    // the IPv6 half of the guard, so lockdown blackholes IPv6 too instead of
    // leaving the family unconfigured and bypassing
    builder.addAddress(ESCAPE_FALLBACK_ADDRESS_IPV6, 128)
    builder.addDnsServer("2001:db8::2")
    addVpnRoutes(builder, apiLevel, routes)
    if (apiLevel >= Build.VERSION_CODES.Q) {
        builder.setMetered(false)
    }
}

/**
 * The tunnel's routes for one API level, the same for the capturing modes and
 * the guard: from API 33 the IPv4 default route minus the sdk's excluded
 * routes, before 33 their exact complement (no excludeRoute there), and the
 * IPv6 complement on every API. Loopback is not carved out: ::1 lives in the
 * kernel's local table, which is looked up before any VPN route, so ::/1 never
 * captures it.
 */
private fun addVpnRoutes(builder: VpnTunnelBuilder, apiLevel: Int, routes: VpnTunnelRouteLists) {
    if (Build.VERSION_CODES.TIRAMISU <= apiLevel) {
        builder.addRoute("0.0.0.0", 0)
        for (route in vpnRoutes(routes.excludedRoutesIpv4)) {
            builder.excludeRoute(route.inetAddress(), route.prefixLength)
        }
    } else {
        // no excludeRoute before API 33: the exact complement instead
        for (route in vpnRoutes(routes.captureRoutesIpv4)) {
            builder.addRoute(route.inetAddress(), route.prefixLength)
        }
    }
    for (route in vpnRoutes(routes.captureRoutesIpv6)) {
        builder.addRoute(route.inetAddress(), route.prefixLength)
    }
}
