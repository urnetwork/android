package com.bringyour.network.ui.bot.programs

import com.bringyour.network.ui.bot.amplifiers.BuiltInAmplifiers
import com.bringyour.network.ui.bot.amplifiers.DeliveredChecks
import com.bringyour.network.ui.bot.amplifiers.ProgramAttemptSwitch
import com.bringyour.network.ui.bot.amplifiers.ProgramModelControls

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotRunDeadline
import com.bringyour.network.ui.bot.balance.computeBalanceMoney
import com.bringyour.network.ui.bot.models.PickerScreen
import com.bringyour.network.ui.bot.models.PickerTarget
import com.bringyour.network.ui.bot.plan.BotWorkPlanLayout
import com.bringyour.network.ui.bot.plan.BotWorkPlanStepList
import com.bringyour.network.ui.bot.plan.links
import com.bringyour.network.ui.bot.rememberBotWorkLabels
import com.bringyour.network.ui.bot.rememberBotWorkPlanLabels
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.theme.TextOnBackground
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun programActionTitle(action: ProgramAction, row: ProgramRow?): String = stringResource(
    when (action) {
        ProgramAction.SHOW -> R.string.bot_programs_title
        ProgramAction.DEADLINE -> R.string.programs_deadline
        ProgramAction.ATTEMPTS -> R.string.amp_parallel
        ProgramAction.FAVORITE -> if (row?.favorite == true) R.string.remove_from_favorites else R.string.add_to_favorites
        ProgramAction.STOP -> R.string.bot_run_stop
        ProgramAction.RUN -> R.string.bot_wait_holds_run
        ProgramAction.IMPORT -> R.string.programs_import
        ProgramAction.EXPORT -> R.string.programs_export
        ProgramAction.SHARE -> R.string.share
        ProgramAction.SCHEDULE -> R.string.programs_schedule
        ProgramAction.UNSCHEDULE -> R.string.programs_unschedule
        ProgramAction.REVOKE -> R.string.programs_revoke
        ProgramAction.TRUST -> R.string.programs_trust
    },
)

@Composable
internal fun ProgramTemplateOrigin(origin: String) {
    val prefix = "changed from "
    ProgramsQuiet(
        if (origin.startsWith(prefix)) stringResource(R.string.programs_template_changed, origin.removePrefix(prefix))
        else origin,
    )
}

@Composable
internal fun ProgramSource(row: ProgramRow) {
    row.templateOrigin?.let { ProgramTemplateOrigin(it) }
    val sourceResId = when (row.kind) {
        "prompt" -> R.string.programs_prompt
        "derived" -> R.string.programs_derived
        "imported", "import" -> R.string.programs_imported
        else -> return
    }
    ProgramsQuiet(listOfNotNull(stringResource(sourceResId), row.source).joinToString(" · "))
}

@Composable
internal fun ProgramTitle(title: String) {
    Text(
        title, style = MaterialTheme.typography.titleMedium, color = TextOnBackground,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
    )
}

/** Only the two authenticated identifiers go to the thread opener. The title is inert. */
@Composable
internal fun ProgramProblemLink(
    programId: String,
    problem: ProgramProblem,
    openProblem: ((programId: String, threadId: String) -> Unit)?,
) {
    var open by remember(programId, problem.id, openProblem) { mutableStateOf(false) }
    TextButton(
        onClick = {
            if (openProblem == null) open = !open else openProblem(programId, problem.id)
        },
        modifier = Modifier.testTag("program_problem"),
    ) {
        Text(stringResource(R.string.bot_run_untrusted_text) + " · " + problem.title)
    }
    if (open) {
        problem.reason?.let { ProgramsQuiet(it) }
        Text(stringResource(R.string.bot_runs) + " · " + problem.reports)
    }
}

