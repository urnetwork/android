package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBlock
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.sdk.Sdk

/** What the templates' page asks its controller for. */
internal interface TemplatesActions {
    fun refresh() = Unit
    fun choose(key: String) = Unit
    fun repository(text: String) = Unit
    fun teach(on: Boolean) = Unit
    fun library(text: String) = Unit
    fun every(id: String) = Unit
    fun time(hour: Int, minute: Int) = Unit
    fun day(day: String, on: Boolean) = Unit
    fun hours(hours: Int) = Unit
    fun review() = Unit
    fun openFile(reviewVersion: Long, key: String) = Unit
    fun closeFile() = Unit
    fun accept(reviewVersion: Long, key: String, accepted: Boolean) = Unit
    fun install(reviewVersion: Long) = Unit

    // from the plan back to the choices
    fun back() = Unit

    // both pick a model, then make the plan again
    fun draftModel(reviewVersion: Long) = Unit
    fun reviewer(reviewVersion: Long) = Unit
    fun openProgram(programId: String) = Unit

    // to the person's connections, and to who may write to a repository in Storage
    fun connections() = Unit
    fun repositoryAccess(repositoryKey: String) = Unit
}

private const val REPOSITORY = "repository"

/** T50 and T51 in their frame, drawn from state alone: the templates, then one's choices, then all it will do. */
@Composable
internal fun TemplatesFrame(ui: TemplatesUi?, host: SidecarHostState, actions: TemplatesActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.load_failed)
    val words = pageWords(read = read, host = host, empty = stringResource(R.string.programs_no_templates), failed = failed)
    val text = templatesText()
    val form = ui?.form
    val plan = ui?.plan
    val receipt = ui?.receipt
    // it stands under the repository, which a plan has no field for
    val problem = form?.repositoryProblem?.takeIf { plan == null && receipt == null }
    val list = rememberLazyListState()
    var picksRepository by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(problem) { if (problem != null) list.showRepository() }
    val change = form?.changeId ?: Sdk.SidecarTemplateInstall
    val act = stringResource(
        when (change) {
            Sdk.SidecarTemplateUpdate -> R.string.update
            Sdk.SidecarTemplateDrafts -> R.string.save
            else -> R.string.templates_install
        },
    )
    KitScreen(
        title = when {
            form == null -> stringResource(R.string.programs_new_template)
            else -> form.template?.name ?: form.programName
        },
        onBack = when {
            receipt != null || form == null -> onBack
            plan != null -> actions::back
            // an update has no list behind it
            change != Sdk.SidecarTemplateInstall -> onBack
            else -> ({ actions.choose("") })
        },
        foot = when {
            ui == null || form == null -> null
            receipt != null -> ({
                KitButton(
                    KitAction(stringResource(R.string.programs_open)) { actions.openProgram(receipt.programId) },
                    KitWeight.Primary,
                    fill = true,
                )
            })
            ui.notYet -> ({ NotYetNote() })
            // what is only proposed or can't run has nothing to agree to
            plan != null && plan.blockedId.isNotEmpty() -> null
            else -> ({ ReviewFoot(if (problem == null) ui.review else ui.review.copy(problemId = ""), act, actions::review, actions::install) })
        },
    ) {
        KitColumn(state = list) {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                when {
                    ui == null -> Unit
                    receipt != null -> receipt(receipt)
                    plan != null -> {
                        reviewPending(ui.review)
                        plan(plan, change, ui.review, text, actions)
                    }
                    form != null -> {
                        form.template?.let { about(it, form.changeId, text) }
                        if (!ui.notYet) choices(form, text, actions) { picksRepository = true }
                    }
                    else -> {
                        note(text.signed, key = "signed")
                        rows(ui.templates, key = { "template:" + it.key }) { TemplateRow(it) { actions.choose(it.key) } }
                    }
                }
            }
        }
    }
    ui?.file?.let { FileSheet(it, actions::closeFile) }
    if (picksRepository && form?.changeId == Sdk.SidecarTemplateInstall && plan == null && receipt == null) {
        OwnRepositorySheet(form.repositories, form.repositoryName, host, actions::refresh, { picksRepository = false }, actions::repository)
    }
}

private class TemplatesText(
    val signed: String,
    val at: String,
    val checks: String,
    val files: String,
    val changes: String,
    val runs: String,
    val costs: String,
    val instructions: String,
    val each: String,
    val teach: String,
    val teachLine: String,
)

