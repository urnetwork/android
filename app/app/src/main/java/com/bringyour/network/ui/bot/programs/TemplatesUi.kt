package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarDiffLineList
import com.bringyour.sdk.SidecarTemplate
import com.bringyour.sdk.SidecarTemplateFile
import com.bringyour.sdk.SidecarTemplateFileList
import com.bringyour.sdk.SidecarTemplatePlan
import com.bringyour.sdk.SidecarTemplatesSnapshot
import com.bringyour.sdk.SidecarTemplatesViewController

/** T50 and T51: the release's templates, and all that installing one does (sdk, sidecar_templates_view_controller.go). */
@Immutable
internal data class TemplatesUi(
    val read: PageRead,
    val templates: List<Template> = emptyList(),
    val form: TemplateForm? = null,
    val review: ReviewUi = ReviewUi(),
    val plan: TemplatePlan? = null,
    val file: TemplateFileText? = null,
    val receipt: TemplateReceipt? = null,
    // nothing can be installed yet: they are read, and no more
    val notYet: Boolean = false,
)

@Immutable
internal data class Template(
    val key: String,
    val name: String,
    val version: String,
    val summary: String,
    val languages: List<String>,
    val installs: List<String>,
    val time: ScheduleTime?,
    // whether a model may draft beside its agents
    val canDraft: Boolean,
    val sha256: String,
    // whether it can measure a skill it writes for a library, the eval suite alone
    val canTeach: Boolean = false,
)

@Immutable
internal data class TemplateForm(
    val template: Template?,
    // an Sdk.SidecarTemplate* value: install, update or drafts
    val changeId: String,
    val programName: String,
    // as it was typed, "" while [repositoryName] isn't
    val repository: String,
    val time: ScheduleTime?,
    val hourChoices: List<Long>,
    val draftModel: String,
    val whole: Boolean,
    // an Sdk.SidecarSchedule* value
    val timeProblemId: String,
    // it writes a skill for [library] and measures that, in place of the repository's own rules
    val teach: Boolean = false,
    val library: String = "",
    val needsDraftModel: Boolean = false,
    // null until a review found one, and again once the form changes
    val repositoryProblem: TemplateRepositoryProblem? = null,
    // the one of the person's own that it is, "" for one on a git host, and those to pick from
    val repositoryName: String = "",
    val repositories: TemplateRepositories = TemplateRepositories(),
) {
    val shownRepository: String get() = repositoryName.ifEmpty { repository }
}

/** Why the form's repository gets no plan. [name] and [other] are what the sentence names, other people's words. */
@Immutable
internal data class TemplateRepositoryProblem(
    // an Sdk.SidecarTemplateRepository* value
    val id: String,
    // an Sdk.SidecarTemplateRepositoryWay* value, "" where another repository is the way
    val wayId: String = "",
    val name: String = "",
    val other: String = "",
    // of its page in Storage, "" for the list there
    val repositoryKey: String = "",
)

/** What the core will do, whole. Its [sha256] is what is agreed to. */
@Immutable
internal data class TemplatePlan(
    val template: Template?,
    // its name where it is one of the person's own
    val repository: String,
    val base: String,
    val previous: String,
    // an Sdk.SidecarTemplate* value: why it can't be installed, "" where it can
    val blockedId: String,
    val languages: List<String>,
    val unsupported: List<String>,
    val missingPins: List<String>,
    val checks: List<TemplateCheck>,
    val files: List<TemplateFile>,
    val changes: List<TemplateFile>,
    val baseline: String,
    val instructions: String,
    val hiddenCount: Int,
    val prefix: String,
    val time: ScheduleTime?,
    val runnerName: String,
    val createNanoUsd: Long,
    val model: String,
    val hosted: Boolean,
    val actions: Boolean,
    val agents: List<ReviewerTerms>,
    val draftModel: String,
    val draftLabel: String,
    val draftNanoUsd: Long,
    val runBudgetNanoUsd: Long,
    val monthBudgetNanoUsd: Long,
    val sha256: String,
    // null where it measures what is there
    val teach: TeachPlan? = null,
)

/** What teaching the agents a library takes: the tasks it learns from and is measured on, its cost, and the files it proposes. */
@Immutable
internal data class TeachPlan(
    val library: String,
    val skillPaths: List<String>,
    val minedCount: Int,
    val ownCount: Int,
    val draftedFromCount: Int,
    val measuredOnCount: Int,
    val neededCount: Int,
    val runCount: Int,
    val costNanoUsd: Long,
    // 0 where it never asks
    val asksOverNanoUsd: Long,
    val ownTasksPath: String,
    // the names of task files that can't be read as a task, which no count holds
    val unreadTasks: List<String> = emptyList(),
)

@Immutable
internal data class TemplateCheck(
    val tool: String,
    val version: String,
    val language: String,
    val licence: String,
    val command: String,
    val holds: Boolean,
    val seconds: Long,
    val sha256: String,
)

