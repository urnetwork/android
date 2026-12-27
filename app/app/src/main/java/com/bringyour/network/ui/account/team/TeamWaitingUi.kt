package com.bringyour.network.ui.account.team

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
import com.bringyour.network.ui.settings.approvals.ApprovalField
import com.bringyour.network.ui.settings.approvals.ApprovalNote
import com.bringyour.network.ui.settings.approvals.ApprovalValue
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamWaitingRequest
import com.bringyour.sdk.SidecarTeamWaitingRow
import com.bringyour.sdk.SidecarTeamWaitingSnapshot
import com.bringyour.sdk.SidecarTeamWaitingViewController

/** The devices that wait to be let in (TM3, sidecar_team_waiting_view_controller.go). */
@Immutable
internal data class TeamWaitingUi(
    val read: PageRead,
    val devices: KitWindow<TeamWaitingDevice>,
    // the one the person opened
    val request: TeamWaitingRequest? = null,
    // the read that finds the device a page was opened for; null once its request is there
    val opening: PageRead? = null,
    // an Sdk.SidecarTeamApproved*, "" for no approval yet
    val approvedId: String = "",
    // the last request was refused, until the next one opens
    val refused: Boolean = false,
)

@Immutable
internal data class TeamWaitingDevice(
    // its request's id
    override val key: String,
    val memberId: String,
    val memberEmail: String,
    val mine: Boolean,
    val raisedMillis: Long,
    val signatures: Long,
    val signaturesNeeded: Long,
    // "" where the person may approve it
    val reasonId: String,
    val browser: Boolean = false,
    // the first device of somebody whom this device invited: a yes lets them into the Team too, as [givesRoleId],
    // unless they are in it
    val invited: Boolean = false,
    val invitedEmail: String = "",
    val givesRoleId: String = "",
    val inTeam: Boolean = false,
) : KitRowValue {
    val letsPersonIn: Boolean get() = invited && !inTeam
}

/** The open request of one device. */
@Immutable
internal data class TeamWaitingRequest(
    // what an action names
    val id: Long,
    val device: TeamWaitingDevice,
    // the groups of five digits, none where no number is known
    val safetyNumber: List<String>,
    val canApprove: Boolean,
    // an Sdk.SidecarTeamDeviceReads*, "" for a colleague's
    val readsId: String,
    // the person saw another number on the device: the page warns, and doesn't offer to approve it any more
    val mismatch: Boolean,
    val canRefuse: Boolean,
    // what is sent, or what failed, is the refusal where [refusing], else the approval
    val sending: Boolean,
    val error: TeamRefusal?,
    // what the code served to a browser can do, an approval's note and its English; "" for any other device.
    // Nothing can be approved until the page says that it shows it
    val browserNoteId: String = "",
    val browserNoteText: String = "",
    // which browsers letting this one in signs out, a sentence and a line for each of several; null for none.
    // Nothing can be approved before it is shown either
    val signsOut: TeamSignsOut? = null,
    val refusing: Boolean = false,
    // whether to refuse it is asked
    val asksRefusal: Boolean = false,
    // why it can't be refused here, an Sdk.SidecarTeamWaiting* or SidecarTeamNot*, "" where it can
    val refuseReasonId: String = "",
)

/** What a yes signs out besides: [note] is an approval's, and [browsers] are its lines where there are several. */
@Immutable
internal data class TeamSignsOut(val note: ApprovalNote, val browsers: List<ApprovalField>)

internal fun teamWaitingController(controller: SidecarTeamWaitingViewController) =
    object : KitController<SidecarTeamWaitingSnapshot, TeamWaitingUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamWaitingSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTeamWaitingSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamWaitingSnapshot, previous: TeamWaitingUi?): TeamWaitingUi {
            val rows = snapshot.list.rows(previous?.devices?.rows, snapshot.rows::get, ::teamWaitingDevice)
            return TeamWaitingUi(
                read = snapshot.read.toPage(),
                devices = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                request = snapshot.request?.let {
                    val asksRefusal = it.stateId == Sdk.SidecarTeamStepRefuse
                    TeamWaitingRequest(
                        id = it.id,
                        device = teamWaitingDevice(it.row),
                        safetyNumber = sdkValues(it.safetyNumber.len(), it.safetyNumber::get) { group -> group },
                        canApprove = it.canApprove,
                        readsId = it.readsId,
                        // the question and a refusal that failed stand in the state's place, over the same warning
                        mismatch = it.stateId == Sdk.SidecarTeamStepMismatch ||
                            (asksRefusal || it.refusing) && previous?.request?.let { last -> last.id == it.id && last.mismatch } == true,
                        canRefuse = it.canRefuse,
                        sending = it.stateId == Sdk.SidecarTeamStepSending,
                        error = teamRefusal(it.errorId, it.errorMessage),
                        browserNoteId = it.browserNoteId,
                        browserNoteText = it.browserNoteText,
                        signsOut = teamSignsOut(it),
                        refusing = it.refusing,
                        asksRefusal = asksRefusal,
                        refuseReasonId = snapshot.refuseReasonId,
                    )
                },
                opening = snapshot.opening?.toPage(),
                approvedId = snapshot.approvedId,
                refused = snapshot.refused,
            )
        }
    }

private fun teamSignsOut(request: SidecarTeamWaitingRequest): TeamSignsOut? {
    if (request.signsOutNoteId.isEmpty()) return null
    val browsers = request.signsOutBrowsers.let { list ->
        sdkValues(list.len(), list::get) {
            listOf(
                ApprovalValue("device", Sdk.SidecarApprovalValueDevice, it.name),
                ApprovalValue("day", Sdk.SidecarApprovalValueDay, number = it.lastUseMillis),
            )
        }
    }
    val one = browsers.singleOrNull()
    val values = one ?: listOf(
        ApprovalValue("count", Sdk.SidecarApprovalValueCount, number = browsers.size.toLong()),
        ApprovalValue("days", Sdk.SidecarApprovalValueCount, number = request.signsOutDays),
    )
    return TeamSignsOut(
        ApprovalNote(request.signsOutNoteText, request.signsOutNoteId, values = values),
        if (one != null) emptyList() else browsers.map { ApprovalField(Sdk.SidecarApprovalFieldSignsOut, "", values = it) },
    )
}

private fun teamWaitingDevice(row: SidecarTeamWaitingRow) = TeamWaitingDevice(
    key = row.key,
    memberId = row.memberId,
    memberEmail = row.memberEmail,
    mine = row.mine,
    raisedMillis = row.raisedMillis,
    signatures = row.signatureCount,
    signaturesNeeded = row.signaturesNeeded,
    reasonId = row.reasonId,
    browser = row.browser,
    invited = row.invited,
    invitedEmail = row.invitedEmail,
    givesRoleId = row.givesRoleId,
    inTeam = row.inTeam,
)
