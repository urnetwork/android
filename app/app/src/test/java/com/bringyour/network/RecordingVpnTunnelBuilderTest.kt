package com.bringyour.network

import android.content.pm.PackageManager
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The recording builder holds the platform's VpnService.Builder contract, so a
 * configuration it accepts is one the platform's builder accepts and its
 * capture answers are the kernel's longest prefix match.
 */
class RecordingVpnTunnelBuilderTest {
    companion object {
        private fun builder(apiLevel: Int = 36) = RecordingVpnTunnelBuilder(apiLevel, setOf("com.example.installed"))
    }

    /** Any-local network prefixes are valid routes, unlike loopback prefixes. */
    @Test
    fun acceptsAnyLocalAndFullLengthNetworkRoutes() {
        val builder = builder()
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
    fun rejectsLoopbackAndUnalignedNetworkRoutes() {
        for ((address, prefixLength) in listOf(
            "127.0.0.0" to 8, "127.0.0.1" to 32, "::1" to 128,
            "192.0.2.1" to 24, "2001:db8::1" to 64,
        )) {
            val exception = assertThrows(IllegalArgumentException::class.java) {
                builder().addRoute(InetAddress.getByName(address), prefixLength)
            }
            assertEquals("Bad address", exception.message)
        }
    }

    /** IpPrefix masks exclusions before the shared builder address check. */
    @Test
    fun normalizesExcludedPrefixesBeforeCheckingLoopback() {
        val builder = builder()
        for ((address, prefixLength) in listOf("192.0.2.1" to 24, "2001:db8::1" to 64, "::1" to 64)) {
            builder.excludeRoute(InetAddress.getByName(address), prefixLength)
        }
        assertEquals(
            listOf(VpnRoute("192.0.2.0", 24), VpnRoute("2001:db8::", 64), VpnRoute("::", 64))
                .map { VpnRouteFixtures.canonical(it) },
            builder.excludedRoutes,
        )
    }

    /** Prefix limits follow the address family. */
    @Test
    fun checksPrefixLimitsForEachAddressFamily() {
        for ((address, prefixLength) in listOf(
            "192.0.2.0" to -1, "192.0.2.0" to 33, "2001:db8::" to -1, "2001:db8::" to 129,
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                builder().addRoute(InetAddress.getByName(address), prefixLength)
            }
            assertThrows(IllegalArgumentException::class.java) {
                builder().excludeRoute(InetAddress.getByName(address), prefixLength)
            }
        }
    }

    /** excludeRoute is API 33 and setMetered API 29: earlier devices have neither. */
    @Test
    fun refusesCallsTheApiLevelDoesNotHave() {
        assertThrows(NoSuchMethodError::class.java) {
            builder(32).excludeRoute(InetAddress.getByName("192.0.2.0"), 24)
        }
        builder(33).excludeRoute(InetAddress.getByName("192.0.2.0"), 24)
        assertThrows(NoSuchMethodError::class.java) { builder(28).setMetered(false) }
        builder(29).setMetered(false)
    }

    /** A package that is not installed throws, as the platform's builder does. */
    @Test
    fun refusesPackagesThatAreNotInstalled() {
        val builder = builder()
        builder.addAllowedApplication("com.example.installed")
        assertThrows(PackageManager.NameNotFoundException::class.java) { builder.addAllowedApplication("com.example.absent") }
        assertThrows(PackageManager.NameNotFoundException::class.java) { builder.addDisallowedApplication("com.example.absent") }
        assertEquals(listOf("com.example.installed"), builder.allowedPackageNames)
    }

    /** Addresses and resolvers are numeric literals, never loopback or unspecified. */
    @Test
    fun refusesBadAddressesAndNames() {
        for (address in listOf("127.0.0.1", "::1", "0.0.0.0", "::", "localhost", "example.com")) {
            assertThrows(address, IllegalArgumentException::class.java) { builder().addAddress(address, 32) }
            assertThrows(address, IllegalArgumentException::class.java) { builder().addDnsServer(address) }
        }
    }

    /** The longest prefix decides, and an excluded route as specific as an added one wins. */
    @Test
    fun capturesByTheLongestPrefix() {
        val builder = builder()
        builder.addRoute(InetAddress.getByName("0.0.0.0"), 0)
        builder.excludeRoute(InetAddress.getByName("198.51.100.0"), 24)
        builder.addRoute(InetAddress.getByName("198.51.100.128"), 25)
        builder.addRoute(InetAddress.getByName("203.0.113.0"), 24)
        builder.excludeRoute(InetAddress.getByName("203.0.113.0"), 24)
        assertTrue(builder.captures("192.0.2.1"))
        assertFalse(builder.captures("198.51.100.1"))
        assertTrue(builder.captures("198.51.100.129"))
        assertFalse(builder.captures("203.0.113.1"))
        assertFalse(builder.captures("2001:db8::1"))
    }
}
