package com.bringyour.network.ui.bot.programs

import android.icu.text.MeasureFormat
import android.icu.text.NumberFormat as IcuNumberFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import java.util.Locale

/** What the checks page asks its controller for. */
internal interface ResultsActions {
    fun refresh() = Unit
    fun notUseful(checksVersion: Long, findingKey: String) = Unit
    fun resume(checksVersion: Long, rowKey: String) = Unit
}

/** T52 and T53 in their frame, drawn from state alone: the checks, or the report. */
@Composable
internal fun ResultsFrame(ui: ResultsUi?, reporting: Boolean, host: SidecarHostState, actions: ResultsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.load_failed)
    val title = stringResource(if (reporting) R.string.templates_evaluation else R.string.templates_checks)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(if (reporting) R.string.templates_no_report else R.string.templates_no_checks_yet),
        failed = failed,
    )
    val text = ResultsText(
        fast = stringResource(R.string.templates_fast_tests),
        measured = stringResource(R.string.templates_how_measured),
        wordings = stringResource(if (ui?.report?.skill.isNullOrEmpty()) R.string.templates_wordings else R.string.templates_skill_wordings),
        repositoryDraft = stringResource(R.string.templates_repo_draft),
        agentsDraft = stringResource(R.string.templates_agents),
        descriptionDraft = stringResource(R.string.templates_draft_description),
        draftDropped = stringResource(R.string.templates_draft_dropped),
    )
    val problem = ui?.problemId?.let { reviewProblemWords(it) }
    val folds = rememberKitFolds(ui?.checks?.rows?.sumOf { it.findings.size } ?: 0)
    val names = ui?.checks?.rows.orEmpty().associate { it.key to checkName(it) }
    KitScreen(title = title, onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 5) {
                problem?.let { note(it, key = "problem") }
                ui?.checks?.let { checks ->
                    pulls(checks)
                    rows(checks.rows, key = { "check:" + it.key }) { row ->
                        CheckResultRow(row, sending = ui.sendingKey == row.key) { actions.resume(ui.checksVersion, row.key) }
                    }
                    sections(
                        checks.rows.map { row ->
                            KitSection("findings:" + row.key, names[row.key].orEmpty(), row.findings, row.stateId != Sdk.SidecarTemplateCheckPassing)
                        },
                        folds,
                        key = { "finding:" + it.key },
                    ) { finding ->
                        FindingRow(finding, ui.sendingKey == finding.key) { actions.notUseful(ui.checksVersion, finding.key) }
                    }
                    checks.fast?.let { fastTests(it, text) }
                }
                ui?.report?.let { report(it, text) }
            }
        }
    }
}

private class ResultsText(
    val fast: String,
    val measured: String,
    val wordings: String,
    val repositoryDraft: String,
    val agentsDraft: String,
    val descriptionDraft: String,
    val draftDropped: String,
)

private fun checkName(check: ResultCheck): String = kitFacts(check.tool, check.language).orEmpty()

private fun KitColumnScope.pulls(checks: ResultChecks) {
    if (checks.open == null && checks.changes == null) return
    group("pulls") {
        checks.open?.let { PullRow(it, null) }
        checks.changes?.let { PullRow(it, stringResource(R.string.templates_check_changes)) }
    }
}

/** A pull request as the host names it: the sdk has no address for it, so nothing here opens. */
@Composable
private fun PullRow(pull: ProgramPull, supporting: String?) {
    KitRow(title = untrusted(pull.name), titleLines = KIT_WHOLE, supporting = kitFacts(supporting, pullCiWord(pull.ci)))
}

// the host's own word for its checks, but for the one the app has a word for
@Composable
internal fun pullCiWord(ci: String): String = if (ci == "passing") stringResource(R.string.templates_passing) else untrusted(ci)

/** A template check's state in one word; null where it has none. */
@Composable
internal fun templateCheckWord(stateId: String): String? = when (stateId) {
    Sdk.SidecarTemplateCheckPaused -> stringResource(R.string.burner_paused)
    Sdk.SidecarTemplateCheckFindings -> stringResource(R.string.templates_findings)
    Sdk.SidecarTemplateCheckPassing -> stringResource(R.string.templates_passing)
    Sdk.SidecarTemplateCheckUnavailable -> stringResource(R.string.templates_unavailable)
    else -> null
}

