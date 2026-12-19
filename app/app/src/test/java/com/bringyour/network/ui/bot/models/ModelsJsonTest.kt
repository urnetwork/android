package com.bringyour.network.ui.bot.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * T4's reading of Models()' JSON, over answers in the root's exact shapes
 * (infer_models.go's InferModelsListing and InferModelsSettings,
 * infer_pulls.go's InferPullStatus), and the changes it sends
 * (InferModelsChange).
 */
class ModelsJsonTest {

    @Test
    fun cacheSharesComeFromThisDevicesModelCatalogOnly() {
        val device = checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/models/catalog-device.json"))
            .bufferedReader().use { it.readText() }
        val shares = ModelsJson.catalog(device).cacheShares
        assertEquals(listOf(ModelCacheShare("chutes-qwen3.8-27b-tee", 10_000, 7_800, 600)), shares)
        assertEquals(emptyList<ModelCacheShare>(), ModelsJson.catalog("""{"entries":[]}""").cacheShares)
        val invalid = """{"cache_shares":[
            {"model":"over","input_tokens":12,"cached_tokens":13},
            {"model":"overwrites","input_tokens":12,"cached_tokens":10,"cache_write_tokens":3},
            {"model":"empty","input_tokens":0}]}"""
        assertEquals(emptyList<ModelCacheShare>(), ModelsJson.catalog(invalid).cacheShares)
    }

    @Test
    fun theCatalogReadsEachEntrysModeLabelFileAndPrices() {
        val json = """{
            "entries":[
                {"name":"gemma-3-4b","names":["gemma-3-4b"],"provider":"","kind":"local","label":"local",
                 "efforts":[],"default_effort":"","context_window":32768,"max_output":8192,"tools":false,
                 "structured_output":false,"modalities":["text"],"license":"gemma","disclosure_id":"",
                 "local":{"file":"gemma-3-4b-q4.gguf","byte_count":2500000000,"state":"part","min_memory_byte_count":4000000000,
                          "decode_rates":[{"device":"Pixel 9","accelerator":"gpu","tokens_per_second":18.5},
                                          {"device":"Pixel 9","accelerator":"cpu","tokens_per_second":0}]},
                 "signed":true},
                {"name":"chutes-qwen3.8-27b","names":["chutes-qwen3.8-27b-low","chutes-qwen3.8-27b","chutes-qwen3.8-27b-high"],
                 "alias":"qwen3.8-27b","provider":"chutes","kind":"tee","label":"A1","efforts":["low","medium","high"],
                 "default_effort":"medium","context_window":131072,"max_output":32768,"tools":true,"harness_mode":"native",
                 "structured_output":true,"modalities":["text"],"disclosure_id":"chutes",
                 "disclosure_line":"Chutes runs this model in a TEE‮ it attests.",
                 "remote":{"provider_model_id":"Qwen/Qwen3.8-27B","input_nano_usd_per_million":600000000,
                           "output_nano_usd_per_million":2400000000,"cached_input_nano_usd_per_million":150000000,
                           "serving_code_unmeasured":true},
                 "signed":false},
                {"name":"openrouter-kimi-k3","names":[],"provider":"openrouter","kind":"direct","label":"none",
                 "efforts":[],"default_effort":"","context_window":-1,"unavailable":"Not allowed\u0000 here","signed":true},
                {"name":"","names":["nameless"],"kind":"tee","label":"A2"},
                {"name":"later-kind","names":["later-kind"],"kind":"later","label":"none"}
            ],
            "recommended":"gemma-3-4b",
            "remote_unavailable":"Sign in\u0007 to use remote models"
        }"""
        val catalog = ModelsJson.catalog(json)
        assertEquals("gemma-3-4b", catalog.recommended)
        assertEquals("", catalog.localUnavailable)
        // every text shown is sanitized
        assertEquals("Sign in to use remote models", catalog.remoteUnavailable)
        assertEquals(listOf("gemma-3-4b", "chutes-qwen3.8-27b", "openrouter-kimi-k3", "later-kind"), catalog.entries.map { it.name })
        val local = catalog.entries[0]
        assertEquals(ModelKind.LOCAL, local.kind)
        // a rate the release did not measure is left out
        assertEquals(
            ModelLocal(
                byteCount = 2_500_000_000,
                state = ModelFileState.PART,
                minMemoryByteCount = 4_000_000_000,
                decodeRates = listOf(ModelDecodeRate("Pixel 9", "gpu", 18.5)),
            ),
            local.local,
        )
        assertNull(local.remote)
        val tee = catalog.entries[1]
        assertEquals(
            ModelEntry(
                name = "chutes-qwen3.8-27b",
                names = listOf("chutes-qwen3.8-27b-low", "chutes-qwen3.8-27b", "chutes-qwen3.8-27b-high"),
                alias = "qwen3.8-27b",
                provider = "chutes",
                kind = ModelKind.TEE,
                label = "A1",
                efforts = listOf("low", "medium", "high"),
                defaultEffort = "medium",
                contextWindow = 131_072,
                unavailable = "",
                disclosureLine = "Chutes runs this model in a TEE it attests.",
                local = null,
                remote = ModelPrices(600_000_000, 2_400_000_000, 150_000_000, servingCodeUnmeasured = true),
                signed = false,
            ),
            tee,
        )
        val direct = catalog.entries[2]
        assertEquals(ModelKind.DIRECT, direct.kind)
        // a model that lists no names answers its own
        assertEquals(listOf("openrouter-kimi-k3"), direct.names)
        assertEquals(0L, direct.contextWindow)
        assertEquals("Not allowed here", direct.unavailable)
        assertEquals(ModelKind.OTHER, catalog.entries[3].kind)
    }

    @Test
    fun theKeysAllowIsNullForEveryModelAndEmptyForNone() {
        assertEquals(
            ModelsSettings(defaultModel = "chutes-qwen3.8-27b-high", allow = null, teeOnly = true, unreadable = false),
            ModelsJson.settings("""{"default":"chutes-qwen3.8-27b-high","allow":null,"tee_only":true,"sign_in_mail":"","mcp_mail":false}"""),
        )
        assertEquals(listOf<String>(), ModelsJson.settings("""{"allow":[],"tee_only":false,"sign_in_mail":""}""").allow)
        assertEquals(listOf("chutes-*", "gemma-3-1b"), ModelsJson.settings("""{"allow":["chutes-*","gemma-3-1b"]}""").allow)
        val unreadable = ModelsJson.settings(
            """{"allow":[],"tee_only":false,"sign_in_mail":"","unreadable":true,"reason":"every model is refused under allow"}""",
        )
        assertEquals(true, unreadable.unreadable)
        assertEquals("", unreadable.defaultModel)
    }

    @Test
    fun aPullsStatusReadsItsBytesPhaseAndErrorCode() {
        assertEquals(
            ModelPull("gemma-3-4b", ModelPullState.RUNNING, 1_000_000_000, 2_500_000_000, "model", ""),
            ModelsJson.pull(
                """{"name":"gemma-3-4b","state":"running","progress":{"name":"gemma-3-4b","phase":"model",
                    "file":"gemma-3-4b-q4.gguf","sha256":"00","chunk_count":40,"done_chunk_count":16,
                    "byte_count":2500000000,"done_byte_count":1000000000,"source":"cdn"}}""",
            ),
        )
        assertEquals(
            ModelPull("gemma-3-4b", ModelPullState.FAILED, 0, 0, "", "download_no_space"),
            ModelsJson.pull("""{"name":"gemma-3-4b","state":"failed","error":{"code":"download_no_space","message":"disk full"}}"""),
        )
        // failed for a reason that names no code
        assertEquals("pull_failed", ModelsJson.pull("""{"name":"gemma-3-4b","state":"failed"}""")?.errorCode)
        assertEquals(ModelPullState.DONE, ModelsJson.pull("""{"name":"gemma-3-4b","state":"done"}""")?.state)
        assertNull(ModelsJson.pull("""{"name":"","state":"running"}"""))
        assertNull(ModelsJson.pull("not json"))
        assertEquals(
            listOf("gemma-3-4b", "gemma-3-1b"),
            ModelsJson.pulls("""{"pulls":[{"name":"gemma-3-4b","state":"running"},{"name":""},{"name":"gemma-3-1b","state":"done"}]}""")
                .map { it.name },
        )
    }

    @Test
    fun eachChangeSetsOneFieldOfTheKey() {
        assertEquals("""{"default":"gemma-3-1b"}""", ModelsJson.change(ModelsChange.Default("gemma-3-1b")))
        assertEquals("""{"tee_only":true}""", ModelsJson.change(ModelsChange.TeeOnly(true)))
        assertEquals("""{"allow":["*"]}""", ModelsJson.change(ModelsChange.Allow(listOf("*"))))
        assertEquals(
            """{"allow":["chutes-qwen3.8-27b-low","nearai-glm-5"]}""",
            ModelsJson.change(ModelsChange.Allow(listOf("chutes-qwen3.8-27b-low", "nearai-glm-5"))),
        )
    }
}
