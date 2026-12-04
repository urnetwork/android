package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a tab over the sidecar may do for each state of the host: when its
 * calls run, when what it holds may show, and when it must be forgotten.
 */
class SidecarSurfaceTest {

    private val states = listOf(
        SidecarHostState.Off,
        SidecarHostState.NotSignedIn,
        SidecarHostState.Paused,
        SidecarHostState.Starting,
        SidecarHostState.Locked,
        SidecarHostState.Unenrolled(""),
        SidecarHostState.Unenrolled("expired"),
        SidecarHostState.Unenrolled("session_ended"),
        SidecarHostState.Unenrolled("keystore_lost"),
        SidecarHostState.Offline(""),
        SidecarHostState.Offline("subprotocol_store_failed"),
        SidecarHostState.Online,
        SidecarHostState.Revoked,
        SidecarHostState.Unavailable("not_preview"),
        SidecarHostState.Unavailable("unknown_state"),
    )

    @Test
    fun callsRunOnlyWhereTheSidecarIsSetUp() {
        assertEquals(
            listOf(
                SidecarHostState.Offline(""),
                SidecarHostState.Offline("subprotocol_store_failed"),
                SidecarHostState.Online,
            ),
            states.filter { sidecarSurfaceRuns(it) },
        )
    }

    @Test
    fun whatIsHeldShowsWhereCallsRunAndOverABackgroundAlone() {
        assertEquals(
            listOf(
                SidecarHostState.Paused,
                SidecarHostState.Starting,
                SidecarHostState.Offline(""),
                SidecarHostState.Offline("subprotocol_store_failed"),
                SidecarHostState.Online,
            ),
            states.filter { sidecarSurfaceShows(it) },
        )
        for (state in states.filter { sidecarSurfaceRuns(it) }) {
            assertTrue("$state", sidecarSurfaceShows(state))
        }
    }

    @Test
    fun aPersonWhoLeftTheDeviceIsForgottenAndABackgroundForgetsNobody() {
        assertEquals(
            listOf(
                SidecarHostState.Off,
                SidecarHostState.NotSignedIn,
                SidecarHostState.Unenrolled("session_ended"),
                SidecarHostState.Revoked,
            ),
            states.filter { sidecarSurfaceForgets(it) },
        )
        for (state in states.filter { sidecarSurfaceForgets(it) }) {
            assertFalse("$state", sidecarSurfaceShows(state))
        }
    }
}
