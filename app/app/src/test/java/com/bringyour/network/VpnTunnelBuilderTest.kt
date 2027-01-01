package com.bringyour.network

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tunnel's builder configuration (VpnTunnelBuilder.kt), run the way
 * MainService runs it: configureVpnTunnel for the packet flow in every mode
 * vpnPacketFlowMode decides, and configureVpnAlwaysOnGuard for Always-on
 * before sign-in, each against a builder that records every call and holds
 * the platform's builder contract (RecordingVpnTunnelBuilder). The sdk's route
 * lists come from VpnRouteFixtures, which VpnRoutesTest holds to the sibling
 * sdk's tunnel_local_routes.go.
 *
 * In every capturing mode and in the guard, on both API paths (33+ excludes
 * the sdk's local destinations from the default route, older APIs install the
 * sdk's capture routes) and for both families: every local destination stays
 * off the tunnel, every public destination is captured, and DNS goes to
 * resolvers inside the capture routes. Escape modes capture nothing.
 */
class VpnTunnelBuilderTest {
    companion object {
        // the sdk's resolver stand-ins (connect DefaultDnsUpgradeMaskAddress
        // and DefaultDnsUpgradeMaskAddressIpv6): what the device hands the
        // platform as its DNS by default
        private const val DNS_STAND_IN_IPV4 = "65.49.70.65"
        private const val DNS_STAND_IN_IPV6 = "2001:db8::65:49:70:65"

        private const val MTU = 1280
        private const val IPV6_PREFIX_LENGTH = 64

        private const val OWNER = "com.example.tunnel.owner"
        private const val INCLUDED_APP = "com.example.included"
        private const val EXCLUDED_APP = "com.example.excluded"
        private const val ABSENT_APP = "com.example.absent"
        private val installedPackageNames = setOf(OWNER, INCLUDED_APP, EXCLUDED_APP)

        // the minimum, below Q (no setMetered), the last below 33, 33 and the target
        private val apiLevels = listOf(26, 28, 29, 32, 33, 36)

        // a probe in every range of the sdk's excluded IPv4 list
        private val localProbesIpv4 = listOf(
            // 10.0.0.0/8, 172.16.0.0/12 and 192.168.0.0/16: the private networks
            "10.0.0.1", "172.16.0.1", "172.31.255.254", "192.168.1.1",
            // 100.64.0.0/10: the shared address space
            "100.64.0.1", "100.127.255.254",
            // 169.254.0.0/16: link-local, and the cloud metadata address in it
            "169.254.1.1", "169.254.169.254",
            // 224.0.0.0/4: the mdns and ssdp groups
            "224.0.0.251", "239.255.255.250",
            // the limited broadcast address
            "255.255.255.255",
        )

        // a probe in every range of the sdk's excluded IPv6 list: link-local,
        // unique local and the mdns group
        private val localProbesIpv6 = listOf("fe80::1", "fd00::1", "ff02::fb")

        // public destinations (documentation addresses) and the shared address
        // space's neighbors, which are public
        private val publicProbesIpv4 = listOf("192.0.2.10", "198.51.100.10", "203.0.113.10", "100.63.255.255", "100.128.0.0")
        private val publicProbesIpv6 = listOf("2001:db8::10", "2001:db8:ffff::1")

        private val routes = VpnTunnelRouteLists(
            excludedRoutesIpv4 = VpnRouteFixtures.excludedRoutesIpv4,
            captureRoutesIpv4 = VpnRouteFixtures.captureRoutesIpv4,
            captureRoutesIpv6 = VpnRouteFixtures.captureRoutesIpv6,
        )

        private fun configuration(
            offline: Boolean = false,
            connected: Boolean,
            killSwitch: Boolean,
            connectRequested: Boolean,
            includedAppIds: Set<String> = setOf(),
            excludedAppIds: Set<String> = setOf(),
            clientIpv4: String? = null,
            clientIpv6: String? = null,
        ) = VpnPacketFlowConfiguration(
            offline = offline,
            connected = connected,
            killSwitch = killSwitch,
            connectRequested = connectRequested,
            includedAppIds = includedAppIds,
            excludedAppIds = excludedAppIds,
            dnsIpv4s = listOf(DNS_STAND_IN_IPV4),
            clientIpv4 = clientIpv4,
            dnsIpv6s = listOf(DNS_STAND_IN_IPV6),
            clientIpv6 = clientIpv6,
        )

        private class Mode(
            val name: String,
            val configuration: VpnPacketFlowConfiguration,
            val packetFlowMode: VpnPacketFlowMode,
        )

        // the modes in which the tunnel takes the device's traffic
        private val capturingModes = listOf(
            Mode(
                "connected",
                configuration(connected = true, killSwitch = false, connectRequested = true),
                VpnPacketFlowMode.DENYLIST,
            ),
            Mode(
                "connected with the kill switch on",
                configuration(connected = true, killSwitch = true, connectRequested = true),
                VpnPacketFlowMode.DENYLIST,
            ),
            Mode(
                "kill switch on with no exit",
                configuration(connected = false, killSwitch = true, connectRequested = false),
                VpnPacketFlowMode.DENYLIST,
            ),
            Mode(
                "connect requested with the exit not up yet",
                configuration(connected = false, killSwitch = false, connectRequested = true),
                VpnPacketFlowMode.DENYLIST,
            ),
            Mode(
                "per-app split tunnel with included apps",
                configuration(
                    connected = true,
                    killSwitch = false,
                    connectRequested = true,
                    includedAppIds = setOf(INCLUDED_APP, ABSENT_APP),
                ),
                VpnPacketFlowMode.PER_APP_ALLOWLIST,
            ),
            Mode(
                "per-app split tunnel with excluded apps",
                configuration(
                    connected = true,
                    killSwitch = false,
                    connectRequested = true,
                    excludedAppIds = setOf(EXCLUDED_APP, ABSENT_APP),
                ),
                VpnPacketFlowMode.DENYLIST,
            ),
            Mode(
                "connect requested with no network",
                configuration(offline = true, connected = false, killSwitch = false, connectRequested = true),
                VpnPacketFlowMode.DENYLIST,
            ),
            Mode(
                "kill switch on with no network",
                configuration(offline = true, connected = false, killSwitch = true, connectRequested = false),
                VpnPacketFlowMode.DENYLIST,
            ),
            Mode(
                "per-app split tunnel with included apps and no network",
                configuration(
                    offline = true,
                    connected = false,
                    killSwitch = false,
                    connectRequested = true,
                    includedAppIds = setOf(INCLUDED_APP, ABSENT_APP),
                ),
                VpnPacketFlowMode.PER_APP_ALLOWLIST,
            ),
            Mode(
                "connected on the sdk's tunnel addresses",
                // the sdk draws a random 10.x and a ULA in fd00:7572:6e65::/48
                configuration(
                    connected = true,
                    killSwitch = false,
                    connectRequested = true,
                    clientIpv4 = "10.79.2.6",
                    clientIpv6 = "fd00:7572:6e65:1::2",
                ),
                VpnPacketFlowMode.DENYLIST,
            ),
        )

        // the modes in which the tunnel is up but takes nothing
        private val escapeModes = listOf(
            Mode(
                "provide only",
                configuration(connected = false, killSwitch = false, connectRequested = false),
                VpnPacketFlowMode.ESCAPE,
            ),
            Mode(
                "provide only with no network",
                configuration(offline = true, connected = false, killSwitch = false, connectRequested = false),
                VpnPacketFlowMode.ESCAPE,
            ),
        )

        private fun build(configuration: VpnPacketFlowConfiguration, apiLevel: Int): RecordingVpnTunnelBuilder {
            val builder = RecordingVpnTunnelBuilder(apiLevel, installedPackageNames)
            configureVpnTunnel(
                builder = builder,
                configuration = configuration,
                apiLevel = apiLevel,
                mtu = MTU,
                ipv4PrefixLength = 32,
                ipv6PrefixLength = IPV6_PREFIX_LENGTH,
                routes = routes,
                packageName = OWNER,
            )
            return builder
        }

        // the guard's lists, as MainService passes them: the compiled copy of
        // the sdk's lists, since the guard runs where the sdk may not load
        private fun buildGuard(apiLevel: Int): RecordingVpnTunnelBuilder {
            val builder = RecordingVpnTunnelBuilder(apiLevel, installedPackageNames)
            configureVpnAlwaysOnGuard(
                builder = builder,
                apiLevel = apiLevel,
                packageName = OWNER,
                routes = VpnLocalRoutes.routeLists,
            )
            return builder
        }

        private fun connected(): VpnPacketFlowConfiguration =
            configuration(connected = true, killSwitch = false, connectRequested = true)

        /** One spelling per prefix ("::/1" and the recorded "0:0:0:0:0:0:0:0/1" compare). */
        private fun canonicalTexts(prefixes: List<String>): List<String> =
            vpnRoutes(prefixes).map { VpnRouteFixtures.canonical(it) }.map { "${it.address}/${it.prefixLength}" }
    }

    /** The table's modes are the ones the service builds for those inputs. */
    @Test
    fun theModesAreTheOnesTheServiceDecides() {
        for (mode in capturingModes + escapeModes) {
            assertEquals(mode.name, mode.packetFlowMode, mode.configuration.packetFlowMode)
        }
    }

    @Test
    fun everyCapturingModeKeepsTheLocalNetworkOffTheTunnelOnEveryApi() {
        for (mode in capturingModes) {
            for (apiLevel in apiLevels) {
                val builder = build(mode.configuration, apiLevel)
                for (address in localProbesIpv4 + localProbesIpv6) {
                    assertFalse("${mode.name}, API $apiLevel: local $address is captured", builder.captures(address))
                }
            }
        }
    }

    /**
     * The network's own devices have private and shared addresses, which the
     * tunnel leaves out. Their routes take them back in on every API, also
     * where the older one left out nothing by name, and only them. The
     * exclusions stay as they were.
     */
    @Test
    fun everyCapturingModeTakesTheNetworksOwnDevicesOnEveryApi() {
        val own = listOf("100.96.7.0/24", "10.20.30.40/32", "fd00:7:1::/48")
        for (mode in capturingModes) {
            for (apiLevel in apiLevels) {
                val name = "${mode.name}, API $apiLevel"
                val before = build(mode.configuration, apiLevel)
                val builder = build(mode.configuration.copy(bridgeRoutes = own), apiLevel)
                assertEquals(name, before.calls + canonicalTexts(own).map { "addRoute $it" }, builder.calls)
                for (address in listOf("100.96.7.9", "10.20.30.40", "fd00:7:1::9")) assertTrue("$name: $address", builder.captures(address))
                for (address in listOf("100.96.8.9", "10.20.30.41", "192.168.1.1", "fd00:8::1")) assertFalse("$name: $address", builder.captures(address))
            }
        }
    }

    @Test
    fun aRouteThatIsNoneCostsNoTunnelAndAnEscapeTakesNone() {
        val odd = listOf("", "printer.example", "10.20.30.0/33", "10.20.30.40/32")
        for (apiLevel in apiLevels) {
            assertEquals(
                build(connected(), apiLevel).calls + "addRoute 10.20.30.40/32",
                build(connected().copy(bridgeRoutes = odd), apiLevel).calls,
            )
            // nothing asks for a tunnel: a requested connect keeps one with no network too
            val offline = configuration(offline = true, connected = false, killSwitch = false, connectRequested = false)
            assertEquals(VpnPacketFlowMode.ESCAPE, offline.packetFlowMode)
            assertEquals(build(offline, apiLevel).calls, build(offline.copy(bridgeRoutes = odd), apiLevel).calls)
        }
    }

    /** The default route is still captured: every public destination of both families. */
    @Test
    fun everyCapturingModeCapturesEveryPublicDestinationOnEveryApi() {
        for (mode in capturingModes) {
            for (apiLevel in apiLevels) {
                val builder = build(mode.configuration, apiLevel)
                assertEquals(mode.name, listOf(VpnAddressFamily.IPV4, VpnAddressFamily.IPV6), builder.families)
                for (address in publicProbesIpv4 + publicProbesIpv6) {
                    assertTrue("${mode.name}, API $apiLevel: $address is not captured", builder.captures(address))
                }
            }
        }
    }

    /** DNS goes to the tunnel's resolver stand-ins, and the routes take them into the tunnel. */
    @Test
    fun everyCapturingModeSendsDnsToTheTunnelResolver() {
        for (mode in capturingModes) {
            for (apiLevel in apiLevels) {
                val builder = build(mode.configuration, apiLevel)
                assertEquals(
                    "${mode.name}, API $apiLevel",
                    canonicalTexts(listOf("$DNS_STAND_IN_IPV4/32", "$DNS_STAND_IN_IPV6/128")).map { it.substringBefore('/') },
                    builder.dnsServers,
                )
                for (dnsServer in builder.dnsServers) {
                    assertTrue("${mode.name}, API $apiLevel: dns $dnsServer is not captured", builder.captures(dnsServer))
                }
            }
        }
    }

    /**
     * Provide only, with a network or without, keeps the tunnel up with the IPv4 address alone:
     * no route, no excluded route, no DNS and no IPv6 address, both families
     * allowed, so every app keeps its native network for every destination.
     */
    @Test
    fun escapeModesCaptureNothing() {
        for (mode in escapeModes) {
            for (apiLevel in apiLevels) {
                val builder = build(mode.configuration, apiLevel)
                assertTrue(mode.name, builder.addedRoutes.isEmpty())
                assertTrue(mode.name, builder.excludedRoutes.isEmpty())
                assertTrue(mode.name, builder.dnsServers.isEmpty())
                assertEquals(mode.name, listOf(VpnRoute(ESCAPE_FALLBACK_ADDRESS, 32)), builder.addresses)
                assertEquals(mode.name, listOf(VpnAddressFamily.IPV4, VpnAddressFamily.IPV6), builder.families)
                for (address in localProbesIpv4 + localProbesIpv6 + publicProbesIpv4 + publicProbesIpv6) {
                    assertFalse("${mode.name}, API $apiLevel: $address is captured", builder.captures(address))
                }
            }
        }
    }

    /**
     * An interface that is up only to provide has the tunnel owner in it and
     * no other app. With no app rule every app was in it, and Android does not
     * let an app in a VPN tie a connection to another network
     * (Network.bindSocket), as wireless Android Auto needs for the car's
     * Wi-Fi, with or without a route in the interface.
     */
    @Test
    fun escapeModesHaveNoOtherAppInTheTunnel() {
        val withAppRules = configuration(
            connected = false,
            killSwitch = false,
            connectRequested = false,
            includedAppIds = setOf(INCLUDED_APP),
            excludedAppIds = setOf(EXCLUDED_APP),
        )
        assertEquals(VpnPacketFlowMode.ESCAPE, withAppRules.packetFlowMode)
        for (configuration in escapeModes.map { it.configuration } + withAppRules) {
            for (apiLevel in apiLevels) {
                val builder = build(configuration, apiLevel)
                assertEquals("API $apiLevel", listOf(OWNER), builder.allowedPackageNames)
                assertTrue("API $apiLevel", builder.disallowedPackageNames.isEmpty())
            }
        }
    }

    /** API 33+: the default route, minus exactly the sdk's local destinations, in the sdk's order. */
    @Test
    fun api33AndLaterExcludeTheSdksLocalDestinationsFromTheDefaultRoute() {
        for (apiLevel in apiLevels.filter { 33 <= it }) {
            val builder = build(connected(), apiLevel)
            assertEquals("API $apiLevel", canonicalTexts(listOf("0.0.0.0/0")), builder.addedRouteTexts(ipv6 = false))
            assertEquals("API $apiLevel", canonicalTexts(VpnRouteFixtures.excludedRoutesIpv4), builder.excludedRouteTexts())
        }
    }

    /**
     * The root cause of the computed path before API 33: the service installed
     * a route table of its own, the complement of the three private networks,
     * so 168.0.0.0/6 and 224.0.0.0/3 took link-local, multicast and broadcast
     * into the tunnel. Below 33 the IPv4 routes are exactly the sdk's capture
     * routes, in its order, with no excluded route.
     */
    @Test
    fun belowApi33TheIpv4RoutesAreTheSdksCaptureRoutes() {
        for (apiLevel in apiLevels.filter { it < 33 }) {
            val builder = build(connected(), apiLevel)
            assertEquals("API $apiLevel", canonicalTexts(VpnRouteFixtures.captureRoutesIpv4), builder.addedRouteTexts(ipv6 = false))
            assertTrue("API $apiLevel", builder.excludedRoutes.isEmpty())
        }
    }

    /**
     * IPv6 takes the sdk's capture routes on every API. Before, the service
     * computed its own IPv6 table in Kotlin on every API.
     */
    @Test
    fun ipv6RoutesAreTheSdksCaptureRoutesOnEveryApi() {
        for (apiLevel in apiLevels) {
            val builder = build(connected(), apiLevel)
            assertEquals("API $apiLevel", canonicalTexts(VpnRouteFixtures.captureRoutesIpv6), builder.addedRouteTexts(ipv6 = true))
        }
    }

    /**
     * ::1 is not carved out of the IPv6 routes: it lives in the kernel's local
     * table, looked up before any VPN route. Before, the service excluded
     * ::1/128 as well, which split ::/1 into 127 routes on the way down to it.
     */
    @Test
    fun ipv6LoopbackIsNotCarvedOutOfTheRoutes() {
        val lowHalf = VpnRoute("::", 1)
        for (apiLevel in apiLevels) {
            val builder = build(connected(), apiLevel)
            val routesInLowHalf = builder.addedRoutes.filter {
                it.address.contains(':') && VpnRouteFixtures.contains(lowHalf, it.address)
            }
            assertEquals("API $apiLevel", listOf(VpnRouteFixtures.canonical(lowHalf)), routesInLowHalf)
        }
    }

    /**
     * The root cause on every platform: link-local, multicast and the limited
     * broadcast address went into the tunnel, because the app's own lists left
     * out everything but the three private networks. Both API paths.
     */
    @Test
    fun linkLocalMulticastAndBroadcastStayOffTheTunnelOnBothApiPaths() {
        val captured = mutableListOf<String>()
        for (apiLevel in listOf(32, 33)) {
            val builder = build(connected(), apiLevel)
            for (address in listOf("169.254.1.1", "169.254.169.254", "224.0.0.251", "239.255.255.250", "255.255.255.255")) {
                if (builder.captures(address)) {
                    captured += "API $apiLevel: $address"
                }
            }
        }
        assertEquals("captured local destinations", listOf<String>(), captured)
    }

    /**
     * The shared address space 100.64.0.0/10 stays off the tunnel on both API
     * paths: the Cure53 audit found the tunnel capturing it, and the owner
     * decided on 2026-12-05 that it must bypass (it is a carrier's nat or
     * another overlay vpn on the device). Its neighbors stay captured.
     */
    @Test
    fun sharedAddressSpaceStaysOffTheTunnelOnBothApiPaths() {
        val captured = mutableListOf<String>()
        for (apiLevel in listOf(32, 33)) {
            val builder = build(connected(), apiLevel)
            for (address in listOf("100.64.0.1", "100.127.255.254")) {
                if (builder.captures(address)) {
                    captured += "API $apiLevel: $address"
                }
            }
            for (address in listOf("100.63.255.255", "100.128.0.0")) {
                assertTrue("API $apiLevel: $address is not captured", builder.captures(address))
            }
        }
        assertEquals("captured shared address space", listOf<String>(), captured)
    }

    /** Allowlist: only the included apps that are installed, and no denylist at all. */
    @Test
    fun perAppSplitTunnelWithIncludedAppsAllowsOnlyThem() {
        val builder = build(capturingModes.first { it.packetFlowMode == VpnPacketFlowMode.PER_APP_ALLOWLIST }.configuration, 33)
        assertEquals(listOf(INCLUDED_APP), builder.allowedPackageNames)
        assertTrue(builder.disallowedPackageNames.isEmpty())
        assertTrue(builder.calls.contains("addAllowedApplication $ABSENT_APP"))
    }

    /**
     * Every included app was removed after the installed apps were read: Android takes the empty allowlist as every
     * app, and the owner stays out of its own tunnel until the next read answers.
     */
    @Test
    fun anAllowlistWithNoAppLeftKeepsTheOwnerOut() {
        val configuration = configuration(
            connected = true,
            killSwitch = false,
            connectRequested = true,
            includedAppIds = setOf(ABSENT_APP),
        )
        assertEquals(VpnPacketFlowMode.PER_APP_ALLOWLIST, configuration.packetFlowMode)
        val builder = build(configuration, 33)
        assertTrue(builder.allowedPackageNames.isEmpty())
        assertEquals(listOf(OWNER), builder.disallowedPackageNames)
    }

    /**
     * Denylist: the owner first, then the plan's bypass apps (the user's and
     * the sdk's default rules alike), absent ones skipped.
     */
    @Test
    fun perAppSplitTunnelWithExcludedAppsDisallowsThemWithTheOwner() {
        val builder = build(capturingModes.first { it.name == "per-app split tunnel with excluded apps" }.configuration, 33)
        assertEquals(listOf(OWNER, EXCLUDED_APP), builder.disallowedPackageNames)
        assertTrue(builder.allowedPackageNames.isEmpty())
        assertEquals(
            listOf(OWNER, EXCLUDED_APP, ABSENT_APP),
            builder.calls.filter { it.startsWith("addDisallowedApplication ") }.map { it.substringAfter(' ') },
        )
    }

    /** No tunnel address from the sdk: the documentation fallbacks, so the tunnel still fails closed. */
    @Test
    fun theTunnelAddressesFallBackToDocumentationAddresses() {
        val builder = build(connected(), 33)
        assertEquals(
            listOf(VpnRoute(ESCAPE_FALLBACK_ADDRESS, 32), VpnRouteFixtures.canonical(VpnRoute(ESCAPE_FALLBACK_ADDRESS_IPV6, IPV6_PREFIX_LENGTH))),
            builder.addresses,
        )
        val sdkAddresses = build(capturingModes.first { it.name == "connected on the sdk's tunnel addresses" }.configuration, 33)
        assertEquals(
            listOf(VpnRoute("10.79.2.6", 32), VpnRouteFixtures.canonical(VpnRoute("fd00:7572:6e65:1::2", IPV6_PREFIX_LENGTH))),
            sdkAddresses.addresses,
        )
    }

    /**
     * Every call updatePfd made on the builder, in order, on both API paths
     * and on both sides of Q (setMetered): the configuration moved out of
     * MainService unchanged.
     */
    @Test
    fun theBuilderCallsAreTheOnesUpdatePfdMade() {
        for (apiLevel in listOf(28, 29, 32, 33)) {
            val head = listOf(
                "setSession URnetwork",
                "setMtu $MTU",
                "setBlocking false",
                "setUnderlyingNetworks null",
                "addDisallowedApplication $OWNER",
            ) + (if (29 <= apiLevel) listOf("setMetered false") else listOf()) + listOf(
                "allowFamily IPV4",
                "allowFamily IPV6",
                "addAddress $ESCAPE_FALLBACK_ADDRESS/32",
                "addDnsServer $DNS_STAND_IN_IPV4",
                "addAddress $ESCAPE_FALLBACK_ADDRESS_IPV6/$IPV6_PREFIX_LENGTH",
                "addDnsServer $DNS_STAND_IN_IPV6",
            )
            val ipv4Routes = if (33 <= apiLevel) {
                listOf("addRoute 0.0.0.0/0") + canonicalTexts(VpnRouteFixtures.excludedRoutesIpv4).map { "excludeRoute $it" }
            } else {
                canonicalTexts(VpnRouteFixtures.captureRoutesIpv4).map { "addRoute $it" }
            }
            val ipv6Routes = canonicalTexts(VpnRouteFixtures.captureRoutesIpv6).map { "addRoute $it" }
            assertEquals("API $apiLevel", head + ipv4Routes + ipv6Routes, build(connected(), apiLevel).calls)
        }
    }

    /**
     * The interface held for the user's connect before the device has its
     * destination (VpnPacketFlowConfiguration.held) is built as the
     * connection's is, call for call, on every API and with a split: the
     * packet flow that starts on it once the destination is set
     * (vpnTunnelStep's START_HELD_FLOW) runs on the interface the connect
     * would have established. So the app itself (its own API calls) and the
     * apps the user excluded stay outside it, the local network stays off it,
     * and every public destination is captured.
     */
    @Test
    fun theHeldInterfaceIsBuiltAsTheConnectionsIs() {
        for (apiLevel in apiLevels) {
            for (excludedAppIds in listOf(emptySet<String>(), setOf(EXCLUDED_APP))) {
                val connecting = configuration(
                    connected = false,
                    killSwitch = false,
                    connectRequested = true,
                    excludedAppIds = excludedAppIds,
                )
                val held = connecting.copy(held = true)
                assertEquals(VpnPacketFlowMode.DENYLIST, held.packetFlowMode)
                val builder = build(held, apiLevel)
                assertEquals("API $apiLevel", build(connecting, apiLevel).calls, builder.calls)
                assertTrue(builder.disallowedPackageNames.contains(OWNER))
                assertEquals(excludedAppIds.isNotEmpty(), builder.disallowedPackageNames.contains(EXCLUDED_APP))
                for (address in localProbesIpv4 + localProbesIpv6) {
                    assertFalse("API $apiLevel: the held interface captures $address", builder.captures(address))
                }
                for (address in publicProbesIpv4 + publicProbesIpv6) {
                    assertTrue("API $apiLevel: the held interface does not capture $address", builder.captures(address))
                }
            }
        }
    }

    /**
     * Every call the guard makes on the builder, in order, on both API paths
     * and on both sides of Q: the capturing modes' routes in place of the two
     * default routes.
     */
    @Test
    fun theAlwaysOnGuardCallsAreInOrder() {
        for (apiLevel in listOf(28, 29, 32, 33)) {
            val head = listOf(
                "setSession URnetwork — sign in required",
                "setMtu $ALWAYS_ON_GUARD_MTU",
                "setBlocking false",
                "setUnderlyingNetworks null",
                "addDisallowedApplication $OWNER",
                "addAddress 192.0.2.1/32",
                "addDnsServer 192.0.2.2",
                "addAddress $ESCAPE_FALLBACK_ADDRESS_IPV6/128",
                "addDnsServer 2001:db8::2",
            )
            val ipv4Routes = if (33 <= apiLevel) {
                listOf("addRoute 0.0.0.0/0") + canonicalTexts(VpnLocalRoutes.excludedRoutesIpv4).map { "excludeRoute $it" }
            } else {
                canonicalTexts(VpnLocalRoutes.captureRoutesIpv4).map { "addRoute $it" }
            }
            val ipv6Routes = canonicalTexts(VpnLocalRoutes.captureRoutesIpv6).map { "addRoute $it" }
            val metered = if (29 <= apiLevel) listOf("setMetered false") else listOf()
            assertEquals("API $apiLevel", head + ipv4Routes + ipv6Routes + metered, buildGuard(apiLevel).calls)
        }
    }

    /**
     * Always-on before sign-in leaves the local network reachable, as the
     * capturing modes do (owner decision, 2026-12-05): on every API and for
     * both families, every local destination, the shared address space
     * included, stays off the guard, while every public destination stays
     * captured with no exit, so internet traffic is still fail-closed until
     * sign-in. The guard's resolvers stay inside the capture routes, and the
     * app itself stays outside the guard so sign-in can reach the platform.
     * Before, the guard held both default routes with no exclusions and took
     * the local network too.
     */
    @Test
    fun theAlwaysOnGuardBeforeSignInLeavesTheLocalNetworkReachable() {
        val captured = mutableListOf<String>()
        for (apiLevel in apiLevels) {
            val builder = buildGuard(apiLevel)
            for (address in localProbesIpv4 + localProbesIpv6) {
                if (builder.captures(address)) {
                    captured += "API $apiLevel: $address"
                }
            }
            for (address in publicProbesIpv4 + publicProbesIpv6) {
                assertTrue("API $apiLevel: the guard does not capture $address", builder.captures(address))
            }
            assertEquals(
                "API $apiLevel",
                listOf("192.0.2.2", "2001:db8::2").map { InetAddress.getByName(it).hostAddress },
                builder.dnsServers,
            )
            for (dnsServer in builder.dnsServers) {
                assertTrue("API $apiLevel: the guard's dns $dnsServer is not captured", builder.captures(dnsServer))
            }
            assertEquals("API $apiLevel", listOf(OWNER), builder.disallowedPackageNames)
            assertTrue("API $apiLevel", builder.allowedPackageNames.isEmpty())
        }
        assertEquals("local destinations the guard captures", listOf<String>(), captured)
    }
}
