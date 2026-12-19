package com.bringyour.network.ui.bot.models

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/*
 * The JSON of Models()' answers T4 reads (sdk/sidecar_models.go), decoded
 * through SidecarJson, and the changes it sends. Every text shown is
 * sanitized; a model's name stays as the catalog wrote it, since it is what
 * the person's choice sends back.
 */
internal object ModelsJson {

    fun catalog(json: String): ModelsCatalog {
        val read = SidecarJson.decodeFromString<CatalogJson>(json)
        return ModelsCatalog(
            // A session belongs to the reviewed task picker only. Never install it as an inference default.
            entries = read.entries.filter {
                it.name.isNotEmpty() && it.kind != "attached" && !it.name.startsWith("harness/") && !it.provider.startsWith("harness:")
            }.map { entry ->
                ModelEntry(
                    name = entry.name,
                    names = entry.names.ifEmpty { listOf(entry.name) },
                    alias = entry.alias,
                    provider = entry.provider,
                    kind = kind(entry.kind),
                    label = entry.label,
                    efforts = entry.efforts,
                    defaultEffort = entry.defaultEffort,
                    contextWindow = entry.contextWindow.coerceAtLeast(0),
                    unavailable = botSanitize(entry.unavailable),
                    disclosureLine = botSanitize(entry.disclosureLine),
                    local = entry.local?.let { local ->
                        ModelLocal(
                            byteCount = local.byteCount.coerceAtLeast(0),
                            state = fileState(local.state),
                            minMemoryByteCount = local.minMemoryByteCount.coerceAtLeast(0),
                            decodeRates = local.decodeRates
                                .filter { it.tokensPerSecond > 0 && it.tokensPerSecond.isFinite() }
                                .map { ModelDecodeRate(botSanitize(it.device), botSanitize(it.accelerator), it.tokensPerSecond) },
                        )
                    },
                    remote = entry.remote?.let { remote ->
                        ModelPrices(
                            inputNanoUsdPerMillion = remote.inputNanoUsdPerMillion,
                            outputNanoUsdPerMillion = remote.outputNanoUsdPerMillion,
                            cachedInputNanoUsdPerMillion = remote.cachedInputNanoUsdPerMillion,
                            servingCodeUnmeasured = remote.servingCodeUnmeasured,
                        )
                    },
                    signed = entry.signed,
                    holderLine = botSanitize(entry.holderLine),
                    sellerEligible = entry.sellerEligible,
                )
            },
            recommended = read.recommended,
            localUnavailable = botSanitize(read.localUnavailable),
            remoteUnavailable = botSanitize(read.remoteUnavailable),
            cacheShares = read.cacheShares.mapNotNull { row ->
                val name = botSanitize(row.model)
                if (name.isBlank() || row.input <= 0 || row.cached !in 0..row.input || row.writes !in 0..(row.input - row.cached)) {
                    null
                } else {
                    ModelCacheShare(name, row.input, row.cached, row.writes)
                }
            },
        )
    }

    fun settings(json: String): ModelsSettings {
        val read = SidecarJson.decodeFromString<SettingsJson>(json)
        return ModelsSettings(
            defaultModel = read.default,
            allow = read.allow,
            teeOnly = read.teeOnly,
            unreadable = read.unreadable,
            placement = read.placement && !read.unreadable,
            residency = ModelResidency.read(read.residency),
            networkResidency = read.networkResidency?.let { ModelResidency.read(it) },
            anySeller = read.anySeller.toSet(),
            cacheLonger = read.cacheLonger,
            cacheLongerLine = botSanitize(read.cacheLongerLine),
            readRule = when (read.mcpReadRule) {
                null -> null
                "floor" -> ModelsReadRule.TEAM.also { require(!read.unreadable) }
                "tee_only" -> ModelsReadRule.PERSONAL.also { require(!read.unreadable && read.teeOnly) }
                else -> throw IllegalArgumentException()
            },
            // a choice the screen shows is the core's own spelling, sanitized; an empty one is no choice
            egress = read.egress.filter { (key, choice) -> key.isNotEmpty() && choice.isNotEmpty() }
                .mapValues { (_, choice) -> botSanitize(choice) },
        )
    }

    /** One pull's status, as OnPull tells it and Pulls lists it; null where it names no model. */
    fun pull(json: String): ModelPull? = runCatching { SidecarJson.decodeFromString<PullJson>(json) }.getOrNull()?.pull()

    fun pulls(json: String): List<ModelPull> =
        SidecarJson.decodeFromString<PullsJson>(json).pulls.mapNotNull { it.pull() }

