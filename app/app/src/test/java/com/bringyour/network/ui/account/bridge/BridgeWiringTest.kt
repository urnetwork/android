package com.bringyour.network.ui.account.bridge

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pinned native SDK's subscription and peer refresh can persist a publishing prompt. */
class BridgeWiringTest {
    @Test
    fun passiveBridgeOnlyReadsPublishedListenerLists() {
        val path = "src/main/java/com/bringyour/network/ui/account/bridge"
        val sources = listOf("", "app/", "app/app/")
            .map { File(it + path) }
            .first { it.isDirectory }
            .listFiles().orEmpty()
            .filter { it.extension == "kt" }
            .joinToString("\n") { it.readText() }

        assertTrue(sources.contains("""owner.sidecar.listeners().list("""))
        assertTrue(sources.contains("""{"include_own_view":false}"""))
        for (call in listOf("addListener", "refresh", "openDisclosure", "ackDisclosure", "confirm")) {
            assertFalse("Bridge invokes $call", Regex("""\.\s*$call\s*\(""").containsMatchIn(sources))
        }
    }
}
