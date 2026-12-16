package com.bringyour.network.ui.bot.models

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T4's choices and words from the catalog and the models key, as plain functions. */
class ModelsPresentationTest {

    private fun entry(
        name: String,
        kind: ModelKind,
        label: String,
        names: List<String> = listOf(name),
        alias: String = "",
        efforts: List<String> = listOf(),
        defaultEffort: String = "",
    ) = ModelEntry(
        name = name,
        names = names,
        alias = alias,
        provider = "",
        kind = kind,
        label = label,
        efforts = efforts,
        defaultEffort = defaultEffort,
        contextWindow = 0,
        unavailable = "",
        disclosureLine = "",
        local = null,
        remote = null,
        signed = true,
    )

    private val gemma = entry("gemma-3-1b", ModelKind.LOCAL, "local")
    private val qwen = entry(
        "chutes-qwen3.8-27b", ModelKind.TEE, "A1",
        names = listOf("chutes-qwen3.8-27b-low", "chutes-qwen3.8-27b", "chutes-qwen3.8-27b-high"),
        alias = "qwen3.8-27b",
        efforts = listOf("low", "medium", "high"),
        defaultEffort = "medium",
    )
    private val glm = entry("nearai-glm-5", ModelKind.TEE, "AP")
    private val kimi = entry("openrouter-kimi-k3", ModelKind.DIRECT, "none")
    private val later = entry("later-kind", ModelKind.OTHER, "none")
    private val entries = listOf(gemma, qwen, glm, kimi, later)

    @Test
    fun aGlobsStarTakesAnyRunAndEveryOtherCharacterItself() {
        assertTrue(modelsGlobMatch("*", ""))
        assertTrue(modelsGlobMatch("*", "chutes-qwen3.8-27b"))
        assertTrue(modelsGlobMatch("chutes-*", "chutes-qwen3.8-27b"))
        assertFalse(modelsGlobMatch("chutes-*", "nearai-glm-5"))
        assertTrue(modelsGlobMatch("*-high", "chutes-qwen3.8-27b-high"))
        assertTrue(modelsGlobMatch("a*b*c", "aXXbYc"))
        assertFalse(modelsGlobMatch("a*b*c", "acb"))
        // the two ends do not share a character
        assertFalse(modelsGlobMatch("ab*ba", "aba"))
        assertTrue(modelsGlobMatch("ab*ba", "abba"))
        assertTrue(modelsGlobMatch("gemma-3-1b", "gemma-3-1b"))
        assertFalse(modelsGlobMatch("gemma-3-1b", "gemma-3-1b-it"))
        // no other character is special
        assertFalse(modelsGlobMatch("gemma-3-?b", "gemma-3-1b"))
        assertFalse(modelsGlobMatch("qwen3.8", "qwen3x8"))
    }

    @Test
    fun allowLetsAModelRunByAnyOfItsNames() {
        assertTrue(modelsAllowed(kimi, null))
        assertFalse(modelsAllowed(kimi, listOf()))
        assertTrue(modelsAllowed(qwen, listOf("chutes-qwen3.8-27b-high")))
        assertTrue(modelsAllowed(qwen, listOf("*-low")))
        assertFalse(modelsAllowed(qwen, listOf("qwen3.8-27b")))
        assertTrue(modelsAllowEvery(null))
        assertTrue(modelsAllowEvery(listOf("chutes-*", "*")))
        assertFalse(modelsAllowEvery(listOf("chutes-*")))
        assertFalse(modelsAllowEvery(listOf()))
    }

    @Test
    fun teeOnlyKeepsLocalModelsAndEveryTeeLabel() {
        assertEquals(listOf(gemma, qwen, glm), entries.filter(::modelsTeeOnlyAllows))
        assertTrue(modelsTeeOnlyAllows(entry("x", ModelKind.TEE, "A2")))
        assertFalse(modelsTeeOnlyAllows(entry("y", ModelKind.TEE, "none")))
    }

    @Test
    fun eachModeShowsItsKindsInSectionsLocalFirst() {
        assertEquals(entries, modelsInMode(entries, ModelsMode.ALL))
        assertEquals(listOf(gemma), modelsInMode(entries, ModelsMode.LOCAL))
        assertEquals(listOf(qwen, glm), modelsInMode(entries, ModelsMode.TEE))
        // a kind this app does not know shows with the direct models
        assertEquals(listOf(kimi, later), modelsInMode(entries, ModelsMode.DIRECT))
        // the sections come local, TEE, direct whatever the catalog's order; each keeps the catalog's order within
        assertEquals(
            listOf(ModelKind.LOCAL to listOf(gemma), ModelKind.TEE to listOf(glm, qwen), ModelKind.DIRECT to listOf(kimi, later)),
            modelsSections(listOf(kimi, glm, gemma, later, qwen), ModelsMode.ALL),
        )
        assertEquals(listOf(ModelKind.TEE to listOf(qwen, glm)), modelsSections(entries, ModelsMode.TEE))
        assertEquals(listOf<Pair<ModelKind, List<ModelEntry>>>(), modelsSections(listOf(), ModelsMode.ALL))
    }

