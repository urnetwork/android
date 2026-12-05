package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MainService hands the VPN builder to the pure configuration
 * (VpnTunnelBuilder.kt) and adds nothing of its own: updatePfd feeds
 * configureVpnTunnel the sdk's route lists (Sdk.getTunnelExcludedRoutesIpv4,
 * Sdk.getTunnelCaptureRoutesIpv4 and Sdk.getTunnelCaptureRoutesIpv6, from the
 * sdk's one list of local destinations, tunnel_local_routes.go) and the
 * device's API level, establishAlwaysOnGuard runs configureVpnAlwaysOnGuard,
 * and the adapter forwards each call to the real builder unchanged. So what
 * VpnTunnelBuilderTest runs is what the service installs. Before the sdk's
 * list the service carried its own route table, which excluded only the three
 * private IPv4 networks and sent link-local, multicast and broadcast into the
 * tunnel.
 */
class VpnRoutesWiringTest {
    companion object {
        private const val MAIN_SERVICE = "src/main/java/com/bringyour/network/MainService.kt"
        private const val TUNNEL_BUILDER = "src/main/java/com/bringyour/network/VpnTunnelBuilder.kt"

        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start higher up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        /** The source without comments, each whitespace run one space. */
        private fun normalized(path: String): String =
            moduleFile(path).readText()
                .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
                .lines()
                .joinToString(" ") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }
                .replace(Regex("""\s+"""), " ")

        /** The brace-matched block that opens at `open`, braces in strings ignored. */
        private fun block(source: String, open: Int): String {
            assertTrue("no block", 0 <= open && source[open] == '{')
            var depth = 0
            var inString = false
            var i = open
            while (i < source.length) {
                val c = source[i]
                when {
                    inString && c == '\\' -> i += 1
                    c == '"' -> inString = !inString
                    !inString && c == '{' -> depth += 1
                    !inString && c == '}' -> {
                        depth -= 1
                        if (depth == 0) {
                            return source.substring(open, i + 1)
                        }
                    }
                }
                i += 1
            }
            throw AssertionError("unterminated block")
        }

        /** The body of the declaration that starts with `marker`. */
        private fun body(source: String, marker: String): String {
            val at = source.indexOf(marker)
            assertTrue("no `$marker`", 0 <= at)
            return block(source, source.indexOf('{', at + marker.length))
        }

