package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarProgramArchiveSnapshot
import com.bringyour.sdk.SidecarProgramArchiveViewController
import com.bringyour.sdk.SidecarProgramContents
import com.bringyour.sdk.SidecarProgramCount
import com.bringyour.sdk.SidecarProgramCountList
import com.bringyour.sdk.SidecarProgramProposal
import com.bringyour.sdk.SidecarProposalAgent

/** Whether the written file is where the person said. */
internal enum class ArchivePlace { Placing, Placed, Failed }

/** T15 and T16: a program leaves this network, as a file or over a link (sdk, sidecar_program_archive_view_controller.go). */
@Immutable
internal data class ArchiveUi(
    // the whole program, else a smaller one for the goal
    val forGoal: Boolean = false,
    val goal: String = "",
    val allowHistory: Boolean = false,
    // the review of the model that makes the smaller one, and what it says
    val editor: ReviewUi = ReviewUi(),
    val editorTerms: EditorTerms? = null,
    val proposal: Proposal? = null,
    val deciding: Boolean = false,
    // an Sdk.SidecarReviewProblem* value
    val proposalProblemId: String = "",
    val history: Boolean = false,
    // of a share: whom its link is asked for, and whom the network lets it be for, as Sdk.SidecarShare* values; "" and none
    // where the review names someone that this version has no word for
    val audienceId: String = "",
    val audienceIds: List<String> = emptyList(),
    // of an import that is shared: what the person says it does, by how many characters that is too long, and whether it is asked
    val takesDescription: Boolean = false,
    val description: String = "",
    val descriptionOverCount: Long = 0,
    // the review of what leaves, and what does
    val review: ReviewUi = ReviewUi(),
    val contents: ArchiveContents? = null,
    // 0 before the file was written
    val writtenByteCount: Long = 0,
    // of the written file, which goes where the person said
    val place: ArchivePlace = ArchivePlace.Placed,
) {
    /** The part of the page that shows now. */
    val step: ArchiveStep
        get() = when {
            contents != null && (forGoal || sent) -> ArchiveStep.Contents
            !forGoal -> ArchiveStep.Choices
            proposal != null -> ArchiveStep.Proposal
            editorTerms != null -> ArchiveStep.Editor
            else -> ArchiveStep.Choices
        }

    /** The act was sent, so nothing it was asked with can change. */
    private val sent get() = review.stageId == Sdk.SidecarReviewStagePending || review.stageId == Sdk.SidecarReviewStageDone

    /** Whether Back leaves the page, instead of going to the step before. */
    val leaves get() = !forGoal || step == ArchiveStep.Choices || review.stageId == Sdk.SidecarReviewStageDone

    /** Whether the person still says whom the link is for. */
    val picksAudience get() = !sent && 1 < audienceIds.size

    /** Whom a share's link is for, as the review that is shown says. */
    val linkFor get() = linkFor(contents?.audienceId)
}

/**
 * The steps of T15 and T16. The whole program is reviewed as the page opens, so
 * what leaves stands under its choices and changes with them; a smaller program
 * takes each step in turn.
 */
internal enum class ArchiveStep { Choices, Editor, Proposal, Contents }

/**
 * Whom a program's link is for. Unsaid before a review has said it, and for a
 * word that a later core may say: the page then claims nothing of who can read
 * the program, and makes no link.
 */
internal enum class LinkFor { Unsaid, Members, AnyAccount }

internal fun linkFor(audienceId: String?): LinkFor = when (audienceId) {
    Sdk.SidecarShareTeam -> LinkFor.Members
    Sdk.SidecarShareAnyone -> LinkFor.AnyAccount
    else -> LinkFor.Unsaid
}

/** Untrusted: the goal as it will be sent, and the model it goes to. */
@Immutable
internal data class EditorTerms(val goal: String, val model: String, val allowHistory: Boolean)

/** A smaller program as a model wrote it, so untrusted. [version] goes with every decision on it. */
@Immutable
internal data class Proposal(
    val version: Long,
    val name: String,
    val description: String,
    val goal: String,
    val model: String,
    val untrusted: Boolean,
    val agents: List<ProposalAgent>,
    val edges: List<ProgramEdge>,
    val citations: List<Citation>,
    val canAccept: Boolean,
    val accepted: Boolean,
)

@Immutable
internal data class ProposalAgent(
    val name: String,
    val role: String,
    val model: String,
    val profile: String,
    val instructions: String,
    val hiddenCount: Int,
    // null for one that did not change
    val diff: List<DiffLine>?,
    val leftOut: Boolean,
    val needsPlan: Boolean,
    val planAccepted: Boolean,
)

