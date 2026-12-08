package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The reads T1 makes, as the sdk writes them, and what it sends. */
class BotRunJsonTest {

    @Test
    fun theHarnessAgentsDecode() {
        val agents = BotRunJson.harnessAgents(
            """[{"agent":"019a0000-0000-7000-8000-000000000001","name":"limiter-fix","model":"chutes-qwen3.8-27b-medium","run":"019a0000-0000-7000-8000-000000000002","running":true,"tainted":false,"context_tokens":79000,"context_window":128000,"unknown":1},
               {"agent":"019a0000-0000-7000-8000-000000000003","name":"x","run":"r","running":false,"tainted":true}]""",
        )
        assertEquals(
            BotHarnessAgent(
                "019a0000-0000-7000-8000-000000000001", "limiter-fix", "chutes-qwen3.8-27b-medium",
                "019a0000-0000-7000-8000-000000000002", running = true, tainted = false,
                contextTokens = 79_000, contextWindow = 128_000,
            ),
            agents[0],
        )
        assertEquals(0L, agents[1].contextWindow)
        assertEquals(true, agents[1].tainted)
    }

    @Test
    fun theModelsAreTheSettingsWithTheCatalog() {
        val models = BotRunJson.models(
            """{"default":"chutes-qwen3.8-27b-medium","allow":["chutes-qwen3.8-27b"],"tee_only":false,"harness":"","agents":[]}""",
            """{"entries":[
                {"name":"chutes-qwen3.8-27b-medium","names":["chutes-qwen3.8-27b-low","chutes-qwen3.8-27b-medium"],"alias":"chutes-qwen3.8-27b","provider":"chutes","kind":"chat","label":"AP","efforts":["low","medium"],"context_window":128000,"disclosure_id":"model:chutes","disclosure_line":"Chutes reads this","signed":true},
                {"name":"other-big-high","names":["other-big-high"],"provider":"other","label":"none","efforts":["high"],"context_window":64000,"unavailable":"no balance"}
               ],"recommended":""}""",
        )
        assertEquals("chutes-qwen3.8-27b-medium", models.defaultModel)
        assertEquals("Chutes reads this", models.entry("chutes-qwen3.8-27b-low")!!.disclosureLine)
        assertEquals("chutes-qwen3.8-27b-medium", models.entry("chutes-qwen3.8-27b")!!.name)
        assertNull(models.entry("nothing"))
        // what /model offers: usable, and allowed
        assertEquals(listOf("chutes-qwen3.8-27b-medium"), models.choices.map { it.name })
        // a person who allows TEE models only is offered none of these
        assertEquals(listOf<String>(), models.copy(teeOnly = true).choices.map { it.name })
    }

    @Test
    fun theAgentListCountsAsThePillCounts() {
        val count = BotRunJson.agentCount(
            """{"agents":[{"name":"a","state":"working","retired":false},{"name":"b","state":"waiting"},{"name":"c","state":"offline"},{"name":"d","state":"idle","retired":true}],"more":false,"cursor":""}""",
        )
        assertEquals(BotAgentCount(active = 2, waiting = true), count)
    }

    @Test
    fun theBalanceIsReadAndARefusalIsNone() {
        assertEquals(BotBalance(12_400_000_000), BotRunJson.balance("""{"available_nano_usd":1,"balance_nano_usd":12400000000,"state":"ok"}"""))
        assertNull(BotRunJson.balance("""{"refusal":{"code":"rate_limited","retry_after_ms":1000}}"""))
    }

    @Test
    fun theDisclosuresDecode() {
        val disclosures = BotRunJson.disclosures(
            """{"disclosures":[{"id":"search:parallel","version":3,"revision":1,"locale":"en","summary":"Parallel and Vercel read this search","exposed":["your query"],"private":["your files"],"acknowledged":2,"changed":true}]}""",
        )
        assertEquals(
            BotDisclosure("search:parallel", 3, 1, "en", "Parallel and Vercel read this search", listOf("your query"), listOf("your files"), 2),
            disclosures.single(),
        )
    }

    @Test
    fun whatIsSentIsTheSdksJson() {
        val settings = SidecarJson.parseToJsonElement(BotRunJson.harnessSettings("/data/cache/harness", foreground = true)) as JsonObject
        assertEquals("/data/cache/harness", settings.getValue("workspace_directory").jsonPrimitive.content)
        assertEquals("true", settings.getValue("mobile").jsonPrimitive.content)
        assertEquals("true", settings.getValue("foreground").jsonPrimitive.content)
        assertEquals("""{"model":"m"}""", BotRunJson.agentSpec("m"))
        assertEquals("{}", BotRunJson.agentSpec(""))
        assertEquals("""{"value":"retry"}""", BotRunJson.uiAnswer(BotUiAnswer(value = "retry")))
        assertEquals("""{"confirmed":false}""", BotRunJson.uiAnswer(BotUiAnswer(confirmed = false)))
        // a cancel, never an acknowledgment, which RespondUi refuses
        assertEquals("""{"cancelled":true}""", BotRunJson.uiAnswer(BotUiAnswer(cancelled = true)))
    }
}