        /** Every argument list `call(` is given in `source`, in order. */
        private fun calls(source: String, call: String): List<String> =
            Regex(Regex.escape(call) + """\((.*?)\)(?=\s*(?:\}|for |builder\.|if |$))""")
                .findAll(source)
                .map { it.groupValues[1] }
                .toList()
    }

    /**
     * updatePfd builds through configureVpnTunnel with the real builder, the
     * device's API level and the sdk's three route lists in their places, and
     * then establishes that builder; it makes no builder call of its own.
     */
    @Test
    fun updatePfdConfiguresTheBuilderThroughTheSeam() {
        val updatePfd = body(normalized(MAIN_SERVICE), "private fun updatePfd(")
        val configure = updatePfd.substring(updatePfd.indexOf("configureVpnTunnel("))
        for (argument in listOf(
            "builder = VpnServiceTunnelBuilder(builder)",
            "apiLevel = Build.VERSION.SDK_INT",
            "excludedRoutesIpv4 = sdkStringListToList(Sdk.getTunnelExcludedRoutesIpv4())",
            "captureRoutesIpv4 = sdkStringListToList(Sdk.getTunnelCaptureRoutesIpv4())",
            "captureRoutesIpv6 = sdkStringListToList(Sdk.getTunnelCaptureRoutesIpv6())",
            "packageName = packageName",
            "defaultExcludedPackageNames = defaultExcludedPackageNames()",
        )) {
            assertTrue("updatePfd does not pass `$argument`", configure.contains(argument))
        }
        assertTrue(updatePfd.indexOf("configureVpnTunnel(") < updatePfd.indexOf("builder.establish()"))
        for (call in listOf("addRoute(", "excludeRoute(", "addAddress(", "addDnsServer(", "allowFamily(", "addAllowedApplication(", "addDisallowedApplication(")) {
            assertFalse("updatePfd calls builder.$call itself", updatePfd.contains("builder.$call"))
        }
    }

    /** The guard builds through configureVpnAlwaysOnGuard and reads nothing from the sdk. */
    @Test
    fun theAlwaysOnGuardConfiguresTheBuilderThroughTheSeam() {
        val guard = body(normalized(MAIN_SERVICE), "private fun establishAlwaysOnGuard(")
        assertTrue(
            guard.contains(
                "configureVpnAlwaysOnGuard( builder = VpnServiceTunnelBuilder(builder), " +
                    "apiLevel = Build.VERSION.SDK_INT, packageName = packageName, )"
            )
        )
        assertTrue(guard.indexOf("configureVpnAlwaysOnGuard(") < guard.indexOf("builder.establish()"))
        assertFalse(guard.contains("Sdk."))
        val configureGuard = body(normalized(TUNNEL_BUILDER), "internal fun configureVpnAlwaysOnGuard(")
        assertFalse(configureGuard.contains("Sdk."))
    }

    /** Each adapter method forwards its own call to the real builder, unchanged. */
    @Test
    fun theAdapterForwardsEveryCallOneForOne() {
        val adapter = body(
            normalized(MAIN_SERVICE),
            "private class VpnServiceTunnelBuilder(private val builder: VpnService.Builder) : VpnTunnelBuilder",
        )
        val forwards = mapOf(
            "setSession(session: String)" to "builder.setSession(session)",
            "setMtu(mtu: Int)" to "builder.setMtu(mtu)",
            "setBlocking(blocking: Boolean)" to "builder.setBlocking(blocking)",
            "setUnderlyingNetworks(networks: Array<Network>?)" to "builder.setUnderlyingNetworks(networks)",
            "addAllowedApplication(packageName: String)" to "builder.addAllowedApplication(packageName)",
            "addDisallowedApplication(packageName: String)" to "builder.addDisallowedApplication(packageName)",
            "setMetered(metered: Boolean)" to "builder.setMetered(metered)",
            "allowFamily(family: VpnAddressFamily)" to
                "builder.allowFamily( when (family) { VpnAddressFamily.IPV4 -> AF_INET VpnAddressFamily.IPV6 -> AF_INET6 } )",
            "addAddress(address: String, prefixLength: Int)" to "builder.addAddress(address, prefixLength)",
            "addDnsServer(address: String)" to "builder.addDnsServer(address)",
            "addRoute(address: String, prefixLength: Int)" to "builder.addRoute(address, prefixLength)",
            "addRoute(address: InetAddress, prefixLength: Int)" to "builder.addRoute(address, prefixLength)",
            "excludeRoute(address: InetAddress, prefixLength: Int)" to "builder.excludeRoute(IpPrefix(address, prefixLength))",
        )
        val overrides = Regex("""override fun """).findAll(adapter).count()
        assertEquals("the adapter's overrides", forwards.size, overrides)
        for ((signature, forward) in forwards) {
            val method = body(adapter, "override fun $signature")
            assertEquals(signature, "{ $forward }", method)
        }
    }

    /**
     * No literal route table is left: in the builder configuration every route
     * is the sdk's, the API 33+ default route, or the guard's two default
     * routes; MainService and VpnRoutes.kt install none.
     */
    @Test
    fun noRouteTableIsLeftOutsideTheSdk() {
        val tunnelBuilder = normalized(TUNNEL_BUILDER)
        val configureTunnel = body(tunnelBuilder, "internal fun configureVpnTunnel(")
        assertEquals(
            listOf("\"0.0.0.0\", 0", "route.inetAddress(), route.prefixLength", "route.inetAddress(), route.prefixLength"),
            calls(configureTunnel, "builder.addRoute"),
        )
        assertEquals(listOf("route.inetAddress(), route.prefixLength"), calls(configureTunnel, "builder.excludeRoute"))
        val configureGuard = body(tunnelBuilder, "internal fun configureVpnAlwaysOnGuard(")
        assertEquals(listOf("\"0.0.0.0\", 0", "\"::\", 0"), calls(configureGuard, "builder.addRoute"))
        assertFalse(configureGuard.contains("excludeRoute"))
        assertFalse(tunnelBuilder.contains("InetAddress.getByName("))
        assertFalse(tunnelBuilder.contains("vpnSubmitIpv6Routes"))
        val mainService = normalized(MAIN_SERVICE)
        val outsideAdapter = mainService.replace(
            body(mainService, "private class VpnServiceTunnelBuilder(private val builder: VpnService.Builder) : VpnTunnelBuilder"),
            "",
        )
        assertFalse(outsideAdapter.contains(".addRoute("))
        assertFalse(outsideAdapter.contains(".excludeRoute("))
        val vpnRoutes = normalized("src/main/java/com/bringyour/network/VpnRoutes.kt")
        assertFalse(Regex(""""\d{1,3}(\.\d{1,3}){3}"""").containsMatchIn(vpnRoutes))
    }

    /** Escape modes add no route and no DNS: both live only in the capturing branch. */
    @Test
    fun onlyTheCapturingPathAddsRoutesAndDns() {
        val configureTunnel = body(normalized(TUNNEL_BUILDER), "internal fun configureVpnTunnel(")
        val capturing = body(configureTunnel, "if (!isEscape)")
        val outside = configureTunnel.replace(capturing, "")
        for (call in listOf("builder.addRoute(", "builder.excludeRoute(", "builder.addDnsServer(")) {
            assertFalse("`$call` outside the capturing branch", outside.contains(call))
            assertTrue("`$call` missing from the capturing branch", capturing.contains(call))
        }
    }
}
