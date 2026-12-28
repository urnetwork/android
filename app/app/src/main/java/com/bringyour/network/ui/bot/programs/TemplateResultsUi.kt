package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarTemplateCheckRow
import com.bringyour.sdk.SidecarTemplateChecks
import com.bringyour.sdk.SidecarTemplateDraft
import com.bringyour.sdk.SidecarTemplateEffect
import com.bringyour.sdk.SidecarTemplateFinding
import com.bringyour.sdk.SidecarTemplatePull
import com.bringyour.sdk.SidecarTemplateReport
import com.bringyour.sdk.SidecarTemplateResultsSnapshot
import com.bringyour.sdk.SidecarTemplateResultsViewController
import com.bringyour.sdk.SidecarTemplateScore

/** T52, a template's checks, and T53, what its rule changed (sdk, sidecar_template_results_view_controller.go). */
@Immutable
internal data class ResultsUi(
    val read: PageRead,
    // goes with Not useful and Resume
    val checksVersion: Long = 0,
    val checks: ResultChecks? = null,
    val report: ResultReport? = null,
    val sendingKey: String = "",
    // an Sdk.SidecarReviewProblem* value
    val problemId: String = "",
)

@Immutable
internal data class ResultChecks(
    // what needs a look first
    val rows: List<ResultCheck>,
    val fast: ResultFastTests?,
    val open: ProgramPull?,
    val changes: ProgramPull?,
)

@Immutable
internal data class ResultCheck(
    val key: String,
    val tool: String,
    val language: String,
    // an Sdk.SidecarTemplateCheck* value
    val stateId: String,
    // null where the last run's findings did not reach this device
    val counts: ResultCounts?,
    // null until enough findings were reported to say
    val record: ResultRecord?,
    val holds: Boolean,
    val canResume: Boolean,
    val findings: List<ResultFinding>,
)

@Immutable
internal data class ResultCounts(val fixed: Int, val left: Int, val nanoUsdPerFix: Long, val millisPerFix: Long)

@Immutable
internal data class ResultRecord(val reported: Int, val actedOn: Int, val notUseful: Int)

/** Something a check found; its words are untrusted. */
@Immutable
internal data class ResultFinding(
    val key: String,
    val rule: String,
    val place: String,
    val message: String,
    val fix: String,
    val notUseful: Boolean,
    val canMark: Boolean,
)

@Immutable
internal data class ResultFastTests(
    val p90Millis: Long,
    val budgetMillis: Long,
    val withinBudget: Boolean,
    val slowest: List<Pair<String, Long>>,
)

@Immutable
internal data class ResultReport(
    val path: String,
    val sha256: String,
    // null where nothing was measured: a taught library that needed no skill, or whose drafts were dropped
    val effect: ResultEffect?,
    // without the rule or skill first, then with it, then its other wordings
    val scores: List<ResultScore>,
    val model: String,
    val cli: String,
    val tasks: List<String>,
    val runCount: Long,
    val totalRunCount: Long,
    val removal: ProgramPull?,
    val drafts: List<ResultDraft>,
    // the skill's name, "" for a rule file, which is always read
    val skill: String = "",
    val alwaysRead: Boolean = false,
    val droppedDraftCount: Int = 0,
    // null where the repository's own rules or skills were measured
    val taught: ResultTaught? = null,
)

/** A skill that was written for a library, and what became of it. */
@Immutable
internal data class ResultTaught(
    val library: String,
    // an Sdk.SidecarTemplateTeach* value: measured, not needed or dropped
    val stateId: String,
    val draftedFrom: List<String>,
    val skillLines: List<DiffLine>,
    // the pull request that adds it, which waits for the person
    val addition: ProgramPull?,
)

/** A difference between the same tasks with a rule and without it. */
@Immutable
internal data class ResultEffect(
    // an Sdk.SidecarTemplate* verdict
    val verdictId: String,
    val low: Double,
    val high: Double,
    val gainPoints: Int,
    val upToPoints: Int,
    val wordingSpread: Double,
    val margin: Double,
    val minimumPoints: Int,
    // it helps, but was opened in under half its runs
    val clearerDescription: Boolean = false,
)

@Immutable
internal data class ResultScore(
    val text: String,
    val pass: Double,
    val passAll: Double,
    // null where no run passed
    val perPass: ResultPerPass?,
    // null for a rule file and for the runs without the skill
    val openings: ResultOpenings? = null,
)

