package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Data Saver setting is asked for when it can have changed, not at every
 * network report (Play Android vitals, 60 days to 2026-12-03: the main thread
 * held by ConnectivityManager.getRestrictBackgroundStatus under
 * MainApplication.updateDataSaverDegraded).
 */
class DataSaverStateTest {

    /** A phone's settings, and how often the system was asked for each. */
    private class Phone {
        var restriction = BackgroundDataRestriction.DISABLED
        var activeNetworkMetered = false
        var restrictionReads = 0
        var meteredReads = 0
        val state = DataSaverState(
            readRestriction = {
                restrictionReads += 1
                restriction
            },
            readActiveNetworkMetered = {
                meteredReads += 1
                activeNetworkMetered
            },
        )

        /** [count] reports of a network's capabilities; the last one's answer. */
        fun reports(count: Int, metered: Boolean?): Boolean {
            var degraded = false
            repeat(count) { degraded = state.degraded(metered) }
            return degraded
        }
    }

    @Test
    fun aMeteredNetworksReportsAskForTheSettingOnce() {
        val phone = Phone()
        phone.restriction = BackgroundDataRestriction.ENABLED
        assertTrue(phone.reports(1_000, metered = true))
        assertEquals(1, phone.restrictionReads)
        assertEquals(0, phone.meteredReads)
    }

    @Test
    fun anUnmeteredNetworksReportsAskForNothing() {
        val phone = Phone()
        phone.restriction = BackgroundDataRestriction.ENABLED
        assertFalse(phone.reports(1_000, metered = false))
        assertEquals(0, phone.restrictionReads)
        assertEquals(0, phone.meteredReads)
    }

    @Test
    fun aChangedSettingIsAskedForAgain() {
        val phone = Phone()
        assertFalse(phone.reports(10, metered = true))
        phone.restriction = BackgroundDataRestriction.ENABLED
        phone.state.restrictionChanged()
        assertTrue(phone.reports(10, metered = true))
        phone.restriction = BackgroundDataRestriction.DISABLED
        phone.state.restrictionChanged()
        assertFalse(phone.reports(10, metered = true))
        assertEquals(3, phone.restrictionReads)
    }

    @Test
    fun theKeptSettingFollowsTheNetworksMeteredness() {
        val phone = Phone()
        phone.restriction = BackgroundDataRestriction.ALLOWLISTED
        assertTrue(phone.reports(5, metered = true))
        assertFalse(phone.reports(5, metered = false))
        assertTrue(phone.reports(5, metered = true))
        assertEquals(1, phone.restrictionReads)
    }

    @Test
    fun withoutATrackedNetworkThePlatformSaysWhetherThePathIsMetered() {
        val phone = Phone()
        phone.restriction = BackgroundDataRestriction.ENABLED
        phone.activeNetworkMetered = true
        assertTrue(phone.reports(1, metered = null))
        assertEquals(1, phone.meteredReads)
        assertEquals(1, phone.restrictionReads)
    }

    @Test
    fun aRefusedReadIsAskedForAgain() {
        var reads = 0
        val state = DataSaverState(
            readRestriction = {
                reads += 1
                if (reads == 1) throw SecurityException("refused")
                BackgroundDataRestriction.ENABLED
            },
            readActiveNetworkMetered = { true },
        )
        assertTrue(runCatching { state.degraded(true) }.isFailure)
        assertTrue(state.degraded(true))
        assertTrue(state.degraded(true))
        assertEquals(2, reads)
    }

    @Test
    fun theNetworkCallbacksReadTheKeptSetting() {
        val application = File("src/main/java/com/bringyour/network/MainApplication.kt").readText()
        // the system is asked in one place, the state's own reads
        assertEquals(1, Regex("""\.restrictBackgroundStatus\b""").findAll(application).count())
        assertEquals(1, Regex("""\.isActiveNetworkMetered\b""").findAll(application).count())
        val state = application.substringAfter("private val dataSaverState = DataSaverState(")
            .substringBefore("\n    )\n")
        assertTrue(state, state.contains("restrictBackgroundStatus"))
        assertTrue(state, state.contains("isActiveNetworkMetered"))
        // the setting's broadcast is what drops the kept value, on the
        // system-call queue with the read that follows it
        val receiver = application.substringAfter("private fun addNetworkPolicyReceiver() {")
            .substringBefore("fun removeNetworkPolicyReceiver() {")
        assertTrue(receiver, receiver.contains("updateDataSaverDegraded(restrictionChanged = true)"))
        val update = application.substringAfter("private fun updateDataSaverDegraded(restrictionChanged: Boolean = false) {")
            .substringBefore("}) { answer ->")
        assertTrue(update, update.contains("systemListeners.read({"))
        assertTrue(update, update.contains("if (restrictionChanged) {\n                dataSaverState.restrictionChanged()\n            }"))
        // a default network's first report follows its arrival at once
        val available = application.substringAfter("private fun addDefaultNetworkCallback(")
            .substringAfter("override fun onAvailable(network: Network) {")
            .substringBefore("override fun onLinkPropertiesChanged(")
        assertFalse(available, available.contains("updateDataSaverDegraded()"))
    }
}