/** A file it writes; [actionId] is an Sdk.SidecarTemplateFile* value. */
@Immutable
internal data class TemplateFile(val key: String, val path: String, val actionId: String)

@Immutable
internal data class TemplateFileText(
    val file: TemplateFile,
    val loading: Boolean,
    val lines: List<DiffLine>,
    val addedCount: Int,
    val removedCount: Int,
)

@Immutable
internal data class TemplateReceipt(
    val programId: String,
    val branch: String,
    val draft: Boolean,
    val parked: Boolean,
    val findingCount: Long,
    val waits: Boolean,
)

internal fun templatesController(controller: SidecarTemplatesViewController) = object : KitController<SidecarTemplatesSnapshot, TemplatesUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarTemplatesSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarTemplatesSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarTemplatesSnapshot, previous: TemplatesUi?) = TemplatesUi(
        read = snapshot.read.toPage(),
        templates = snapshot.templates?.let { list -> sdkValues(list.len(), list::get, SidecarTemplate::toUi) }.orEmpty(),
        form = snapshot.form?.let { form ->
            TemplateForm(
                template = form.template?.toUi(),
                changeId = form.change,
                programName = form.programName,
                repository = form.repository,
                time = form.`when`?.toTime(),
                hourChoices = form.`when`?.hourChoices?.values().orEmpty(),
                draftModel = form.draftModel,
                whole = form.whole,
                timeProblemId = form.whenProblem,
                teach = form.teach,
                library = form.library,
                needsDraftModel = form.needsDraftModel,
                repositoryProblem = form.repositoryProblem?.let { TemplateRepositoryProblem(it.id, it.wayId, it.name, it.other, it.repositoryKey) },
                repositoryName = form.repositoryName,
                repositories = templateRepositories(form),
            )
        },
        review = snapshot.review.toUi(),
        plan = snapshot.plan?.toUi(),
        file = snapshot.file?.let {
            TemplateFileText(it.file.toUi(), it.loading, it.lines?.toUi().orEmpty(), it.addedCount.toInt(), it.removedCount.toInt())
        },
        receipt = snapshot.receipt?.let { TemplateReceipt(it.programId, it.branch, it.draft, it.parked, it.findingCount, it.waits) },
        notYet = snapshot.installState == Sdk.SidecarInstallNotYet,
    )
}

internal fun SidecarDiffLineList.toUi(): List<DiffLine> = sdkValues(len(), this::get) { DiffLine(it.kind, it.text, it.count.toInt()) }

private fun SidecarTemplate.toUi() = Template(
    key = key,
    name = name,
    version = version,
    summary = summary,
    languages = languages.strings(),
    installs = installs.strings(),
    time = `when`?.toTime(),
    canDraft = canDraft,
    sha256 = sha256,
    canTeach = canTeach,
)

private fun SidecarTemplateFile.toUi() = TemplateFile(key, path, action)

private fun SidecarTemplateFileList.files(): List<TemplateFile> = sdkValues(len(), this::get, SidecarTemplateFile::toUi)

private fun SidecarTemplatePlan.toUi() = TemplatePlan(
    template = template?.toUi(),
    repository = repositoryName.ifEmpty { repository },
    base = base,
    previous = previous,
    blockedId = blocked,
    languages = languages.strings(),
    unsupported = unsupported.strings(),
    missingPins = missingPins.strings(),
    checks = sdkValues(checks.len(), checks::get) {
        TemplateCheck(it.tool, it.version, it.language, it.licence, it.command, it.holds, it.seconds, it.sha256)
    },
    files = files.files(),
    changes = changes.files(),
    baseline = baseline,
    instructions = instructions,
    hiddenCount = hiddenCount.toInt(),
    prefix = prefix,
    time = `when`?.toTime(),
    runnerName = runnerName,
    createNanoUsd = createNanoUsd,
    model = model,
    hosted = hosted,
    actions = actions,
    agents = sdkValues(agents.len(), agents::get) { it.toUi() },
    draftModel = draftModel,
    draftLabel = draftLabel,
    draftNanoUsd = draftNanoUsd,
    runBudgetNanoUsd = runBudgetNanoUsd,
    monthBudgetNanoUsd = monthBudgetNanoUsd,
    sha256 = sha256,
    teach = teach?.let {
        TeachPlan(
            library = it.library,
            skillPaths = it.skillPaths.strings(),
            minedCount = it.minedCount.toInt(),
            ownCount = it.ownCount.toInt(),
            draftedFromCount = it.draftedFromCount.toInt(),
            measuredOnCount = it.measuredOnCount.toInt(),
            neededCount = it.neededCount.toInt(),
            runCount = it.runCount.toInt(),
            costNanoUsd = it.costNanoUsd,
            asksOverNanoUsd = it.asksOverNanoUsd,
            ownTasksPath = it.ownTasksPath,
            unreadTasks = it.unreadTasks.strings(),
        )
    },
)
