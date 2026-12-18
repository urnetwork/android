package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotHarnessAgent
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.burner.burnerLine
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * The JSON of T9's and T10's calls (sdk/sidecar_harness_runs.go and
 * sidecar_harness_history.go), through SidecarJson: a field this build does
 * not read is skipped, and one the sdk leaves out takes its default. Only the
 * fields shown are kept; a label is another device's writing, so it is shown
 * on one line with no direction marks.
 */
internal object BotSessionListJson {

    // Runs' filter for every session: no query, so the run view answers (SessionSizes), newest first
    const val RUNS_ALL = "{}"

    // a continue from the run's tip (§24.7): refused while the run is live, where a fork would go on
    private const val ACT_CONTINUE = "continue"

    /** Runs' answer: its runs in the sdk's order, each once, those with ids that are not a run's left out. */
    fun runs(json: String): List<BotSessionRun> {
        val sizes = SidecarJson.decodeFromString(RunsJson.serializer(), json)
        val seen = HashSet<String>()
        val counts = sizes.runs.groupingBy { it.run }.eachCount()
        return sizes.runs.mapNotNull { run ->
            if (!isRunId(run.run) || !seen.add(run.run)) return@mapNotNull null
            BotSessionRun(
                runId = run.run,
                agentId = run.agent?.takeIf(::isRunId),
                agentLabel = burnerLine(botSanitize(run.agentLabel)),
                model = burnerLine(botSanitize(run.model)),
                device = run.device.takeIf(::isRunId).orEmpty(),
                continues = run.continues?.takeIf(::isRunId),
                firstMillis = run.firstMillis.coerceAtLeast(0),
                lastMillis = run.lastMillis.coerceAtLeast(0),
                open = run.open,
                claim = when {
                    counts[run.run] != 1 || !run.claimKnown -> BotSessionClaim.Unknown
                    run.claimedBy.isEmpty() -> BotSessionClaim.Free
                    else -> run.claimedBy.singleOrNull()
                        ?.takeIf { it.startsWith("device:") && isRunId(it.removePrefix("device:")) }
                        ?.let { BotSessionClaim.Held(it) } ?: BotSessionClaim.Unknown
                },
            )
        }
    }

    /** ContinuePlan's and Continue's spec: a continue of the run, on the model chosen where one was. */
    fun spec(spec: BotSessionSpec): String = buildJsonObject {
        put("run", spec.runId)
        put("act", ACT_CONTINUE)
        if (spec.model.isNotEmpty()) put("model", spec.model)
    }.toString()

    /** ContinuePlan's answer. */
    fun plan(json: String): BotSessionPlan {
        val plan = SidecarJson.decodeFromString(PlanJson.serializer(), json)
        return BotSessionPlan(
            runId = plan.run,
            writer = plan.writer,
            model = burnerLine(botSanitize(plan.model)),
            previousModel = burnerLine(botSanitize(plan.previousModel)),
            previousModelHere = plan.previousModelHere,
            tainted = plan.tainted,
            privateMark = plan.privateMark,
            limitedUse = plan.limitedUse,
            cut = plan.cut || 0 < plan.prunedPartCount,
            live = plan.live,
            liveUnknown = plan.liveUnknown.isNotEmpty(),
        )
    }

    /** The agent of this device's Harness that runs [runId], as Agents() names it. */
    fun agentOf(agents: List<BotHarnessAgent>, runId: String): String? =
        agents.firstOrNull { it.run == runId }?.agent?.takeIf { it.isNotEmpty() }

    // a run's or a device's id as the sdk writes it: a dashed UUID, never the zero one
    fun isRunId(value: String): Boolean = runCatching {
        UUID.fromString(value).let { it.toString() == value && (it.mostSignificantBits != 0L || it.leastSignificantBits != 0L) }
    }.getOrDefault(false)

    @Serializable
    private data class RunsJson(val runs: List<RunJson> = listOf())

    @Serializable
    private data class RunJson(
        val run: String = "",
        val agent: String? = null,
        @SerialName("agent_label") val agentLabel: String = "",
        val model: String = "",
        val device: String = "",
        val continues: String? = null,
        @SerialName("first_millis") val firstMillis: Long = 0,
        @SerialName("last_millis") val lastMillis: Long = 0,
        val open: Boolean = false,
        @SerialName("claim_known") val claimKnown: Boolean = false,
        @SerialName("claimed_by") val claimedBy: List<String> = emptyList(),
    )

    @Serializable
    private data class PlanJson(
        val run: String = "",
        val writer: String = "",
        val model: String = "",
        @SerialName("previous_model") val previousModel: String = "",
        @SerialName("previous_model_here") val previousModelHere: Boolean = false,
        val tainted: Boolean = false,
        @SerialName("private") val privateMark: Boolean = false,
        @SerialName("limited_use") val limitedUse: Boolean = false,
        val cut: Boolean = false,
        @SerialName("pruned_part_count") val prunedPartCount: Int = 0,
        val live: Boolean = false,
        @SerialName("live_unknown") val liveUnknown: String = "",
    )
}