/** One line of a change; [kindId] is an Sdk.SidecarDiff* value, and a fold counts the lines it stands for. */
@Immutable
internal data class DiffLine(val kindId: String, val text: String, val count: Int)

@Immutable
internal data class Citation(val key: String, val agent: String, val included: Boolean)

/** All of what leaves. */
@Immutable
internal data class ArchiveContents(
    val name: String,
    val description: String,
    val goal: String,
    val agents: List<Pair<String, String>>,
    val history: Boolean,
    // the core's id of a kind, and how many
    val counts: List<Pair<String, Long>>,
    val binary: List<ArchiveBinary>,
    // what the scans took out, by rule
    val removed: List<Pair<String, Long>>,
    val removedCount: Long,
    val byteCount: Long,
    // of a share: Sdk.SidecarShare* values
    val audienceId: String,
    val link: String,
    val warningId: String,
    val untilIndexer: Boolean,
    val lines: List<String>,
    val servers: List<ArchiveServer>,
)

/** A file that no scan can read. */
@Immutable
internal data class ArchiveBinary(val key: String, val type: String, val byteCount: Long, val included: Boolean)

@Immutable
internal data class ArchiveServer(val key: String, val name: String, val enclave: Boolean)

internal fun archiveController(controller: SidecarProgramArchiveViewController) =
    object : KitController<SidecarProgramArchiveSnapshot, ArchiveUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarProgramArchiveSnapshot? =
            controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarProgramArchiveSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarProgramArchiveSnapshot, previous: ArchiveUi?) = ArchiveUi(
            forGoal = snapshot.forGoal,
            goal = snapshot.goal,
            allowHistory = snapshot.allowHistory,
            editor = snapshot.editor.toUi(),
            editorTerms = snapshot.editorTerms?.let { EditorTerms(it.goal, it.model, it.allowHistory) },
            proposal = snapshot.proposal?.toUi(previous?.proposal),
            deciding = snapshot.deciding,
            proposalProblemId = snapshot.proposalProblem,
            history = snapshot.history,
            audienceId = snapshot.audience,
            audienceIds = snapshot.audiences.strings(),
            takesDescription = snapshot.takesDescription,
            description = snapshot.description,
            descriptionOverCount = snapshot.descriptionOverCount,
            review = snapshot.review.toUi(),
            contents = snapshot.contents?.toUi(),
            writtenByteCount = snapshot.writtenByteCount,
        )
    }

// a choice made on a proposal keeps its version: the agents' texts are the same then, and are not copied again
private fun SidecarProgramProposal.toUi(previous: Proposal?) = Proposal(
    version = version,
    name = name,
    description = description,
    goal = goal,
    model = model,
    untrusted = untrusted,
    agents = previous?.takeIf { it.version == version }?.agents?.mapIndexed { i, held -> held.copy(planAccepted = agents.get(i.toLong()).planAccepted) }
        ?: sdkValues(agents.len(), agents::get, SidecarProposalAgent::toUi),
    edges = sdkValues(edges.len(), edges::get) { ProgramEdge(it.from, it.to, it.launches) },
    citations = sdkValues(citations.len(), citations::get) { Citation(it.key, it.agent, it.included) },
    canAccept = canAccept,
    accepted = accepted,
)

private fun SidecarProposalAgent.toUi() = ProposalAgent(
    name = name,
    role = role,
    model = model,
    profile = profile,
    instructions = instructions,
    hiddenCount = hiddenCount.toInt(),
    diff = diff?.toUi(),
    leftOut = leftOut,
    needsPlan = needsPlan,
    planAccepted = planAccepted,
)

private fun SidecarProgramContents.toUi() = ArchiveContents(
    name = name,
    description = description,
    goal = goal,
    agents = sdkValues(agents.len(), agents::get) { it.name to it.model },
    history = history,
    counts = counts.toUi(),
    binary = sdkValues(binary.len(), binary::get) { ArchiveBinary(it.key, it.type, it.byteCount, it.included) },
    removed = removed.toUi(),
    removedCount = removedCount,
    byteCount = byteCount,
    audienceId = audience,
    link = link,
    warningId = warning,
    untilIndexer = untilIndexer,
    lines = lines.strings(),
    servers = sdkValues(servers.len(), servers::get) { ArchiveServer(it.key, it.name, it.enclave) },
)

private fun SidecarProgramCountList.toUi(): List<Pair<String, Long>> = sdkValues(len(), this::get) { it: SidecarProgramCount -> it.id to it.count }
