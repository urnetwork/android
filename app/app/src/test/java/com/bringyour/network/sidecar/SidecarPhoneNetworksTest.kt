package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Test

/** When the phone counts as offline, which is what a set-up that failed waits on. */
class SidecarPhoneNetworksTest {
    private val told = mutableListOf<Boolean>()
    private val networks = SidecarPhoneNetworks<String> { told += it }

    @Test
    fun aPhoneThatStartsWithoutANetworkSaysSoOnce() {
        networks.onNone()
        networks.onNone()
        assertEquals(listOf(true), told)
        networks.onAvailable("wifi")
        assertEquals(listOf(true, false), told)
    }

    @Test
    fun oneNetworkOfTwoIsEnough() {
        networks.onAvailable("wifi")
        networks.onAvailable("cellular")
        networks.onLost("wifi")
        assertEquals(listOf(false), told)
        networks.onLost("cellular")
        assertEquals(listOf(false, true), told)
    }

    @Test
    fun aNetworkThatCameBeforeTheAnswerStands() {
        networks.onAvailable("wifi")
        networks.onNone()
        assertEquals(listOf(false), told)
    }

    @Test
    fun aNetworkNeverSeenIsNoneLost() {
        networks.onAvailable("wifi")
        networks.onLost("cellular")
        assertEquals(listOf(false), told)
    }
}
