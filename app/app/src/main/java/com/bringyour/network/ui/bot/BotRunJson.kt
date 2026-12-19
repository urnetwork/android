package com.bringyour.network.ui.bot

import com.bringyour.network.ui.bot.amplifiers.NewAgentChoices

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

    // Only show known settings with the signed policy's values. Skip unknown fields from newer agents.
    private val switches = setOf(
        "step_checks", "fresh_retries", "parse_gates", "command_syntax", "fresh_sessions", "refuse_later",
        "step_reviews", "typed_tools", "summary_reminders", "plan_reminders", "batch_reminders",
        "deadline_reminders", "require_intent", "require_asks", "require_passes", "taught_prompt",
        "guards", "teacher_pack", "tuned_prompt", "memory", "phase_steers",
    )

    private fun measuredSettings(settings: JsonObject?): Map<String, String> {
        val rows = sortedMapOf<String, String>()
        for ((key, raw) in settings.orEmpty()) {
            val field = raw as? JsonPrimitive ?: continue
            val value = field.content
            val accepted = when (key) {
                "measured_on" -> field.isString && Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value)
                "effort" -> field.isString && value in setOf("off", "minimal", "low", "medium", "high", "xhigh", "max")
                "question_cap", "cost_stop_nano_usd", "no_progress_turns" ->
                    !field.isString && (value.toULongOrNull() ?: 0uL) > 0uL
                in switches -> !field.isString && (value == "true" || value == "false")
                else -> false
            }
            if (accepted) rows[key] = value
        }
        return rows
    }

    /** The Harness's Agents(). */
    fun harnessAgents(json: String): List<BotHarnessAgent> =
        SidecarJson.decodeFromString<List<HarnessAgentJson>>(json).map {
            BotHarnessAgent(
                agent = it.agent,
                name = botSanitize(it.name),
                model = it.model,
                strength = it.harness,
                harnessSettings = measuredSettings(it.harnessSettings),
                run = it.run,
                running = it.running,
                task = it.task,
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
            picks = settings.picks,
            allow = settings.allow,
            teeOnly = settings.teeOnly,
            recommended = catalog.recommended,
            teamFloor = settings.readRule == "floor",
            unreadable = settings.unreadable || settings.readRule !in listOf("", "floor", "tee_only") ||
                (settings.readRule == "tee_only" && !settings.teeOnly),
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
                    localReady = it.kind == "local" && it.signed && it.local?.state == "whole",
                    attached = it.kind == "attached" || it.name.isAttachedModel() || it.provider.startsWith("harness:"),
                    refusedBy = it.refusedBy,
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
    fun agentSpec(model: String, task: String = "", options: NewAgentChoices = NewAgentChoices()): String = buildJsonObject {
        if (!options.parallel) put("single_attempt", true)
        if (options.fallback.isNotBlank()) put("fallback", options.fallback)
        if (task.isNotEmpty()) put("task", task)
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
        @SerialName("harness_settings") val harnessSettings: JsonObject? = null,
        val run: String = "",
        val running: Boolean = false,
        val task: String = "",
        val tainted: Boolean = false,
        @SerialName("context_tokens") val contextTokens: Long = 0,
        @SerialName("context_window") val contextWindow: Long = 0,
    )

    @Serializable
    private data class ModelsSettingsJson(
        val default: String = "",
        val picks: Map<String, String> = emptyMap(),
        // null for every model, [] for none
        val allow: List<String>? = null,
        @SerialName("tee_only") val teeOnly: Boolean = false,
        @SerialName("mcp_read_rule") val readRule: String = "",
        val unreadable: Boolean = false,
    )

    @Serializable
    private data class ModelsCatalogJson(val entries: List<ModelEntryJson> = listOf(), val recommended: String = "")

    @Serializable
    private data class LocalFileJson(val state: String = "")

    @Serializable
    private data class ModelEntryJson(
        val name: String,
        val kind: String = "",
        val signed: Boolean = false,
        val local: LocalFileJson? = null,
        @SerialName("refused_by") val refusedBy: String = "",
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
