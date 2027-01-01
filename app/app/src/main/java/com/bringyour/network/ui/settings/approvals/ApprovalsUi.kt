package com.bringyour.network.ui.settings.approvals

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarApprovalDetail
import com.bringyour.sdk.SidecarApprovalRow
import com.bringyour.sdk.SidecarApprovalsSnapshot
import com.bringyour.sdk.SidecarApprovalsViewController
import com.bringyour.sdk.SidecarThreadApprovalView
import com.bringyour.network.ui.bot.review.ApprovalFiles
import com.bringyour.network.ui.bot.review.approvalFiles

/** Settings > Pending approvals (sdk, sidecar_approvals_view_controller.go). */
@Immutable
internal data class ApprovalsUi(
    val read: PageRead,
    val rows: KitWindow<ApprovalRow>,
    val detail: ApprovalDetail? = null,
    // why the item that was open closed by itself, an Sdk.SidecarApprovalsClosed*
    val closedId: String = "",
    // the decision that is out, "" for none
    val decidingId: String = "",
    // what came of the last one, an Sdk.SidecarApprovalsOutcome*
    val outcomeId: String = "",
    // an Sdk.SidecarVault* or Sdk.SidecarStorage* that a refused one waits for, "" for none
    val outcomeReasonId: String = "",
    // why the person's check did not pass, an Sdk.SidecarPresenceKey*
    val outcomePresenceId: String = "",
    // where the answer to an alarm would lose files: nothing was signed, and the removal of this device shows them and asks
    val outcomeAlarmId: String = "",
    val outcomeDeviceKey: String = "",
    // the answers of the person's own sessions that wait for their OK to go to a teammate
    val answers: List<ApprovalAnswer> = emptyList(),
)

/** An answer that waits: the person reads it whole on its session's own page, and sends it or keeps it there. */
@Immutable
internal data class ApprovalAnswer(val id: String, val agentName: String, val personName: String)

@Immutable
internal data class ApprovalRow(
    override val key: String,
    // an Sdk.SidecarApprovalKind*, and a request's act
    val kindId: String,
    val actionId: String,
    val deviceName: String = "",
    val atMillis: Long = 0,
    val eventCount: Long = 0,
    val refused: Boolean = false,
    // nobody waits for it any more
    val retired: Boolean = false,
    // what it is about, in somebody's own words: a record's name, an address
    val subject: String = "",
) : KitRowValue

/** One item whole, as a decision signs it. */
@Immutable
internal data class ApprovalDetail(
    // what a decision names, so that it is of what the person read
    val version: Long,
    val key: String,
    val kindId: String,
    val actionId: String = "",
    val approvalId: String = "",
    // the first device of somebody whom this device invited: a yes lets them into the Team too, as [givesRoleId],
    // unless they are in it
    val invited: Boolean = false,
    val invitedEmail: String = "",
    val givesRoleId: String = "",
    val inTeam: Boolean = false,
    val deviceName: String = "",
    val deviceId: String = "",
    val memberId: String = "",
    // what a device that asks to be let in says of itself, which nobody checked: its name, and whose it is
    val claimedDeviceName: String = "",
    val claimedMemberEmail: String = "",
    val claimedMemberMine: Boolean = false,
    val atMillis: Long = 0,
    // lines of digit groups, "" for none
    val safetyNumber: String = "",
    // the core's own rendering of the act, with what an agent wrote in it: shown, never followed
    val text: String = "",
    val useCount: Long = 0,
    val template: Boolean = false,
    // the device that asked no longer waits for it: an approval does nothing and comes back as ended, a denial clears it
    val retired: Boolean = false,
    // why this device can't sign it, so another of the person's decides: an Sdk.SidecarPresenceKey*, "" where it can
    val elsewhereId: String = "",
    // what it says beside its text
    val page: ApprovalPage = ApprovalPage(),
    val events: List<ApprovalEvent> = emptyList(),
    val onCount: Long = 0,
    val devices: List<ApprovalOldDevice> = emptyList(),
    // what a teammate asks for, null for every other item
    val access: ApprovalAccess? = null,
    // which of the person's agents a teammate asks to use, null for every other item
    val agent: ApprovalAgent? = null,
    val asksPresence: Boolean = false,
    // a device is let in only once the person says they compared its number
    val asksCompare: Boolean = false,
    val compared: Boolean = false,
    // a message to support's files, each of which is seen before a yes
    val files: ApprovalFiles? = null,
    // this device takes an approval of it, and whether it does as it stands
    val offersApprove: Boolean = false,
    val canApprove: Boolean = false,
    val canDeny: Boolean = false,
    val canRevoke: Boolean = false,
    // revoking it signs the device's app out of URnetwork too
    val signOutHintId: String = "",
    val mailSession: Boolean = false,
) {
    /** A device that waits to be let in, whose request has a page of its own. */
    val refusedOnItsPage: Boolean get() = kindId == Sdk.SidecarApprovalKindAdmission && approvalId.isNotEmpty() && deviceId.isNotEmpty()

    val letsPersonIn: Boolean get() = invited && !inTeam

    /** This device has a decision to offer. */
    val decides: Boolean get() = offersApprove || canDeny || canRevoke

    /**
     * What the item asks, whole, to tell one that changed from one that the person
     * only answered on: neither an event they switched, a number they compared nor
     * a time they chose makes it another request, though each makes another version. Neither does the mark that nobody waits any more.
     */
    val asked: String
        get() = listOf(key, kindId, actionId, mailSession, deviceName, memberId, claimedDeviceName, claimedMemberEmail, claimedMemberMine, invited, invitedEmail, givesRoleId, inTeam, safetyNumber, text, useCount, template, page, events.map { it.copy(on = true) }, devices, access?.asked, agent)
            .joinToString("\n")
}

