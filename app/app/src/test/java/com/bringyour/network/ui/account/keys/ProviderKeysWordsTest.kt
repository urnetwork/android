package com.bringyour.network.ui.account.keys

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The words of the person's provider keys (section 56) for the controller's ids, and when a page of theirs is open. */
class ProviderKeysWordsTest {
    @Test
    fun eachReasonHasItsWords() {
        // reading a field's value would load the sdk's library, which a unit test doesn't have; its name alone doesn't
        val known = mapOf(
            "SidecarProviderKeyErrorOffline" to Sdk.SidecarProviderKeyErrorOffline,
            "SidecarProviderKeyErrorChanged" to Sdk.SidecarProviderKeyErrorChanged,
            "SidecarProviderKeyErrorNotAllowed" to Sdk.SidecarProviderKeyErrorNotAllowed,
            "SidecarProviderKeyErrorOff" to Sdk.SidecarProviderKeyErrorOff,
            "SidecarProviderKeyErrorWaiting" to Sdk.SidecarProviderKeyErrorWaiting,
            "SidecarProviderKeyErrorNeedsLimit" to Sdk.SidecarProviderKeyErrorNeedsLimit,
            "SidecarProviderKeyErrorTooMany" to Sdk.SidecarProviderKeyErrorTooMany,
            "SidecarProviderKeyErrorName" to Sdk.SidecarProviderKeyErrorName,
            "SidecarProviderKeyErrorNameTaken" to Sdk.SidecarProviderKeyErrorNameTaken,
            "SidecarProviderKeyErrorAddressHttps" to Sdk.SidecarProviderKeyErrorAddressHttps,
            "SidecarProviderKeyErrorAddressForm" to Sdk.SidecarProviderKeyErrorAddressForm,
            "SidecarProviderKeyErrorAddressName" to Sdk.SidecarProviderKeyErrorAddressName,
            "SidecarProviderKeyErrorAddressLocal" to Sdk.SidecarProviderKeyErrorAddressLocal,
            "SidecarProviderKeyErrorAddressOwn" to Sdk.SidecarProviderKeyErrorAddressOwn,
            "SidecarProviderKeyErrorAddressListed" to Sdk.SidecarProviderKeyErrorAddressListed,
            "SidecarProviderKeyErrorAddressPort" to Sdk.SidecarProviderKeyErrorAddressPort,
            "SidecarProviderKeyErrorAddressPrivate" to Sdk.SidecarProviderKeyErrorAddressPrivate,
            "SidecarProviderKeyErrorKeyForm" to Sdk.SidecarProviderKeyErrorKeyForm,
            "SidecarProviderKeyErrorKeyOther" to Sdk.SidecarProviderKeyErrorKeyOther,
            "SidecarProviderKeyErrorUnreachable" to Sdk.SidecarProviderKeyErrorUnreachable,
            "SidecarProviderKeyErrorRefused" to Sdk.SidecarProviderKeyErrorRefused,
            "SidecarProviderKeyErrorLimit" to Sdk.SidecarProviderKeyErrorLimit,
            "SidecarProviderKeyErrorBusy" to Sdk.SidecarProviderKeyErrorBusy,
            "SidecarProviderKeyErrorRegion" to Sdk.SidecarProviderKeyErrorRegion,
            "SidecarProviderKeyErrorWorkspace" to Sdk.SidecarProviderKeyErrorWorkspace,
            "SidecarProviderKeyErrorModel" to Sdk.SidecarProviderKeyErrorModel,
            "SidecarProviderKeyErrorRequest" to Sdk.SidecarProviderKeyErrorRequest,
            "SidecarProviderKeyErrorProvider" to Sdk.SidecarProviderKeyErrorProvider,
            "SidecarProviderKeyErrorNoModel" to Sdk.SidecarProviderKeyErrorNoModel,
            "SidecarProviderKeyErrorManyModels" to Sdk.SidecarProviderKeyErrorManyModels,
            "SidecarProviderKeyErrorModelName" to Sdk.SidecarProviderKeyErrorModelName,
            "SidecarProviderKeyErrorAmount" to Sdk.SidecarProviderKeyErrorAmount,
        )
        assertEquals(known.keys + "SidecarProviderKeyErrorFailed", Sdk::class.java.fields.map { it.name }.filter { it.startsWith("SidecarProviderKeyError") }.toSet())
        assertEquals(emptyMap<String, String>(), known.filterValues { keyErrorWord(it) == R.string.models_change_failed })
        assertEquals(R.string.models_change_failed, keyErrorWord("a later one"))
    }

    @Test
    fun aQuestionLeavesItsPageInPlace() {
        assertFalse(ProviderKeysUi().isOver)
        assertFalse(ProviderKeysUi(step = ProviderKeyStepUi(kind = Sdk.SidecarProviderKeyStepConfirm)).isOver)
        assertTrue(ProviderKeysUi(step = ProviderKeyStepUi(kind = Sdk.SidecarProviderKeyStepTerms)).isOver)
        assertTrue(ProviderKeysUi(page = ProviderKeyPageUi(ProviderKeyUi("anthropickey", "anthropic", "Anthropic"))).isOver)
    }

    /** A step's sentences name who reads what is sent: the host of an address, not the name the person gave it. */
    @Test
    fun anAddressIsNamedByItsHost() {
        assertEquals("models.example.com", ProviderKeyStepUi(name = "work", host = "models.example.com").reader())
        assertEquals("Anthropic", ProviderKeyStepUi(name = "Anthropic").reader())
    }
}
