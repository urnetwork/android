package com.bringyour.network.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountDeletionSessionTest {
    private val network = "00000000-0000-0000-0000-000000000001"
    private val other = "00000000-0000-0000-0000-000000000002"

    @Test
    fun onlyTheOpeningSessionAfterTheWarningCanSubmitExactlyOnce() {
        val device = Any()
        val signIn = Any()
        var sameController = true
        val session = AccountDeletionSession(device, 2, signIn) { sameController }
        assertFalse(session.begin(device, 2, signIn, checking = true))
        assertFalse(session.begin(Any(), 2, signIn, checking = false))
        assertFalse(session.begin(device, 3, signIn, checking = false))
        assertFalse(session.begin(device, 2, Any(), checking = false))
        assertTrue(session.begin(device, 2, signIn, checking = false))
        assertFalse(session.begin(device, 2, signIn, checking = false))
        assertFalse(session.current(device, 2, null))
        sameController = false
        assertFalse(session.current(device, 2, signIn))
    }

    @Test
    fun aDifferentTeamsLastOwnerRemedyRequiresARealRefusalWithAnIdAndName() {
        fun outcome(code: String, id: String, exception: Exception? = null) =
            DeleteAccountOutcome.of(exception, true, true, "Assign another Owner.", code, id, "South Fleet")
                as DeleteAccountOutcome.Failed
        val denied = outcome("last_team_owner", other)
        assertEquals(DeleteAccountOutcome.OwnerTransfer(other, "South Fleet"), denied.ownerTransfer)
        assertEquals("Assign another Owner.", denied.serverMessage)
        assertNull(outcome("store_failed", other).ownerTransfer)
        assertNull(outcome("last_team_idp_owner", other).ownerTransfer)
        assertNull(outcome("last_team_owner", "").ownerTransfer)
        assertNull(outcome("last_team_owner", other, Exception()).ownerTransfer)
    }

    @Test
    fun onlyTheReviewedDeletedPersonalNetworkCanLoseItsPayoutKey() {
        val personal = personalPayoutKey(network, member = false, checkedPersonalScope = true)
        assertEquals(network, deletedPayoutKey(personal, network))
        // the same network in the other spelling of its id, and another one in neither
        assertEquals(network, deletedPayoutKey(personal, network.replace("-", "")))
        assertNull(deletedPayoutKey(personal, other.replace("-", "")))
        assertNull(deletedPayoutKey(personal, other))
        assertNull(deletedPayoutKey(personal, ""))
        assertNull(deletedPayoutKey(personal, null))
        assertNull(deletedPayoutKey(null, network))
        assertNull(personalPayoutKey(network, member = true, checkedPersonalScope = true))
        assertNull(personalPayoutKey(network, member = false, checkedPersonalScope = false))
        assertNull(personalPayoutKey("", member = false, checkedPersonalScope = true))
    }
}