@Composable
private fun CheckResultRow(check: ResultCheck, sending: Boolean, onResume: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val word = templateCheckWord(check.stateId).orEmpty()
    KitRow(
        title = checkName(check),
        titleLines = KIT_WHOLE,
        supporting = kitFacts(
            check.counts?.let { counts ->
                kitFacts(
                    stringResource(R.string.templates_fixed_left, locale.count(counts.fixed.toLong()), locale.count(counts.left.toLong())),
                    if (counts.nanoUsdPerFix == 0L) null else {
                        stringResource(R.string.templates_per_fix) + " " + kitMoney(counts.nanoUsdPerFix, KitMoney.Price, locale)
                    },
                    if (counts.millisPerFix == 0L) null else seconds(counts.millisPerFix, locale),
                )
            },
            check.record?.let { record ->
                stringResource(
                    R.string.templates_record,
                    locale.count(record.actedOn.toLong()),
                    locale.count(record.reported.toLong()),
                    locale.count(record.notUseful.toLong()),
                )
            },
            if (check.holds) stringResource(R.string.templates_holds) else null,
        ),
        end = when {
            sending -> KitEnd.Busy(word)
            check.canResume -> KitEnd.Act(KitAction(stringResource(R.string.templates_resume), onClick = onResume))
            check.stateId == Sdk.SidecarTemplateCheckPassing -> KitEnd.Status(KitDot.Good, word)
            check.stateId == Sdk.SidecarTemplateCheckFindings -> KitEnd.Status(KitDot.Caution, word)
            else -> KitEnd.Value(word)
        },
    )
}

@Composable
private fun FindingRow(finding: ResultFinding, sending: Boolean, onNotUseful: () -> Unit) {
    val mark = stringResource(R.string.templates_not_useful)
    // the rule, then what the check said of it whole, then where it is and what would fix it
    val place = kitFacts(untrusted(finding.place), untrusted(finding.fix))
    KitRow(
        title = untrusted(finding.rule).ifEmpty { untrusted(finding.message) },
        titleLines = KIT_WHOLE,
        supporting = if (finding.rule.isEmpty()) place else listOfNotNull(untrusted(finding.message), place).joinToString("\n"),
        end = when {
            sending -> KitEnd.Busy(mark)
            finding.notUseful -> KitEnd.Value(mark)
            finding.canMark -> KitEnd.Act(KitAction(mark, onClick = onNotUseful))
            else -> KitEnd.None
        },
    )
}

private fun KitColumnScope.fastTests(fast: ResultFastTests, text: ResultsText) {
    title(text.fast)
    group("fast") {
        val locale = LocalConfiguration.current.locales[0]
        KitRow(
            title = stringResource(R.string.templates_nine_in_ten, seconds(fast.p90Millis, locale)),
            supporting = stringResource(R.string.templates_fast_budget, seconds(fast.budgetMillis, locale)),
            end = KitEnd.Status(
                if (fast.withinBudget) KitDot.Good else KitDot.Caution,
                stringResource(if (fast.withinBudget) R.string.templates_within else R.string.templates_over),
            ),
        )
        fast.slowest.forEach { (test, millis) -> KitRow(title = untrusted(test), titleLines = KIT_WHOLE, end = KitEnd.Value(seconds(millis, locale))) }
    }
}

/** "1.8 s": a measured time, no finer than a tenth of a second. */
private fun seconds(millis: Long, locale: Locale): String =
    MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT, IcuNumberFormat.getInstance(locale).apply { maximumFractionDigits = 1 })
        .format(Measure(millis / 1000.0, MeasureUnit.SECOND))

private fun percent(share: Double, locale: Locale): String = NumberFormat.getPercentInstance(locale).format(share)

