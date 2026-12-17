package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sidecar gate over a store that stands in for the app's preferences:
 * closed by default, opened and closed by the developer switch and kept
 * across a restart, never opened in a build without the switch, and read
 * only when first asked (Direct Boot).
 */
class SidecarAppGateTest {

    /** The preferences, outliving each gate as they outlive the process. */
    private class Store(
        var stored: Boolean? = null,
        var failReads: Boolean = false,
    ) : SidecarGateStore {
        var reads = 0
        var writes = 0

        override fun readDeveloperShell(): Boolean {
            reads += 1
            if (failReads) {
                throw IllegalStateException("credential storage is locked")
            }
            return stored ?: false
        }

        override fun writeDeveloperShell(open: Boolean) {
            writes += 1
            stored = open
        }
    }

    @Test
    fun theGateIsClosedByDefault() {
        val gate = SidecarAppGate(developerSwitchAllowed = true, store = Store())

        assertFalse(gate.open.value)
        assertFalse(gate.developerShell.value)
    }

    @Test
    fun theSwitchOpensTheGateAndARestartKeepsItOpen() {
        val store = Store()
        val gate = SidecarAppGate(developerSwitchAllowed = true, store = store)

        gate.setDeveloperShell(true)

        assertTrue(gate.open.value)
        assertTrue(gate.developerShell.value)
        assertEquals(true, store.stored)

        val restarted = SidecarAppGate(developerSwitchAllowed = true, store = store)
        assertTrue(restarted.open.value)
    }

    @Test
    fun theSwitchClosesTheGateAndARestartKeepsItClosed() {
        val store = Store(stored = true)
        val gate = SidecarAppGate(developerSwitchAllowed = true, store = store)
        assertTrue(gate.open.value)

        gate.setDeveloperShell(false)

        assertFalse(gate.open.value)
        assertEquals(false, store.stored)
        assertFalse(SidecarAppGate(developerSwitchAllowed = true, store = store).open.value)
    }

    @Test
    fun aBuildWithoutTheSwitchNeverOpensWhateverWasStored() {
        // a release build: the switch's stored position is not honored, and
        // the switch neither writes nor opens
        val store = Store(stored = true)
        val gate = SidecarAppGate(developerSwitchAllowed = false, store = store)

        assertFalse(gate.open.value)
        assertFalse(gate.developerShell.value)

        gate.setDeveloperShell(true)

        assertFalse(gate.open.value)
        assertEquals(0, store.writes)
    }

    @Test
    fun theStoreIsReadAtTheFirstAskNotAtConstruction() {
        // the application is injected before credential storage unlocks
        val store = Store(stored = true)
        val gate = SidecarAppGate(developerSwitchAllowed = true, store = store)
        assertEquals(0, store.reads)

        assertTrue(gate.open.value)
        assertTrue(gate.developerShell.value)
        assertEquals(1, store.reads)
    }

    @Test
    fun aStoreThatCannotBeReadKeepsTheGateClosed() {
        val gate = SidecarAppGate(developerSwitchAllowed = true, store = Store(stored = true, failReads = true))

        assertFalse(gate.open.value)
    }

    @Test
    fun theSamePositionAgainWritesNothing() {
        val store = Store(stored = false)
        val gate = SidecarAppGate(developerSwitchAllowed = true, store = store)

        gate.setDeveloperShell(false)

        assertEquals(0, store.writes)
        assertFalse(gate.open.value)
    }

    @Test
    fun theBetasMemberAnswerOpensTheGateAndLeavingClosesIt() {
        // a release build: the developer switch is not allowed, the beta is
        // the gate's only opener there (ui/account/beta, Q1)
        val store = Store()
        val gate = SidecarAppGate(developerSwitchAllowed = false, store = store)

        gate.setBetaMember(true)
        assertTrue(gate.open.value)
        assertFalse(gate.developerShell.value)

        gate.setBetaMember(false)
        assertFalse(gate.open.value)
        // the beta never writes the switch's position
        assertEquals(0, store.writes)
    }

    @Test
    fun eitherOpenerKeepsTheGateOpen() {
        val gate = SidecarAppGate(developerSwitchAllowed = true, store = Store())

        gate.setDeveloperShell(true)
        gate.setBetaMember(true)
        gate.setBetaMember(false)
        assertTrue("the developer switch still holds it open", gate.open.value)

        gate.setBetaMember(true)
        gate.setDeveloperShell(false)
        assertTrue("the beta still holds it open", gate.open.value)

        gate.setBetaMember(false)
        assertFalse(gate.open.value)
    }

    @Test
    fun aNonMemberAnswerReadsNothingAtConstructionTime() {
        // BetaAccess answers false as soon as it follows the account, which
        // may be before credential storage unlocks
        val store = Store(stored = true)
        val gate = SidecarAppGate(developerSwitchAllowed = true, store = store)

        gate.setBetaMember(false)

        assertEquals(0, store.reads)
    }
}
