package com.bringyour.network

import java.math.BigInteger
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The tunnel's routes on Android: the sdk's local-destination lists
 * (tunnel_local_routes.go), parsed by VpnRoutes.kt and handed to the VPN
 * builder by MainService.updatePfd, keep the lan off the tunnel on every API.
 * The lists are fixtures here (VpnRouteFixtures), checked against the sdk.
 * Before the sdk's list the app excluded only the three private IPv4 networks,
 * so link-local, multicast and broadcast went into the tunnel.
 */
class VpnRoutesTest {

    private val localAddresses = listOf(
        "10.1.2.3", "172.16.5.4", "192.168.1.1",
        "169.254.1.1", "169.254.169.254",
        "224.0.0.251", "239.255.255.250", "255.255.255.255",
        "fe80::1", "fd00::1", "ff02::fb",
    )

    // public destinations, the shared address space and the tunnel's DNS
    // stand-ins, so DNS keeps going to the tunnel resolver
    private val capturedAddresses = listOf(
        "8.8.8.8", "100.64.0.1", "255.255.255.254", "65.49.70.65",
        "2001:4860:4860::8888", "2001:db8::65:49:70:65",
    )

    private fun canonical(routes: List<VpnRoute>): Set<VpnRoute> =
        routes.map { VpnRouteFixtures.canonical(it) }.toSet()

    @Test
    fun everySdkRouteParsesToItsLiteralAndLength() {
        val lists = listOf(
            VpnRouteFixtures.excludedRoutesIpv4 to 4,
            VpnRouteFixtures.captureRoutesIpv4 to 4,
            VpnRouteFixtures.excludedRoutesIpv6 to 16,
            VpnRouteFixtures.captureRoutesIpv6 to 16,
        )
        for ((prefixes, byteCount) in lists) {
            val routes = vpnRoutes(prefixes)
            assertEquals(prefixes.size, routes.size)
            for ((prefix, route) in prefixes.zip(routes)) {
                assertEquals(prefix, "${route.address}/${route.prefixLength}")
                val address = route.inetAddress()
                assertEquals(prefix, byteCount, address.address.size)
                assertTrue(prefix, if (byteCount == 4) address is Inet4Address else address is Inet6Address)
                assertArrayEquals(prefix, InetAddress.getByName(route.address).address, address.address)
            }
        }
    }

    /** The sdk's lists are canonical, so anything else is refused outright. */
    @Test
    fun malformedRoutesThrow() {
        for (prefix in listOf(
            "10.0.0.0", "/8", "10.0.0.0/", "10.0.0.0/33", "10.0.0.0/-1", "10.0.0.0/ 8",
            "10.0.0.0/8x", "10.0.0.1/8", "010.0.0.0/8", "10.0.0.256/32", "10.0.0/24",
            "10.0.0.0.0/8", "fe80::/129", "fe80::1/10", "1::2::3/64", "1:2:3:4:5:6:7:8:9/128",
            "1:2:3:4:5:6:7:8::/128", "fe80:::/10", "12345::/16", "g::/16", ":1::/16",
            "fe80::1%en0/64", "::ffff:10.0.0.0/104", "::ffff:a00:0/104",
        )) {
            assertThrows(prefix, IllegalArgumentException::class.java) { vpnRoute(prefix) }
        }
    }

    /** A name is never looked up: it is not a literal, so it does not parse. */
    @Test
    fun namesAreNeverResolved() {
        for (address in listOf("localhost", "example.com", "ip6-localhost", "a", "fe80")) {
            assertNull(address, vpnAddressBytes(address))
            assertThrows(address, IllegalArgumentException::class.java) { vpnRoute("$address/8") }
        }
    }

    @Test
    fun literalsParseToTheirBytes() {
        for (address in listOf(
            "0.0.0.0", "10.0.0.0", "255.255.255.255", "::", "::1", "fe80::", "2001:db8::65:49:70:65",
            "1:2:3:4:5:6:7:8", "1::", "::2:3:4:5:6:7:8", "FE80::AB",
        )) {
            val bytes = vpnAddressBytes(address)
            assertNotNull(address, bytes)
            assertArrayEquals(address, InetAddress.getByName(address).address, bytes)
        }
    }

