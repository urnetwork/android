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
            """[{"agent":"019a0000-0000-7000-8000-000000000001","name":"limiter-fix","model":"chutes-qwen3.8-27b-medium","run":"019a0000-0000-7000-8000-000000000002","running":true,"tainted":false,"context_tokens":79000,"context_window":128000,"task":"files","harness":"strong","unknown":1},
               {"agent":"019a0000-0000-7000-8000-000000000003","name":"x","run":"r","running":false,"tainted":true}]""",
        )
        assertEquals(
            BotHarnessAgent(
                "019a0000-0000-7000-8000-000000000001", "limiter-fix", "chutes-qwen3.8-27b-medium",
                "019a0000-0000-7000-8000-000000000002", running = true, tainted = false,
                contextTokens = 79_000, contextWindow = 128_000, task = "files", strength = "strong",
            ),
            agents[0],
        )
        assertEquals(0L, agents[1].contextWindow)
        assertEquals(true, agents[1].tainted)
    }

    @Test
    fun measuredSettingsComeFromTheActiveRunAndSkipUnrecognizedValues() {
        val agent = BotRunJson.harnessAgents(
            """[{"agent":"a","harness":"weak","harness_settings":{"measured_on":"2026-12-15","effort":"medium",
            "parse_gates":false,"typed_tools":true,"question_cap":4,"unknown":"private","guards":"yes",
            "no_progress_turns":0,"teacher_pack":{"extra":true}}}]""",
        ).single()
        assertEquals(
            mapOf("measured_on" to "2026-12-15", "effort" to "medium", "parse_gates" to "false",
                "typed_tools" to "true", "question_cap" to "4"),
            agent.harnessSettings,
        )
        assertEquals(emptyMap<String, String>(), BotRunJson.harnessAgents("""[{"agent":"old"}]""").single().harnessSettings)
    }

    @Test
    fun theAgentKeepsItsStrengthWhenTheCatalogChanges() {
        val run = BotRunJson.harnessAgents("""[{"agent":"a","model":"m","harness":"weak"}]""").single()
        val catalog = BotRunJson.models(
            """{}""",
            """{"entries":[{"name":"m","harness":"strong","measured":true}]}""",
        )
        assertEquals("weak", run.strength)
        assertEquals("strong", catalog.entries.single().strength)
        assertEquals(true, catalog.entries.single().measured)
    }

    @Test
    fun theModelsAreTheSettingsWithTheCatalog() {
        val models = BotRunJson.models(
            """{"default":"chutes-qwen3.8-27b-medium","allow":["chutes-qwen3.8-27b-medium"],"tee_only":false,"harness":"","agents":[]}""",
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
        // tee_only is a floor of AP, as the core's gate keeps it: the AP model stays
        assertEquals(listOf("chutes-qwen3.8-27b-medium"), models.copy(teeOnly = true).choices.map { it.name })
        // the core matches allow against canonical names alone: the alias allows nothing
        assertEquals(listOf<String>(), models.copy(allow = listOf("chutes-qwen3.8-27b")).choices.map { it.name })
    }

    @Test
    fun aStarGlobInAllowTakesEveryModelItMatches() {
        val catalog = """{"entries":[
            {"name":"chutes-qwen3.8-27b-medium","names":["chutes-qwen3.8-27b-low","chutes-qwen3.8-27b-medium"],"provider":"chutes","label":"A1","efforts":["low","medium"],"context_window":128000},
            {"name":"nearai-glm-5","names":["nearai-glm-5"],"provider":"nearai","label":"A2","efforts":[],"context_window":64000}
           ],"recommended":""}"""
        // T4's Allow every model writes ["*"]
        val every = BotRunJson.models("""{"default":"","allow":["*"],"tee_only":false}""", catalog)
        assertEquals(listOf("chutes-qwen3.8-27b-medium", "nearai-glm-5"), every.choices.map { it.name })
        val chutes = BotRunJson.models("""{"default":"","allow":["chutes-*"],"tee_only":false}""", catalog)
        assertEquals(listOf("chutes-qwen3.8-27b-medium"), chutes.choices.map { it.name })
        // T4 saves each chosen model's every name: one effort's name allows the model
        val low = BotRunJson.models("""{"default":"","allow":["chutes-qwen3.8-27b-low"],"tee_only":false}""", catalog)
        assertEquals(listOf("chutes-qwen3.8-27b-medium"), low.choices.map { it.name })
        val none = BotRunJson.models("""{"default":"","allow":["openrouter-*"],"tee_only":false}""", catalog)
        assertEquals(listOf<String>(), none.choices.map { it.name })
    }

    @Test
    fun allowNullIsEveryModelAndEmptyIsNone() {
        val catalog = """{"entries":[
            {"name":"chutes-qwen3.8-27b-medium","names":["chutes-qwen3.8-27b-medium"],"provider":"chutes","label":"A1","efforts":["medium"]},
            {"name":"nearai-glm-5","names":["nearai-glm-5"],"provider":"nearai","label":"AP","efforts":[]},
            {"name":"openrouter-kimi-k3","names":["openrouter-kimi-k3"],"provider":"openrouter","label":"none","efforts":[]}
           ],"recommended":""}"""
        // the models key as the sdk writes it with no allow set: every model
        val every = BotRunJson.models("""{"default":"","allow":null,"tee_only":false,"sign_in_mail":""}""", catalog)
        assertEquals(listOf("chutes-qwen3.8-27b-medium", "nearai-glm-5", "openrouter-kimi-k3"), every.choices.map { it.name })
        assertEquals(every.choices, BotRunJson.models("""{"default":""}""", catalog).choices)
        // an empty allow refuses every model, so /model offers none
        val none = BotRunJson.models("""{"default":"","allow":[],"tee_only":false}""", catalog)
        assertEquals(listOf<String>(), none.choices.map { it.name })
        // tee_only keeps AP, A1, A2 and local, and leaves the direct model out
        assertEquals(listOf("chutes-qwen3.8-27b-medium", "nearai-glm-5"), every.copy(teeOnly = true).choices.map { it.name })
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
        assertEquals("""{"task":"files"}""", BotRunJson.agentSpec("", "files"))
        assertEquals("""{"task":"files","model":"explicit"}""", BotRunJson.agentSpec("explicit", "files"))
        assertEquals("""{"value":"retry"}""", BotRunJson.uiAnswer(BotUiAnswer(value = "retry")))
        assertEquals("""{"confirmed":false}""", BotRunJson.uiAnswer(BotUiAnswer(confirmed = false)))
        // a cancel, never an acknowledgment, which RespondUi refuses
        assertEquals("""{"cancelled":true}""", BotRunJson.uiAnswer(BotUiAnswer(cancelled = true)))
    }
}
