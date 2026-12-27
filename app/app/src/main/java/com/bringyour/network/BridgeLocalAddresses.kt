package com.bringyour.network

import java.net.InetAddress

/**
 * This phone's own addresses on its physical network: those of the interface,
 * its gateways and its DNS servers, as text without a zone. The sdk leaves
 * them out of the routes to the network's own devices (setBridgeLocalAddresses),
 * so that a network which uses the same block doesn't take the phone's router
 * away. Empty unless the system told all three: half a list would route the
 * rest of them into the tunnel, while without one each device has a route of
 * its own, which always works.
 */
internal fun bridgeLocalAddresses(
    addresses: Collection<InetAddress>,
    gateways: Collection<InetAddress>,
    dnsServers: Collection<InetAddress>,
): List<String> {
    val parts = listOf(addresses, gateways, dnsServers).map { part ->
        part.filterNot { it.isAnyLocalAddress }.mapNotNull { it.hostAddress?.substringBefore('%') }
    }
    return if (parts.any { it.isEmpty() }) emptyList() else parts.flatten().distinct().sorted()
}

/**
 * Hands [give] the addresses of one device at each change, and nothing where
 * there never were any. A path that doesn't tell them takes back those of the
 * path before it. Confined to the main looper, as the callback that feeds it.
 */
internal class BridgeLocalAddresses(private val give: (List<String>) -> Unit) {
    private var given: List<String> = emptyList()

    fun onPath(addresses: List<String>) {
        if (addresses == given) return
        given = addresses
        give(addresses)
    }
}