@Composable
internal fun ProgramDetailScreen(
    selection: ProgramSelection,
    programs: ProgramActions,
    list: ProgramsPart,
    zone: ZoneId,
    onRun: (String, String) -> Unit,
    onAgent: (String) -> Unit,
    modifier: Modifier,
    pickFile: (ProgramSelection) -> Unit,
    openProblem: ((programId: String, threadId: String) -> Unit)?,
    openTemplateUpdate: OpenTemplateUpdate? = null,
    openTemplateChecks: ((String) -> Unit)? = null,
    openTemplateReport: ((String) -> Unit)? = null,
    openTemplateDrafts: ((TemplateUpgrade) -> Unit)? = null,
) {
    key(selection.id, selection.action, selection.review, selection.editor) {
        Column(
            modifier.verticalScroll(rememberScrollState()).padding(16.dp).testTag("program_detail"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val page = selection.page
            if (selection.failed) {
                ProgramsFailed(stringResource(R.string.settings_approvals_details_unavailable)) {
                    if (selection.id != null) programs.refresh(selection) else programs.back(selection)
                }
            }
            if (selection.busy) {
                ProgramsProgress()
            } else if (selection.action != ProgramAction.SHOW) {
                ProgramTitle(programActionTitle(selection.action, page?.row))
                page?.row?.let { Text(it.name) }
                ProgramSheet(selection, programs, zone, pickFile)
            } else if (page != null) {
                val row = (list as? ProgramsPart.Ready)?.sections?.asSequence()?.flatMap { it.rows }
                    ?.firstOrNull { it.row.programId == page.row.programId }
                ProgramPageContent(
                    page, selection, programs, row, zone, onRun, onAgent, openProblem, openTemplateUpdate,
                    openTemplateChecks, openTemplateReport, openTemplateDrafts,
                )
            }
        }
    }
}

@Composable
private fun ProgramPageContent(
    page: ProgramDetail,
    selection: ProgramSelection,
    programs: ProgramActions,
    live: ProgramsUiRow?,
    zone: ZoneId,
    onRun: (String, String) -> Unit,
    onAgent: (String) -> Unit,
    openProblem: ((programId: String, threadId: String) -> Unit)?,
    openTemplateUpdate: OpenTemplateUpdate?,
    openTemplateChecks: ((String) -> Unit)?,
    openTemplateReport: ((String) -> Unit)?,
    openTemplateDrafts: ((TemplateUpgrade) -> Unit)?,
) {
    val locale = LocalConfiguration.current.locales[0]
    val now = System.currentTimeMillis()
    val programId = page.row.programId
    val status = live?.status ?: programRowStatusInput(page.status, now)
    val run = if (live == null) (page.status as? ProgramStatusRead.Known)?.report?.run else live.runId
    val row = live?.row ?: page.row
    ProgramTitle(row.name)
    ProgramEntryPlan(page, status, run) { selected -> onRun(selected, row.name) }
    ProgramsQuiet(programsRowFacts(row, locale))
    val deadline = page.deadline
    if (deadline != null && deadline.pair.run == run) {
        DeliveredChecks(deadline)
        BotRunDeadline(deadline, selection.busy, null) { action -> programs.deadline(selection, action) }
    } else {
        page.deadlineSeconds?.let { ProgramsQuiet(stringResource(R.string.programs_deadline) + " · " + it + " s") }
        page.itemDeadlineSeconds?.let { ProgramsQuiet(stringResource(R.string.programs_deadline) + " · " + it + " s × 1") }
    }
    if (page.unavailable.isNotEmpty()) {
        ProgramsFailed(stringResource(R.string.programs_partial)) { programs.refresh(selection) }
    }
    BuiltInAmplifiers()
    page.pick?.takeIf { page.owner }?.let { pick ->
        Text(stringResource(R.string.amp_mentor_line))
        var changing by remember(pick) { mutableStateOf(false) }
        ProgramModelControls(pick.initialTask.id, pick.id, R.string.amp_add) { changing = true }
        page.attempts?.let { setting ->
            ProgramAttemptSwitch(setting) { programs.confirmAttempts(selection, setting) }
        }
        if (changing) {
            val close = {
                changing = false
                programs.refresh(selection)
            }
            Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                PickerScreen(PickerTarget(pick.task, pick.programId, pick.version, pick.id), onBack = close, onDone = { close() })
            }
        }
    }
    ProgramTitle(stringResource(R.string.bot_agents_title))
    page.nodes.forEach { node ->
        Column(Modifier.fillMaxWidth().clickable { onAgent(node.name) }.padding(vertical = 8.dp)) {
            Text(node.name)
            ProgramsQuiet(listOfNotNull(node.role, node.model, node.state).joinToString(" · "))
        }
    }
    page.edges.forEach { edge ->
        Text(stringResource(if (edge.launches) R.string.programs_launches else R.string.programs_messages, edge.from, edge.to))
    }
    ProgramSource(row)
    if (row.templateOrigin == page.row.templateOrigin && row.trusted == page.row.trusted) {
        if ("template_checks" in page.actions && openTemplateChecks != null) {
            TextButton(
                onClick = { openTemplateChecks(programId) },
                modifier = Modifier.testTag("program_template_checks"),
            ) { Text(stringResource(R.string.templates_checks)) }
        }
        if ("template_report" in page.actions && openTemplateReport != null) {
            TextButton(
                onClick = { openTemplateReport(programId) },
                modifier = Modifier.testTag("program_template_report"),
            ) { Text(stringResource(R.string.templates_evaluation)) }
        }
    }
    val drafts = page.templateDrafts
    if (drafts != null && page.owner && row.trusted && !row.schedulePaused && row.templateOrigin == page.row.templateOrigin) {
        TextButton(
            enabled = openTemplateDrafts != null,
            onClick = { openTemplateDrafts?.let { programs.previewDraftSettings(selection, it) } },
            modifier = Modifier.testTag("program_template_drafts"),
        ) {
            Text(stringResource(R.string.templates_drafts) + " · " + (drafts.priorDraftModel ?: stringResource(R.string.off)))
        }
    }
    ProgramDeliverySwitch(programs, selection)
    val update = page.templateUpdate
    if (update != null && row.templateOrigin == page.row.templateOrigin && row.trusted == page.row.trusted) {
        TextButton(
            enabled = openTemplateUpdate != null,
            onClick = { openTemplateUpdate?.let { programs.previewTemplate(selection, it) } },
            modifier = Modifier.testTag("program_template_update"),
        ) {
            Text(stringResource(R.string.update) + " · " + update.version)
        }
    }
    page.description?.takeIf { it.isNotBlank() }?.let { ProgramsQuiet(it) }
    ProgramTitle(stringResource(R.string.bot_runs))
    if (page.runs.isEmpty()) ProgramsQuiet(stringResource(R.string.program_status_no_runs))
    page.runs.forEach { item ->
        Column(Modifier.fillMaxWidth().clickable { onRun(item.runId, item.entry) }.padding(vertical = 8.dp)) {
            val started = item.started?.let {
                DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale).format(Instant.ofEpochMilli(it).atZone(zone))
            }
            val cost = item.spend?.let { computeBalanceMoney(it, locale) }
            Text(listOfNotNull(item.entry, started, cost).joinToString(" · "))
            ProgramRowStatus(programRowStatusInput(item.status, now))
            ProgramRefinementSpendLine(item.refinementSpend)
        }
    }
    if (page.problems.isNotEmpty()) {
        ProgramTitle(stringResource(R.string.programs_open_problems))
        page.problems.forEach { problem -> ProgramProblemLink(programId, problem, openProblem) }
    }
    if (page.owner && "refinement" !in page.unavailable) {
        ProgramRefinementSection(
            programId = programId,
            current = page.refinement,
            controller = programs.refinement,
            picker = { back, choose -> PickerScreen(PickerTarget(choice = true), onBack = back, onDone = choose) },
            refresh = { programs.refresh(selection) },
            unavailable = { programs.failed(selection) },
        )
    }
    page.schedule?.let {
        ProgramTitle(stringResource(R.string.programs_schedule))
        Text(listOfNotNull(it.words("trigger"), it.words("zone"), it.words("runner"), it.words("state")).joinToString(" · "))
        programsScheduleWords(row, locale, zone)?.let { words -> ProgramsQuiet(words) }
        page.monthSavingNanoUsd?.let { amount ->
            ProgramsQuiet(stringResource(R.string.programs_local_month_saving, computeBalanceMoney(amount, locale)))
        }
    }
    selection.shared?.let { ProgramSharedLink(it) }
    page.shares.forEach { link ->
        Text(link.host)
        TextButton(onClick = { programs.select(selection, ProgramAction.REVOKE, link.id) }) {
            Text(stringResource(R.string.programs_revoke))
        }
    }
    for (action in listOf(
        ProgramAction.RUN, ProgramAction.STOP, ProgramAction.FAVORITE, ProgramAction.EXPORT,
        ProgramAction.SHARE, ProgramAction.TRUST, ProgramAction.SCHEDULE, ProgramAction.UNSCHEDULE,
    )) {
        if (action.wire !in page.actions) continue
        if (action == ProgramAction.STOP && row.agentsRunning == 0) continue
        if (action == ProgramAction.UNSCHEDULE && page.schedule == null) continue
        if (action == ProgramAction.SCHEDULE && !page.row.trusted) continue
        TextButton(onClick = { programs.select(selection, action) }) {
            Text(programActionTitle(action, page.row))
        }
    }
}

/** A plan returned by Show carries no live Harness subscription or editing authority. */
@Composable
internal fun ProgramEntryPlan(
    page: ProgramDetail,
    status: ProgramRowStatusInput,
    run: String?,
    openSession: (String) -> Unit,
) {
    val work = page.reportedPlan(run, status)
    var expanded by remember(page, run, work) { mutableStateOf(false) }
    val labels = rememberBotWorkPlanLabels(rememberBotWorkLabels())
    val open = when {
        run == null -> Modifier
        work == null -> Modifier.clickable { openSession(run) }
        else -> Modifier.clickable(onClickLabel = labels.work.openPlan) { expanded = !expanded }
    }
    ProgramRowStatus(status, open)
    if (expanded && work != null) {
        Text(labels.reported, style = MaterialTheme.typography.titleSmall)
        BotWorkPlanStepList(
            work.steps, !LocalWindowLayout.current.isMediumWidthOrWider, labels, BotWorkPlanLayout(),
            links = remember(work) { work.links() },
        )
    }
}
