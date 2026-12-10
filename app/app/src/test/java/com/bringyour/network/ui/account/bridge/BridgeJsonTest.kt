package com.bringyour.network.ui.account.bridge

import java.time.Instant
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeJsonTest {
    @Test
    fun readsDeviceOrderAndPublishedEntriesFromListenersAppList() {
        // The rows exercised by TestListenersAppListAnswersTheSectionsShape.
        val devices = decodeBridgeDevices(
            """
            {"v":1,"disclosure":"acknowledged","disclosure_version":2,"lists":"all","devices":[
              {"sidecar":"phone-id","name":"phone","private_name":"phone.net.ur.example",
               "address":"100.64.0.2","whose":"this_device","online":true,"withheld":null,"badge":"","entries":[
                {"kind":"socket","proto":"tcp","port":3000,"address":"100.64.0.2:3000",
                 "private_name":"phone.net.ur.example:3000","desc":"vite","badge":"listed","openable":true}
              ]},
              {"sidecar":"laptop-id","name":"laptop","private_name":"laptop.net.ur.example",
               "address":"100.64.0.3","whose":"own","online":true,"badge":"","entries":[
                {"kind":"socket","proto":"tcp","port":5432,"address":"100.64.0.3:5432",
                 "desc":"postgres","desc_by":"program","badge":"blocked"}
              ]},
              {"sidecar":"desktop-id","whose":"member","online":true,"badge":"","entries":[
                {"kind":"socket","proto":"tcp","port":8080,"address":"100.64.0.4:8080",
                 "badge":"reachable","rule":"listeners rule","open_url":"http://100.64.0.4:8080"}
              ]},
              {"sidecar":"nowhere-id","whose":"member","online":false,"withheld":null,"badge":"waiting","entries":[]},
              {"sidecar":"server-id","whose":"tagged","online":false,"withheld":"network_ack",
               "badge":"waiting","waiting":"network_ack","entries":[]}
            ]}
            """.trimIndent(),
        )

        assertEquals(listOf("this_device", "own", "member", "member", "tagged"), devices.map { it.whose })
        assertTrue(devices.first().thisDevice)
        assertEquals("phone.net.ur.example", devices.first().privateName)
        assertEquals("100.64.0.2:3000", devices.first().entries.single().address)
        assertEquals("listed", devices.first().entries.single().badge)
        assertEquals("postgres", devices[1].entries.single().serviceSummary)
        assertEquals("blocked", devices[1].entries.single().badge)
        assertEquals("reachable", devices[2].entries.single().badge)
        assertEquals(listOf(BridgeDeviceStatus.Waiting, BridgeDeviceStatus.Waiting), devices.takeLast(2).map { it.status })
    }

    @Test
    fun separatesEmptyWithheldSuspendedAndOfflineDevices() {
        val devices = decodeBridgeDevices(
            """
            {"v":1,"devices":[
              {"sidecar":"empty","whose":"this_device","online":false,"entries":[]},
              {"sidecar":"withheld","whose":"member","withheld":"hidden","entries":[]},
              {"sidecar":"suspended","whose":"member","suspended":true,"entries":[]},
              {"sidecar":"offline","whose":"member","badge":"offline","truncated":true,"entries":[]}
            ]}
            """.trimIndent(),
        )
        assertEquals(
            listOf(BridgeDeviceStatus.None, BridgeDeviceStatus.Unavailable, BridgeDeviceStatus.Suspended, BridgeDeviceStatus.Offline),
            devices.map { it.status },
        )
        assertTrue(devices.last().truncated)
    }

    @Test
    fun treatsAnEmptyListAsCurrentOnlyWhileItsDeviceIsOnline() {
        val (reachable, offline) = decodeBridgeDevices(
            """
            {"v":1,"devices":[
              {"sidecar":"current-empty","whose":"own","address":"100.64.0.3","online":true,
               "updated":"2026-12-06T19:08Z","badge":"","entries":[]},
              {"sidecar":"previously-empty","whose":"member","address":"100.64.0.4","online":false,
               "updated":"2026-12-06T18:00Z","badge":"offline","entries":[]}
            ]}
            """.trimIndent(),
        )

        assertEquals(BridgeDeviceStatus.None, reachable.status)
        assertTrue(reachable.hasCurrentEmptyList)
        assertEquals(BridgeDeviceStatus.Offline, offline.status)
        assertTrue(offline.entries.isEmpty())
        assertFalse(offline.hasCurrentEmptyList)
    }

    @Test
    fun readsUtcMinuteAgesAndLeavesMissingOrInvalidAgesAbsent() {
        val devices = decodeBridgeDevices(
            """
            {"v":1,"devices":[
              {"sidecar":"phone","whose":"this_device","updated":"2026-12-01T17:05Z","entries":[]},
              {"sidecar":"untimed","whose":"own","updated":"","entries":[]},
              {"sidecar":"no-date","whose":"member","entries":[]},
              {"sidecar":"invalid-date","whose":"tagged","updated":"2026-02-30T17:05Z","entries":[]}
            ]}
            """.trimIndent(),
        )

        val expected = Instant.parse("2026-12-01T17:05:00Z").toEpochMilli()
        assertEquals(listOf(expected, null, null, null), devices.map { it.updatedAtMillis })
    }

    @Test
    fun doesNotDisplayOwnViewOrHiddenEntries() {
        val devices = decodeBridgeDevices(
            """
            {"v":1,"devices":[{"sidecar":"phone-id","whose":"this_device","entries":[
              {"kind":"tls","name":"name.example","port":443,"badge":"listed"},
              {"kind":"socket","port":9222,"badge":"this_device_only"},
              {"kind":"socket","port":5432,"badge":"not_over_overlay"},
              {"kind":"socket","port":8080,"badge":"map_it"},
              {"kind":"socket","port":5000,"hidden":true}
            ]}]}
            """.trimIndent(),
        )
        assertEquals("name.example", devices.single().entries.single().name)
    }

    @Test
    fun readsAnEmptyListenersList() {
        // TestSidecarListenersRemoteCallsAndTheirConfirmations uses this empty answer.
        assertEquals(emptyList<BridgeDevice>(), decodeBridgeDevices("""{"v":1,"disclosure":"acknowledged","lists":"all","devices":[]}"""))
    }

    @Test(expected = SerializationException::class)
    fun refusesAnUnsupportedShape() {
        decodeBridgeDevices("""{"v":2,"devices":[]}""")
    }

    @Test(expected = SerializationException::class)
    fun refusesDuplicateDeviceIdentities() {
        decodeBridgeDevices(
            """{"v":1,"devices":[{"sidecar":"same","whose":"own","entries":[]},{"sidecar":"same","whose":"member","entries":[]}]}""",
        )
    }
}
