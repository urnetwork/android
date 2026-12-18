package com.bringyour.network.ui.wallet

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What a failed claims read says: the sdk decides the kind of its error
 * (Sdk.snClaimsReadErrorKind, with its tests in the sdk; owner, 2026-12-08:
 * "Fix now, through the SDK"), and the app keeps only its strings. Plain JVM:
 * the kinds are the sdk's constants, which load nothing.
 */
class ClaimsReadFailureTest {

    @Test
    fun `each kind reads in the store's words`() {
        assertEquals(R.string.chain_rpc_unreachable, claimsReadFailureRes(Sdk.SnClaimsReadErrorKindUnreachable))
        assertEquals(R.string.connect_wallet_first, claimsReadFailureRes(Sdk.SnClaimsReadErrorKindConnectWallet))
    }

    @Test
    fun `the other kind shows the error's own words`() {
        assertNull(claimsReadFailureRes(Sdk.SnClaimsReadErrorKindOther))
        // a kind a newer sdk adds shows the words too, never a wrong sentence
        assertNull(claimsReadFailureRes("a kind this build does not know"))
    }
}
