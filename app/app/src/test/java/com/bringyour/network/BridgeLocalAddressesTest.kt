package com.bringyour.network

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Test

class BridgeLocalAddressesTest {
    private fun at(vararg addresses: String) = addresses.map { InetAddress.getByName(it) }

    @Test
    fun allThreeKindsMakeOneListWithoutZones() {
        val zoned = java.net.Inet6Address.getByAddress(null, InetAddress.getByName("fe80::7").address, 3)
        assertEquals(
            listOf("192.0.2.1", "192.0.2.40", "2001:db8:0:0:0:0:0:53", "fe80:0:0:0:0:0:0:7"),
            bridgeLocalAddresses(at("192.0.2.40") + zoned, at("192.0.2.1"), at("192.0.2.1", "2001:db8::53")),
        )
    }

    // half a list would route the rest of the phone's own network into the tunnel
    @Test
    fun withOneKindMissingThereIsNoList() {
        assertEquals(emptyList<String>(), bridgeLocalAddresses(emptyList(), at("192.0.2.1"), at("192.0.2.1")))
        assertEquals(emptyList<String>(), bridgeLocalAddresses(at("192.0.2.40"), emptyList(), at("192.0.2.1")))
        assertEquals(emptyList<String>(), bridgeLocalAddresses(at("192.0.2.40"), at("192.0.2.1"), emptyList()))
        // a route straight onto the link has the unspecified address as its gateway
        assertEquals(emptyList<String>(), bridgeLocalAddresses(at("192.0.2.40"), at("0.0.0.0", "::"), at("192.0.2.1")))
    }

    @Test
    fun theDeviceHearsEachChangeOnce() {
        val given = mutableListOf<List<String>>()
        val local = BridgeLocalAddresses { given += it }
        local.onPath(emptyList())
        assertEquals(emptyList<List<String>>(), given)
        local.onPath(listOf("192.0.2.1"))
        local.onPath(listOf("192.0.2.1"))
        local.onPath(emptyList())
        assertEquals(listOf(listOf("192.0.2.1"), emptyList()), given)
    }
}