@Composable
private fun templatesText() = TemplatesText(
    signed = stringResource(R.string.templates_signed),
    at = stringResource(R.string.programs_when),
    checks = stringResource(R.string.templates_checks),
    files = stringResource(R.string.templates_new_files),
    changes = stringResource(R.string.templates_changed),
    runs = stringResource(R.string.programs_how),
    costs = stringResource(R.string.programs_budget),
    instructions = stringResource(R.string.agent_prefs_instructions),
    each = stringResource(R.string.programs_template),
    teach = stringResource(R.string.templates_teach),
    teachLine = stringResource(R.string.templates_teach_line),
)

@Composable
private fun TemplateRow(template: Template, onOpen: () -> Unit) {
    KitRow(
        title = template.name,
        supporting = template.summary.ifEmpty { null },
        end = KitEnd.Go(template.version),
        onClick = onOpen,
    )
}

// what it does and needs; when it runs is a choice, which begins at the template's own
private fun KitColumnScope.about(template: Template, changeId: String, text: TemplatesText) {
    note(template.summary, key = "summary")
    if (changeId != Sdk.SidecarTemplateInstall || template.languages.isEmpty() && template.installs.isEmpty()) return
    group("template") {
        if (template.languages.isNotEmpty()) {
            KitRow(title = stringResource(R.string.templates_languages), supporting = template.languages.joinToString())
        }
        if (template.installs.isNotEmpty()) KitRow(title = text.checks, supporting = template.installs.joinToString())
    }
}

/** Why there is no plan for the repository above it, with the way to what helps. */
@Composable
private fun RepositoryProblem(problem: TemplateRepositoryProblem, actions: TemplatesActions, modifier: Modifier = Modifier) {
    KitNote(repositoryProblemWords(problem), modifier.semantics { liveRegion = LiveRegionMode.Polite }, KitTone.Danger)
    val way = when (problem.wayId) {
        Sdk.SidecarTemplateRepositoryWayConnections ->
            KitAction(stringResource(R.string.templates_repository_connections), onClick = actions::connections)
        Sdk.SidecarTemplateRepositoryWayAccess ->
            KitAction(stringResource(R.string.templates_repository_access)) { actions.repositoryAccess(problem.repositoryKey) }
        else -> return
    }
    KitButton(way, KitWeight.Secondary, Modifier.padding(top = KitSpace.s))
}

@Composable
private fun repositoryProblemWords(problem: TemplateRepositoryProblem): String {
    val name = untrusted(problem.name)
    return when (problem.id) {
        Sdk.SidecarTemplateRepositoryConnect -> stringResource(R.string.templates_repository_connect)
        Sdk.SidecarTemplateRepositoryTwoConnections ->
            stringResource(R.string.templates_repository_two_connections, name, untrusted(problem.other))
        Sdk.SidecarTemplateRepositoryModels -> stringResource(R.string.templates_repository_models, name)
        Sdk.SidecarTemplateRepositoryWrite -> stringResource(R.string.templates_repository_write, name)
        Sdk.SidecarTemplateRepositoryRead -> stringResource(R.string.templates_repository_read, name)
        Sdk.SidecarTemplateRepositoryHost -> stringResource(R.string.templates_repository_host)
        Sdk.SidecarTemplateRepositoryRenamed -> stringResource(R.string.templates_repository_renamed, name)
        Sdk.SidecarTemplateRepositoryEnclave -> stringResource(R.string.templates_repository_enclave, name)
        Sdk.SidecarTemplateRepositoryEmpty -> stringResource(R.string.templates_repository_empty)
        Sdk.SidecarTemplateRepositoryLarge -> stringResource(R.string.templates_repository_large)
        Sdk.SidecarTemplateRepositoryName -> stringResource(R.string.templates_repository_name)
        Sdk.SidecarTemplateRepositoryBrowser -> stringResource(R.string.templates_repository_browser)
        else -> stringResource(R.string.connected_apps_unconfirmed)
    }
}

/** Brings the repository into view: Review stands under the form, and what it found may be above what shows. */
private suspend fun LazyListState.showRepository() {
    withFrameNanos {}
    while (0 < firstVisibleItemIndex && layoutInfo.visibleItemsInfo.none { it.key == REPOSITORY }) scrollToItem(firstVisibleItemIndex - 1)
    val shown = layoutInfo
    val part = shown.visibleItemsInfo.firstOrNull { it.key == REPOSITORY } ?: return
    if (part.offset < 0 || shown.viewportEndOffset < part.offset + part.size) animateScrollToItem(part.index)
}

