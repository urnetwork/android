package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The model, wording and thresholds were fixed in the previously reviewed run. */
@Serializable
internal class TemplateExperiment(
    val path: String,
    @SerialName("rule_sha256") val digest: String,
    val model: String,
    @SerialName("cli_version") val cli: String,
    val tasks: Int,
    val arms: Int,
    val runs: Int,
    @SerialName("total_runs") val totalRuns: Int,
    val margin: Double,
    @SerialName("minimum_points") val minimumPoints: Int,
)

/** The host includes the costs of failed attempts. Zero successes have no price per pass. */
@Serializable
internal class TemplateMetrics(
    val success: Double,
    @SerialName("nano_usd_per_pass") val nanoUsd: Double,
    @SerialName("minutes_per_pass") val minutes: Double,
)

/** Each arm keeps its exact wording, including line breaks. */
@Serializable
internal class TemplateArm(
    val text: String,
    val metrics: TemplateMetrics,
    @SerialName("pass_all") val passAll: Double,
)

/** The app only formats the paired verdict. It never estimates a result from per-arm totals. */
@Serializable
internal class TemplateMeasurement(
    val preview: TemplateExperiment,
    val tasks: List<String>,
    val arms: List<TemplateArm>,
    val gain: Double,
    val low: Double,
    val high: Double,
    @SerialName("wording_spread") val spread: Double,
    val verdict: String,
)

/** The draft has its own planned effect and disjoint task partition. */
@Serializable
internal class TemplateDraftPlan(
    val draftedFrom: List<String>,
    val measuredOn: List<String>,
    val margin: Double,
    val minimumPoints: Int,
)

@Serializable
internal class TemplateDraftResult(
    val preview: TemplateDraftPlan,
    val scope: String,
    val gain: Double,
    val low: Double,
    val high: Double,
    val wordingSpread: Double,
    val verdict: String,
    val proposedRule: String? = null,
)

@Serializable
internal class TemplateDraftScores(
    val pass: Double,
    @SerialName("pass_all") val passAll: Double,
    @SerialName("nano_usd_per_pass") val nanoUsd: Double,
)

/** The optional reference is to an already reviewed proposal. It never authorizes a new one. */
@Serializable
internal class TemplateDraft(
    val model: String,
    val change: TemplateChange,
    val before: TemplateDraftScores,
    val after: TemplateDraftScores,
    val report: TemplateDraftResult,
    val pull: TemplatePull? = null,
)

/** Validate the displayed shapes and ensure every comparison belongs to this rule and task set. */
@Serializable
internal class TemplateReport(
    @SerialName("program_id") val programId: String,
    @SerialName("entry_id") val entryId: String,
    val report: TemplateMeasurement,
    val removal: TemplatePull? = null,
    val drafts: List<TemplateDraft> = emptyList(),
) {
    companion object {
        private val verdicts = setOf("helps", "hurts", "no detectable difference", "costs more for nothing")

        fun read(id: String, json: String): TemplateReport {
            val result = SidecarJson.decodeFromString<TemplateReport>(json)
            require(result.programId == id && TemplateReview.id(id) && TemplateReview.id(result.entryId))
            val report = result.report
            val plan = report.preview
            require(templateLabel(plan.path) && TemplateReview.digest(plan.digest))
            require(templateLabel(plan.model) && templateLabel(plan.cli))
            require(plan.tasks > 0 && plan.tasks == report.tasks.size && plan.arms == report.arms.size)
            require(plan.runs >= 3 && plan.arms in 3..4 && plan.totalRuns.toLong() == plan.tasks.toLong() * plan.arms * plan.runs)
            require(report.tasks.all(::templateLabel) && report.tasks.toSet().size == plan.tasks)
            require(report.arms.first().text.isEmpty() && report.arms.drop(1).all { it.text.isNotBlank() })
            for (arm in report.arms) {
                require(botSanitize(arm.text) == arm.text && arm.passAll in 0.0..1.0)
                require(arm.metrics.success in 0.0..1.0 && arm.metrics.minutes >= 0)
                require(arm.metrics.nanoUsd in 0.0..Long.MAX_VALUE.toDouble())
            }
            require(report.verdict in verdicts && report.low <= report.high && report.gain in -1.0..1.0)
            require(report.spread in 0.0..1.0 && plan.minimumPoints >= 0 && plan.margin in 0.0..1.0)
            result.removal?.let {
                require(report.verdict == "hurts")
                it.validate()
            }
            require(result.drafts.size <= 2)
            val scopes = mutableSetOf<String>()
            for (draft in result.drafts) {
                val comparison = draft.report
                val split = comparison.preview
                require(templateLabel(draft.model) && scopes.add(comparison.scope))
                require(comparison.scope == "how the agents work" || comparison.scope == "what this repository needs")
                require(draft.change.path == plan.path && draft.change.action == "update")
                require(draft.change.before == report.arms[1].text)
                require(draft.change.after.isNotBlank() && draft.change.after == botSanitize(draft.change.after))
                require(split.draftedFrom.isNotEmpty() && split.measuredOn.isNotEmpty())
                val all = split.draftedFrom + split.measuredOn
                require(all.size == report.tasks.size && all.toSet() == report.tasks.toSet())
                require(split.margin == plan.margin && split.minimumPoints >= 0)
                require(comparison.verdict in verdicts && comparison.low <= comparison.high)
                require(comparison.gain in -1.0..1.0 && comparison.wordingSpread in 0.0..1.0)
                for (scores in listOf(draft.before, draft.after)) {
                    require(scores.pass in 0.0..1.0 && scores.passAll in 0.0..1.0)
                    require(scores.nanoUsd in 0.0..Long.MAX_VALUE.toDouble())
                }
                draft.pull?.let {
                    require(comparison.verdict == "helps" && comparison.proposedRule == draft.change.after)
                    it.validate()
                }
            }
            return result
        }
    }
}
