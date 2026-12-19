package com.bringyour.network.ui.bot.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The personal editor sends a single explicit operation in the same daemon vocabulary as ur. */
class ModelsPlacementTest {
    @Test
    fun updateOneChoiceWithoutRewritingTheOthers() {
        val raw = """{"placement":true,"residency":{"allow":["US","EU/EEA"]},"network_residency":"custodian",
            |"any_seller":["ptest-model-high"],"cache_longer":"off","cache_longer_line":"Uses the shortest."}""".trimMargin()
        val settings = ModelsJson.settings(raw)
        assertTrue(settings.placement)
        assertTrue(settings.canChooseCache)
        assertEquals(ModelResidency("custodian"), settings.networkResidency)
        assertEquals(ModelResidency.list("allow", "EU/EEA, us"), settings.residency)
        assertEquals(setOf("ptest-model-high"), settings.anySeller)
        assertEquals("""{"residency":{"allow":["EU/EEA","US"]}}""", ModelsJson.change(ModelsChange.Residency(settings.residency)))
        assertEquals("""{"residency":"anywhere"}""", ModelsJson.change(ModelsChange.Residency(ModelResidency())))
        assertEquals("""{"cache_longer":"auto"}""", ModelsJson.change(ModelsChange.CacheLonger("auto")))
        assertEquals("""{"add_seller":"ptest-model-high"}""", ModelsJson.change(ModelsChange.Seller("ptest-model-high", true)))
        assertEquals("""{"remove_seller":"ptest-model-high"}""", ModelsJson.change(ModelsChange.Seller("ptest-model-high", false)))
    }

    @Test
    fun unknownChoicesCannotBeInterpretedAsAnywhereOrAuto() {
        val legacy = ModelsJson.settings("{}")
        assertFalse(legacy.placement)
        assertFalse(legacy.canChooseCache)
        assertFalse(ModelsJson.settings("""{"cache_longer":"off"}""").canChooseCache)
        assertFalse(ModelsJson.settings("""{"cache_longer":"maybe","cache_longer_line":"..."}""").canChooseCache)
        assertFalse(ModelsJson.settings("""{"placement":true,"unreadable":true}""").placement)
        for (text in listOf("US, US", "US, NL,", "U.S.", "Cloud 2", "UK", "", "*")) {
            assertNull(ModelResidency.list("allow", text))
        }
        for (rule in listOf("""{"allow":["US"],"deny":["DE"]}""", """{"deny":[]}""", """"EU"""", """{"allow":[1]}""")) {
            assertTrue(runCatching { ModelsJson.settings("""{"placement":true,"residency":$rule}""") }.isFailure)
        }
    }

    @Test
    fun readTheExplicitHolderLineAndTheIndependentSellerSwitch() {
        val raw = """{"entries":[{"name":"ptest-model-high","kind":"tee","signed":true,
            |"holder_line":"anonymous holder","seller_eligible":true},{"name":"legacy","kind":"tee"}]}""".trimMargin()
        val entries = ModelsJson.catalog(raw).entries
        assertEquals("anonymous holder", entries.first().holderLine)
        assertTrue(entries.first().sellerEligible)
        assertEquals("", entries.last().holderLine)
        assertFalse(entries.last().sellerEligible)
    }
}
