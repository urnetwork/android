package com.bringyour.network.ui.bot.intent

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarAgentApprovalRow
import com.bringyour.sdk.SidecarAgentSettingsSnapshot

/*
 * Settings > Agents (DESIGN-UI T72) as the sdk's controller has it, in plain
 * values read once off the main thread.
 */

@Immutable
internal data class AgentSettingsUi(
    val read: PageRead = PageRead(kitShown("loading", "", false)),
    val canChange: Boolean = false,
    val instructionsByteCount: Long = 0,
    val instructionsChangedMillis: Long = 0,
    // Sdk.SidecarAgentHedge* and Sdk.SidecarAgentWhenBusy*, "" for one this version does not know
    val hedge: String = "",
    val whenBusy: String = "",
    // 0 for limits this version does not know
    val defaultMinutes: Long = 0,
    val proposalCapMinutes: Long = 0,
    val notifyFirstPass: Boolean = false,
    val digestRead: PageRead = PageRead(kitShown("loading", "", false)),
    val digest: AgentDigestUi = AgentDigestUi(),
    val approvalsRead: PageRead = PageRead(kitShown("loading", "", false)),
    val approvals: List<AgentApprovalUi> = emptyList(),
    val moreApprovals: Boolean = false,
    val foldersRead: PageRead = PageRead(kitShown("loading", "", false)),
    val folders: List<AgentFolderUi> = emptyList(),
    val moreFolders: Boolean = false,
    val review: AgentReviewUi? = null,
    val undoSetting: String = "",
    // a Sdk.SidecarAgentSetting* value and why its last change was not kept
    val errorSetting: String = "",
    val errorId: String = "",
)

/** The weekly digest, at a time of this device. 0 is Sunday. */
@Immutable
internal data class AgentDigestUi(val on: Boolean = false, val day: Int = 0, val hour: Int = 0, val minute: Int = 0)

@Immutable
internal data class AgentApprovalUi(
    val key: String,
    val repository: String,
    val destination: String,
    val target: String,
    val practice: String,
    val standing: Boolean,
)

@Immutable
internal data class AgentFolderUi(val path: String, val state: String, val fileCount: Long, val repositoryCount: Long, val warning: String)

/** A question the controller asks before a change that costs money or can't be given back here. */
@Immutable
internal data class AgentReviewUi(val revision: String, val kind: String, val approval: AgentApprovalUi?, val path: String)

internal fun agentSettingsUi(snapshot: SidecarAgentSettingsSnapshot): AgentSettingsUi = AgentSettingsUi(
    read = snapshot.read.toPage(),
    canChange = snapshot.canChange,
    instructionsByteCount = snapshot.instructionsByteCount,
    instructionsChangedMillis = snapshot.instructionsChangedMillis,
    hedge = snapshot.hedge,
    whenBusy = snapshot.whenBusy,
    defaultMinutes = snapshot.defaultMinutes,
    proposalCapMinutes = snapshot.proposalCapMinutes,
    notifyFirstPass = snapshot.notifyFirstPass,
    digestRead = snapshot.digestRead.toPage(),
    digest = AgentDigestUi(snapshot.digestOn, snapshot.digestDay.toInt(), snapshot.digestHour.toInt(), snapshot.digestMinute.toInt()),
    approvalsRead = snapshot.approvalsRead.toPage(),
    approvals = sdkValues(snapshot.approvals.len(), snapshot.approvals::get, ::approvalUi),
    moreApprovals = snapshot.moreApprovals,
    foldersRead = snapshot.foldersRead.toPage(),
    folders = sdkValues(snapshot.folders.len(), snapshot.folders::get) {
        AgentFolderUi(it.path, it.state, it.fileCount, it.repositoryCount, it.warning)
    },
    moreFolders = snapshot.moreFolders,
    review = snapshot.review?.let { AgentReviewUi(it.revision, it.kind, it.approval?.let(::approvalUi), it.path) },
    undoSetting = snapshot.undoSetting,
    errorSetting = snapshot.errorSetting,
    errorId = snapshot.errorId,
)

private fun approvalUi(row: SidecarAgentApprovalRow) =
    AgentApprovalUi(row.key, row.repository, row.destination, row.target, row.practice, row.standing)
