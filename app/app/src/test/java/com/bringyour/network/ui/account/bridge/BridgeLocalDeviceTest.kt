package com.bringyour.network.ui.account.bridge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BridgeLocalDeviceTest {
    private fun json(entries: String, whose: String = "this_device", withheld: String = "null") =
        """{"v":1,"devices":[{"sidecar":"local","whose":"$whose","withheld":$withheld,"entries":[$entries]}]}"""
    private fun entry(kind: String, hidden: Boolean = false) =
        """{"kind":"$kind","port":443,"proto":"tcp","badge":"${if (hidden) "hidden" else "listed"}","hidden":$hidden}"""
    private val published = json(listOf("socket", "map", "forward", "ssh", "tls", "sock").joinToString(",") { entry(it) })

    @Test
    fun onlyTheVerifiedCurrentDeviceAndItsActualOverlayPortsAreManageable() {
        val device = bridgeLocalDevice(published, "local", "local")!!
        val port = device.ports.single()
        assertEquals(listOf("socket", "map", "forward", "ssh"), port.entries.map { it.kind })
        assertTrue(device.permits(BridgeLocalAction.HidePort("local", port, true)))
        assertFalse(device.permits(BridgeLocalAction.HidePort("other", port, true)))
        assertFalse(device.permits(BridgeLocalAction.HidePort("local", port, false)))
        assertNull(bridgeLocalDevice(published, "other", "local"))
        assertNull(bridgeLocalDevice(json(entry("socket"), whose = "own"), "local", "local"))
        assertNull(bridgeLocalDevice(json(entry("socket"), withheld = "\"disclosure\""), "local", "local"))
    }

    @Test
    fun unhideRequiresAConfirmedFreshHiddenPortOrTheWholeHiddenDevice() {
        val device = bridgeLocalDevice(json(entry("socket", true)), "local", "local")!!
        val port = device.ports.single()
        val action = BridgeLocalAction.HidePort("local", port, false)
        assertTrue(device.permits(action))
        assertFalse(bridgeLocalDevice(published, "local", "local")!!.permits(action))
        assertFalse(device.permits(BridgeLocalAction.Label("local", port, "web", "_http._tcp")))
        val whole = bridgeLocalDevice(json(entry("socket", true), withheld = "\"hidden\""), "local", "local")!!
        assertTrue(whole.ports.isEmpty())
        assertFalse(whole.permits(action))
        assertTrue(whole.permits(BridgeLocalAction.Device("local", false)))
        assertFalse(whole.permits(BridgeLocalAction.Device("local", true)))
    }

    @Test
    fun renameChecksAllPortRowsAndClearingCannotSilentlyRetainAnIncompatibleType() {
        val device = bridgeLocalDevice(published, "local", "local")!!
        val local = device.ports.single()
        assertTrue(device.permits(BridgeLocalAction.Label("local", local, "docs", "_http._tcp")))
        assertTrue(device.permits(BridgeLocalAction.Label("local", local, "", "")))
        assertFalse(device.permits(BridgeLocalAction.Label("local", local, "", "none")))
        assertFalse(device.permits(BridgeLocalAction.Label("local", local, "docs", "wrong type")))
        assertFalse(device.permits(BridgeLocalAction.Label("local", local.copy(entries = emptyList()), "docs", "none")))
    }

    @Test
    fun navigationAndOwnerChangesRetirePendingConfirmedMutations() = runTest {
        val value = bridgeLocalDevice(published, "local", "local")!!
        var active = true
        var nativeChanges = 0
        val source = object : BridgeLocalSource {
            override fun current() = active
            override fun localDevice(id: String) = value
            override fun change(action: BridgeLocalAction, currentPage: () -> Boolean) {
                if (currentPage()) nativeChanges++
            }
        }
        fun open() = BridgeLocalPage("local", source, this, StandardTestDispatcher(testScheduler)) {}.also { it.reload(); runCurrent() }
        val page = open()
        page.apply(BridgeLocalAction.Device("local", true))
        page.close()
        runCurrent()
        assertEquals(0, nativeChanges)
        val next = open()
        next.apply(BridgeLocalAction.Device("local", true))
        active = false
        runCurrent()
        assertEquals(0, nativeChanges)
        next.close()
    }
}
