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
import com.bringyour.sdk.Sdk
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
) : KitRowValue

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
    // the person saw another number on the device: the page only warns
    val mismatch: Boolean,
    // no app can refuse a device yet
    val canRefuse: Boolean,
    val sending: Boolean,
    val error: TeamRefusal?,
    // what the code served to a browser can do, an approval's note and its English; "" for any other device.
    // Nothing can be approved until the page says that it shows it
    val browserNoteId: String = "",
    val browserNoteText: String = "",
)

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
                    TeamWaitingRequest(
                        id = it.id,
                        device = teamWaitingDevice(it.row),
                        safetyNumber = sdkValues(it.safetyNumber.len(), it.safetyNumber::get) { group -> group },
                        canApprove = it.canApprove,
                        readsId = it.readsId,
                        mismatch = it.stateId == Sdk.SidecarTeamStepMismatch,
                        canRefuse = snapshot.refuseReasonId.isEmpty(),
                        sending = it.stateId == Sdk.SidecarTeamStepSending,
                        error = teamRefusal(it.errorId, it.errorMessage),
                        browserNoteId = it.browserNoteId,
                        browserNoteText = it.browserNoteText,
                    )
                },
                opening = snapshot.opening?.toPage(),
                approvedId = snapshot.approvedId,
            )
        }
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
)
