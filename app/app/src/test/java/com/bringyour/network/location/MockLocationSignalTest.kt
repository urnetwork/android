package com.bringyour.network.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// The guard on the mock location setup signals (factury crash C17). A Galaxy
// S23 FE on Android 16 threw NoSuchMethodError from inside
// LocationManager.isLocationEnabled, unguarded on the controller's thread,
// which killed the process at every start. These fake the framework reads.
class MockLocationSignalTest {

    private fun brokenFrameworkRead(): Boolean {
        throw NoSuchMethodError("android.location.LocationManager.isLocationEnabledForUser")
    }

    @Test
    fun aReadThatThrowsAnErrorFallsBackToTheNextRead() {
        val failures = mutableListOf<Throwable>()
        val enabled = readMockLocationSignal(
            listOf({ brokenFrameworkRead() }, { true }),
        ) { failures.add(it) }
        assertTrue(enabled)
        assertEquals(1, failures.size)
        assertTrue(failures[0] is NoSuchMethodError)
    }

    @Test
    fun everyReadThrowingReadsAsNotSetUp() {
        val failures = mutableListOf<Throwable>()
        val enabled = readMockLocationSignal(
            listOf(
                { brokenFrameworkRead() },
                { throw SecurityException("synthetic refusal") },
            ),
        ) { failures.add(it) }
        assertFalse(enabled)
        assertEquals(2, failures.size)
    }

    @Test
    fun theFirstReadThatReturnsAnswers() {
        var fallbackRead = false
        val disabled = readMockLocationSignal(
            listOf({ false }, { fallbackRead = true; true }),
        ) { throw AssertionError("no read failed", it) }
        assertFalse(disabled)
        assertFalse(fallbackRead)
    }

    @Test
    fun noReadsReadsAsNotSetUp() {
        assertFalse(readMockLocationSignal(listOf()) { throw AssertionError("no read failed", it) })
    }
}
