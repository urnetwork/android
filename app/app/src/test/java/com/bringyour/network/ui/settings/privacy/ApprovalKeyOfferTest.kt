package com.bringyour.network.ui.settings.privacy

import com.bringyour.network.R
import com.bringyour.network.sidecar.PasskeyEnd
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which key a phone offers its person (owner decisions 1154 and 1455): the passkey first where there are any, and never a second key. */
class ApprovalKeyOfferTest {
    private val none = Sdk.SidecarPresenceKeyNone
    private val nothing = ApprovalKeyOffer()

    @Test
    fun aPasskeyComesFirstWhereOneCanBeMade() {
        val offer = approvalKeyOffer(none, Passkeys(asked = true, possible = true))
        assertEquals(ApprovalKeyOffer(passkey = true), offer)
        // a finished one leaves nothing else to offer while the network records it
        assertEquals(offer, approvalKeyOffer(none, Passkeys(asked = true, possible = true, end = PasskeyEnd.Made)))
    }

    @Test
    fun thePhonesLockIsOfferedWhereNoPasskeyCanBeMade() {
        val offer = ApprovalKeyOffer(lock = true, why = R.string.approval_key_no_passkey)
        assertEquals(offer, approvalKeyOffer(none, Passkeys(asked = true, possible = false)))
        // a phone that seemed able to may try again beside it
        assertEquals(offer.copy(passkey = true), approvalKeyOffer(none, Passkeys(asked = true, possible = true, end = PasskeyEnd.Impossible)))
        // what the lock itself needs is said by the card of the phone's key
        for (state in listOf(Sdk.SidecarPresenceKeyNoPasscode, Sdk.SidecarPresenceKeyUnsupported)) {
            assertEquals(state, offer, approvalKeyOffer(state, Passkeys(asked = true, possible = false)))
        }
    }

    @Test
    fun aPersonWhoLeavesThePasskeyMayUseTheLockOrTryAgain() {
        assertEquals(
            ApprovalKeyOffer(passkey = true, lock = true, why = R.string.approval_key_passkey_not_made),
            approvalKeyOffer(none, Passkeys(asked = true, possible = true, end = PasskeyEnd.Cancelled)),
        )
    }

    @Test
    fun aPhoneWithoutANetworkSaysSoAndOffersNeither() {
        val offer = ApprovalKeyOffer(why = R.string.compute_pay_offline)
        for (state in listOf(none, Sdk.SidecarPresenceKeyNoPasscode, Sdk.SidecarPresenceKeyUnsupported)) {
            for (end in listOf(null) + PasskeyEnd.entries) {
                for (possible in listOf(null, true, false)) {
                    assertEquals(state, offer, approvalKeyOffer(state, Passkeys(asked = true, possible = possible, end = end, offline = true)))
                }
            }
        }
        // a phone that has a key keeps it
        assertEquals(nothing, approvalKeyOffer(Sdk.SidecarPresenceKeyOk, Passkeys(asked = true, possible = true, offline = true)))
    }

    @Test
    fun aPhoneWithAKeyIsOfferedNothing() {
        for (state in listOf(
            "", Sdk.SidecarPresenceKeyOk, Sdk.SidecarPresenceKeyAdding, Sdk.SidecarPresenceKeyRemoving, Sdk.SidecarPresenceKeyLost, Sdk.SidecarPresenceKeyFailed,
        )) {
            for (end in listOf(null) + PasskeyEnd.entries) {
                for (possible in listOf(null, true, false)) {
                    assertEquals(state, nothing, approvalKeyOffer(state, Passkeys(asked = true, possible = possible, end = end)))
                }
            }
            assertEquals(state, nothing, approvalKeyOffer(state, Passkeys()))
        }
    }

    @Test
    fun nothingIsOfferedBeforeItIsKnown() = assertNull(approvalKeyOffer(none, Passkeys(asked = true)))

    @Test
    fun aBuildWithoutPasskeysOffersItsLockAsBefore() {
        for (state in listOf(none, Sdk.SidecarPresenceKeyNoPasscode, Sdk.SidecarPresenceKeyUnsupported)) {
            assertEquals(state, ApprovalKeyOffer(lock = true), approvalKeyOffer(state, Passkeys()))
        }
    }
}
