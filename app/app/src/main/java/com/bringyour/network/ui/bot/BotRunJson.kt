package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.checkedSidecarReply
import kotlinx.serialization.SerialName
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * The JSON of the reads T1 makes, decoded through SidecarJson: a field this
 * build does not read is skipped, and one the sdk leaves out takes its
 * default. Every string shown is an untrusted one's, sanitized.
 */
internal object BotRunJson {

    /** The Harness's Agents(). */
    fun harnessAgents(json: String): List<BotHarnessAgent> =
        SidecarJson.decodeFromString<List<HarnessAgentJson>>(json).map {
            BotHarnessAgent(
                agent = it.agent,
                name = botSanitize(it.name),
                model = it.model,
                strength = it.harness,
                run = it.run,
                running = it.running,
                tainted = it.tainted,
                contextTokens = it.contextTokens.coerceAtLeast(0),
                contextWindow = it.contextWindow.coerceAtLeast(0),
            )
        }

    /** Models().Settings and Models().Catalog, together. */
    fun models(settingsJson: String, catalogJson: String): BotModels {
        val settings = SidecarJson.decodeFromString<ModelsSettingsJson>(settingsJson)
        val catalog = SidecarJson.decodeFromString<ModelsCatalogJson>(catalogJson)
        return BotModels(
            defaultModel = settings.default,
            allow = settings.allow,
            teeOnly = settings.teeOnly,
            entries = catalog.entries.map {
                BotModelEntry(
                    name = it.name,
                    names = it.names,
                    alias = it.alias,
                    provider = it.provider,
                    label = it.label,
                    efforts = it.efforts,
                    strength = it.harness,
                    measured = it.measured,
                    contextWindow = it.contextWindow,
                    unavailable = botSanitize(it.unavailable),
                    disclosureLine = botSanitize(it.disclosureLine),
                )
            },
        )
    }

    /** Agents().List, counted as the pill counts it. */
    fun agentCount(json: String): BotAgentCount =
        botAgentCount(
            SidecarJson.decodeFromString<AgentListJson>(json).agents.map {
                BotMemberAgentRow(retired = it.retired, state = it.state)
            },
        )

    /** Compute().Balance, or null where it answered a refusal. */
    fun balance(json: String): BotBalance? {
        val answer = SidecarJson.decodeFromString<BalanceJson>(json)
        return if (answer.refusal != null) null else BotBalance(answer.balanceNanoUsd)
    }

    /** Disclosures(). */
    fun disclosures(json: String): List<BotDisclosure> =
        SidecarJson.decodeFromString<DisclosuresJson>(checkedSidecarReply(json)).disclosures.map {
            BotDisclosure(
                id = it.id,
                version = it.version,
                revision = it.revision,
                locale = it.locale,
                summary = botSanitize(it.summary),
                exposedLines = it.exposed.map(::botSanitize),
                privateLines = it.privateLines.map(::botSanitize),
                acknowledged = it.acknowledged,
            )
        }

    /** NewAgent's spec: a name the Harness's config gives, on the model ("" takes the config's default). */
    fun agentSpec(model: String): String = buildJsonObject {
        if (model.isNotEmpty()) {
            put("model", model)
        }
    }.toString()

    /** NewHarness's settings: this device's workspace, as a phone. */
    fun harnessSettings(workspaceDirectory: String, foreground: Boolean): String = buildJsonObject {
        put("workspace_directory", workspaceDirectory)
        put("mobile", true)
        put("foreground", foreground)
    }.toString()

    /** RespondUi's answer. */
    fun uiAnswer(answer: BotUiAnswer): String = JsonObject(
        buildMap {
            answer.value?.let { put("value", JsonPrimitive(it)) }
            answer.confirmed?.let { put("confirmed", JsonPrimitive(it)) }
            if (answer.cancelled) {
                put("cancelled", JsonPrimitive(true))
            }
        },
    ).toString()

    @Serializable
    private data class HarnessAgentJson(
        val agent: String,
        val name: String = "",
        val model: String = "",
        val harness: String = "",
        val run: String = "",
        val running: Boolean = false,
        val tainted: Boolean = false,
        @SerialName("context_tokens") val contextTokens: Long = 0,
        @SerialName("context_window") val contextWindow: Long = 0,
    )

    @Serializable
    private data class ModelsSettingsJson(
        val default: String = "",
        // null for every model, [] for none
        val allow: List<String>? = null,
        @SerialName("tee_only") val teeOnly: Boolean = false,
    )

    @Serializable
    private data class ModelsCatalogJson(val entries: List<ModelEntryJson> = listOf())

    @Serializable
    private data class ModelEntryJson(
        val name: String,
        val names: List<String> = listOf(),
        val alias: String = "",
        val provider: String = "",
        val label: String = "",
        val efforts: List<String> = listOf(),
        val harness: String = "",
        val measured: Boolean = false,
        @SerialName("context_window") val contextWindow: Long = 0,
        val unavailable: String = "",
        @SerialName("disclosure_line") val disclosureLine: String = "",
    )

    @Serializable
    private data class AgentListJson(val agents: List<AgentRowJson> = listOf())

    @Serializable
    private data class AgentRowJson(
        val retired: Boolean = false,
        val state: String = "",
    )

    @Serializable
    private data class BalanceJson(
        @SerialName("balance_nano_usd") val balanceNanoUsd: Long = 0,
        val refusal: JsonObject? = null,
    )

    @Serializable
    private data class DisclosuresJson(val disclosures: List<DisclosureJson> = listOf())

    @Serializable
    private data class DisclosureJson(
        val id: String,
        val version: Long = 0,
        val revision: Long = 0,
        val locale: String = "",
        val summary: String = "",
        val exposed: List<String> = listOf(),
        @SerialName("private") val privateLines: List<String> = listOf(),
        val acknowledged: Long = 0,
    )
}