/** An event of a calendar write. */
@Immutable
internal data class ApprovalEvent(
    val index: Long,
    val on: Boolean,
    val operationId: String,
    val title: String,
    val fields: List<ApprovalField>,
    val warnings: List<ApprovalNote> = emptyList(),
)

/** One of the old browser devices a cleanup removes. */
@Immutable
internal data class ApprovalOldDevice(val deviceId: String, val memberId: String, val admittedAtMillis: Long)

internal fun approvalsController(controller: SidecarApprovalsViewController) =
    object : KitController<SidecarApprovalsSnapshot, ApprovalsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarApprovalsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarApprovalsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarApprovalsSnapshot, previous: ApprovalsUi?): ApprovalsUi {
            val rows = snapshot.list.rows(previous?.rows?.rows, snapshot.rows::get, ::approvalRow)
            return ApprovalsUi(
                read = snapshot.read.toPage(),
                rows = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                detail = snapshot.detail?.let { detail ->
                    previous?.detail?.takeIf { it.version == detail.version } ?: approvalDetail(detail)
                },
                closedId = snapshot.closedId,
                decidingId = snapshot.decidingId,
                outcomeId = snapshot.outcomeId,
                outcomeReasonId = snapshot.outcomeReasonId,
                outcomePresenceId = snapshot.outcomePresenceId,
                outcomeAlarmId = snapshot.outcomeAlarmId,
                outcomeDeviceKey = snapshot.outcomeDeviceKey,
                answers = sdkValues(snapshot.answers.len(), snapshot.answers::get) { ApprovalAnswer(it.id, it.agentName, it.personName) },
            )
        }
    }

private fun approvalRow(row: SidecarApprovalRow) = ApprovalRow(
    key = row.key,
    kindId = row.kindId,
    actionId = row.actionId,
    deviceName = row.deviceName,
    atMillis = row.atMillis,
    eventCount = row.eventCount,
    refused = row.refused,
    retired = row.retired,
    subject = row.subject,
)

private fun approvalDetail(detail: SidecarApprovalDetail) = ApprovalDetail(
    version = detail.version,
    key = detail.key,
    kindId = detail.kindId,
    actionId = detail.actionId,
    approvalId = detail.approvalId,
    invited = detail.invited,
    invitedEmail = detail.invitedEmail,
    givesRoleId = detail.givesRoleId,
    inTeam = detail.inTeam,
    deviceName = detail.deviceName,
    deviceId = detail.deviceId,
    memberId = detail.memberId,
    claimedDeviceName = detail.claimedDeviceName,
    claimedMemberEmail = detail.claimedMemberEmail,
    claimedMemberMine = detail.claimedMemberMine,
    atMillis = detail.atMillis,
    safetyNumber = detail.safetyNumber,
    text = detail.text,
    useCount = detail.useCount,
    template = detail.template,
    retired = detail.retired,
    elsewhereId = detail.elsewhereId,
    page = approvalPage(detail),
    files = approvalFiles(detail.files),
    events = sdkValues(detail.events.len(), detail.events::get) { event ->
        ApprovalEvent(
            index = event.index,
            on = event.on,
            operationId = event.operationId,
            title = event.title,
            fields = event.fields.fields(),
            warnings = event.warnings.notes(),
        )
    },
    onCount = detail.onCount,
    access = detail.access?.let(::approvalAccess),
    agent = detail.agent?.let(::approvalAgent),
    devices = sdkValues(detail.workers.len(), detail.workers::get) { device ->
        ApprovalOldDevice(device.deviceId, device.memberId, device.admittedAtMillis)
    },
    asksPresence = detail.asksPresence,
    asksCompare = detail.asksCompare,
    compared = detail.compared,
    // a reason keeps Approve away, one that this build has no words for too
    mailSession = detail.mailSession,
    offersApprove = detail.offersApprove && detail.reasons.len() == 0L,
    canApprove = detail.canApprove && detail.reasons.len() == 0L,
    canDeny = detail.canDeny,
    canRevoke = detail.canRevoke,
    signOutHintId = detail.signOutHintId,
)

/** What an item says beside its text, in the ids that this build has words for (ApprovalParts). */
internal fun approvalPage(detail: SidecarApprovalDetail) = ApprovalPage(
    worded = detail.worded,
    meanings = detail.meanings.notes(),
    fields = detail.fields.fields(),
    warnings = detail.warnings.notes(),
    reasons = detail.reasons.notes(),
    instead = detail.instead?.note(),
    support = detail.supportFields.fields(),
)

/** The same of a request as a run's thread has it. */
internal fun approvalPage(approval: SidecarThreadApprovalView) = ApprovalPage(
    worded = approval.worded,
    meanings = approval.meanings.notes(),
    fields = approval.fields.fields(),
    warnings = approval.warnings.notes(),
    reasons = approval.reasons.notes(),
    support = approval.supportFields.fields(),
)
