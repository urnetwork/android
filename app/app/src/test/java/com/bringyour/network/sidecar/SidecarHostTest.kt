package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The host's state as the sdk names it, and the shell's host, which runs no
 * sidecar.
 */
class SidecarHostTest {

    @Test
    fun theCoresFiveStatesMapWithTheirReasons() {
        assertEquals(SidecarHostState.Locked, sidecarHostStateOf("locked", "", ""))
        assertEquals(SidecarHostState.Unenrolled("expired"), sidecarHostStateOf("unenrolled", "expired", ""))
        assertEquals(SidecarHostState.Unenrolled("keystore_lost"), sidecarHostStateOf("unenrolled", "keystore_lost", ""))
        assertEquals(SidecarHostState.Unenrolled("session_ended", signIn = true), sidecarHostStateOf("unenrolled", "session_ended", "", signIn = true))
        assertEquals(
            SidecarHostState.Offline("subprotocol_store_failed"),
            sidecarHostStateOf("offline", "subprotocol_store_failed", ""),
        )
        assertEquals(SidecarHostState.Offline(""), sidecarHostStateOf("offline", "", ""))
        assertEquals(SidecarHostState.Online, sidecarHostStateOf("online", "", ""))
        assertEquals(SidecarHostState.Revoked, sidecarHostStateOf("revoked", "signed", ""))
    }

    @Test
    fun theHostsOwnStatesMapToo() {
        assertEquals(SidecarHostState.Off, sidecarHostStateOf("off", "", ""))
        assertEquals(SidecarHostState.NotSignedIn, sidecarHostStateOf("not_signed_in", "", ""))
        assertEquals(SidecarHostState.Paused, sidecarHostStateOf("paused", "", ""))
        assertEquals(SidecarHostState.Starting, sidecarHostStateOf("starting", "", ""))
        assertEquals(SidecarHostState.StartingForAnother, sidecarHostStateOf("starting", "", "", forgets = true))
        assertEquals(
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_NOT_PREVIEW, "words"),
            sidecarHostStateOf("unavailable", "not_preview", "words"),
        )
        var tried = 0
        val refused = sidecarHostStateOf("unavailable", "enroll_refused", "", retry = { tried += 1 })
        (refused as SidecarHostState.Unavailable).retry?.invoke()
        assertEquals(1, tried)
    }

    @Test
    fun aStateTheAppDoesNotKnowIsUnavailableNeverOnline() {
        for (state in listOf("", "Paused", "Online", "ONLINE", "online ")) {
            assertEquals(
                state,
                SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE),
                sidecarHostStateOf(state, "", ""),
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
