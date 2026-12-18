package com.bringyour.network.acceptance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class PhysicalVpnConsentTest {
    private class Clock {
        var now = 0L
        val sleeps = mutableListOf<Long>()
        fun sleep(millis: Long) { sleeps += millis; now += millis }
    }

    @Test fun `consent already held passes with one check and no wait`() {
        val clock = Clock()
        var checks = 0
        requirePhysicalVpnConsent(3_000, { clock.now }, clock::sleep) { checks++; false }
        assertEquals(1, checks)
        assertEquals(emptyList<Long>(), clock.sleeps)
    }

    @Test fun `an accepted dialog recorded within the settle time passes`() {
        val clock = Clock()
        requirePhysicalVpnConsent(3_000, { clock.now }, clock::sleep) { clock.now < 250 }
        assertEquals(listOf(100L, 100L, 100L), clock.sleeps)
    }

    @Test fun `missing consent fails at the settle time as vpn-consent-missing`() {
        val clock = Clock()
        val error = assertThrows(PhysicalVpnConsentMissing::class.java) {
            requirePhysicalVpnConsent(250, { clock.now }, clock::sleep) { true }
        }
        assertEquals(250L, clock.now)
        assertEquals(listOf(100L, 100L, 50L), clock.sleeps)
        val fields = PhysicalFailureEvidence().capture(error, "connect-h1", 1_000, clock.now).statusFields()
        assertEquals("vpn-consent", fields["stage"])
        assertEquals("vpn-consent-missing", fields["failure"])
        assertEquals(250L, fields["timeoutMs"])
        assertEquals("PhysicalVpnConsentMissing", fields["errorType"])
        // no readiness wait ran, so there is no route observation
        assertFalse(fields.containsKey("publicReadiness"))
    }

    @Test fun `a zero settle time checks once and fails at once`() {
        val clock = Clock()
        var checks = 0
        assertThrows(PhysicalVpnConsentMissing::class.java) {
            requirePhysicalVpnConsent(0, { clock.now }, clock::sleep) { checks++; true }
        }
        assertEquals(1, checks)
        assertEquals(emptyList<Long>(), clock.sleeps)
    }
}