private fun KitColumnScope.choices(form: TemplateForm, text: TemplatesText, actions: TemplatesActions, onPickRepository: () -> Unit) {
    if (form.changeId == Sdk.SidecarTemplateInstall) {
        if (form.template?.canTeach == true) {
            block("teach") {
                KitChoice(
                    options = listOf(KitOption(false, stringResource(R.string.templates_measure)), KitOption(true, stringResource(R.string.templates_teach))),
                    selected = form.teach,
                    onSelect = actions::teach,
                )
            }
            if (form.teach) note(text.teachLine, key = "teach-line")
        }
        block(REPOSITORY) {
            FormField(stringResource(R.string.programs_repository), form.repository, actions::repository)
            OwnRepositoryRow(form.repositoryName, onPickRepository)
            form.repositoryProblem?.let { RepositoryProblem(it, actions, Modifier.padding(top = KitSpace.s)) }
        }
        if (form.teach) block("library") { FormField(stringResource(R.string.templates_teach_library), form.library, actions::library) }
    } else {
        block(REPOSITORY, KitBlock.Card) {
            KitGroup {
                KitRow(title = stringResource(R.string.programs_repository), end = KitEnd.Value(untrusted(form.shownRepository)))
                if (form.teach) KitRow(title = stringResource(R.string.templates_teach_library), end = KitEnd.Value(untrusted(form.library)))
            }
            form.repositoryProblem?.let { RepositoryProblem(it, actions, Modifier.padding(top = KitSpace.s)) }
        }
    }
    val time = form.time
    if (time != null && form.changeId != Sdk.SidecarTemplateDrafts) {
        title(text.at)
        block("every") { EveryChoice(time.everyId, actions::every) }
        group("time") {
            WhenRows(time, form.hourChoices, actions::day, actions::time, actions::hours)
            KitRow(
                title = stringResource(R.string.settings_calendar_zone),
                end = KitEnd.Value(time.zone.ifEmpty { stringResource(R.string.programs_place_enclave) }),
            )
        }
    }
    if (form.template?.canDraft == true) {
        group("drafts") {
            KitRow(
                title = stringResource(R.string.templates_drafts),
                supporting = when {
                    form.needsDraftModel -> stringResource(R.string.templates_teach_model)
                    // it drafts a skill then, not changes to the person's rules
                    form.teach -> null
                    else -> stringResource(R.string.templates_draft_hint)
                },
                end = KitEnd.Go(untrusted(form.draftModel).ifEmpty { if (form.teach) "" else stringResource(R.string.off) }),
                onClick = { actions.draftModel(0) },
            )
        }
    }
    if (form.changeId == Sdk.SidecarTemplateDrafts) block("draft-only") { KitNote(stringResource(R.string.templates_draft_settings)) }
}

