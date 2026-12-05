package com.bringyour.network.ui.account.connected

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectedAppsScreenModelTest {
    @Test
    fun sameHandleEnrollmentChangeDiscardsQueuedReadAndClearsDisplayedRows() {
        val handle = LocalSidecar()
        val model = model()
        val source = handle.capture()
        model.replace(source, ConnectedAppsState.Loading)
        assertTrue(model.publish(source, sites("first.example")))
        assertTrue(source.current())
        val queued = { model.publish(source, sites("late.example")) }
        val scrollVersion = model.scrollVersion

        handle.generation += 1

        assertFalse(queued())
        assertEquals(connectedAppsUnavailable, model.state)
        assertEquals(scrollVersion + 1, model.scrollVersion)
        val replacement = handle.capture()
        model.replace(replacement, ConnectedAppsState.Loading)
        val fresh = sites("new.example")
        assertTrue(model.publish(replacement, fresh))
        assertFalse(queued())
        assertEquals(fresh, model.state)
    }

    @Test
    fun accountSignInNoticeDiscardsQueuedReadWithoutChangingHandleOrEnrollment() {
        val handle = LocalSidecar()
        val signedOut = ConnectedAppsState.Host(SidecarHostState.NotSignedIn)
        val model = ConnectedAppsScreenModel(SidecarHostState.Online) { signedOut }
        val source = handle.capture()
        model.replace(source, ConnectedAppsState.Loading)
        assertTrue(model.publish(source, sites("first.example")))
        assertTrue(source.current())
        val queued = { model.publish(source, sites("late.example")) }

        handle.accountSignInRequired = true

        assertFalse(queued())
        assertEquals(signedOut, model.state)
    }

    private fun model() = ConnectedAppsScreenModel(SidecarHostState.Online) { connectedAppsUnavailable }

    private fun sites(host: String) = ConnectedAppsState.Loaded(
        listOf(ConnectedAppSite(origin = "https://$host", host = host, port = 443, acceptsCharge = false)),
    )

    private class LocalSidecar {
        var generation = 1L
        var accountSignInRequired = false

        fun capture(): ConnectedAppsScope {
            val expectedGeneration = generation
            return ConnectedAppsScope { generation == expectedGeneration && !accountSignInRequired }
        }
    }
}
