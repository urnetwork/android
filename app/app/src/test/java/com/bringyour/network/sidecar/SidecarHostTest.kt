package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The host's state as the core names it, and the shell's host, which runs no
 * sidecar.
 */
class SidecarHostTest {

    @Test
    fun theCoresFiveStatesMapWithTheirReasons() {
        assertEquals(SidecarHostState.Locked, SidecarHostState.fromCore("locked", ""))
        assertEquals(SidecarHostState.Unenrolled("expired"), SidecarHostState.fromCore("unenrolled", "expired"))
        assertEquals(SidecarHostState.Unenrolled("keystore_lost"), SidecarHostState.fromCore("unenrolled", "keystore_lost"))
        assertEquals(
            SidecarHostState.Offline("subprotocol_store_failed"),
            SidecarHostState.fromCore("offline", "subprotocol_store_failed"),
        )
        assertEquals(SidecarHostState.Offline(""), SidecarHostState.fromCore("offline", ""))
        assertEquals(SidecarHostState.Online, SidecarHostState.fromCore("online", ""))
        assertEquals(SidecarHostState.Revoked, SidecarHostState.fromCore("revoked", "signed"))
    }

    @Test
    fun aStateTheAppDoesNotKnowIsUnavailableNeverOnline() {
        for (state in listOf("", "paused", "Online", "ONLINE", "online ")) {
            assertEquals(
                state,
                SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE),
                SidecarHostState.fromCore(state, ""),
            )
        }
    }

    @Test
    fun theShellsHostIsOffAndSendsNoEvent() {
        val host = UnavailableSidecarHost()

        assertEquals(SidecarHostState.Off, host.state.value)
        assertTrue(host.events.replayCache.isEmpty())
    }
}