    /** The capture lists are exactly everything the excluded lists leave. */
    @Test
    fun theCaptureListsAreTheComplementOfTheExcludedLists() {
        assertEquals(
            canonical(vpnRoutes(VpnRouteFixtures.captureRoutesIpv4)),
            VpnRouteFixtures.complement(VpnRoute("0.0.0.0", 0), vpnRoutes(VpnRouteFixtures.excludedRoutesIpv4)),
        )
        assertEquals(
            canonical(vpnRoutes(VpnRouteFixtures.captureRoutesIpv6)),
            VpnRouteFixtures.complement(VpnRoute("::", 0), vpnRoutes(VpnRouteFixtures.excludedRoutesIpv6)),
        )
        for ((captureRoutes, excludedRoutes) in listOf(
            VpnRouteFixtures.captureRoutesIpv4 to VpnRouteFixtures.excludedRoutesIpv4,
            VpnRouteFixtures.captureRoutesIpv6 to VpnRouteFixtures.excludedRoutesIpv6,
        )) {
            val routes = vpnRoutes(captureRoutes) + vpnRoutes(excludedRoutes)
            val bits = routes.first().inetAddress().address.size * 8
            assertEquals(BigInteger.ONE.shiftLeft(bits), routes.sumOf { VpnRouteFixtures.size(it) })
        }
    }

    /**
     * The fixtures' excluded lists are the sdk's, in the sdk's order, read from
     * the sibling sdk checkout (or URNETWORK_SDK_SOURCE); skipped without one.
     */
    @Test
    fun theExcludedListsAreTheSdks() {
        val source = VpnRouteFixtures.sdkRoutesSource()
        assumeTrue("no sdk tunnel_local_routes.go beside this repository (set URNETWORK_SDK_SOURCE)", source != null)
        val text = source!!.readText()
        fun sdkList(name: String): List<String> {
            val block = Regex("""var $name = \[\]netip\.Prefix\{(.*?)\n\}""", RegexOption.DOT_MATCHES_ALL)
                .find(text)
            assertNotNull("$source has no $name", block)
            return Regex("""netip\.MustParsePrefix\("([^"]+)"\)""")
                .findAll(block!!.groupValues[1])
                .map { it.groupValues[1] }
                .toList()
        }
        assertEquals(sdkList("tunnelExcludedRoutesIpv4"), VpnRouteFixtures.excludedRoutesIpv4)
        assertEquals(sdkList("tunnelExcludedRoutesIpv6"), VpnRouteFixtures.excludedRoutesIpv6)
    }

    /**
     * Every route updatePfd hands the builder is admissible on both API paths:
     * 33+ takes the default route minus the excluded routes, older APIs the
     * capture routes; IPv6 takes its capture routes on every API.
     */
    @Test
    fun theBuilderAcceptsEveryRouteOnEveryApi() {
        val modern = modernBuilder()
        assertEquals(1 + VpnRouteFixtures.captureRoutesIpv6.size, modern.addedRoutes.size)
        assertEquals(VpnRouteFixtures.excludedRoutesIpv4.size, modern.excludedRoutes.size)
        val legacy = legacyBuilder()
        assertEquals(
            VpnRouteFixtures.captureRoutesIpv4.size + VpnRouteFixtures.captureRoutesIpv6.size,
            legacy.addedRoutes.size,
        )
        assertTrue(legacy.excludedRoutes.isEmpty())
    }

    /** The root cause: link-local, multicast and broadcast stay off the tunnel. */
    @Test
    fun localDestinationsStayOffTheTunnelOnEveryApi() {
        for ((api, builder) in listOf("33+" to modernBuilder(), "below 33" to legacyBuilder())) {
            for (address in localAddresses) {
                assertFalse("API $api captures local $address", builder.captures(address))
            }
            for (address in capturedAddresses) {
                assertTrue("API $api does not capture $address", builder.captures(address))
            }
        }
        // the plain route tables claim each captured address exactly once
        val legacy = legacyBuilder()
        for (address in capturedAddresses) {
            assertEquals(address, 1, legacy.addedRoutes.count { VpnRouteFixtures.contains(it, address) })
        }
    }

    /** API 33+: the default route, then the sdk's exclusions, then the IPv6 complement. */
    private fun modernBuilder(): StrictRouteBuilder {
        val builder = StrictRouteBuilder()
        builder.addRoute(InetAddress.getByName("0.0.0.0"), 0)
        for (route in vpnRoutes(VpnRouteFixtures.excludedRoutesIpv4)) {
            builder.excludeRoute(route.inetAddress(), route.prefixLength)
        }
        for (route in vpnRoutes(VpnRouteFixtures.captureRoutesIpv6)) {
            builder.addRoute(route.inetAddress(), route.prefixLength)
        }
        return builder
    }

    /** Below API 33: the IPv4 complement, then the IPv6 complement. */
    private fun legacyBuilder(): StrictRouteBuilder {
        val builder = StrictRouteBuilder()
        for (route in vpnRoutes(VpnRouteFixtures.captureRoutesIpv4) + vpnRoutes(VpnRouteFixtures.captureRoutesIpv6)) {
            builder.addRoute(route.inetAddress(), route.prefixLength)
        }
        return builder
    }

