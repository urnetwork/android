package com.bringyour.network

import java.io.File
import java.math.BigInteger
import java.net.InetAddress

/**
 * The sdk's four route lists (tunnel_local_routes.go) as the VPN builder
 * receives them, and a route-arithmetic oracle, for the JVM tests: the gomobile
 * library does not load on the JVM. VpnRoutesTest keeps these in step with
 * the sdk, in the sdk's order: the excluded lists against the sibling sdk's
 * source, the capture lists as the exact complement of the excluded lists in
 * address order. The sdk's cross-platform contract test reads these four lists
 * too, so they stay `val <name> = listOf(...)` of string literals.
 */
internal object VpnRouteFixtures {

    val excludedRoutesIpv4 = listOf(
        "10.0.0.0/8",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "100.64.0.0/10",
        "169.254.0.0/16",
        "224.0.0.0/4",
        "255.255.255.255/32",
    )

    val excludedRoutesIpv6 = listOf(
        "fe80::/10",
        "fc00::/7",
        "ff00::/8",
    )

    val captureRoutesIpv4 = listOf(
        "0.0.0.0/5", "8.0.0.0/7", "11.0.0.0/8", "12.0.0.0/6", "16.0.0.0/4", "32.0.0.0/3",
        "64.0.0.0/3", "96.0.0.0/6", "100.0.0.0/10", "100.128.0.0/9", "101.0.0.0/8",
        "102.0.0.0/7", "104.0.0.0/5", "112.0.0.0/4", "128.0.0.0/3", "160.0.0.0/5",
        "168.0.0.0/8", "169.0.0.0/9", "169.128.0.0/10", "169.192.0.0/11", "169.224.0.0/12",
        "169.240.0.0/13", "169.248.0.0/14", "169.252.0.0/15", "169.255.0.0/16", "170.0.0.0/7",
        "172.0.0.0/12", "172.32.0.0/11", "172.64.0.0/10", "172.128.0.0/9", "173.0.0.0/8",
        "174.0.0.0/7", "176.0.0.0/4", "192.0.0.0/9", "192.128.0.0/11", "192.160.0.0/13",
        "192.169.0.0/16", "192.170.0.0/15", "192.172.0.0/14", "192.176.0.0/12", "192.192.0.0/10",
        "193.0.0.0/8", "194.0.0.0/7", "196.0.0.0/6", "200.0.0.0/5", "208.0.0.0/4",
        "240.0.0.0/5", "248.0.0.0/6", "252.0.0.0/7", "254.0.0.0/8", "255.0.0.0/9",
        "255.128.0.0/10", "255.192.0.0/11", "255.224.0.0/12", "255.240.0.0/13", "255.248.0.0/14",
        "255.252.0.0/15", "255.254.0.0/16", "255.255.0.0/17", "255.255.128.0/18",
        "255.255.192.0/19", "255.255.224.0/20", "255.255.240.0/21", "255.255.248.0/22",
        "255.255.252.0/23", "255.255.254.0/24", "255.255.255.0/25", "255.255.255.128/26",
        "255.255.255.192/27", "255.255.255.224/28", "255.255.255.240/29",
        "255.255.255.248/30", "255.255.255.252/31", "255.255.255.254/32",
    )

    val captureRoutesIpv6 = listOf(
        "::/1", "8000::/2", "c000::/3", "e000::/4", "f000::/5", "f800::/6", "fe00::/9", "fec0::/10",
    )

    /** Whether `address` (a numeric literal of either family) is inside `route`. */
    fun contains(route: VpnRoute, address: String): Boolean {
        val routeBytes = InetAddress.getByName(route.address).address
        val addressBytes = InetAddress.getByName(address).address
        if (routeBytes.size != addressBytes.size) {
            return false
        }
        return network(routeBytes, route.prefixLength) == network(addressBytes, route.prefixLength)
    }

    /** The number of addresses `route` covers. */
    fun size(route: VpnRoute): BigInteger =
        BigInteger.ONE.shiftLeft(InetAddress.getByName(route.address).address.size * 8 - route.prefixLength)

    /**
     * `all` minus `exclusions` as aligned prefixes, by halving a route until
     * each half either misses every exclusion or is covered by one, low half
     * first, so the result is in address order like the sdk's capture lists.
     */
    fun complement(all: VpnRoute, exclusions: List<VpnRoute>): List<VpnRoute> {
        val bits = InetAddress.getByName(all.address).address.size * 8
        val result = mutableListOf<VpnRoute>()
        fun split(route: VpnRoute) {
            val routeBytes = InetAddress.getByName(route.address).address
            var containsExclusion = false
            for (exclusion in exclusions) {
                if (exclusion.prefixLength <= route.prefixLength && contains(exclusion, route.address)) {
                    return
                }
                if (route.prefixLength < exclusion.prefixLength && contains(route, exclusion.address)) {
                    containsExclusion = true
                }
            }
            if (!containsExclusion) {
                result += route
                return
            }
            val childLength = route.prefixLength + 1
            val highBytes = routeBytes.copyOf()
            val bit = bits - childLength
            val index = routeBytes.size - 1 - bit / 8
            highBytes[index] = (highBytes[index].toInt() or (1 shl (bit % 8))).toByte()
            split(VpnRoute(route.address, childLength))
            split(VpnRoute(InetAddress.getByAddress(highBytes).hostAddress!!, childLength))
        }
        split(all)
        return result.map { canonical(it) }
    }

    /** One spelling per route, so lists from different sources compare. */
    fun canonical(route: VpnRoute): VpnRoute =
        VpnRoute(InetAddress.getByName(route.address).hostAddress!!, route.prefixLength)

    /**
     * The sibling sdk's tunnel_local_routes.go: URNETWORK_SDK_SOURCE (a
     * directory), or the sdk checkout beside this repository. Null without one.
     */
    fun sdkRoutesSource(): File? {
        val candidates = mutableListOf<File>()
        System.getenv("URNETWORK_SDK_SOURCE")?.let { candidates += File(it, "tunnel_local_routes.go") }
        // gradle runs unit tests from the module directory (app/app); the
        // other candidates cover runners that start higher up
        for (up in listOf("../../..", "../..", "..")) {
            candidates += File("$up/sdk/tunnel_local_routes.go")
        }
        return candidates.firstOrNull { it.isFile }
    }

    private fun network(bytes: ByteArray, prefixLength: Int): BigInteger {
        val value = BigInteger(1, bytes)
        val hostBits = bytes.size * 8 - prefixLength
        return value.shiftRight(hostBits).shiftLeft(hostBits)
    }
}
