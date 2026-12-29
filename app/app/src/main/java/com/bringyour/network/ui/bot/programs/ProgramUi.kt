package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.SidecarProgramPage
import com.bringyour.sdk.SidecarProgramRefine
import com.bringyour.sdk.SidecarProgramReviewAgent
import com.bringyour.sdk.SidecarProgramRun
import com.bringyour.sdk.SidecarProgramSnapshot
import com.bringyour.sdk.SidecarProgramViewController

/** T14, one program (sdk, sidecar_program_view_controller.go). */
@Immutable
internal data class ProgramUi(
    val programId: String,
    val read: PageRead,
    val page: ProgramPageUi? = null,
    // drawn once the page says how many agents fit side by side
    val graph: ProgramGraph? = null,
    val checks: ProgramChecks? = null,
    val statusFailed: Boolean = false,
    val runCount: Long = 0,
    val runs: KitWindow<ProgramRun> = KitWindow(emptyList(), KitNewest.First),
    // an Sdk.SidecarProgramAct* value and the link it is about: being made, and failed
    val makingId: String = "",
    val makingKey: String = "",
    val failedId: String = "",
    // an Sdk.SidecarProgramSheet* value, and what is open over the page
    val sheetId: String = "",
    val form: ProgramRunForm? = null,
    // why the run of the form didn't start, null for nothing known
    val refusal: ProgramRunRefusal? = null,
    val review: ReviewUi = ReviewUi(),
    val trust: List<ProgramTrustAgent>? = null,
    val refine: ProgramRefineTerms? = null,
    // the run last started here
    val startedRunId: String = "",
    // whether this member is told when it finishes, null where that is not known
    val notifies: Boolean? = null,
)

@Immutable
internal data class ProgramPageUi(
    val item: ProgramItem,
    // untrusted
    val description: String,
    val isOwner: Boolean = false,
    val trusted: Boolean = false,
    val nodes: List<ProgramNode> = emptyList(),
    val edges: List<ProgramEdge> = emptyList(),
    val hereRunId: String = "",
    val times: ProgramTimes? = null,
    val links: List<ProgramLink> = emptyList(),
    val problems: List<ProgramProblemUi> = emptyList(),
    val models: ProgramModels? = null,
    val refine: ProgramRefineTerms? = null,
    val reviewer: ReviewerTerms? = null,
    val deadlineSeconds: Long = 0,
    val itemDeadlineSeconds: Long = 0,
    val canRun: Boolean = false,
    val canStop: Boolean = false,
    val canExport: Boolean = false,
    val canShare: Boolean = false,
    val canSchedule: Boolean = false,
    val canUnschedule: Boolean = false,
    val canTrust: Boolean = false,
    val canRefine: Boolean = false,
    val updateVersion: String = "",
    val updateIsProposal: Boolean = false,
    val canSetDrafts: Boolean = false,
    // a skill's import, which has a room of its own to run in, "" for every other program
    val importName: String = "",
    val partial: Boolean = false,
    // why it doesn't run and what it can go on with, null where its newest text was checked
    val notChecked: ProgramNotCheckedUi? = null,
)

/** A newest text that a device wrote which was removed since (SidecarProgramNotChecked). [texts] is empty where the person can't choose here. */
@Immutable
internal data class ProgramNotCheckedUi(
    // "" where none is known
    val deviceName: String = "",
    val texts: List<ProgramTextUi> = emptyList(),
)

/** One text the person can keep. Its name, description and plans are untrusted. */
@Immutable
internal data class ProgramTextUi(
    val version: String,
    val deviceName: String = "",
    val savedAtMillis: Long = 0,
    // the removed device's: kept, it is trusted again before it runs
    val notChecked: Boolean = false,
    val name: String = "",
    val description: String = "",
    val plans: List<ProgramTextPlanUi> = emptyList(),
)

@Immutable
internal data class ProgramTextPlanUi(val agent: String, val model: String)

/** An agent of the program or one its runs launched; its words are untrusted. */
@Immutable
internal data class ProgramNode(
    val name: String,
    val role: String = "",
    val model: String = "",
    val running: Boolean = false,
    val activityId: String = "",
    val place: ProgramPlaceUi? = null,
)

@Immutable
internal data class ProgramEdge(val from: String, val to: String, val launches: Boolean)

@Immutable
internal data class ProgramTimes(
    val key: String,
    val nextRunAtMillis: Long,
    val paused: Boolean,
    val monthSavingNanoUsd: Long,
    // what the person does something about before it runs again, an Sdk.SidecarSchedulePaused* value, "" for none known
    val pausedForId: String = "",
    // why the last run failed, or the last time had none: Sdk.SidecarScheduleFailed* and SidecarScheduleSkipped* values
    val failedId: String = "",
    val failedAtMillis: Long = 0,
    val skippedId: String = "",
    val skippedAtMillis: Long = 0,
    // the last run ended with its app
    val interrupted: Boolean = false,
    // the device that set it up and was removed since, which turned it off; "" for none
    val offDeviceId: String = "",
    val offDeviceName: String = "",
)

