package com.bringyour.network.ui.account.bridge

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeEndpointsTest {
    private val entry = BridgeEndpoint("socket", "tcp", 443, "host.example:443", badge = "reachable",
        openable = true, openUrl = "https://host.example:443")
    private fun overview(e: BridgeEndpoint, whose: String = "member") =
        BridgeOverview(null, listOf(BridgeDevice("sidecar", whose = whose, entries = listOf(e))))

    @Test
    fun opensOnlyTheExactOfferedWebAuthorityForCurrentReachabilityOrTheLocalList() {
        fun open(e: BridgeEndpoint, whose: String = "member") = overview(e, whose).endpoint(BridgeTarget("sidecar", e), BridgeEndpointAction.Open)
        assertEquals(entry.openUrl, open(entry))
        assertEquals(entry.openUrl, open(entry.copy(badge = "listed"), "this_device"))
        assertNull(open(entry.copy(badge = "listed")))
        for (badge in listOf("blocked", "offline", "not_from_here", "hidden")) assertNull(open(entry.copy(badge = badge)))
        for (url in listOf("file://host.example:443", "https://host.example:443/path", "https://host.example:443?x",
            "https://host.example:443#x", "https://user@host.example:443", "https://other.example:443", "")) {
            assertNull(open(entry.copy(openUrl = url)))
        }
    }

    @Test
    fun copyUsesTheFreshPublishedAddressAndNeverAWithheldOrAmbiguousRow() {
        val blocked = entry.copy(badge = "blocked", rule = "port rule", ask = true)
        val target = BridgeTarget("sidecar", blocked)
        val view = overview(blocked)
        assertEquals(blocked.address, view.endpoint(target, BridgeEndpointAction.Copy))
        assertEquals(blocked, view.blocked(target))
        assertNull(view.endpoint(BridgeTarget("different", blocked), BridgeEndpointAction.Copy))
        for (device in listOf(view.devices.single().copy(suspended = true), view.devices.single().copy(withheld = "hidden"),
            view.devices.single().copy(entries = listOf(blocked, blocked)))) {
            assertNull(view.copy(devices = listOf(device)).endpoint(target, BridgeEndpointAction.Copy))
            assertNull(view.copy(devices = listOf(device)).blocked(target))
        }
        assertNull(overview(entry).blocked(target))
    }

    @Test
    fun actionsAndBlockedDetailCloseOnScopeChangeStaleRowsOrLostAuthority() {
        var active = true
        val scope = BridgeScope { active }
        val model = BridgeScreenModel(SidecarHostState.Online) { BridgeState.Host(SidecarHostState.NotSignedIn) }
        val blocked = entry.copy(badge = "blocked", rule = "port rule")
        val target = BridgeTarget("sidecar", blocked)
        model.begin(scope)
        model.publish(scope, overview(blocked))
        val results = BridgePlace.Endpoints(true, "socket")
        model.navigate(BridgePlace.Endpoints(true, "tls"))
        assertNull(model.endpoint(scope, target, BridgeEndpointAction.Copy))
        model.navigate(BridgePlace.Blocked(target, model.place))
        assertEquals(BridgePlace.Endpoints(true, "tls"), model.place)
        model.navigate(results)
        model.navigate(BridgePlace.Blocked(target, results))
        assertTrue(model.back())
        assertEquals(results, model.place)
        assertEquals(blocked.address, model.endpoint(scope, target, BridgeEndpointAction.Copy))
        model.publish(scope, null)
        assertNull(model.endpoint(scope, target, BridgeEndpointAction.Copy))
        model.publish(scope, overview(blocked))
        model.navigate(BridgePlace.Blocked(target, results))
        model.publish(scope, overview(entry))
        assertEquals(BridgePlace.Devices, model.place)
        model.navigate(BridgePlace.Device("sidecar"))
        active = false
        assertNull(model.endpoint(scope, BridgeTarget("sidecar", entry), BridgeEndpointAction.Open))
        assertFalse(model.back())
    }
}