/** In how many of its runs a skill was opened; the runs it isn't known of are no part of the rate. */
@Immutable
internal data class ResultOpenings(val opened: Int, val known: Int, val notKnown: Int, val gainPoints: Int?)

@Immutable
internal data class ResultPerPass(val nanoUsd: Long, val minutes: Double)

@Immutable
internal data class ResultDraft(
    // an Sdk.SidecarTemplateDraft* value: how the agents work, what the repository needs, or a skill's description
    val kindId: String,
    val model: String,
    val effect: ResultEffect,
    val before: ResultScore,
    val after: ResultScore,
    val lines: List<DiffLine>,
    val draftedFrom: List<String>,
    val measuredOn: List<String>,
    val pull: ProgramPull?,
)

internal fun resultsController(controller: SidecarTemplateResultsViewController) =
    object : KitController<SidecarTemplateResultsSnapshot, ResultsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTemplateResultsSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarTemplateResultsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTemplateResultsSnapshot, previous: ResultsUi?) = ResultsUi(
            read = snapshot.read.toPage(),
            checksVersion = snapshot.checksVersion,
            checks = snapshot.checks?.toUi(),
            report = snapshot.report?.toUi(),
            sendingKey = snapshot.sendingKey,
            problemId = snapshot.problem,
        )
    }

private fun SidecarTemplatePull.toUi() = ProgramPull(name, ci)

private fun SidecarTemplateChecks.toUi() = ResultChecks(
    rows = sdkValues(rows.len(), rows::get, SidecarTemplateCheckRow::toUi),
    fast = fast?.let {
        ResultFastTests(it.p90Millis, it.budgetMillis, it.withinBudget, sdkValues(it.slowest.len(), it.slowest::get) { one -> one.test to one.millis })
    },
    open = open?.toUi(),
    changes = changes?.toUi(),
)

private fun SidecarTemplateCheckRow.toUi() = ResultCheck(
    key = key,
    tool = tool,
    language = language,
    stateId = state,
    counts = if (hasCounts) ResultCounts(fixedCount.toInt(), leftCount.toInt(), nanoUsdPerFix, millisPerFix) else null,
    record = if (reportedCount == 0L) null else ResultRecord(reportedCount.toInt(), actedOnCount.toInt(), notUsefulCount.toInt()),
    holds = holds,
    canResume = canResume,
    findings = sdkValues(findings.len(), findings::get, SidecarTemplateFinding::toUi),
)

private fun SidecarTemplateFinding.toUi() = ResultFinding(key, rule, place, message, fix, notUseful, canMark)

private fun SidecarTemplateReport.toUi() = ResultReport(
    path = path,
    sha256 = sha256,
    effect = effect?.toUi(),
    scores = sdkValues(scores.len(), scores::get, SidecarTemplateScore::toUi),
    model = model,
    cli = cli,
    tasks = tasks.strings(),
    runCount = runCount,
    totalRunCount = totalRunCount,
    removal = removal?.toUi(),
    drafts = sdkValues(drafts.len(), drafts::get, SidecarTemplateDraft::toUi),
    skill = skill,
    alwaysRead = alwaysRead,
    droppedDraftCount = droppedDraftCount.toInt(),
    taught = if (library.isEmpty()) null else {
        ResultTaught(library, teachStateId, draftedFrom?.strings().orEmpty(), skillLines?.toUi().orEmpty(), addition?.toUi())
    },
)

private fun SidecarTemplateEffect.toUi() = ResultEffect(
    verdictId = verdict,
    low = low,
    high = high,
    gainPoints = gainPoints.toInt(),
    upToPoints = upToPoints.toInt(),
    wordingSpread = wordingSpread,
    margin = margin,
    minimumPoints = minimumPoints.toInt(),
    clearerDescription = clearerDescription,
)

private fun SidecarTemplateScore.toUi() = ResultScore(
    text = text,
    pass = pass,
    passAll = passAll,
    perPass = if (hasPerPass) ResultPerPass(nanoUsdPerPass, minutesPerPass) else null,
    openings = openings?.let {
        ResultOpenings(it.openedCount.toInt(), it.knownCount.toInt(), it.notKnownCount.toInt(), if (it.hasGain) it.gainPoints.toInt() else null)
    },
)

private fun SidecarTemplateDraft.toUi() = ResultDraft(
    kindId = kindId,
    model = model,
    effect = effect.toUi(),
    before = before.toUi(),
    after = after.toUi(),
    lines = lines.toUi(),
    draftedFrom = draftedFrom.strings(),
    measuredOn = measuredOn.strings(),
    pull = pull?.toUi(),
)
