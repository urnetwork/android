package com.bringyour.network.ui.bot.exits

import com.bringyour.network.ui.bot.models.ModelEntry
import com.bringyour.network.ui.bot.models.ModelKind
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T24's words and readings of the models key (DESIGN-COMPUTE §30.8), as the
 * core spells and reads them (sidecar/models_egress.go).
 */
class ModelExitsTest {

    private fun entry(name: String, provider: String, kind: ModelKind) = ModelEntry(
        name = name,
        names = listOf(name),
        alias = "",
        provider = provider,
        kind = kind,
        label = if (kind == ModelKind.LOCAL) "local" else "none",
        efforts = listOf(),
        defaultEffort = "",
        contextWindow = 0,
        unavailable = "",
        disclosureLine = "",
        local = null,
        remote = null,
        signed = true,
    )

    @Test
    fun eachWayReadsAsTheCoreSpellsIt() {
        assertEquals(ModelExit.Device, modelExitOf("device"))
        assertEquals(ModelExit.Auto(""), modelExitOf("auto"))
        assertEquals(ModelExit.Auto("de"), modelExitOf("auto:de"))
        assertEquals(ModelExit.Exit("office"), modelExitOf("exit:office"))
        assertEquals(ModelExit.Enclave("dana's box"), modelExitOf("enclave:dana's box"))
        // what the core would refuse is unknown here, and never sent
        listOf("", "Device", "auto:", "auto:DE", "auto:deu", "exit:", "exit:a b", "enclave: x", "enclave:a:b", "tunnel:x").forEach {
            assertEquals(it, ModelExit.Unknown(it), modelExitOf(it))
        }
        listOf("device", "auto", "auto:de", "exit:office", "enclave:box").forEach {
            assertEquals(it, modelExitValue(modelExitOf(it)))
        }
        assertNull(modelExitValue(ModelExit.Unknown("tunnel:x")))
    }

    @Test
    fun theWayInForceFollowsTheCoresOrder() {
        // nothing chosen: a direct call leaves by URnetwork, a plan's by this device (§30.8's defaults)
        assertEquals(ModelExitFor(ModelExit.Auto(""), chosen = false), modelExitFor(mapOf(), ModelExits.DEFAULT, plan = false))
        assertEquals(ModelExitFor(ModelExit.Auto(""), chosen = false), modelExitFor(mapOf(), "chutes", plan = false))
        assertEquals(ModelExitFor(ModelExit.Device, chosen = false), modelExitFor(mapOf(), "chatgpt", plan = true))
        // the person's default covers every provider without its own choice
        val egress = mapOf("default" to "auto:de", "chutes" to "exit:office")
        assertEquals(ModelExitFor(ModelExit.Auto("de"), chosen = true), modelExitFor(egress, ModelExits.DEFAULT, plan = false))
        assertEquals(ModelExitFor(ModelExit.Exit("office"), chosen = true), modelExitFor(egress, "chutes", plan = false))
        assertEquals(ModelExitFor(ModelExit.Auto("de"), chosen = true), modelExitFor(egress, "chatgpt", plan = true))
        assertEquals(listOf("chutes" to ModelExit.Exit("office")), modelExitOverrides(egress))
    }

    @Test
    fun whatTheCompanySeesByEachWay() {
        assertEquals(ModelExitSees.DEVICE, modelExitSees(ModelExit.Device))
        assertEquals(ModelExitSees.EXIT, modelExitSees(ModelExit.Auto("")))
        assertEquals(ModelExitSees.EXIT, modelExitSees(ModelExit.Auto("de")))
        assertEquals(ModelExitSees.EXIT, modelExitSees(ModelExit.Exit("office")))
        assertEquals(ModelExitSees.ENCLAVE, modelExitSees(ModelExit.Enclave("box")))
        assertEquals(ModelExitSees.UNKNOWN, modelExitSees(ModelExit.Unknown("x")))
    }

    @Test
    fun theProvidersAreTheCatalogsRemoteOnes() {
        val entries = listOf(
            entry("gemma-3-1b", "", ModelKind.LOCAL),
            entry("chutes-qwen", "chutes", ModelKind.TEE),
            entry("chutes-glm", "chutes", ModelKind.TEE),
            entry("openrouter-kimi", "openrouter", ModelKind.DIRECT),
            entry("chatgpt-gpt-6-high", "chatgpt", ModelKind.PLAN),
        )
        assertEquals(
            listOf(
                ModelExitProvider("chutes", plan = false, tee = true),
                ModelExitProvider("openrouter", plan = false, tee = false),
                ModelExitProvider("chatgpt", plan = true, tee = false),
            ),
            modelExitProviders(entries),
        )
    }

    @Test
    fun aRefusedWayIsNeverChosenAndKeepsItsReason() {
        val auto = ModelExitChoice(ModelExit.Auto(""), "network_exit", ModelExitRefusal.NONE, "")
        assertTrue(modelExitChoosable(auto, away = null))
        assertFalse(modelExitChoosable(auto.copy(refusal = ModelExitRefusal.POLICY), away = null))
        assertFalse(modelExitChoosable(auto.copy(refusal = ModelExitRefusal.EGRESS_MODE), away = null))
        // a reason the app does not know still refuses
        assertFalse(modelExitChoosable(auto.copy(refusal = ModelExitRefusal.OTHER, refusalText = "later"), away = null))
        assertFalse(modelExitChoosable(auto.copy(refusalText = "said without a code"), away = null))
        // the way a run found away is not taken again from the sheet
        assertFalse(modelExitChoosable(auto, away = ModelExit.Auto("")))
        assertFalse(modelExitChoosable(auto.copy(exit = ModelExit.Unknown("tunnel:x")), away = null))
        assertEquals(ModelExitRefusal.NONE, modelExitRefusalOf(""))
        assertEquals(ModelExitRefusal.PAGE, modelExitRefusalOf("page"))
        assertEquals(ModelExitRefusal.POLICY, modelExitRefusalOf("policy"))
        assertEquals(ModelExitRefusal.EGRESS_MODE, modelExitRefusalOf("egress_mode"))
        assertEquals(ModelExitRefusal.OTHER, modelExitRefusalOf("something_new"))
    }

    @Test
    fun aCountryReadsByItsNameInTheLocale() {
        assertEquals("Germany", modelExitCountryName("de", Locale.ENGLISH))
        assertEquals("Deutschland", modelExitCountryName("de", Locale.GERMAN))
    }
}
