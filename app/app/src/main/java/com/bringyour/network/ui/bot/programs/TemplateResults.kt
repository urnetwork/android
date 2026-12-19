package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** The private, authenticated result, never a link to open or a request for CI. */
@Serializable
internal class TemplatePull(val pull: String, val ci: String) {
    fun validate() {
        require(templateLabel(pull) && templateLabel(ci))
    }
}

@Serializable
internal class TemplateFinding(
    val id: String,
    val rule: String,
    val place: String,
    val message: String,
    val fix: String = "",
    @SerialName("not_useful") val notUseful: Boolean,
    @SerialName("can_mark") val canMark: Boolean,
)

/** The history window and the last run have different denominators. */
@Serializable
internal class TemplateHistory(
    val rule: String,
    val reported: Int,
    @SerialName("acted_on") val actedOn: Int,
    @SerialName("not_useful") val notUseful: Int,
    val measured: Boolean,
    val paused: Boolean,
    val holds: Boolean,
)

@Serializable
internal class TemplateCheckResult(
    val language: String,
    val tool: String,
    val state: String,
    val fixed: Int,
    val left: Int,
    @SerialName("nano_usd_per_fix") val nanoUsdPerFix: Long = 0,
    @SerialName("millis_per_fix") val millisPerFix: Long = 0,
    val health: TemplateHistory,
    val findings: List<TemplateFinding> = emptyList(),
    @SerialName("can_resume") val canResume: Boolean,
) {
    // The signed window can reach this device without any last-run details.
    val hasRunCounts: Boolean
        get() = state == "passing" || findings.isNotEmpty()

    fun validate() {
        require(templateLabel(language) && templateLabel(tool))
        require(templateLabel(health.rule))
        val prefix = "$language/$tool"
        require(health.rule == prefix || health.rule.startsWith("$prefix/"))
        require(health.reported in 0..50 && health.measured == (health.reported >= 20))
        require(health.actedOn in 0..health.reported && health.notUseful in 0..health.reported)
        require(!health.holds || (!health.paused && health.notUseful == 0))
        require(!canResume || health.paused)
        require(health.paused == (state == "paused"))
        require(fixed in 0..findings.size && left == findings.size - fixed)
        require(nanoUsdPerFix >= 0 && millisPerFix >= 0)
        when (state) {
            "passing", "unavailable" -> require(findings.isEmpty())
            "findings" -> require(findings.isNotEmpty())
            "paused" -> Unit
            else -> error("unknown check status")
        }
        for (item in findings) {
            require(TemplateReview.id(item.id) && templateLabel(item.rule) && templateLabel(item.place))
            require(item.message.isNotBlank() && botSanitize(item.message) == item.message)
            require(botSanitize(item.fix) == item.fix)
            require(!item.canMark || !item.notUseful)
        }
    }
}

@Serializable
internal class TemplateTiming(val test: String, val millis: Long)

@Serializable
internal class TemplateFastLoop(
    @SerialName("p90_millis") val p90: Long,
    @SerialName("budget_millis") val budget: Long,
    @SerialName("within_budget") val withinBudget: Boolean,
    val slowest: List<TemplateTiming>,
)

/** Both the selected entry and the rule come from this exact view. */
@Serializable
internal class TemplateResults(
    @SerialName("program_id") val programId: String,
    @SerialName("entry_id") val entryId: String,
    val rows: List<TemplateCheckResult>,
    val fast: TemplateFastLoop? = null,
    val open: TemplatePull? = null,
    val changes: TemplatePull? = null,
) {
    @Serializable
    private class Change(
        @SerialName("program_id") val programId: String,
        @SerialName("entry_id") val entryId: String,
        val rule: String,
        @SerialName("finding_id") val finding: String?,
    )

    fun change(row: TemplateCheckResult, finding: TemplateFinding?): String {
        require(rows.any { it === row })
        if (finding != null) {
            require(row.findings.any { it === finding } && finding.canMark && !finding.notUseful)
        } else {
            require(row.canResume && row.health.paused)
        }
        return SidecarJson.encodeToString(Change(programId, entryId, row.health.rule, finding?.id))
    }

    companion object {
        fun read(id: String, json: String): TemplateResults {
            val result = SidecarJson.decodeFromString<TemplateResults>(json)
            require(result.programId == id && TemplateReview.id(id) && TemplateReview.id(result.entryId))
            val rules = mutableSetOf<String>()
            val items = mutableSetOf<String>()
            for (row in result.rows) {
                row.validate()
                require(rules.add(row.health.rule))
                for (finding in row.findings) require(items.add(finding.id))
            }
            result.fast?.let { loop ->
                // The host compares durations before conversion. Equal milliseconds may still pass.
                require(loop.budget >= 0 && loop.p90 >= 0 && loop.slowest.isNotEmpty())
                if (loop.p90 != loop.budget) require(loop.withinBudget == (loop.p90 < loop.budget))
                require(loop.slowest.all { it.millis >= 0 && templateLabel(it.test) })
            }
            result.open?.validate()
            result.changes?.validate()
            return result
        }
    }
}

internal fun templateLabel(text: String): Boolean =
    text.isNotBlank() && text.none { it.isISOControl() } && botSanitize(text) == text
