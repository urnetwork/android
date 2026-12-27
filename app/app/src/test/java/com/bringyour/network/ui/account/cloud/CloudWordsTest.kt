package com.bringyour.network.ui.account.cloud

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Why an act on a machine in the person's own cloud wasn't done. */
class CloudWordsTest {
    @Test
    fun eachErrorHasItsOwnWords() {
        val errors = listOf(
            Sdk.SidecarCloudErrorNotOffered, Sdk.SidecarCloudErrorSignIn, Sdk.SidecarCloudErrorHoldsStore, Sdk.SidecarCloudErrorEnroll,
            Sdk.SidecarCloudErrorConsole, Sdk.SidecarCloudErrorRevokeFirst, Sdk.SidecarCloudErrorEvidence, Sdk.SidecarCloudErrorDenied,
            Sdk.SidecarCloudErrorNoBrowser, Sdk.SidecarCloudErrorTierOff, Sdk.SidecarCloudErrorNotReleased, Sdk.SidecarCloudErrorDeviceLimit,
            Sdk.SidecarCloudErrorUnchecked, Sdk.SidecarCloudErrorConsoleLink, Sdk.SidecarPresenceKeyOutcomeNotConfirmed,
        )
        assertEquals(errors.size, errors.map(::cloudErrorWord).toSet().size)
        assertTrue(errors.none { cloudErrorWord(it) == 0 })
        assertEquals(0, cloudErrorWord("a later one"))
    }

    /** Start of an enclave whose privacy tier is off sends nothing, and says why. */
    @Test
    fun anEnclaveWhoseTierIsOffSaysSo() {
        assertEquals(R.string.model_tiers_enclave_off, cloudErrorWord(Sdk.SidecarCloudErrorTierOff))
    }
}
