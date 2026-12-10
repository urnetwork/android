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

    @Test
    fun deviceHeadersAndEndpointRowsUseTheReportedMetadata() {
        val screen = sourceDirectory().resolve("BridgeScreen.kt").readText()
        assertTrue(screen.contains("when (device.whose)"))
        for ((kind, label) in listOf(
            "this_device" to "manage_devices_this_device",
            "own" to "bridge_own_device",
            "member" to "bridge_member_device",
            "tagged" to "bridge_tagged_device",
        )) {
            assertTrue(screen.contains("\"$kind\" -> stringResource(R.string.$label)"))
        }
        assertTrue(screen.contains("device.updatedAtMillis?.let {"))
        assertTrue(screen.contains("relativeTime(updatedAt, currentMinute, DateUtils.FORMAT_ABBREV_MONTH)"))
        assertTrue(screen.contains("stringResource(R.string.widget_updated_ago, age)"))
        assertTrue(screen.contains("\"listed\" -> R.string.bridge_listed"))
        assertTrue(screen.contains("lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED)"))
    }

    private fun sourceDirectory(): File {
        val path = "src/main/java/com/bringyour/network/ui/account/bridge"
        return listOf("", "app/", "app/app/")
            .map { File(it + path) }
            .first { it.isDirectory }
    }
}
