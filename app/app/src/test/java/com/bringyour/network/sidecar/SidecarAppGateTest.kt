package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sidecar gate over a store that stands in for the app's preferences:
 * closed by default, opened and closed by the developer switch and kept
 * across a restart. In any build the current sign-in's sdk answer can open
 * it. A release build never reads or writes the developer preference.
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
    fun aReleaseBuildIgnoresTheSwitchWhateverWasStored() {
        // a release build: the switch's stored position is not honored, and
        // the switch neither writes nor opens
        val store = Store(stored = true)
        val gate = SidecarAppGate(developerSwitchAllowed = false, store = store)

        assertFalse(gate.open.value)
        assertFalse(gate.developerShell.value)

        gate.setDeveloperShell(true)

        assertFalse(gate.open.value)
        assertEquals(0, store.reads)
        assertEquals(0, store.writes)
    }

    private class Availability {
        val signIns = SidecarSignIns<Any>()
        val device = Any()
        var current = true
        val answers = mutableListOf<(Boolean) -> Unit>()

        init {
            signIns.set(device)
        }

        fun binding() = signIns.bind(device, { current }, { it })

        fun refresh(gate: SidecarAppGate) {
            gate.refreshAvailability(binding()) { api, answer ->
                check(api === device)
                answers.add(answer)
            }
        }
    }

    @Test
    fun releaseOpensOnlyOnApprovalAndNeverPersistsIt() {
        val store = Store(stored = true)
        val gate = SidecarAppGate(false, store)
        val sdk = Availability()
        sdk.refresh(gate)
        assertFalse(gate.open.value)
        sdk.answers.single()(true)
        assertTrue(gate.open.value)
        assertFalse(gate.developerShell.value)
        assertFalse(SidecarAppGate(false, store).open.value)
        assertEquals(0, store.reads)
        assertEquals(0, store.writes)

        sdk.refresh(gate)
        assertTrue(gate.open.value)
        sdk.answers.last()(false)
        assertFalse(gate.open.value)
    }

    @Test
    fun endingOrReplacingTheSignInClosesBeforeTheNextAnswer() {
        val gate = SidecarAppGate(false, Store())
        val sdk = Availability()
        sdk.refresh(gate)
        sdk.answers.single()(true)
        assertTrue(gate.open.value)

        sdk.signIns.set(sdk.device)
        sdk.refresh(gate)
        assertFalse(gate.open.value)
        sdk.answers.last()(true)
        assertTrue(gate.open.value)
        sdk.signIns.end(sdk.device)
        sdk.refresh(gate)
        assertFalse(gate.open.value)
        assertEquals(2, sdk.answers.size)
    }

    @Test
    fun approvalsQueuedBeforeSignOutOrNetworkReplacementAreDiscarded() {
        val gate = SidecarAppGate(false, Store())
        val sdk = Availability()
        sdk.refresh(gate)
        sdk.signIns.end(sdk.device)
        sdk.answers.single()(true)
        assertFalse(gate.open.value)

        sdk.signIns.set(sdk.device)
        sdk.refresh(gate)
        sdk.current = false
        sdk.answers.last()(true)
        assertFalse(gate.open.value)
        sdk.refresh(gate)
        assertEquals(2, sdk.answers.size)
    }

    @Test
    fun onlyTheLatestRequestCanAnswerAndOnlyOnce() {
        val gate = SidecarAppGate(false, Store())
        val sdk = Availability()
        sdk.refresh(gate)
        sdk.refresh(gate)
        sdk.answers.last()(false)
        sdk.answers.first()(true)
        sdk.answers.last()(true)
        assertFalse(gate.open.value)
        sdk.refresh(gate)
        sdk.signIns.set(Any())
        sdk.refresh(gate)
        sdk.answers.last()(true)
        assertFalse(gate.open.value)
    }

    @Test
    fun aFailedReadOrMissingApiClosesAnApprovedNetwork() {
        val gate = SidecarAppGate(false, Store())
        val sdk = Availability()
        sdk.refresh(gate)
        sdk.answers.single()(true)
        assertTrue(gate.open.value)
        gate.refreshAvailability(sdk.binding()) { _, _ -> error("read failed") }
        assertFalse(gate.open.value)

        sdk.refresh(gate)
        sdk.answers.last()(true)
        assertTrue(gate.open.value)
        val missing = sdk.signIns.bind<Any>(sdk.device, { true }, { null })
        var reads = 0
        gate.refreshAvailability(missing) { _, _ -> reads += 1 }
        assertFalse(gate.open.value)
        assertEquals(0, reads)
    }

    @Test
    fun debugSwitchAndSdkApprovalAreIndependent() {
        val store = Store()
        val gate = SidecarAppGate(true, store)
        val sdk = Availability()
        gate.setDeveloperShell(true)
        sdk.refresh(gate)
        sdk.answers.single()(false)
        assertTrue(gate.open.value)
        sdk.refresh(gate)
        sdk.answers.last()(true)
        gate.setDeveloperShell(false)
        assertTrue(gate.open.value)
        sdk.signIns.end(sdk.device)
        sdk.refresh(gate)
        assertFalse(gate.open.value)
        assertEquals(2, store.writes)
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
    fun onlyTheCurrentBetaMemberOpensPlayTestingEvenWithAStoredDeveloperSwitch() {
        val store = Store(stored = true)
        val gate = SidecarAppGate(developerSwitchAllowed = true, store = store, testChannel = true)
        gate.setDeveloperShell(true)
        assertFalse(gate.developerShell.value)
        assertFalse(gate.open.value)
        var current = true
        gate.setBetaMember(true) { current }
        assertTrue(gate.open.value)
        current = false
        gate.refreshBetaMember()
        assertFalse(gate.open.value)
        gate.setBetaMember(true) { false }
        assertFalse(gate.open.value)
        gate.setBetaMember(true) { true }
        gate.setBetaMember(false) { true }
        assertFalse(gate.open.value)
        assertEquals(0, store.reads)
        assertEquals(0, store.writes)
    }

    @Test
    fun ordinaryAvailabilityCannotOverrideAPlayDecision() {
        val sdk = Availability()
        val gate = SidecarAppGate(true, Store(stored = true), testChannel = true)
        sdk.refresh(gate)
        assertTrue(sdk.answers.isEmpty())
        assertFalse(gate.open.value)
        val binding = checkNotNull(sdk.binding())
        gate.setBetaMember(true) { binding.current }
        sdk.refresh(gate)
        assertTrue(gate.open.value)
        sdk.signIns.set(sdk.device)
        sdk.refresh(gate)
        assertTrue(sdk.answers.isEmpty())
        assertFalse(gate.open.value)
    }

    @Test
    fun ordinaryBuildsIgnoreBetaAnswers() {
        for (debug in listOf(true, false)) {
            val gate = SidecarAppGate(developerSwitchAllowed = debug, store = Store())
            gate.setBetaMember(true) { true }
            assertFalse(gate.open.value)
            gate.setDeveloperShell(true)
            gate.setBetaMember(false) { true }
            assertEquals(debug, gate.open.value)
        }
    }

    @Test
    fun aNonMemberAnswerReadsNothingAtConstructionTime() {
        // BetaAccess answers false as soon as it follows the account, which
        // may be before credential storage unlocks
        val store = Store(stored = true)
        val gate = SidecarAppGate(developerSwitchAllowed = true, store = store)

        gate.setBetaMember(false) { false }

        assertEquals(0, store.reads)
    }
}
