package com.bringyour.network.ui.bot.exits

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.models.ModelKind
import com.bringyour.network.ui.bot.models.ModelPull
import com.bringyour.network.ui.bot.models.ModelsCatalog
import com.bringyour.network.ui.bot.models.ModelsChange
import com.bringyour.network.ui.bot.models.ModelsController
import com.bringyour.network.ui.bot.models.ModelsJson
import com.bringyour.network.ui.bot.models.ModelsMode
import com.bringyour.network.ui.bot.models.ModelsPart
import com.bringyour.network.ui.bot.models.ModelsScreenModel
import com.bringyour.network.ui.bot.models.ModelsScreenSettings
import com.bringyour.network.ui.bot.models.ModelsSettings
import com.bringyour.network.ui.bot.models.modelsSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T24's first path on this app (DESIGN-COMPUTE §30.8): Models().Catalog() and
 * Settings() answer the core's JSON, T4's state machine reads them as it does
 * on the phone through ModelsViewModel's adapter (ModelsJson over the sdk's
 * text), and the Leaves from row and sheet take the way in force and the
 * providers from that state alone. The answers are in the shapes the sdk
 * passes through from the root: InferModelsSettings (sidecar/infer_models.go,
 * its egress map keyed by "default" or a provider) and the catalog's entries
 * (kind "plan" for a ChatGPT or Grok plan's models, §30.7). The list of ways
 * waits for the sdk (AN-132), so the sheet over the app's own controller is
 * Coming and sends nothing.
 */
class ModelExitsFirstPathTest {

    // Models() as ModelsViewModel's adapter reads it: each answer decoded from the sdk's text
    private class SdkTextModels(private val catalog: String, private val settings: String) : ModelsController {
        val sets = mutableListOf<ModelsChange>()

        override fun catalog(answer: (BotRead<ModelsCatalog>) -> Unit) = answer(BotRead.Ok(ModelsJson.catalog(catalog)))

        override fun settings(answer: (BotRead<ModelsSettings>) -> Unit) = answer(BotRead.Ok(ModelsJson.settings(settings)))

        override fun pulls(answer: (BotRead<List<ModelPull>>) -> Unit) = answer(BotRead.Ok(listOf()))

        override fun pull(name: String, onStatus: (ModelPull) -> Unit, answer: (BotRead<Unit>) -> Unit) = answer(BotRead.Failed(""))

        override fun remove(name: String, answer: (BotRead<Unit>) -> Unit) = answer(BotRead.Failed(""))

        override fun setSettings(change: ModelsChange, answer: (BotRead<Unit>) -> Unit) {
            sets += change
            answer(BotRead.Ok(Unit))
        }

        override fun close() = Unit
    }

    private val posted = ArrayDeque<() -> Unit>()

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private val catalogJson =
        """{"entries":[""" +
            """{"name":"gemma-3-1b","provider":"local","kind":"local","label":"local","signed":true},""" +
            """{"name":"chutes-qwen3.8-27b","provider":"chutes","kind":"tee","label":"A1",""" +
            """"remote":{"input_nano_usd_per_million":600000000,"output_nano_usd_per_million":2400000000},"signed":true},""" +
            """{"name":"openrouter-kimi-k3","provider":"openrouter","kind":"direct","label":"none",""" +
            """"remote":{"input_nano_usd_per_million":500000000,"output_nano_usd_per_million":2000000000},"signed":true},""" +
            """{"name":"chatgpt-gpt-6-high","provider":"chatgpt","kind":"plan","label":"none","signed":false}""" +
            """],"recommended":"gemma-3-1b"}"""

    private fun shown(settingsJson: String): Pair<ModelsScreenModel, SdkTextModels> {
        val models = SdkTextModels(catalogJson, settingsJson)
        val model = ModelsScreenModel(post = { posted += it }, settings = ModelsScreenSettings.default())
        model.setTarget(SidecarHostState.Online, models)
        model.setVisible(true)
        drain()
        return model to models
    }

    @Test
    fun theRowAndSheetShowTheWaysTheModelsKeyHolds() {
        val (model, models) = shown(
            """{"default":"gemma-3-1b","allow":null,"tee_only":false,"sign_in_mail":"withhold","mcp_mail":false,""" +
                """"egress":{"default":"auto:de","openrouter":"exit:office"}}""",
        )
        val settings = (model.ui.settings as ModelsPart.Ready).value
        val catalog = (model.ui.catalog as ModelsPart.Ready).value
        // the row: every remote model's way, chosen, and the provider with its own
        assertEquals(ModelExitFor(ModelExit.Auto("de"), chosen = true), modelExitFor(settings.egress, ModelExits.DEFAULT, plan = false))
        assertEquals(listOf("openrouter" to ModelExit.Exit("office")), modelExitOverrides(settings.egress))
        // the sheet's scopes: the catalog's remote providers, a plan's and a TEE's marked, never the local one
        val providers = modelExitProviders(catalog.entries)
        assertEquals(
            listOf(
                ModelExitProvider("chutes", plan = false, tee = true),
                ModelExitProvider("openrouter", plan = false, tee = false),
                ModelExitProvider("chatgpt", plan = true, tee = false),
            ),
            providers,
        )
        // each scope's way as the sheet heads it: the provider's own, else the person's default
        assertEquals(ModelExitFor(ModelExit.Exit("office"), chosen = true), modelExitFor(settings.egress, "openrouter", plan = false))
        assertEquals(ModelExitFor(ModelExit.Auto("de"), chosen = true), modelExitFor(settings.egress, "chatgpt", plan = true))
        assertEquals(ModelExitSees.EXIT, modelExitSees(modelExitFor(settings.egress, "chatgpt", plan = true).exit))
        // the plan's model shows in its own section, after the rest (§30.7)
        assertEquals(ModelKind.PLAN, modelsSections(catalog.entries, ModelsMode.ALL).last().first)
        // reading the key sends nothing
        assertTrue(models.sets.isEmpty())
    }

    @Test
    fun withNothingChosenAPlansCallsLeaveFromThisDeviceAndTheRestByURnetwork() {
        val (model, _) = shown("""{"allow":null,"tee_only":false,"sign_in_mail":"withhold","mcp_mail":false}""")
        val settings = (model.ui.settings as ModelsPart.Ready).value
        assertEquals(ModelExitFor(ModelExit.Auto(""), chosen = false), modelExitFor(settings.egress, ModelExits.DEFAULT, plan = false))
        assertEquals(ModelExitFor(ModelExit.Auto(""), chosen = false), modelExitFor(settings.egress, "openrouter", plan = false))
        assertEquals(ModelExitFor(ModelExit.Device, chosen = false), modelExitFor(settings.egress, "chatgpt", plan = true))
        assertEquals(ModelExitSees.DEVICE, modelExitSees(ModelExit.Device))
    }

    @Test
    fun whileTheSdkListsNoWaysTheSheetOverTheAppsControllerSendsNothing() {
        val (_, models) = shown(
            """{"allow":null,"tee_only":false,"sign_in_mail":"withhold","mcp_mail":false,"egress":{"default":"device"}}""",
        )
        // ModelsViewModel binds the sheet to the coming controller until the sdk lists the ways (AN-132)
        val exits = ModelExitsScreenModel(post = { posted += it })
        exits.setTarget(ComingModelExitsController())
        exits.open("chatgpt")
        drain()
        assertEquals("chatgpt", exits.ui.scope)
        assertEquals(ModelExitsPart.Coming, exits.ui.choices)
        exits.choose(ModelExit.Auto(""))
        drain()
        // neither the sheet nor T4 sent a change: the key keeps the person's own choice
        assertTrue(models.sets.isEmpty())
        assertEquals(false, exits.ui.choosing)
    }
}
