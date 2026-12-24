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
        val known = Sdk::class.java.fields.filter { it.name.startsWith("SidecarProviderKeyError") }.associate { it.name to it.get(null) as String }
        assertTrue(20 < known.size)
        val without = known.filter { (name, id) -> name != "SidecarProviderKeyErrorFailed" && keyErrorWord(id) == R.string.models_change_failed }
        assertEquals(emptyMap<String, String>(), without)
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
