package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.SidecarProgramBudget
import com.bringyour.sdk.SidecarProgramImport
import com.bringyour.sdk.SidecarProgramImportAgent
import com.bringyour.sdk.SidecarProgramImportSnapshot
import com.bringyour.sdk.SidecarProgramImportViewController

/** T17: a program from a file, read before anything of it is added (sdk, sidecar_program_import_view_controller.go). */
@Immutable
internal data class ImportUi(
    val review: ReviewUi = ReviewUi(),
    val file: ImportFile? = null,
    // the file is a skill or a pack, which T56 opens by this digest
    val packSha256: String = "",
    // the program that was added
    val programId: String = "",
    // no document is picked, or its copy went away with the app
    val unpicked: Boolean = false,
    // the document that was picked can't be read, before the sdk had it
    val failed: Boolean = false,
)

/** What the file holds; its words are untrusted. */
@Immutable
internal data class ImportFile(
    val name: String,
    val description: String,
    val templateOrigin: String,
    val sha256: String,
    // those that need a model first
    val agents: List<ImportAgent>,
    val models: List<String>,
    // the schedule the file names, null for none: it arrives off
    val trigger: String?,
    // the history the file carries, null for none: it stays in the file
    val historyByteCount: Long?,
)

@Immutable
internal data class ImportAgent(
    val name: String,
    val role: String,
    val model: String,
    val needsModel: Boolean,
    val needsPlan: Boolean,
    val chosenModel: String,
    // an Sdk.SidecarImport* value, and the core's words for it
    val checkId: String,
    val checkText: String,
    val disclosureId: String,
    val profile: String,
    val fileProfile: String,
    val tools: List<String>,
    val profileTools: Boolean,
    val droppedTools: List<String>,
    val fileBudget: ImportBudget?,
    val budget: ImportBudget?,
    val budgetLowered: Boolean,
)

/** The most an agent may spend; 0 for no limit of that kind. */
@Immutable
internal data class ImportBudget(val runNanoUsd: Long, val dayNanoUsd: Long, val monthNanoUsd: Long)

internal fun importController(controller: SidecarProgramImportViewController) =
    object : KitController<SidecarProgramImportSnapshot, ImportUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarProgramImportSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarProgramImportSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarProgramImportSnapshot, previous: ImportUi?) = ImportUi(
            review = snapshot.review.toUi(),
            file = snapshot.getImport()?.toUi(),
            packSha256 = snapshot.packSha256,
            programId = snapshot.programId,
        )
    }

private fun SidecarProgramImport.toUi() = ImportFile(
    name = name,
    description = description,
    templateOrigin = templateOrigin,
    sha256 = sha256,
    agents = sdkValues(agents.len(), agents::get, SidecarProgramImportAgent::toUi),
    models = models.strings(),
    trigger = if (hasSchedule) trigger else null,
    historyByteCount = if (hasHistory) historyByteCount else null,
)

private fun SidecarProgramImportAgent.toUi() = ImportAgent(
    name = name,
    role = role,
    model = model,
    needsModel = needsModel,
    needsPlan = needsPlan,
    chosenModel = chosenModel,
    checkId = check,
    checkText = checkText,
    disclosureId = disclosureId,
    profile = profile,
    fileProfile = fileProfile,
    tools = tools.strings(),
    profileTools = profileTools,
    droppedTools = droppedTools.strings(),
    fileBudget = fileBudget?.toUi(),
    budget = budget?.toUi(),
    budgetLowered = budgetLowered,
)

private fun SidecarProgramBudget.toUi() = ImportBudget(runNanoUsd, dayNanoUsd, monthNanoUsd)
