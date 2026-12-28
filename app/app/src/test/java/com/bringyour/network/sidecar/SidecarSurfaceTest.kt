package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a tab over the sidecar may do for each state of the host: when its
 * calls run, and when what it holds may show.
 */
class SidecarSurfaceTest {

    private val states = listOf(
        SidecarHostState.Off,
        SidecarHostState.NotSignedIn,
        SidecarHostState.Paused,
        SidecarHostState.Starting,
        SidecarHostState.Locked(),
        SidecarHostState.Unenrolled(""),
        SidecarHostState.Unenrolled("expired"),
        SidecarHostState.Unenrolled("session_ended"),
        SidecarHostState.Unenrolled("keystore_lost"),
        SidecarHostState.SetUp(asked = false),
        SidecarHostState.SetUp(asked = true),
        SidecarHostState.Waiting(""),
        SidecarHostState.Waiting("device"),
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
    fun noPageOpensBeforeTheNetworkIsStartedOrWhileThisDeviceWaits() {
        assertEquals(
            listOf(
                SidecarHostState.SetUp(asked = false),
                SidecarHostState.SetUp(asked = true),
                SidecarHostState.Waiting(""),
                SidecarHostState.Waiting("device"),
            ),
            states.filterNot { sidecarSurfaceOpens(it) },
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
}