@Immutable
internal data class ProgramLink(
    val key: String,
    val host: String,
    val history: Boolean,
    val createdAtMillis: Long,
    // Sdk.SidecarShare* values: whom it was shared with, whom the network lets in now ("" for no one), and why it may not answer
    val audienceId: String,
    val audienceNowId: String,
    val warningId: String = "",
    // the device that changed it and was removed since, which shut it; "" for none
    val offDeviceId: String = "",
    val offDeviceName: String = "",
)

@Immutable
internal data class ProgramProblemUi(val key: String, val title: String, val reason: String, val runCount: Long)

@Immutable
internal data class ProgramModels(
    val version: String,
    val task: String,
    // of the whole choice, for the model list alone
    val pickId: String,
    val worker: String,
    val mentor: String,
    val fallback: String,
    // null where several attempts at once are no choice
    val parallelAttempts: Boolean?,
)

/** Whether each run is refined, by which model, and what that costs and shows a provider. */
@Immutable
internal data class ProgramRefineTerms(
    val on: Boolean,
    val model: String,
    val label: String,
    val disclosure: String,
    val termsId: String,
    val cost: String,
    val approval: String,
)

/** Who reviews what an agent sends, and what one check costs at most. */
@Immutable
internal data class ReviewerTerms(
    val name: String,
    val model: String,
    val label: String,
    // an Sdk.SidecarReviewer* value
    val reviewerId: String,
    val reviewerModel: String,
    val reviewerLabel: String,
    val sameFamily: Boolean,
    val checkNanoUsd: Long,
    val holdNanoUsd: Long,
)

@Immutable
internal data class ProgramRun(
    override val key: String,
    // untrusted
    val entry: String,
    val startedAtMillis: Long,
    val running: Boolean,
    val agentCount: Long,
    val status: WorkStatus,
    val spendNanoUsd: Long? = null,
    val refinedNanoUsd: Long? = null,
    val plainNanoUsd: Long = 0,
) : KitRowValue

/** The state of its template's check that needs the most, an Sdk.SidecarTemplateCheck* value, and the pull requests that wait. */
@Immutable
internal data class ProgramChecks(val worstId: String, val pulls: List<ProgramPull>)

@Immutable
internal data class ProgramPull(val name: String, val ci: String)

@Immutable
internal data class ProgramRunForm(
    val inputs: List<ProgramInputUi>,
    val dueAtMillis: Long,
    val dueFits: Boolean,
    val untrusted: Boolean,
    val canStart: Boolean,
    // where it can start, none where there is no choice, and the key of the chosen one: "" is this phone
    val places: List<ProgramRunPlace> = emptyList(),
    val placeKey: String = "",
    // the time it must end by can be set
    val canRunBy: Boolean = false,
)

/** One of the person's enclaves by its name, which is untrusted, or this phone. */
@Immutable
internal data class ProgramRunPlace(val key: String, val name: String, val here: Boolean = false)

/** Why a run didn't start, and what helps. What it names is untrusted. */
@Immutable
internal data class ProgramRunRefusal(
    // Sdk.SidecarProgramRunRefused* and SidecarProgramRunWay* values
    val reasonId: String,
    val wayId: String = "",
    val agent: String = "",
    val input: String = "",
    val model: String = "",
    val place: String = "",
    val disclosureId: String = "",
    // the page of the privacy tiers is what waits, in place of Disclosures
    val needsTiers: Boolean = false,
)

@Immutable
internal data class ProgramInputUi(val name: String, val prompt: String, val kindId: String, val value: String, val fits: Boolean)

/** Everything an agent is told, whole, with how many of its characters can't be seen. */
@Immutable
internal data class ProgramTrustAgent(
    val name: String,
    val role: String,
    val model: String,
    val instructions: String,
    val hiddenCount: Long,
)