    fun change(change: ModelsChange): String = buildJsonObject {
        when (change) {
            is ModelsChange.Default -> put("default", change.name)
            is ModelsChange.TeeOnly -> put("tee_only", change.on)
            is ModelsChange.Residency -> put("residency", change.rule.json())
            is ModelsChange.Seller -> put(if (change.on) "add_seller" else "remove_seller", change.name)
            is ModelsChange.CacheLonger -> put("cache_longer", change.mode)
            is ModelsChange.Allow -> putJsonArray("allow") { change.globs.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
            // the root's InferModelEgressChange
            is ModelsChange.Egress -> put(
                "egress",
                buildJsonObject {
                    put("provider", change.provider)
                    put("choice", change.choice)
                },
            )
        }
    }.toString()

    private fun kind(kind: String): ModelKind = when (kind) {
        "local" -> ModelKind.LOCAL
        "tee" -> ModelKind.TEE
        "direct" -> ModelKind.DIRECT
        "plan" -> ModelKind.PLAN
        else -> ModelKind.OTHER
    }

    private fun fileState(state: String): ModelFileState = when (state) {
        "whole" -> ModelFileState.WHOLE
        "part" -> ModelFileState.PART
        else -> ModelFileState.ABSENT
    }

    private fun PullJson.pull(): ModelPull? {
        if (name.isEmpty()) return null
        return ModelPull(
            name = name,
            state = when (state) {
                "done" -> ModelPullState.DONE
                "failed" -> ModelPullState.FAILED
                else -> ModelPullState.RUNNING
            },
            doneByteCount = progress?.doneByteCount?.coerceAtLeast(0) ?: 0,
            byteCount = progress?.byteCount?.coerceAtLeast(0) ?: 0,
            phase = progress?.phase.orEmpty(),
            errorCode = error?.code.orEmpty().ifEmpty { if (state == "failed") "pull_failed" else "" },
        )
    }
}

@Serializable
private data class DecodeRateJson(
    val device: String = "",
    val accelerator: String = "",
    @SerialName("tokens_per_second") val tokensPerSecond: Double = 0.0,
)

@Serializable
private data class LocalJson(
    @SerialName("byte_count") val byteCount: Long = 0,
    val state: String = "",
    @SerialName("min_memory_byte_count") val minMemoryByteCount: Long = 0,
    @SerialName("decode_rates") val decodeRates: List<DecodeRateJson> = listOf(),
)

@Serializable
private data class RemoteJson(
    @SerialName("input_nano_usd_per_million") val inputNanoUsdPerMillion: Long = 0,
    @SerialName("output_nano_usd_per_million") val outputNanoUsdPerMillion: Long = 0,
    @SerialName("cached_input_nano_usd_per_million") val cachedInputNanoUsdPerMillion: Long = 0,
    @SerialName("serving_code_unmeasured") val servingCodeUnmeasured: Boolean = false,
)

@Serializable
private data class EntryJson(
    val name: String = "",
    val names: List<String> = listOf(),
    val alias: String = "",
    val provider: String = "",
    val kind: String = "",
    val label: String = "",
    val efforts: List<String> = listOf(),
    @SerialName("default_effort") val defaultEffort: String = "",
    @SerialName("context_window") val contextWindow: Long = 0,
    val unavailable: String = "",
    @SerialName("disclosure_line") val disclosureLine: String = "",
    val local: LocalJson? = null,
    val remote: RemoteJson? = null,
    val signed: Boolean = false,
    @SerialName("holder_line") val holderLine: String = "",
    @SerialName("seller_eligible") val sellerEligible: Boolean = false,
)

@Serializable
private data class CacheShareJson(
    val model: String = "",
    @SerialName("input_tokens") val input: Long = 0,
    @SerialName("cached_tokens") val cached: Long = 0,
    @SerialName("cache_write_tokens") val writes: Long = 0,
)

@Serializable
private data class CatalogJson(
    @SerialName("cache_shares") val cacheShares: List<CacheShareJson> = emptyList(),
    val entries: List<EntryJson> = listOf(),
    val recommended: String = "",
    @SerialName("local_unavailable") val localUnavailable: String = "",
    @SerialName("remote_unavailable") val remoteUnavailable: String = "",
)

@Serializable
private data class SettingsJson(
    val default: String = "",
    // null for every model, [] for none
    val allow: List<String>? = null,
    @SerialName("tee_only") val teeOnly: Boolean = false,
    @SerialName("mcp_read_rule") val mcpReadRule: String? = null,
    val unreadable: Boolean = false,
    val placement: Boolean = false,
    val residency: JsonElement? = null,
    @SerialName("network_residency") val networkResidency: JsonElement? = null,
    @SerialName("any_seller") val anySeller: List<String> = emptyList(),
    @SerialName("cache_longer") val cacheLonger: String = "",
    @SerialName("cache_longer_line") val cacheLongerLine: String = "",
    // the root's InferModelsSettings.Egress: "default" or a provider to its choice
    val egress: Map<String, String> = mapOf(),
)

@Serializable
private data class ProgressJson(
    val phase: String = "",
    @SerialName("byte_count") val byteCount: Long = 0,
    @SerialName("done_byte_count") val doneByteCount: Long = 0,
)

@Serializable
private data class PullErrorJson(val code: String = "")

@Serializable
private data class PullJson(
    val name: String = "",
    val state: String = "",
    val progress: ProgressJson? = null,
    val error: PullErrorJson? = null,
)

@Serializable
private data class PullsJson(val pulls: List<PullJson> = listOf())