// the verdict in words first, then with and without the rule or skill, then how it was measured
private fun KitColumnScope.report(report: ResultReport, text: ResultsText) {
    group("verdict") {
        SentenceRow(
            when {
                report.effect != null -> verdictWords(report.effect)
                report.taught?.stateId == Sdk.SidecarTemplateTeachNotNeeded -> stringResource(R.string.templates_teach_not_needed)
                else -> text.draftDropped
            },
            // where nothing was measured no file was written, whatever its path would have been
            untrusted(if (report.effect == null) report.taught?.library.orEmpty() else report.path),
        )
        if (report.effect?.clearerDescription == true) SentenceRow(stringResource(R.string.templates_opened_clearer))
        report.removal?.let {
            PullRow(it, stringResource(if (report.skill.isEmpty()) R.string.templates_removes_rule else R.string.templates_removes_skill))
        }
        if (report.effect != null) report.taught?.let { TaughtRows(it, report) }
    }
    title(text.wordings)
    group("scores") {
        report.scores.forEachIndexed { i, score ->
            ScoreRow(
                score,
                when {
                    i == 0 -> stringResource(if (report.skill.isEmpty()) R.string.templates_without_rule else R.string.templates_without_skill)
                    // a skill's text is its whole file, so a skill's runs are named: as it is written, then in other words
                    report.skill.isNotEmpty() -> stringResource(if (i == 1) R.string.templates_with_skill else R.string.templates_skill_reworded)
                    else -> untrusted(score.text)
                },
                alwaysRead = i == 1 && report.alwaysRead,
            )
        }
    }
    report.drafts.forEach { draft ->
        title(
            when (draft.kindId) {
                Sdk.SidecarTemplateDraftAgents -> text.agentsDraft
                Sdk.SidecarTemplateDraftDescription -> text.descriptionDraft
                else -> text.repositoryDraft
            },
            key = "draft:" + draft.kindId,
        )
        group("draft-card:" + draft.kindId) { DraftRows(draft) }
    }
    if (0 < report.droppedDraftCount && report.effect != null) note(text.draftDropped, key = "dropped")
    title(text.measured)
    group("measured") { MeasuredRows(report) }
}

/** The skill that was written for a library: its text, whole, which tasks it learned from, and the pull request that adds it. */
@Composable
private fun TaughtRows(taught: ResultTaught, report: ResultReport) {
    var open by rememberSaveable { mutableStateOf(false) }
    KitRow(
        title = untrusted(report.skill),
        titleLines = KIT_WHOLE,
        supporting = listOf(
            untrusted(taught.library),
            stringResource(R.string.templates_teach_split, taught.draftedFrom.size, report.tasks.size),
        ).joinToString("\n"),
        end = KitEnd.Go(),
        onClick = { open = true },
    )
    taught.addition?.let {
        PullRow(it, stringResource(R.string.templates_adds_skill) + "\n" + stringResource(R.string.templates_draft_pull))
    }
    if (open) {
        KitSheet(title = untrusted(report.skill), onDismiss = { open = false }) {
            DiffText(taught.skillLines)
            KitNote(stringResource(R.string.templates_drafted) + ": " + taught.draftedFrom.joinToString { untrusted(it) })
            KitNote(stringResource(R.string.templates_measured) + ": " + report.tasks.joinToString { untrusted(it) })
        }
    }
}

/** "Helps: +14 points", or how far it may help or hurt when nothing was found. */
@Composable
private fun verdictWords(effect: ResultEffect): String = when (effect.verdictId) {
    Sdk.SidecarTemplateHelps -> stringResource(R.string.templates_verdict_points, stringResource(R.string.templates_helps), signed(effect.gainPoints))
    Sdk.SidecarTemplateHurts -> stringResource(R.string.templates_verdict_points, stringResource(R.string.templates_hurts), signed(effect.gainPoints))
    Sdk.SidecarTemplateCostsMore -> stringResource(R.string.templates_costs)
    // too few runs opened it to judge its text
    Sdk.SidecarTemplateRarelyOpened -> stringResource(R.string.templates_rarely_opened)
    else -> stringResource(R.string.templates_verdict_none, effect.upToPoints)
}

