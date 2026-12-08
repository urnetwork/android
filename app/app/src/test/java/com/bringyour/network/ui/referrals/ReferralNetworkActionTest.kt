package com.bringyour.network.ui.referrals

import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Support inbox 1698: after sign-up, the only way to add a referral code was
 * a generic "Update" next to "Referral network: None". With no referral
 * network the row is now the "Add referral code" action itself.
 *
 * The row draws the sdk's referral network state. Sdk.ReferralNetworkState*
 * are compile-time constants, which kotlin inlines: this reads no field of the
 * gomobile class (whose initializer loads gojni).
 */
class ReferralNetworkActionTest {

    @Test
    fun noReferralNetworkOffersTheCodeEntry() {
        assertEquals(ReferralNetworkAction.AddCode, referralNetworkAction(Sdk.ReferralNetworkStateNone, ""))
    }

    @Test
    fun aLinkedNetworkShowsItsNameWithUpdate() {
        assertEquals(
            ReferralNetworkAction.Update("parent_network"),
            referralNetworkAction(Sdk.ReferralNetworkStateLinked, "parent_network"),
        )
    }

    /** A failed lookup used to read as no referral network (Add referral code). */
    @Test
    fun aFailedLookupIsNotTheCodeEntry() {
        assertEquals(ReferralNetworkAction.Failed, referralNetworkAction(Sdk.ReferralNetworkStateFailed, ""))
    }

    @Test
    fun theRowWaitsForTheLookup() {
        assertEquals(ReferralNetworkAction.Loading, referralNetworkAction(Sdk.ReferralNetworkStateLoading, ""))
    }
}
