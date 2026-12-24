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
import com.bringyour.sdk.SidecarApprovalFieldList
import com.bringyour.sdk.SidecarApprovalRow
import com.bringyour.sdk.SidecarApprovalsSnapshot
import com.bringyour.sdk.SidecarApprovalsViewController
import com.bringyour.sdk.StringList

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
    val outcomeText: String = "",
)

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
    val deviceName: String = "",
    val deviceId: String = "",
    val memberId: String = "",
    val atMillis: Long = 0,
    // lines of digit groups, "" for none
    val safetyNumber: String = "",
    // the core's own rendering of the act, with what an agent wrote in it: shown, never followed
    val text: String = "",
    val useCount: Long = 0,
    val template: Boolean = false,
    val refusedText: String = "",
    val fields: List<ApprovalField> = emptyList(),
    val flags: List<String> = emptyList(),
    val events: List<ApprovalEvent> = emptyList(),
    val onCount: Long = 0,
    val devices: List<ApprovalOldDevice> = emptyList(),
    val asksPresence: Boolean = false,
    // a device is let in only once the person says they compared its number
    val asksCompare: Boolean = false,
    val compared: Boolean = false,
    // this device takes an approval of it, and whether it does as it stands
    val offersApprove: Boolean = false,
    val canApprove: Boolean = false,
    val canDeny: Boolean = false,
    val canRevoke: Boolean = false,
)

/** The run read text from outside before it asked: a warning, and no line among the others. */
internal val ApprovalDetail.tainted: Boolean get() = fields.any { it.taints }
internal val ApprovalField.taints: Boolean get() = labelId == Sdk.SidecarApprovalFieldTainted && text == "true"

/**
 * What the item asks, whole, to tell one that changed from one that the person
 * only answered on: neither an event they switched nor a number they compared
 * makes it another request, though both make another version.
 */
internal val ApprovalDetail.asked: String
    get() = listOf(key, kindId, actionId, deviceName, memberId, safetyNumber, text, useCount, template, fields, flags, events.map { it.copy(on = true) }, devices)
        .joinToString("\n")

/** A line of an item: [labelId] is an Sdk.SidecarApprovalField*, and [before] what a change replaces. */
@Immutable
internal data class ApprovalField(val labelId: String, val text: String, val before: String = "", val changes: Boolean = false)

/** An event of a calendar write. */
@Immutable
internal data class ApprovalEvent(
    val index: Long,
    val on: Boolean,
    val operationId: String,
    val title: String,
    val fields: List<ApprovalField>,
    val flags: List<String> = emptyList(),
)

/** One of the old browser devices a cleanup removes. */
@Immutable
internal data class ApprovalOldDevice(val deviceId: String, val memberId: String, val admittedAtMillis: Long, val changedAtMillis: Long)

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
                outcomeText = snapshot.outcomeText,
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
)

private fun approvalDetail(detail: SidecarApprovalDetail) = ApprovalDetail(
    version = detail.version,
    key = detail.key,
    kindId = detail.kindId,
    actionId = detail.actionId,
    approvalId = detail.approvalId,
    deviceName = detail.deviceName,
    deviceId = detail.deviceId,
    memberId = detail.memberId,
    atMillis = detail.atMillis,
    safetyNumber = detail.safetyNumber,
    text = detail.text,
    useCount = detail.useCount,
    template = detail.template,
    refusedText = detail.refusedText,
    fields = detail.fields.values(),
    flags = detail.flags.values(),
    events = sdkValues(detail.events.len(), detail.events::get) { event ->
        ApprovalEvent(
            index = event.index,
            on = event.on,
            operationId = event.operationId,
            title = event.title,
            fields = event.fields.values(),
            flags = event.flags.values(),
        )
    },
    onCount = detail.onCount,
    devices = sdkValues(detail.workers.len(), detail.workers::get) { device ->
        ApprovalOldDevice(device.deviceId, device.memberId, device.admittedAtMillis, device.changedAtMillis)
    },
    asksPresence = detail.asksPresence,
    asksCompare = detail.asksCompare,
    compared = detail.compared,
    offersApprove = detail.offersApprove,
    canApprove = detail.canApprove,
    canDeny = detail.canDeny,
    canRevoke = detail.canRevoke,
)

private fun SidecarApprovalFieldList.values() =
    sdkValues(len(), this::get) { ApprovalField(it.labelId, it.text, it.before, it.changes) }

private fun StringList.values() = sdkValues(len(), this::get) { it }