    /** Any-local network prefixes are valid routes, unlike loopback prefixes. */
    @Test
    fun strictBuilderAcceptsAnyLocalAndFullLengthNetworkRoutes() {
        val builder = StrictRouteBuilder()
        for ((address, prefixLength) in listOf(
            "0.0.0.0" to 0, "0.0.0.0" to 32, "::" to 0, "::" to 128,
            "192.0.2.1" to 32, "2001:db8::1" to 128,
        )) {
            builder.addRoute(InetAddress.getByName(address), prefixLength)
        }
        assertEquals(6, builder.addedRoutes.size)
    }

    /** addRoute rejects loopback and nonzero host bits without suppressing them. */
    @Test
    fun strictBuilderRejectsLoopbackAndUnalignedNetworkRoutes() {
        for ((address, prefixLength) in listOf(
            "127.0.0.0" to 8, "127.0.0.1" to 32, "::1" to 128,
            "192.0.2.1" to 24, "2001:db8::1" to 64,
        )) {
            val exception = assertThrows(IllegalArgumentException::class.java) {
                StrictRouteBuilder().addRoute(InetAddress.getByName(address), prefixLength)
            }
            assertEquals("Bad address", exception.message)
        }
    }

    /** IpPrefix masks exclusions before the shared builder address check. */
    @Test
    fun strictBuilderNormalizesExcludedPrefixesBeforeCheckingLoopback() {
        val builder = StrictRouteBuilder()
        for ((address, prefixLength) in listOf("192.0.2.1" to 24, "2001:db8::1" to 64, "::1" to 64)) {
            builder.excludeRoute(InetAddress.getByName(address), prefixLength)
        }
        assertEquals(
            canonical(listOf(VpnRoute("192.0.2.0", 24), VpnRoute("2001:db8::", 64), VpnRoute("::", 64))),
            canonical(builder.excludedRoutes),
        )
    }

    /** Prefix limits follow the address family. */
    @Test
    fun strictBuilderChecksPrefixLimitsForEachAddressFamily() {
        for ((address, prefixLength) in listOf(
            "192.0.2.0" to -1, "192.0.2.0" to 33, "2001:db8::" to -1, "2001:db8::" to 129,
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                StrictRouteBuilder().addRoute(InetAddress.getByName(address), prefixLength)
            }
            assertThrows(IllegalArgumentException::class.java) {
                StrictRouteBuilder().excludeRoute(InetAddress.getByName(address), prefixLength)
            }
        }
    }

    /**
     * Minimal JVM sink for the API 35 VpnService route contract: addRoute first
     * requires network alignment; IpPrefix-based exclusions normalize instead.
     * Both then reject loopback and enforce the family's prefix bounds. A
     * destination is captured when a route claims it and, for an excluded
     * (throw) route, the longer exclusion does not take it back out.
     */
    private class StrictRouteBuilder {
        val addedRoutes = mutableListOf<VpnRoute>()
        val excludedRoutes = mutableListOf<VpnRoute>()

        /** Mirrors Builder.addRoute(InetAddress, prefixLength). */
        fun addRoute(address: InetAddress, prefixLength: Int) {
            val network = networkAddress(address, prefixLength)
            require(address == network) { "Bad address" }
            checkRoute(network, prefixLength)
            addedRoutes += VpnRoute(network.hostAddress!!, prefixLength)
        }

        /** Mirrors Builder.excludeRoute(IpPrefix(address, prefixLength)). */
        fun excludeRoute(address: InetAddress, prefixLength: Int) {
            val network = networkAddress(address, prefixLength)
            checkRoute(network, prefixLength)
            excludedRoutes += VpnRoute(network.hostAddress!!, prefixLength)
        }

        fun captures(address: String): Boolean {
            val added = addedRoutes.filter { VpnRouteFixtures.contains(it, address) }.maxOfOrNull { it.prefixLength }
            val excluded = excludedRoutes.filter { VpnRouteFixtures.contains(it, address) }.maxOfOrNull { it.prefixLength }
            return added != null && (excluded == null || excluded < added)
        }

        private fun addressBits(address: InetAddress): Int = when (address) {
            is Inet4Address -> 32
            is Inet6Address -> 128
            else -> throw IllegalArgumentException("Unsupported family")
        }

        /** IpPrefix zeroes host bits and validates family-dependent lengths. */
        private fun networkAddress(address: InetAddress, prefixLength: Int): InetAddress {
            require(prefixLength in 0..addressBits(address)) { "Bad prefixLength" }
            val bytes = address.address
            for (index in bytes.indices) {
                val prefixBits = (prefixLength - index * 8).coerceIn(0, 8)
                bytes[index] = (bytes[index].toInt() and (0xff shl (8 - prefixBits))).toByte()
            }
            return InetAddress.getByAddress(bytes)
        }

        /** Mirrors VpnService.check; any-local prefixes remain admissible. */
        private fun checkRoute(address: InetAddress, prefixLength: Int) {
            require(!address.isLoopbackAddress) { "Bad address" }
            require(prefixLength in 0..addressBits(address)) { "Bad prefixLength" }
        }
    }
}