// all of what it will do: what stops it first, then what is accepted by itself, then each part whole
private fun KitColumnScope.plan(plan: TemplatePlan, changeId: String, review: ReviewUi, text: TemplatesText, actions: TemplatesActions) {
    if (plan.blockedId.isNotEmpty()) {
        block("blocked", KitBlock.Note) {
            KitMessage(blockedWords(plan))
            if (plan.blockedId == Sdk.SidecarTemplateTeachTooFew) {
                KitNote(stringResource(R.string.templates_teach_add, untrusted(plan.teach?.ownTasksPath.orEmpty())))
            }
        }
    }
    group("what") {
        SentenceRow(untrusted(plan.repository), plan.base)
        if (plan.previous.isNotEmpty()) {
            KitRow(title = stringResource(R.string.update), end = KitEnd.Value(plan.previous + " → " + plan.template?.version.orEmpty()))
        }
        KitRow(
            title = stringResource(R.string.templates_languages),
            supporting = kitFacts(
                if (plan.unsupported.isEmpty()) null else stringResource(R.string.templates_unsupported) + ": " + plan.unsupported.joinToString(),
                if (plan.missingPins.isEmpty()) null else stringResource(R.string.templates_missing_pins) + ": " + plan.missingPins.joinToString(),
            ),
            end = KitEnd.Value(plan.languages.joinToString()),
        )
    }
    plan.teach?.let {
        title(text.teach)
        group("teach") { TeachRows(it) }
    }
    reviewAsks(review, actions::refresh, actions::accept)
    if (changeId != Sdk.SidecarTemplateDrafts) {
        title(text.checks)
        rows(plan.checks, key = { "check:" + it.language + ":" + it.tool }) { CheckRow(it) }
        if (plan.changes.isNotEmpty()) {
            title(text.changes)
            rows(plan.changes, key = { "change:" + it.key }) { FileRow(it) { actions.openFile(review.version, it.key) } }
        }
        title(text.files)
        rows(plan.files, key = { "file:" + it.key }) { FileRow(it) { actions.openFile(review.version, it.key) } }
        title(text.instructions)
        group("instructions") {
            var open by rememberSaveable { mutableStateOf(false) }
            KitRow(
                title = stringResource(R.string.templates_all_instructions),
                supporting = if (plan.hiddenCount == 0) null else {
                    pluralStringResource(R.plurals.programs_hidden_characters, plan.hiddenCount, plan.hiddenCount)
                },
                end = KitEnd.Go(),
                onClick = { open = true },
            )
            if (open) KitSheet(title = text.instructions, onDismiss = { open = false }) { ReviewText(untrusted(plan.instructions)) }
        }
    }
    title(text.runs)
    group("runs") {
        KitRow(
            title = stringResource(R.string.bot_agent_runs_on),
            end = KitEnd.Value(untrusted(plan.runnerName).ifEmpty { stringResource(R.string.none) }),
        )
        plan.time?.let { KitRow(title = scheduleTimeWords(it), supporting = it.zone.ifEmpty { null }) }
        KitRow(title = stringResource(R.string.bot_run_models_title), end = KitEnd.Value(untrusted(plan.model)))
        if (plan.template?.canDraft == true) {
            KitRow(
                title = stringResource(R.string.templates_drafts),
                supporting = if (plan.draftModel.isEmpty()) null else plan.draftLabel,
                end = KitEnd.Go(untrusted(plan.draftModel).ifEmpty { stringResource(R.string.off) }),
                enabled = !review.acting,
                onClick = { actions.draftModel(review.version) },
            )
        }
        KitRow(title = stringResource(R.string.templates_branch), supporting = text.each, end = KitEnd.Value(untrusted(plan.prefix)))
    }
    title(text.costs)
    group("costs") { CostRows(plan, review, actions) }
}

/** The library, the tasks it learns from and is measured on, what that costs, and the files it would propose; the last two not where something stops it, which then has no runs. */
@Composable
internal fun TeachRows(teach: TeachPlan) {
    val locale = LocalConfiguration.current.locales[0]
    SentenceRow(
        untrusted(teach.library),
        stringResource(R.string.templates_teach_tasks, teach.minedCount, teach.ownCount) + "\n" +
            stringResource(R.string.templates_teach_split, teach.draftedFromCount, teach.measuredOnCount),
    )
    // said with every plan, one that is blocked for too few tasks too
    if (teach.unreadTasks.isNotEmpty()) {
        SentenceRow(stringResource(R.string.templates_teach_unread), teach.unreadTasks.joinToString("\n") { untrusted(it) })
        SentenceRow(stringResource(R.string.templates_teach_unread_how))
    }
    if (teach.runCount == 0) return
    SentenceRow(
        stringResource(R.string.templates_teach_cost, kitMoney(teach.costNanoUsd, KitMoney.Exact, locale), teach.runCount),
        if (teach.asksOverNanoUsd <= 0) null else stringResource(R.string.templates_teach_asks, kitMoney(teach.asksOverNanoUsd, KitMoney.Exact, locale)),
    )
    SentenceRow(stringResource(R.string.templates_teach_proposal), teach.skillPaths.joinToString("\n") { untrusted(it) })
}

/** Every amount the approval allows, and what comes on top of nothing the person saw. */
@Composable
private fun CostRows(plan: TemplatePlan, review: ReviewUi, actions: TemplatesActions) {
    val locale = LocalConfiguration.current.locales[0]
    KitRow(title = stringResource(R.string.programs_run_budget), end = KitEnd.Value(kitMoney(plan.runBudgetNanoUsd, KitMoney.Exact, locale)))
    KitRow(title = stringResource(R.string.programs_month_budget), end = KitEnd.Value(kitMoney(plan.monthBudgetNanoUsd, KitMoney.Exact, locale)))
    if (plan.draftNanoUsd != 0L) {
        KitRow(
            title = stringResource(R.string.templates_draft_cost),
            supporting = stringResource(R.string.templates_drafts),
            end = KitEnd.Value(kitMoney(plan.draftNanoUsd, KitMoney.Exact, locale)),
        )
    }
    if (plan.createNanoUsd != 0L) {
        KitRow(
            title = stringResource(R.string.templates_create_enclave),
            end = KitEnd.Value(kitMoney(plan.createNanoUsd, KitMoney.Exact, locale)),
        )
    }
    plan.agents.forEach { agent ->
        KitRow(
            title = stringResource(R.string.programs_reviewer),
            supporting = kitFacts(untrusted(agent.name), untrusted(agent.model), agent.label, reviewerPrice(agent, locale)),
            end = KitEnd.Go(reviewerWord(agent)),
            enabled = !review.acting,
            onClick = { actions.reviewer(review.version) },
        )
    }
}