internal fun programController(controller: SidecarProgramViewController) =
    object : KitController<SidecarProgramSnapshot, ProgramUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarProgramSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarProgramSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarProgramSnapshot, previous: ProgramUi?): ProgramUi {
            val runs = snapshot.runsList.rows(previous?.runs?.rows, snapshot.runs::get, SidecarProgramRun::toUi)
            return ProgramUi(
                programId = snapshot.programId,
                read = snapshot.read.toPage(),
                page = snapshot.page?.toUi(),
                // laid out again far less often than a status is heard
                graph = snapshot.graph?.let { graph -> previous?.graph?.takeIf { it.version == graph.version } ?: graph.toUi() },
                checks = snapshot.checks?.let { checks ->
                    ProgramChecks(
                        // the sdk puts what needs the most first
                        worstId = if (checks.rows.len() == 0L) "" else checks.rows.get(0).state,
                        pulls = listOfNotNull(checks.open, checks.changes).map { ProgramPull(it.name, it.ci) },
                    )
                },
                statusFailed = snapshot.statusFailed,
                runCount = snapshot.runCount,
                runs = snapshot.runsList.toWindow(runs, KitNewest.First, snapshot.version),
                makingId = snapshot.making,
                makingKey = snapshot.makingKey,
                failedId = snapshot.failed,
                sheetId = snapshot.sheet,
                form = snapshot.form?.let { form ->
                    ProgramRunForm(
                        inputs = sdkValues(form.inputs.len(), form.inputs::get) {
                            ProgramInputUi(it.name, it.prompt, it.kind, it.value, it.fits)
                        },
                        dueAtMillis = form.dueAtMillis,
                        dueFits = form.dueFits,
                        untrusted = form.untrusted,
                        canStart = form.canStart,
                        places = sdkValues(form.places.len(), form.places::get) { ProgramRunPlace(it.key, it.name, here = it.`this`) },
                        placeKey = form.placeKey,
                        canRunBy = form.canRunBy,
                    )
                },
                refusal = snapshot.refusal?.let {
                    ProgramRunRefusal(it.reasonId, it.wayId, it.agent, it.input, it.model, it.place, it.disclosureId, it.needsTiers)
                },
                review = snapshot.review.toUi(),
                trust = snapshot.trust?.let { agents ->
                    sdkValues(agents.len(), agents::get) {
                        ProgramTrustAgent(it.name, it.role, it.model, it.instructions, it.hiddenCount)
                    }
                },
                refine = snapshot.refine?.toUi(),
                startedRunId = snapshot.startedRunId,
                notifies = if (snapshot.canNotify) snapshot.notifies else null,
            )
        }
    }

private fun SidecarProgramPage.toUi() = ProgramPageUi(
    item = row.toItem(),
    description = description,
    isOwner = isOwner,
    trusted = trusted,
    nodes = sdkValues(nodes.len(), nodes::get) {
        ProgramNode(it.name, it.role, it.model, it.running, it.activity, it.place?.toUi())
    },
    edges = sdkValues(edges.len(), edges::get) { ProgramEdge(it.from, it.to, it.launches) },
    hereRunId = hereRunId,
    times = times?.let {
        ProgramTimes(
            it.key, it.nextRunAtMillis, it.paused, it.monthSavingNanoUsd,
            pausedForId = it.pausedFor,
            failedId = it.failed, failedAtMillis = it.failedAtMillis,
            skippedId = it.skipped, skippedAtMillis = it.skippedAtMillis,
            interrupted = it.interrupted,
            offDeviceId = it.offDeviceId, offDeviceName = it.offDeviceName,
        )
    },
    links = sdkValues(links.len(), links::get) {
        ProgramLink(it.key, it.host, it.history, it.createdAtMillis, it.audience, it.audienceNow, it.warning, it.offDeviceId, it.offDeviceName)
    },
    problems = sdkValues(problems.len(), problems::get) { ProgramProblemUi(it.key, it.title, it.reason, it.runCount) },
    models = models?.let {
        ProgramModels(it.version, it.task, it.pick, it.worker, it.mentor, it.fallback, if (it.hasAttempts) it.parallelAttempts else null)
    },
    refine = refine?.toUi(),
    reviewer = reviewer?.toUi(),
    deadlineSeconds = deadlineSeconds,
    itemDeadlineSeconds = itemDeadlineSeconds,
    canRun = canRun,
    canStop = canStop,
    canExport = canExport,
    canShare = canShare,
    canSchedule = canSchedule,
    canUnschedule = canUnschedule,
    canTrust = canTrust,
    canRefine = canRefine,
    updateVersion = updateVersion,
    updateIsProposal = updateIsProposal,
    canSetDrafts = canSetDrafts,
    importName = importName,
    partial = partial,
    notChecked = notChecked?.let { off ->
        val texts = off.texts
        ProgramNotCheckedUi(
            off.deviceName,
            sdkValues(texts.len(), texts::get) { text ->
                val plans = text.plans
                ProgramTextUi(
                    text.version, text.deviceName, text.savedAtMillis, text.notChecked, text.name, text.description,
                    sdkValues(plans.len(), plans::get) { ProgramTextPlanUi(it.agent, it.model) },
                )
            },
        )
    },
)

private fun SidecarProgramRefine.toUi() = ProgramRefineTerms(on, model, label, disclosure, terms, cost, approval)

internal fun SidecarProgramReviewAgent.toUi() = ReviewerTerms(
    name = name,
    model = model,
    label = label,
    reviewerId = reviewer,
    reviewerModel = reviewerModel,
    reviewerLabel = reviewerLabel,
    sameFamily = sameFamily,
    checkNanoUsd = checkNanoUsd,
    holdNanoUsd = holdNanoUsd,
)

private fun SidecarProgramRun.toUi() = ProgramRun(
    key = key,
    entry = entry,
    startedAtMillis = startedAtMillis,
    running = running,
    agentCount = agentCount,
    status = status.toWork(),
    spendNanoUsd = if (hasSpend) spendNanoUsd else null,
    refinedNanoUsd = if (hasRefined) refinedNanoUsd else null,
    plainNanoUsd = plainNanoUsd,
)
