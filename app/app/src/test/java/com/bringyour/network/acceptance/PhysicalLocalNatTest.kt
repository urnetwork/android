package com.bringyour.network.acceptance

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The local nat object the status and the storm rows carry, which the runner parses by these keys. */
class PhysicalLocalNatTest {
    private class Device

    private val sample = PhysicalLocalNatSample(
        connected = true, admitted = true,
        udpFlows = 3, tcpFlows = 2, icmpFlows = 1, flows = 6,
        udpPeakFlows = 7, tcpPeakFlows = 5, icmpPeakFlows = 1, peakFlows = 11,
        udpFlowRefusals = 13, tcpFlowRefusals = 17, icmpFlowRefusals = 19,
        packetRefusals = 23, parentRefusals = 29,
        udpEvictions = 31, tcpEvictions = 37, icmpEvictions = 41,
        unadmittedDrops = 43,
        ledgerUsedBytes = 1_032_297, ledgerTotalBytes = 1_537_911,
    )

    @Test
    fun theObjectHasExactlyTheRunnersKeysInOrder() {
        assertEquals(
            listOf(
                "connected", "admitted", "udpFlows", "tcpFlows", "icmpFlows", "flows",
                "udpPeakFlows", "tcpPeakFlows", "icmpPeakFlows", "peakFlows",
                "udpFlowRefusals", "tcpFlowRefusals", "icmpFlowRefusals", "packetRefusals", "parentRefusals",
                "udpEvictions", "tcpEvictions", "icmpEvictions", "unadmittedDrops",
                "ledgerUsedBytes", "ledgerTotalBytes",
            ),
            sample.fields().keys.toList(),
        )
    }

    @Test
    fun eachValueReachesItsKeyAsJson() {
        val json = Json.parseToJsonElement(physicalJsonText(mapOf(PHYSICAL_LOCAL_NAT_FIELD to sample.fields())))
            .jsonObject.getValue("localNat").jsonObject
        assertEquals(true, json.getValue("connected").jsonPrimitive.boolean)
        assertEquals(true, json.getValue("admitted").jsonPrimitive.boolean)
        val expected = linkedMapOf(
            "udpFlows" to 3L, "tcpFlows" to 2L, "icmpFlows" to 1L, "flows" to 6L,
            "udpPeakFlows" to 7L, "tcpPeakFlows" to 5L, "icmpPeakFlows" to 1L, "peakFlows" to 11L,
            "udpFlowRefusals" to 13L, "tcpFlowRefusals" to 17L, "icmpFlowRefusals" to 19L,
            "packetRefusals" to 23L, "parentRefusals" to 29L,
            "udpEvictions" to 31L, "tcpEvictions" to 37L, "icmpEvictions" to 41L, "unadmittedDrops" to 43L,
            "ledgerUsedBytes" to 1_032_297L, "ledgerTotalBytes" to 1_537_911L,
        )
        for ((key, value) in expected) {
            assertEquals(key, value, json.getValue(key).jsonPrimitive.long)
        }
        assertEquals(expected.size + 2, json.size)
    }

    @Test
    fun aDisconnectedDeviceReportsItsLedgerWithNoFlows() {
        val disconnected = PhysicalLocalNatSample(
            connected = false, admitted = false,
            udpFlows = 0, tcpFlows = 0, icmpFlows = 0, flows = 0,
            udpPeakFlows = 0, tcpPeakFlows = 0, icmpPeakFlows = 0, peakFlows = 0,
            udpFlowRefusals = 0, tcpFlowRefusals = 0, icmpFlowRefusals = 0, packetRefusals = 0, parentRefusals = 0,
            udpEvictions = 0, tcpEvictions = 0, icmpEvictions = 0, unadmittedDrops = 0,
            ledgerUsedBytes = 245_760, ledgerTotalBytes = 1_537_911,
        )
        val fields = disconnected.fields()
        assertEquals(false, fields["connected"])
        assertEquals(false, fields["admitted"])
        assertEquals(0L, fields["flows"])
        assertEquals(245_760L, fields["ledgerUsedBytes"])
    }

    @Test
    fun oneReadOfTheCapturedDeviceGivesTheFields() {
        val device = Device()
        var reads = 0
        val fields = physicalLocalNatFields(device) { captured ->
            reads++
            assertSame(device, captured)
            sample
        }
        assertEquals(1, reads)
        assertEquals(sample.fields(), fields)
    }

    @Test
    fun noDeviceAndAFailedReadGiveNoFields() {
        var reads = 0
        assertNull(physicalLocalNatFields<Device>(null) { reads++; sample })
        assertEquals(0, reads)
        assertNull(physicalLocalNatFields(Device()) { reads++; throw IllegalStateException("synthetic read failed") })
        assertEquals(1, reads)
    }
}