@Composable
private fun CheckRow(check: TemplateCheck) {
    var open by rememberSaveable { mutableStateOf(false) }
    KitRow(
        title = check.tool,
        supporting = kitFacts(
            check.language,
            check.licence,
            if (check.holds) stringResource(R.string.templates_holds) else null,
            workDuration(check.seconds, LocalConfiguration.current.locales[0]),
        ),
        end = KitEnd.Go(check.version),
        onClick = { open = true },
    )
    if (open) {
        KitSheet(title = check.tool, onDismiss = { open = false }) {
            // the command as it runs, and the tool's own digest
            KitCode(check.command)
            if (check.sha256.isNotEmpty()) {
                KitGroup { KitRow(title = stringResource(R.string.programs_file_digest), supporting = check.sha256) }
            }
        }
    }
}

@Composable
private fun FileRow(file: TemplateFile, onOpen: () -> Unit) {
    KitRow(
        title = untrusted(file.path.substringAfterLast('/')),
        supporting = if ('/' in file.path) untrusted(file.path) else null,
        end = KitEnd.Go(fileWord(file.actionId)),
        onClick = onOpen,
    )
}

@Composable
private fun fileWord(actionId: String): String = stringResource(
    when (actionId) {
        Sdk.SidecarTemplateFileNew -> R.string.templates_new
        Sdk.SidecarTemplateFileMerge -> R.string.templates_merged
        Sdk.SidecarTemplateFileBeside -> R.string.templates_beside
        Sdk.SidecarTemplateFileKept -> R.string.templates_kept
        Sdk.SidecarTemplateFileBaseline -> R.string.templates_baseline
        else -> R.string.update
    },
)

@Composable
private fun FileSheet(file: TemplateFileText, onDone: () -> Unit) {
    KitSheet(title = untrusted(file.file.path), onDismiss = onDone) {
        if (file.loading) {
            KitSkeleton(4, lines = 1)
        } else {
            KitNote("+${kitCount(file.addedCount)} −${kitCount(file.removedCount)}")
            DiffText(file.lines)
        }
    }
}

@Composable
private fun blockedWords(plan: TemplatePlan): String = when (plan.blockedId) {
    Sdk.SidecarTemplateProposalOnly -> stringResource(R.string.templates_proposal_only)
    Sdk.SidecarTemplateNoChecks -> stringResource(R.string.templates_no_checks)
    Sdk.SidecarTemplateMissingPins -> stringResource(R.string.templates_missing_pins) + ": " + plan.missingPins.joinToString()
    Sdk.SidecarTemplateNoRunner -> stringResource(R.string.templates_no_runner)
    Sdk.SidecarTemplateNoModel -> stringResource(R.string.templates_no_model)
    Sdk.SidecarTemplateTeachTooFew -> stringResource(R.string.templates_teach_few, plan.teach?.measuredOnCount ?: 0, plan.teach?.neededCount ?: 0)
    Sdk.SidecarTemplateTeachNotUsed -> stringResource(R.string.templates_teach_not_used)
    Sdk.SidecarTemplateTeachHasSkill -> stringResource(R.string.templates_teach_has_skill)
    else -> stringResource(R.string.templates_unavailable)
}

private fun KitColumnScope.receipt(receipt: TemplateReceipt) {
    group("receipt") {
        val locale = LocalConfiguration.current.locales[0]
        KitRow(
            title = stringResource(if (receipt.waits) R.string.bot_run_approval_title else R.string.templates_installed),
            supporting = when {
                receipt.waits -> stringResource(R.string.bot_run_approval_elsewhere)
                receipt.parked -> stringResource(R.string.templates_parked)
                else -> null
            },
        )
        if (receipt.branch.isNotEmpty()) {
            KitRow(
                title = stringResource(R.string.templates_branch),
                supporting = if (receipt.draft) stringResource(R.string.templates_draft_pull) else null,
                end = KitEnd.Value(untrusted(receipt.branch)),
            )
        }
        KitRow(
            title = stringResource(R.string.templates_findings),
            supporting = stringResource(R.string.templates_baseline),
            end = KitEnd.Value(locale.count(receipt.findingCount)),
        )
    }
}
