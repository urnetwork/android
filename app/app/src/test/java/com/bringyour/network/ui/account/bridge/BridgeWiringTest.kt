package com.bringyour.network.ui.account.bridge

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeWiringTest {
    @Test
    fun passiveBridgeOnlyReadsPublishedListenerLists() {
        val sources = sourceDirectory()
            .listFiles().orEmpty()
            .filter { it.extension == "kt" }
            .joinToString("\n") { it.readText() }

        assertTrue(sources.contains("""owner.sidecar.listeners().list("""))
        assertTrue(sources.contains("""{"include_own_view":false}"""))
        for (call in listOf("addListener", "refresh", "openDisclosure", "ackDisclosure", "confirm")) {
            assertFalse("Bridge invokes $call", Regex("""\.\s*$call\s*\(""").containsMatchIn(sources))
        }
    }

    @Test
    fun emptyEndpointMessageUsesCurrentListState() {
        val screen = sourceDirectory().resolve("BridgeScreen.kt").readText()
        val message = "BridgeStatusLine(R.string.bridge_no_endpoints)"
        assertTrue(
            screen.contains(
                """
                if (device.hasCurrentEmptyList) {
                    $message
                }
                """.trimIndent().prependIndent("    "),
            ),
        )
        assertTrue(screen.contains("BridgeDeviceStatus.Offline -> R.string.network_menu_offline"))
    }

    private fun sourceDirectory(): File {
        val path = "src/main/java/com/bringyour/network/ui/account/bridge"
        return listOf("", "app/", "app/app/")
            .map { File(it + path) }
            .first { it.isDirectory }
    }
}
