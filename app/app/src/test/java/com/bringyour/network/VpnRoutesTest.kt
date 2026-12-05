package com.bringyour.network

import java.math.BigInteger
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The sdk's route lists as Android receives them: VpnRoutes.kt parses the
 * sdk's "address/length" prefixes strictly, and the app's compiled copy of
 * the lists (VpnLocalRoutes, also the JVM fixtures) is the sdk's lists, in the
 * sdk's order. What the builder does with them in every mode is
 * VpnTunnelBuilderTest.
 */
class VpnRoutesTest {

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

    /**
     * The capture lists are exactly everything the excluded lists leave, in
     * address order, and with the excluded lists they cover each family once.
     */
    @Test
    fun theCaptureListsAreTheComplementOfTheExcludedLists() {
        assertEquals(
            vpnRoutes(VpnRouteFixtures.captureRoutesIpv4).map { VpnRouteFixtures.canonical(it) },
            VpnRouteFixtures.complement(VpnRoute("0.0.0.0", 0), vpnRoutes(VpnRouteFixtures.excludedRoutesIpv4)),
        )
        assertEquals(
            vpnRoutes(VpnRouteFixtures.captureRoutesIpv6).map { VpnRouteFixtures.canonical(it) },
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
     * The compiled copy of the sdk's lists (VpnLocalRoutes, which the Always-on
     * guard installs and the JVM tests feed every mode) is the sdk's four
     * lists, in the sdk's order, read from the sibling sdk checkout (or
     * URNETWORK_SDK_SOURCE): the excluded lists as the sdk spells them, the
     * capture lists as the complement of the sdk's excluded lists in address
     * order, as the sdk computes them. Skipped without an sdk checkout.
     */
    @Test
    fun theCompiledCopyIsTheSdksLists() {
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
        val sdkExcludedIpv4 = sdkList("tunnelExcludedRoutesIpv4")
        val sdkExcludedIpv6 = sdkList("tunnelExcludedRoutesIpv6")
        assertEquals(sdkExcludedIpv4, VpnLocalRoutes.excludedRoutesIpv4)
        assertEquals(sdkExcludedIpv6, VpnLocalRoutes.excludedRoutesIpv6)
        assertEquals(
            VpnRouteFixtures.complement(VpnRoute("0.0.0.0", 0), vpnRoutes(sdkExcludedIpv4)),
            vpnRoutes(VpnLocalRoutes.captureRoutesIpv4).map { VpnRouteFixtures.canonical(it) },
        )
        assertEquals(
            VpnRouteFixtures.complement(VpnRoute("::", 0), vpnRoutes(sdkExcludedIpv6)),
            vpnRoutes(VpnLocalRoutes.captureRoutesIpv6).map { VpnRouteFixtures.canonical(it) },
        )
    }

    /** The guard's route lists are the compiled copy's own lists. */
    @Test
    fun theCompiledCopysRouteListsAreItsLists() {
        assertEquals(
            VpnTunnelRouteLists(
                excludedRoutesIpv4 = VpnLocalRoutes.excludedRoutesIpv4,
                captureRoutesIpv4 = VpnLocalRoutes.captureRoutesIpv4,
                captureRoutesIpv6 = VpnLocalRoutes.captureRoutesIpv6,
            ),
            VpnLocalRoutes.routeLists,
        )
    }
}
