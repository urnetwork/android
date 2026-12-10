package com.bringyour.network.ui.account.bridge

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeWiringTest {
    @Test
    fun passiveBridgeOnlyReadsPublishedListenerLists() {
        val adapter = sourceDirectory().resolve("BridgeViewModel.kt").readText()
        val read = adapter.substringAfter("fun read(): BridgeOverview?").substringBefore("override fun disclosure(")
        assertTrue(read.contains("""owner.sidecar.listeners().list("""))
        assertTrue(read.contains("""{"include_own_view":false}"""))
        for (call in listOf("subscribe", "refresh", "openDisclosure", "ackDisclosure", "confirm")) {
            assertFalse("Passive read invokes $call", Regex("""\.\s*$call\s*\(""").containsMatchIn(read))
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

    @Test
    fun nativePublishingDialogIsMountedAcrossAllResumedBridgeDestinations() {
        val screen = sourceDirectory().resolve("BridgeScreen.kt").readText()
        val dialog = "BridgePublishingDialog(viewModel.publishing)"
        assertTrue(screen.substringBefore("    Scaffold(").contains(dialog))
        assertFalse(screen.substringAfter("    Scaffold(").contains(dialog))
        val control = sourceDirectory().resolve("BridgePublishingControls.kt").readText()
        assertFalse(control.substringBefore("fun BridgePublishingDialog(").contains("AlertDialog("))
        assertTrue(control.substringAfter("fun BridgePublishingDialog(").contains("publishing.opened(shown)"))
    }

    private fun sourceDirectory(): File {
        val path = "src/main/java/com/bringyour/network/ui/account/bridge"
        return listOf("", "app/", "app/app/")
            .map { File(it + path) }
            .first { it.isDirectory }
    }
}
