package com.bringyour.network.ui.account.bridge

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeScreenModelTest {
    private val online = BridgeState.Host(SidecarHostState.Online)
    private val signedOut = BridgeState.Host(SidecarHostState.NotSignedIn)
    private val model = BridgeScreenModel(SidecarHostState.Online) { signedOut }
    private val overview = BridgeOverview(BridgeNetwork("Test network", "100.64.0.0/16"), emptyList())

    @Test
    fun unavailableEnrollmentCanRetryAndTheOldReadCannotReplaceTheNewOne() {
        val unavailable = BridgeState.Host(SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE), retryable = true)
        val model = BridgeScreenModel(SidecarHostState.Online) { unavailable }
        val old = BridgeScope { false }
        model.begin(old)
        model.unavailable(old)
        assertEquals(unavailable, model.state)
        assertFalse(signedOut.retryable)

        val next = BridgeScope { true }
        model.begin(next)
        model.unavailable(old)
        assertFalse(model.publish(old, overview))
        assertEquals(BridgeState.Loading, model.state)
        assertTrue(model.publish(next, overview))
        assertEquals(BridgeState.Loaded(overview), model.state)
    }

    @Test
    fun retainsSameOwnerSnapshotThroughReloadFailureAndRecovery() {
        val source = BridgeScope { true }
        model.begin(source)
        assertEquals(BridgeState.Loading, model.state)

        assertTrue(model.publish(source, null))
        assertEquals(BridgeState.Failed, model.state)
        assertTrue(model.publish(source, overview))
        assertEquals(BridgeState.Loaded(overview), model.state)
        assertTrue(model.publish(source, null))
        assertEquals(BridgeState.Loaded(overview, reloadFailed = true), model.state)
        assertTrue(model.publish(source, overview))
        assertEquals(BridgeState.Loaded(overview), model.state)
        assertEquals(0L, model.scrollVersion)
    }

    @Test
    fun clearsOldRowsOnOwnerSwitchAndRejectsDelayedResults() {
        val oldSource = BridgeScope { true }
        val newSource = BridgeScope { true }
        model.begin(oldSource)
        model.publish(oldSource, overview)
        model.hide(online, ownerChanged = true)
        model.begin(newSource)

        assertFalse(model.publish(oldSource, overview))
        model.unavailable(oldSource)
        assertEquals(BridgeState.Loading, model.state)
        assertEquals(1L, model.scrollVersion)
        val newOverview = BridgeOverview(BridgeNetwork("Another network", ""), emptyList())
        assertTrue(model.publish(newSource, newOverview))
        assertEquals(BridgeState.Loaded(newOverview), model.state)
    }

    @Test
    fun dropsRowsWhenAReadLosesItsOwnerBeforePublication() {
        var active = true
        val source = BridgeScope { active }
        model.begin(source)
        model.publish(source, overview)
        active = false

        assertFalse(model.publish(source, overview))
        assertEquals(signedOut, model.state)
    }

    @Test
    fun hidingRetiresTheSourceAndKeepsSameOwnerScroll() {
        val source = BridgeScope { true }
        model.begin(source)
        model.publish(source, overview)
        model.hide(online)

        assertFalse(model.publish(source, overview))
        assertEquals(online, model.state)
        assertEquals(0L, model.scrollVersion)
    }
}
