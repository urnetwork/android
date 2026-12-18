package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.balance.computeBalanceMoney
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

/** Keep the private finding, its personal action and the containing check together. */
internal fun LazyListScope.templateChecks(page: TemplatePage.Checks, owner: TemplatePageModel) {
    val result = page.result
    item {
        TemplateHeading(R.string.templates_checks)
        result.open?.let { TemplatePullRef(it) }
        result.changes?.let {
            TemplateHeading(R.string.templates_check_changes)
            TemplatePullRef(it)
        }
        if (result.rows.isEmpty()) Text(stringResource(R.string.templates_unavailable))
    }
    result.fast?.let { loop ->
        item {
            val status = if (loop.withinBudget) R.string.templates_passing else R.string.program_status_failed
            TemplateField(status, "P90 · " + loop.p90 + " / " + loop.budget + " ms")
            TemplateHeading(R.string.templates_slowest)
        }
        items(loop.slowest) { sample -> TemplateCode(sample.test + " · " + sample.millis + " ms") }
    }
    for (row in result.rows) {
        item {
            HorizontalDivider()
            val locale = LocalConfiguration.current.locales[0]
            val stateRes = when (row.state) {
                "passing" -> R.string.templates_passing
                "findings" -> R.string.templates_findings
                "paused" -> R.string.burner_paused
                else -> R.string.templates_unavailable
            }
            TemplateHeading(stateRes)
            TemplateCode(row.health.rule)
            if (row.state != "unavailable") {
                TemplateField(R.string.support_status_fixed, row.fixed.toString())
                TemplateField(R.string.templates_left, row.left.toString())
                if (row.fixed > 0) {
                    val money = computeBalanceMoney(row.nanoUsdPerFix, locale)
                    TemplateField(R.string.templates_per_fix, money + " · " + row.millisPerFix + " ms")
                }
            }
            row.health.rates(locale)?.let { rates ->
                TemplateField(R.string.templates_action_rate, rates.actedOn)
                TemplateField(R.string.templates_not_useful, rates.notUseful)
            }
            if (row.canResume) {
                TextButton(onClick = { owner.resume(page, row) }, modifier = Modifier.testTag("resume-check")) {
                    Text(stringResource(R.string.templates_resume))
                }
            }
        }
        items(row.findings, key = { it.id }) { finding ->
            TemplateCode(finding.rule + " · " + finding.place)
            TemplateCode(finding.message)
            if (finding.fix.isNotEmpty()) TemplateCode(finding.fix)
            if (finding.canMark) {
                TextButton(onClick = { owner.mark(page, row, finding) }, modifier = Modifier.testTag("mark-finding")) {
                    Text(stringResource(R.string.templates_not_useful))
                }
            } else if (finding.notUseful) {
                Text(stringResource(R.string.templates_not_useful))
            }
        }
    }
}

