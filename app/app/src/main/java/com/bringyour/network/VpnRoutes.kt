package com.bringyour.network

import java.net.InetAddress

/**
 * The tunnel's routes as the VPN builder takes them. The sdk owns the one list
 * of local destinations the tunnel never captures (the private networks, the
 * shared address space, link-local, multicast and broadcast;
 * tunnel_local_routes.go) and hands it out as "address/length" strings: the
 * excluded routes (Sdk.getTunnelExcludedRoutesIpv4/Ipv6) and their exact
 * complement, the capture routes (Sdk.getTunnelCaptureRoutesIpv4/Ipv6). This
 * file only turns those strings into routes; configureVpnTunnel
 * (VpnTunnelBuilder.kt) installs them.
 *
 * Pure (no Android runtime) and strict: an address is a numeric literal and is
 * never looked up as a name, which on the main thread would be network I/O.
 * The sdk's lists are constant and canonical, so anything else is a
 * programming error and throws IllegalArgumentException instead of silently
 * dropping a route.
 */
internal data class VpnRoute(val address: String, val prefixLength: Int) {

    /** The address as the builder takes it, from its literal's bytes. */
    fun inetAddress(): InetAddress =
        InetAddress.getByAddress(requireNotNull(vpnAddressBytes(address)) { "bad route address: $address" })
}

/** The sdk's "address/length" prefixes as routes, in the sdk's order. */
internal fun vpnRoutes(prefixes: List<String>): List<VpnRoute> = prefixes.map { vpnRoute(it) }

/**
 * One "address/length" prefix as a route: a numeric IPv4 or IPv6 literal, a
 * decimal length within its family, and no host bits set, since the builder
 * refuses a route whose address is not the network address.
 */
internal fun vpnRoute(prefix: String): VpnRoute {
    val slash = prefix.indexOf('/')
    require(0 < slash) { "bad route: $prefix" }
    val address = prefix.substring(0, slash)
    val lengthText = prefix.substring(slash + 1)
    val bytes = vpnAddressBytes(address)
    require(bytes != null) { "bad route address: $prefix" }
    require(lengthText.length in 1..3 && lengthText.all { it in '0'..'9' }) { "bad route length: $prefix" }
    val prefixLength = lengthText.toInt()
    require(prefixLength <= bytes.size * 8) { "bad route length: $prefix" }
    for (bit in prefixLength until bytes.size * 8) {
        require(bytes[bit / 8].toInt() and (0x80 ushr (bit % 8)) == 0) { "bad route host bits: $prefix" }
    }
    return VpnRoute(address, prefixLength)
}

/**
 * The 4 bytes of a dotted-quad IPv4 literal or the 16 bytes of an IPv6
 * literal, or null for anything else. Only the plain forms parse: decimal
 * octets without leading zeros, and hex groups with at most one "::", no zone,
 * no embedded dotted quad and no IPv4-mapped address (which the platform would
 * hand back as IPv4).
 */
internal fun vpnAddressBytes(address: String): ByteArray? {
    val ipv4Parts = address.split('.')
    if (ipv4Parts.size == 4) {
        val bytes = ByteArray(4)
        for ((i, part) in ipv4Parts.withIndex()) {
            if (part.length !in 1..3 || !part.all { it in '0'..'9' } || (1 < part.length && part[0] == '0')) {
                return null
            }
            val octet = part.toInt()
            if (255 < octet) {
                return null
            }
            bytes[i] = octet.toByte()
        }
        return bytes
    }
    if (!address.contains(':') || !address.all { it == ':' || it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
        return null
    }
    val halves = address.split("::")
    if (2 < halves.size) {
        return null
    }
    val groupLists = halves.map { half ->
        if (half.isEmpty()) {
            listOf()
        } else {
            half.split(':').map { group ->
                if (group.length !in 1..4) {
                    return null
                }
                group.toInt(16)
            }
        }
    }
    val groupCount = groupLists.sumOf { it.size }
    // "::" stands for at least one zero group; without it all eight are written
    if (if (halves.size == 2) 7 < groupCount else groupCount != 8) {
        return null
    }
    val tailGroups = if (halves.size == 2) groupLists.last() else listOf()
    val groups = groupLists.first() + List(8 - groupCount) { 0 } + tailGroups
    val bytes = ByteArray(16)
    for ((i, group) in groups.withIndex()) {
        bytes[2 * i] = (group ushr 8).toByte()
        bytes[2 * i + 1] = group.toByte()
    }
    val ipv4Mapped = (0 until 10).all { bytes[it].toInt() == 0 } &&
        bytes[10].toInt() == -1 && bytes[11].toInt() == -1
    if (ipv4Mapped) {
        return null
    }
    return bytes
}
