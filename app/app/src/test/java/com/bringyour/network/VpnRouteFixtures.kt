package com.bringyour.network

import java.io.File
import java.math.BigInteger
import java.net.InetAddress

/**
 * The sdk's four route lists (tunnel_local_routes.go) as the VPN builder
 * receives them, and a route-arithmetic oracle, for the JVM tests: the gomobile
 * library does not load on the JVM. The lists are the app's compiled copy of
 * the sdk's lists (VpnLocalRoutes), which the Always-on guard installs and
 * which VpnRoutesTest holds to the sibling sdk in the sdk's order, so the tests
 * feed the capturing modes exactly what the sdk's getters return.
 */
internal object VpnRouteFixtures {

    val excludedRoutesIpv4: List<String> = VpnLocalRoutes.excludedRoutesIpv4

    val excludedRoutesIpv6: List<String> = VpnLocalRoutes.excludedRoutesIpv6

    val captureRoutesIpv4: List<String> = VpnLocalRoutes.captureRoutesIpv4

    val captureRoutesIpv6: List<String> = VpnLocalRoutes.captureRoutesIpv6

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
