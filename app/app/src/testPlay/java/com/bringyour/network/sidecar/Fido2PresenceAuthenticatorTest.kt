package com.bringyour.network.sidecar

import android.app.Activity
import com.google.android.gms.fido.fido2.api.common.ErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** What the play flavor makes of Google Play services' answers to a new passkey, which decides what the person is offered next. */
class Fido2PresenceAuthenticatorTest {
    @Test
    fun aPersonsNoIsNeverTakenForAPhoneThatCant() {
        val left = listOf(ErrorCode.NOT_ALLOWED_ERR, ErrorCode.ABORT_ERR, ErrorCode.TIMEOUT_ERR)
        for (error in ErrorCode.entries) {
            assertEquals(error.name, if (error in left) PasskeyEnd.Cancelled else PasskeyEnd.Impossible, passkeyEndOf(error))
        }
        val cancelled = assertThrows(PasskeyNotMade::class.java) { sidecarPresenceCreationOf(Activity.RESULT_CANCELED, null) }
        assertEquals(PasskeyEnd.Cancelled, cancelled.end)
    }

    @Test
    fun anAnswerWithoutACredentialIsNone() {
        assertNull(sidecarPresenceCreationOf(Activity.RESULT_OK, null))
        assertNull(sidecarPresenceAssertionOf(Activity.RESULT_CANCELED, null))
    }
}