/** Read the original task budget, all wordings and the measured cost before any proposed diff. */
internal fun LazyListScope.templateReport(result: TemplateReport) {
    val report = result.report
    val plan = report.preview
    item {
        TemplateHeading(R.string.templates_evaluation)
        TemplateCode(plan.path)
        TemplateCode(plan.digest)
        TemplateField(R.string.bot_agent_model, plan.model + " · " + plan.cli)
        TemplateField(R.string.templates_tasks, plan.tasks.toString())
        TemplateCode(report.tasks.joinToString("\n"))
        TemplateField(R.string.bot_runs, plan.totalRuns.toString() + " · " + plan.runs + " × " + plan.tasks + " × " + plan.arms)
    }
    items(report.arms) { arm ->
        HorizontalDivider()
        if (arm.text.isEmpty()) TemplateHeading(R.string.templates_baseline) else TemplateCode(arm.text)
        TemplateScores(arm.metrics.success, arm.passAll, arm.metrics.nanoUsd, arm.metrics.minutes, plan.runs)
    }
    item {
        TemplateVerdict(report.verdict, report.gain, report.low, report.high, report.spread, plan.margin, plan.minimumPoints)
        result.removal?.let {
            TemplateHeading(R.string.remove)
            TemplatePullRef(it)
        }
    }
    items(result.drafts) { draft ->
        HorizontalDivider()
        val comparison = draft.report
        val split = comparison.preview
        val scopeRes = if (comparison.scope == "how the agents work") R.string.templates_agents else R.string.templates_repo_draft
        TemplateHeading(scopeRes)
        TemplateField(R.string.bot_agent_model, draft.model)
        TemplateField(R.string.templates_drafted, split.draftedFrom.size.toString())
        TemplateCode(split.draftedFrom.joinToString("\n"))
        TemplateField(R.string.templates_measured, split.measuredOn.size.toString())
        TemplateCode(split.measuredOn.joinToString("\n"))
        TemplateDiff(draft.change)
        TemplateHeading(R.string.settings_calendar_before)
        TemplateScores(draft.before.pass, draft.before.passAll, draft.before.nanoUsd, null, plan.runs)
        TemplateHeading(R.string.templates_after)
        TemplateScores(draft.after.pass, draft.after.passAll, draft.after.nanoUsd, null, plan.runs)
        TemplateVerdict(
            comparison.verdict, comparison.gain, comparison.low, comparison.high,
            comparison.wordingSpread, split.margin, split.minimumPoints,
        )
        draft.pull?.let { TemplatePullRef(it) }
    }
}

/** A reference is display text. It does not launch a browser or install anything. */
@Composable
private fun TemplatePullRef(ref: TemplatePull) {
    TemplateCode(ref.pull + " · " + ref.ci)
}

/** No price per solved task can be quoted when the denominator is zero. */
@Composable
private fun TemplateScores(pass: Double, all: Double, cost: Double, minutes: Double?, runs: Int) {
    val locale = LocalConfiguration.current.locales[0]
    TemplateField(R.string.templates_pass_rate, percent(pass, locale) + " · pass^" + runs + " " + percent(all, locale))
    if (pass > 0) {
        val time = minutes?.let { " · " + NumberFormat.getInstance(locale).format(it) + " min" }.orEmpty()
        TemplateField(R.string.templates_per_pass, computeBalanceMoney(cost.roundToLong(), locale) + time)
    } else {
        TemplateField(R.string.templates_per_pass, stringResource(R.string.templates_unavailable))
    }
}

/** The interval and effect are paired differences. Preserve signed endpoints and planned rounding. */
@Composable
private fun TemplateVerdict(
    verdict: String,
    gain: Double,
    low: Double,
    high: Double,
    spread: Double,
    margin: Double,
    minimum: Int,
) {
    val locale = LocalConfiguration.current.locales[0]
    val resultRes = when (verdict) {
        "helps" -> R.string.templates_helps
        "hurts" -> R.string.templates_hurts
        "costs more for nothing" -> R.string.templates_costs
        else -> R.string.templates_uncertain
    }
    TemplateHeading(resultRes)
    TemplateCode("Δ " + percent(gain, locale))
    TemplateField(R.string.templates_interval, percent(low, locale) + " … " + percent(high, locale))
    TemplateField(R.string.templates_margin, percent(margin, locale))
    TemplateField(R.string.templates_minimum, percent(minimum / 100.0, locale))
    TemplateField(R.string.templates_spread, percent(spread, locale))
}

/** Use the controller's measurement flag for both rates. Earlier counts remain available for the last run. */
internal class TemplateRates(val actedOn: String, val notUseful: String)

internal fun TemplateHistory.rates(locale: Locale): TemplateRates? {
    if (!measured || reported == 0) return null
    return TemplateRates(share(actedOn, reported, locale), share(notUseful, reported, locale))
}

private fun share(count: Int, total: Int, locale: Locale): String =
    percent(count.toDouble() / total, locale) + " · " + count + "/" + total

private fun percent(value: Double, locale: Locale): String =
    NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2 }.format(value)
