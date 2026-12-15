package com.bringyour.network.ui.bot.exits

import com.bringyour.network.ui.bot.models.ModelKind
import com.bringyour.network.ui.bot.models.ModelsChange
import com.bringyour.network.ui.bot.models.ModelsJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The JSON T24 reads and sends, over fixtures in the core's own spelling:
 * Models().Settings()' egress (sidecar/infer_models.go's InferModelsSettings,
 * as ur models settings prints it), the change Models().SetSettings takes
 * (InferModelEgressChange, as cli/cmd_models_egress_test.go sends it) and the
 * list of ways (models.egresses's golden in
 * infer_daemon_models_egress_test.go, the shape AN-132 asks of the sdk).
 */
class ModelExitsJsonTest {

    @Test
    fun theModelsKeysWaysReadFromSettings() {
        val settings = ModelsJson.settings(
            """{"default":"chutes-qwen3.8-27b","allow":null,"tee_only":false,"sign_in_mail":"withhold","mcp_mail":false,""" +
                """"egress":{"default":"auto:de","chutes":"exit:office","openrouter":""},"harness":{"codex":{"fast":"x"}}}""",
        )
        // an empty choice is no choice
        assertEquals(mapOf("default" to "auto:de", "chutes" to "exit:office"), settings.egress)
        assertEquals(ModelExitFor(ModelExit.Exit("office"), chosen = true), modelExitFor(settings.egress, "chutes", plan = false))
        assertEquals(ModelExitFor(ModelExit.Auto("de"), chosen = true), modelExitFor(settings.egress, "openrouter", plan = false))
    }

    @Test
    fun noEgressMeansTheDefaults() {
        val settings = ModelsJson.settings("""{"allow":null,"tee_only":false,"sign_in_mail":"withhold","mcp_mail":false}""")
        assertTrue(settings.egress.isEmpty())
        assertEquals(ModelExitFor(ModelExit.Auto(""), chosen = false), modelExitFor(settings.egress, ModelExits.DEFAULT, plan = false))
    }

    @Test
    fun aChoiceIsSentAsTheCoresEgressChange() {
        assertEquals(
            """{"egress":{"provider":"default","choice":"auto"}}""",
            ModelsJson.change(ModelsChange.Egress(ModelExits.DEFAULT, "auto")),
        )
        assertEquals(
            """{"egress":{"provider":"chutes","choice":"exit:office"}}""",
            ModelsJson.change(ModelsChange.Egress("chutes", modelExitValue(ModelExit.Exit("office"))!!)),
        )
    }

    @Test
    fun theWaysListReadsTheDaemonsGolden() {
        val choices = ModelExitsJson.choices(
            """{"choices":[{"egress":"device","address_kind":"device"},{"egress":"auto","address_kind":"network_exit"}]}""",
        )
        assertEquals(
            listOf(
                ModelExitChoice(ModelExit.Device, "device", ModelExitRefusal.NONE, ""),
                ModelExitChoice(ModelExit.Auto(""), "network_exit", ModelExitRefusal.NONE, ""),
            ),
            choices,
        )
    }

    @Test
    fun aRefusedWayKeepsItsCodeAndWords() {
        val choices = ModelExitsJson.choices(
            """{"choices":[{"egress":"device","address_kind":"device","refused_by":"policy",""" +
                """"refusal":"the network's compute policy does not allow this route"},""" +
                """{"egress":"auto","address_kind":"network_exit","refused_by":"egress_mode",""" +
                """"refusal":"the network's egress mode does not allow automatic exits"},{"egress":""}]}""",
        )
        assertEquals(2, choices.size)
        assertEquals(ModelExitRefusal.POLICY, choices[0].refusal)
        assertEquals("the network's compute policy does not allow this route", choices[0].refusalText)
        assertEquals(ModelExitRefusal.EGRESS_MODE, choices[1].refusal)
    }

    @Test
    fun aPlansModelsAreTheirOwnKind() {
        val catalog = ModelsJson.catalog(
            """{"entries":[{"name":"chatgpt-gpt-6-high","provider":"chatgpt","kind":"plan","label":"none"}]}""",
        )
        assertEquals(ModelKind.PLAN, catalog.entries.single().kind)
    }
}