    @Test
    fun aPlansModelsShowUnderTheirCompanysPlanAfterTheRest() {
        val gpt = entry("chatgpt-gpt-6-high", ModelKind.PLAN, "none").copy(provider = "chatgpt")
        val gptLow = entry("chatgpt-gpt-6-low", ModelKind.PLAN, "none").copy(provider = "chatgpt")
        val grok = entry("grok-grok-5-high", ModelKind.PLAN, "none").copy(provider = "grok")
        val withPlans = listOf(grok, gemma, gpt, kimi, gptLow)
        // §30.7: beside the rest, one section a company, in the catalog's order
        assertEquals(
            listOf(
                ModelKind.LOCAL to listOf(gemma),
                ModelKind.DIRECT to listOf(kimi),
                ModelKind.PLAN to listOf(grok),
                ModelKind.PLAN to listOf(gpt, gptLow),
            ),
            modelsSections(withPlans, ModelsMode.ALL),
        )
        // a plan's calls leave the device for the company's host, so they show with the direct ones, never as local or TEE
        assertEquals(listOf(grok, gpt, kimi, gptLow), modelsInMode(withPlans, ModelsMode.DIRECT))
        assertEquals(listOf(gemma), modelsInMode(withPlans, ModelsMode.LOCAL))
        assertEquals(listOf<ModelEntry>(), modelsInMode(withPlans, ModelsMode.TEE))
        assertEquals("ChatGPT", modelsPlanName("chatgpt"))
        assertEquals("Grok", modelsPlanName("grok"))
        assertEquals("later", modelsPlanName("later"))
    }

    @Test
    fun aModelIsFoundByItsNameAliasOrAnyNameAndRunsAtAnEffort() {
        assertEquals(qwen, modelsEntryOf(entries, "chutes-qwen3.8-27b-low"))
        assertEquals(qwen, modelsEntryOf(entries, "qwen3.8-27b"))
        assertNull(modelsEntryOf(entries, ""))
        assertNull(modelsEntryOf(entries, "unknown"))
        assertEquals("chutes-qwen3.8-27b", modelsEffortName(qwen, "medium"))
        assertEquals("chutes-qwen3.8-27b-low", modelsEffortName(qwen, "low"))
        assertNull(modelsEffortName(qwen, "max"))
        // an alias's own name at the effort comes first
        val aliased = qwen.copy(names = listOf("chutes-qwen3.8-27b", "x-qwen3.8-27b-high", "qwen3.8-27b-high"))
        assertEquals("qwen3.8-27b-high", modelsEffortName(aliased, "high"))
        assertEquals("high", modelsEffortOf(qwen, "chutes-qwen3.8-27b-high"))
        // a name that says no effort runs at the default
        assertEquals("medium", modelsEffortOf(qwen, "qwen3.8-27b"))
        assertEquals("qwen3.8-27b", modelsShownName(qwen))
        assertEquals("nearai-glm-5", modelsShownName(glm))
    }

    @Test
    fun sizesAndPricesReadInTheLocalesNumbers() {
        assertEquals("2.5 GB", modelsSize(2_500_000_000, Locale.US))
        assertEquals("2,5 GB", modelsSize(2_500_000_000, Locale.GERMANY))
        assertEquals("850 MB", modelsSize(850_000_000, Locale.US))
        assertEquals("12 KB", modelsSize(12_000, Locale.US))
        assertEquals("999 B", modelsSize(999, Locale.US))
        assertEquals("0 B", modelsSize(0, Locale.US))
        assertEquals("1.2 TB", modelsSize(1_200_000_000_000, Locale.US))
        assertEquals("$0.60", modelsPrice(600_000_000, Locale.US))
        assertEquals("$2.40", modelsPrice(2_400_000_000, Locale.US))
        // a price under a cent keeps its digits rather than reading as nothing
        assertEquals("$0.005", modelsPrice(5_000_000, Locale.US))
        assertEquals("$0.00", modelsPrice(0, Locale.US))
    }

    @Test
    fun decodeRatesAndPullsReadAsWholeNumbers() {
        assertEquals(18L, modelsTokensPerSecond(ModelDecodeRate("Pixel 9", "gpu", 18.9)))
        assertEquals(1L, modelsTokensPerSecond(ModelDecodeRate("Pixel 9", "cpu", 0.4)))
        val local = ModelLocal(
            byteCount = 1,
            state = ModelFileState.ABSENT,
            minMemoryByteCount = 0,
            decodeRates = listOf(ModelDecodeRate("Pixel 9", "cpu", 6.0), ModelDecodeRate("Pixel 9", "gpu", 18.9)),
        )
        assertEquals("gpu", modelsFastestRate(local)?.accelerator)
        assertNull(modelsFastestRate(local.copy(decodeRates = listOf())))
        assertEquals(40, modelsPullPercent(ModelPull("m", ModelPullState.RUNNING, 400, 1_000, "model", "")))
        assertEquals(100, modelsPullPercent(ModelPull("m", ModelPullState.RUNNING, 5_000, 1_000, "model", "")))
        assertEquals(0, modelsPullPercent(ModelPull("m", ModelPullState.RUNNING, -5, 1_000, "model", "")))
        // no size yet: no share
        assertNull(modelsPullPercent(ModelPull("m", ModelPullState.RUNNING, 0, 0, "engine", "")))
        // near the end of a large file the share does not overflow
        assertEquals(99, modelsPullPercent(ModelPull("m", ModelPullState.RUNNING, 99_999_999_999, 100_000_000_000, "model", "")))
    }

    @Test
    fun theAllowListIsEachChosenModelsEveryNameInTheCatalogsOrder() {
        assertEquals(
            listOf("chutes-qwen3.8-27b-low", "chutes-qwen3.8-27b", "chutes-qwen3.8-27b-high", "nearai-glm-5"),
            modelsAllowOf(entries, setOf("nearai-glm-5", "chutes-qwen3.8-27b", "not-in-the-catalog")),
        )
        assertEquals(listOf<String>(), modelsAllowOf(entries, setOf()))
    }
}
