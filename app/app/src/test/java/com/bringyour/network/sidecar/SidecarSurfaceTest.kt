package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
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
        SidecarHostState.StartingForAnother,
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
        SidecarHostState.Unavailable("person_unknown"),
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
                SidecarHostState.StartingForAnother,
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
                SidecarHostState.StartingForAnother,
                SidecarHostState.Unenrolled("session_ended"),
                SidecarHostState.Revoked,
                SidecarHostState.Unavailable("person_unknown"),
            ),
            states.filter { sidecarSurfaceForgets(it) },
        )
        // the next person's own screen, which starts empty
        val shown = states.filter { sidecarSurfaceForgets(it) && sidecarSurfaceShows(it) }
        assertEquals(listOf(SidecarHostState.StartingForAnother), shown)
    }
}