private fun signed(points: Int): String = if (points < 0) "−${-points}" else "+$points"

@Composable
private fun ScoreRow(score: ResultScore, wording: String, alwaysRead: Boolean) {
    val locale = LocalConfiguration.current.locales[0]
    val facts = kitFacts(
        stringResource(R.string.templates_pass_all, percent(score.passAll, locale)),
        score.perPass?.let {
            stringResource(R.string.templates_per_pass) + " " + kitMoney(it.nanoUsd, KitMoney.Price, locale) + ", " +
                seconds((it.minutes * 60_000).toLong(), locale)
        },
    )
    // the rule's own words are a sentence or more: the figure is the title, and they stand whole under it
    KitRow(
        title = percent(score.pass, locale),
        supporting = listOfNotNull(
            wording,
            facts,
            if (alwaysRead) stringResource(R.string.templates_always_read) else score.openings?.let { openedWords(it) },
            // over the runs that opened it: beside the rate, never in the verdict's place
            score.openings?.gainPoints?.let {
                stringResource(R.string.templates_opened_gain, signed(it)) + "\n" + stringResource(R.string.templates_opened_gain_note)
            },
        ).joinToString("\n"),
    )
}

/** "Opened in 31 of 36 runs", with the runs it isn't known of beside it. */
@Composable
private fun openedWords(openings: ResultOpenings): String? = kitFacts(
    if (openings.known == 0) null else stringResource(R.string.templates_opened, openings.opened, openings.known),
    if (openings.notKnown == 0) null else pluralStringResource(R.plurals.templates_opened_not_known, openings.notKnown, openings.notKnown),
)

@Composable
private fun DraftRows(draft: ResultDraft) {
    var open by rememberSaveable(draft.kindId) { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    SentenceRow(verdictWords(draft.effect), untrusted(draft.model))
    KitRow(
        title = stringResource(R.string.templates_pass_rate),
        supporting = listOfNotNull(draft.before.openings, draft.after.openings).mapNotNull { openedWords(it) }.joinToString(" → ").ifEmpty { null },
        end = KitEnd.Value(percent(draft.before.pass, locale) + " → " + percent(draft.after.pass, locale)),
    )
    KitRow(title = stringResource(R.string.templates_changed_rule), end = KitEnd.Go(), onClick = { open = true })
    draft.pull?.let { PullRow(it, null) }
    if (open) {
        KitSheet(title = stringResource(R.string.templates_changed_rule), onDismiss = { open = false }) {
            DiffText(draft.lines)
            KitNote(stringResource(R.string.templates_drafted) + ": " + draft.draftedFrom.joinToString { untrusted(it) })
            KitNote(stringResource(R.string.templates_measured) + ": " + draft.measuredOn.joinToString { untrusted(it) })
        }
    }
}

@Composable
private fun MeasuredRows(report: ResultReport) {
    val locale = LocalConfiguration.current.locales[0]
    val effect = report.effect
    if (effect != null) {
        KitRow(
            title = stringResource(R.string.templates_interval),
            end = KitEnd.Value(percent(effect.low, locale) + " – " + percent(effect.high, locale)),
        )
        KitRow(title = stringResource(R.string.templates_margin), end = KitEnd.Value(percent(effect.margin, locale)))
        KitRow(title = stringResource(R.string.templates_minimum), end = KitEnd.Value(percent(effect.minimumPoints / 100.0, locale)))
        KitRow(title = stringResource(R.string.templates_spread), end = KitEnd.Value(percent(effect.wordingSpread, locale)))
    }
    KitRow(title = stringResource(R.string.templates_runs), end = KitEnd.Value(locale.count(report.totalRunCount)))
    KitRow(title = stringResource(R.string.bot_run_models_title), supporting = untrusted(report.cli), end = KitEnd.Value(untrusted(report.model)))
    KitRow(title = stringResource(R.string.templates_tasks), supporting = report.tasks.joinToString { untrusted(it) })
    if (report.sha256.isNotEmpty()) KitRow(title = stringResource(R.string.programs_file_digest), supporting = report.sha256)
}
