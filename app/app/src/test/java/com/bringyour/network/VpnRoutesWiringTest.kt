package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MainService.updatePfd builds the tunnel's routes from the sdk's one list of
 * local destinations (tunnel_local_routes.go) and from nothing else: API 33+
 * excludes Sdk.getTunnelExcludedRoutesIpv4 from the default route, older APIs
 * install Sdk.getTunnelCaptureRoutesIpv4, and IPv6 installs
 * Sdk.getTunnelCaptureRoutesIpv6 on every API, all inside the capturing path.
 * Before the sdk's list the service carried its own table, which excluded only
 * the three private IPv4 networks and sent link-local, multicast and broadcast
 * into the tunnel.
 */
class VpnRoutesWiringTest {
    companion object {
        private const val MAIN_SERVICE = "src/main/java/com/bringyour/network/MainService.kt"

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
        private fun normalized(source: String): String =
            source.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
                .lines()
                .joinToString(" ") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }
                .replace(Regex("""\s+"""), " ")

        private fun updatePfd(): String {
            val source = normalized(moduleFile(MAIN_SERVICE).readText())
            val start = source.indexOf("private fun updatePfd(")
            assertTrue("MainService has no updatePfd", 0 <= start)
            return block(source, source.indexOf('{', start))
        }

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

        private fun blockAfter(source: String, marker: String): String {
            val at = source.indexOf(marker)
            assertTrue("no `$marker`", 0 <= at)
            return block(source, at + marker.length - 1)
        }

        /** Every argument list `call(` is given in `source`, in order. */
        private fun calls(source: String, call: String): List<String> =
            Regex(Regex.escape(call) + """\((.*?)\)(?=\s*(?:\}|for |builder\.|if |$))""")
                .findAll(source)
                .map { it.groupValues[1] }
                .toList()
    }

    @Test
    fun updatePfdTakesItsRoutesFromTheSdk() {
        val capturing = blockAfter(updatePfd(), "if (!isEscape) {")
        val modern = blockAfter(capturing, "if (Build.VERSION_CODES.TIRAMISU <= Build.VERSION.SDK_INT) {")
        val legacy = blockAfter(capturing.substring(capturing.indexOf(modern) + modern.length), "else {")
        assertTrue(modern.contains("""builder.addRoute("0.0.0.0", 0)"""))
        assertTrue(
            modern.contains(
                "for (route in vpnRoutes(sdkStringListToList(Sdk.getTunnelExcludedRoutesIpv4()))) " +
                    "{ builder.excludeRoute(IpPrefix(route.inetAddress(), route.prefixLength)) }"
            )
        )
        assertTrue(
            legacy.contains(
                "for (route in vpnRoutes(sdkStringListToList(Sdk.getTunnelCaptureRoutesIpv4()))) " +
                    "{ builder.addRoute(route.inetAddress(), route.prefixLength) }"
            )
        )
        val ipv6 = capturing.substring(capturing.indexOf(legacy) + legacy.length)
        assertTrue(
            ipv6.contains(
                "for (route in vpnRoutes(sdkStringListToList(Sdk.getTunnelCaptureRoutesIpv6()))) " +
                    "{ builder.addRoute(route.inetAddress(), route.prefixLength) }"
            )
        )
    }

    /** No literal route table is left: every route is the sdk's, or the default route. */
    @Test
    fun updatePfdKeepsNoRouteTableOfItsOwn() {
        val body = updatePfd()
        assertEquals(
            listOf("\"0.0.0.0\", 0", "route.inetAddress(), route.prefixLength", "route.inetAddress(), route.prefixLength"),
            calls(body, "builder.addRoute"),
        )
        assertEquals(
            listOf("IpPrefix(route.inetAddress(), route.prefixLength)"),
            calls(body, "builder.excludeRoute"),
        )
        assertFalse(body.contains("InetAddress.getByName("))
        assertFalse(body.contains("vpnSubmitIpv6Routes"))
    }

    /** The escaping path adds no route, so nothing is captured there. */
    @Test
    fun onlyTheCapturingPathAddsRoutes() {
        val body = updatePfd()
        val capturing = blockAfter(body, "if (!isEscape) {")
        val outside = body.replace(capturing, "")
        assertFalse(outside.contains("builder.addRoute("))
        assertFalse(outside.contains("builder.excludeRoute("))
    }
}
