package com.bringyour.network

import android.content.pm.PackageManager
import android.net.Network
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * A VpnTunnelBuilder for the JVM tests: it records every call in order, keeps
 * what each call configured, and holds the VpnService.Builder contract the
 * tunnel's routes depend on (API 35), so configureVpnTunnel and
 * configureVpnAlwaysOnGuard run against it exactly as against the platform's
 * builder:
 *   - addRoute requires a network address (no host bits) and refuses
 *     loopback; excludeRoute's IpPrefix zeroes host bits first; both enforce
 *     the family's prefix bounds;
 *   - excludeRoute exists from API 33 and setMetered from API 29, so an
 *     earlier call fails as it would on such a device;
 *   - addAllowedApplication and addDisallowedApplication throw
 *     NameNotFoundException for a package that is not installed;
 *   - addAddress and addDnsServer refuse loopback and the unspecified address.
 *
 * A destination is captured when an added route claims it and no excluded
 * (throw) route at least as specific takes it back out: the kernel's longest
 * prefix match over the VPN's routes.
 */
internal class RecordingVpnTunnelBuilder(
    private val apiLevel: Int,
    private val installedPackageNames: Set<String>,
) : VpnTunnelBuilder {
    val calls = mutableListOf<String>()
    var sessionName: String? = null
    var mtu: Int? = null
    var blocking: Boolean? = null
    var underlyingNetworksSet = false
    var metered: Boolean? = null
    val allowedPackageNames = mutableListOf<String>()
    val disallowedPackageNames = mutableListOf<String>()
    val families = mutableListOf<VpnAddressFamily>()
    val addresses = mutableListOf<VpnRoute>()
    val dnsServers = mutableListOf<String>()
    val addedRoutes = mutableListOf<VpnRoute>()
    val excludedRoutes = mutableListOf<VpnRoute>()

    override fun setSession(session: String) {
        calls += "setSession $session"
        sessionName = session
    }

    override fun setMtu(mtu: Int) {
        calls += "setMtu $mtu"
        this.mtu = mtu
    }

    override fun setBlocking(blocking: Boolean) {
        calls += "setBlocking $blocking"
        this.blocking = blocking
    }

    override fun setUnderlyingNetworks(networks: Array<Network>?) {
        calls += "setUnderlyingNetworks ${if (networks == null) "null" else networks.size}"
        underlyingNetworksSet = true
    }

    override fun addAllowedApplication(packageName: String) {
        calls += "addAllowedApplication $packageName"
        if (packageName !in installedPackageNames) {
            throw PackageManager.NameNotFoundException(packageName)
        }
        allowedPackageNames += packageName
    }

    override fun addDisallowedApplication(packageName: String) {
        calls += "addDisallowedApplication $packageName"
        if (packageName !in installedPackageNames) {
            throw PackageManager.NameNotFoundException(packageName)
        }
        disallowedPackageNames += packageName
    }

    override fun setMetered(metered: Boolean) {
        calls += "setMetered $metered"
        if (apiLevel < 29) {
            throw NoSuchMethodError("VpnService.Builder.setMetered needs API 29, this is $apiLevel")
        }
        this.metered = metered
    }

    override fun allowFamily(family: VpnAddressFamily) {
        calls += "allowFamily $family"
        families += family
    }

    override fun addAddress(address: String, prefixLength: Int) {
        calls += "addAddress $address/$prefixLength"
        val inetAddress = literal(address)
        require(!inetAddress.isLoopbackAddress && !inetAddress.isAnyLocalAddress) { "Bad address" }
        require(prefixLength in 0..bits(inetAddress)) { "Bad prefixLength" }
        addresses += VpnRoute(inetAddress.hostAddress!!, prefixLength)
    }

    override fun addDnsServer(address: String) {
        calls += "addDnsServer $address"
        val inetAddress = literal(address)
        require(!inetAddress.isLoopbackAddress && !inetAddress.isAnyLocalAddress) { "Bad address" }
        dnsServers += inetAddress.hostAddress!!
    }

    override fun addRoute(address: String, prefixLength: Int) {
        calls += "addRoute $address/$prefixLength"
        addCheckedRoute(literal(address), prefixLength)
    }

    override fun addRoute(address: InetAddress, prefixLength: Int) {
        calls += "addRoute ${address.hostAddress}/$prefixLength"
        addCheckedRoute(address, prefixLength)
    }

    /** Builder.addRoute's checks: a network address, not loopback, in the family's bounds. */
    private fun addCheckedRoute(address: InetAddress, prefixLength: Int) {
        val network = networkAddress(address, prefixLength)
        require(address == network) { "Bad address" }
        require(!network.isLoopbackAddress) { "Bad address" }
        addedRoutes += VpnRoute(network.hostAddress!!, prefixLength)
    }

    override fun excludeRoute(address: InetAddress, prefixLength: Int) {
        calls += "excludeRoute ${address.hostAddress}/$prefixLength"
        if (apiLevel < 33) {
            throw NoSuchMethodError("VpnService.Builder.excludeRoute needs API 33, this is $apiLevel")
        }
        // IpPrefix zeroes the host bits before the builder's own checks
        val network = networkAddress(address, prefixLength)
        require(!network.isLoopbackAddress) { "Bad address" }
        excludedRoutes += VpnRoute(network.hostAddress!!, prefixLength)
    }

    /** Whether the routes take `address` (a numeric literal) into the tunnel. */
    fun captures(address: String): Boolean {
        val added = addedRoutes.filter { VpnRouteFixtures.contains(it, address) }.maxOfOrNull { it.prefixLength }
        val excluded = excludedRoutes.filter { VpnRouteFixtures.contains(it, address) }.maxOfOrNull { it.prefixLength }
        return added != null && (excluded == null || excluded < added)
    }

    /** The added routes of one family, as "address/length", in call order. */
    fun addedRouteTexts(ipv6: Boolean): List<String> =
        addedRoutes.filter { it.address.contains(':') == ipv6 }.map { "${it.address}/${it.prefixLength}" }

    /** The excluded routes, as "address/length", in call order. */
    fun excludedRouteTexts(): List<String> = excludedRoutes.map { "${it.address}/${it.prefixLength}" }

    /**
     * A numeric literal only: the builder's string overloads never look up a
     * name, so anything else is refused before InetAddress sees it.
     */
    private fun literal(address: String): InetAddress {
        val ipv4 = Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(address)
        val ipv6 = address.contains(':') && Regex("""[0-9a-fA-F:.]+""").matches(address)
        require(ipv4 || ipv6) { "Bad address: $address" }
        return InetAddress.getByName(address)
    }

    private fun bits(address: InetAddress): Int = when (address) {
        is Inet4Address -> 32
        is Inet6Address -> 128
        else -> throw IllegalArgumentException("Unsupported family")
    }

    /** IpPrefix's normalization: host bits zeroed, the length checked against the family. */
    private fun networkAddress(address: InetAddress, prefixLength: Int): InetAddress {
        require(prefixLength in 0..bits(address)) { "Bad prefixLength" }
        val bytes = address.address
        for (index in bytes.indices) {
            val prefixBits = (prefixLength - index * 8).coerceIn(0, 8)
            bytes[index] = (bytes[index].toInt() and (0xff shl (8 - prefixBits))).toByte()
        }
        return InetAddress.getByAddress(bytes)
    }
}
