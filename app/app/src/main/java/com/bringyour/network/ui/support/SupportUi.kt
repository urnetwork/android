package com.bringyour.network.ui.support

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
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.toUi
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarSupportAttachments
import com.bringyour.sdk.SidecarSupportCounts
import com.bringyour.sdk.SidecarSupportDeviceLogs
import com.bringyour.sdk.SidecarSupportFileList
import com.bringyour.sdk.SidecarSupportRow
import com.bringyour.sdk.SidecarSupportSnapshot
import com.bringyour.sdk.SidecarSupportViewController
import java.time.Instant
import java.time.ZoneId

/** The Support tab (sdk, sidecar_support_view_controller.go). */
@Immutable
internal data class SupportUi(
    val read: PageRead,
    val rows: KitWindow<SupportRow>,
    val showsFilters: Boolean = false,
    val unreadCount: Int = 0,
    // the way to the oldest unread reply, an Sdk.SidecarSupportUnread*; "" for no link
    val unreadWay: String = "",
    // go to the row scrollKey each time scrollVersion rises
    val scrollKey: String = "",
    val scrollVersion: Long = 0,
    // how many items stand at each Sdk.SidecarSupportStatus*, those with any
    val statusCounts: List<SupportStatusCount> = emptyList(),
    val filterStatusId: String = "",
    // an Sdk.SidecarSupportBanner*, an Sdk.SidecarSupportComposer* and why it is closed
    val bannerId: String = "",
    val composerId: String = "",
    val closedReasonId: String = "",
    val canSend: Boolean = false,
    val sending: Boolean = false,
    val draft: String = "",
    val draftVersion: Long = 0,
    val replyEntry: String = "",
    // an Sdk.SidecarSupportRefused*
    val refusalId: String = "",
    val refusalDetail: String = "",
    val retryAtMillis: Long = 0,
    val notice: DisclosureUi? = null,
    val noticeBusy: Boolean = false,
    // an Sdk.SidecarSupportNoticeError*
    val noticeErrorId: String = "",
    val noticeWaits: Boolean = false,
    val asksSecret: Boolean = false,
    val secretFileName: String = "",
    val attached: SupportAttachments = SupportAttachments(),
    val attachOpen: Boolean = false,
    val selection: SupportAttachments = SupportAttachments(),
    val selectionBusy: Boolean = false,
    // an Sdk.SidecarSupportFileError*
    val selectionErrorId: String = "",
    val fileMaxCount: Int = 0,
    val bundle: SupportBundle? = null,
    // null where the app keeps none
    val deviceLogs: SupportDeviceLogs? = null,
    val agents: SupportAgents = SupportAgents(),
    val busyIds: Set<String> = emptySet(),
    // an Sdk.SidecarSupportAct*, and on what
    val failedActId: String = "",
    val failedId: String = "",
    val erasure: SupportErasure = SupportErasure(),
)

@Immutable
internal data class SupportRow(
    override val key: String,
    // the day it stands under, "" where days don't show
    override val group: String = "",
    // an Sdk.SidecarSupportRow*
    val kindId: String,
    val entry: String = "",
    // an Sdk.SidecarSupportSender*
    val senderId: String = "",
    val agentName: String = "",
    val showsSender: Boolean = false,
    val text: String = "",
    // 0 for no time
    val atMillis: Long = 0,
    val unread: Boolean = false,
    val files: List<SupportFile> = emptyList(),
    // the events of the support bundle it carries, null for none
    val bundleEventCount: Long? = null,
    val endsItem: Boolean = false,
    // an Sdk.SidecarSupportStatus*
    val statusId: String = "",
    val fixedVersion: String = "",
    // an Sdk.SidecarSupportOutbox*
    val outboxId: String = "",
    val clientRef: String = "",
    val canReply: Boolean = false,
    val canDelete: Boolean = false,
    val canResend: Boolean = false,
    val canDiscard: Boolean = false,
) : KitRowValue

@Immutable
internal data class SupportFile(
    val key: String,
    val name: String,
    val path: String = "",
    val byteCount: Long = 0,
    // this phone's logs, which have a row of their own
    val deviceLogs: Boolean = false,
)

@Immutable
internal data class SupportStatusCount(val statusId: String, val count: Int)

@Immutable
internal data class SupportAttachments(
    val files: List<SupportFile> = emptyList(),
    val filesChecked: Boolean = false,
    val bundleChecked: Boolean = false,
    val checkedCount: Int = 0,
)

@Immutable
internal data class SupportBundle(val read: PageRead, val eventCount: Int = 0, val omittedCount: Int = 0, val lines: List<String> = emptyList())

/** This phone's logs beside the message: an Sdk.SidecarSupportDeviceLogs*, and the text that is shown, in parts. */
@Immutable
internal data class SupportDeviceLogs(val stateId: String, val partCount: Int = 0, val byteCount: Long = 0, val canAdd: Boolean = false)

@Immutable
internal data class SupportAgents(
    val known: Boolean = false,
    val mayWrite: Boolean = false,
    val mayAttach: Boolean = false,
    val networkWriteOff: Boolean = false,
    val networkAttachOff: Boolean = false,
    val busy: Boolean = false,
)

/** The erasure of the person's own record of an item they deleted: an Sdk.SidecarSupportErasure* and which item. */
@Immutable
internal data class SupportErasure(
    val stateId: String = "",
    val entry: String = "",
    val teamKeepsRow: Boolean = false,
    // how far it has gone
    val entryCount: Int = 0,
    val erasedCount: Int = 0,
    // it stopped for now, and this device goes on by itself
    val waits: Boolean = false,
    // entries that this device couldn't read, which stay in the person's vault
    val unreadCount: Int = 0,
)

/** [closing] has the message being written as the controller ends: what is typed outlives the Sidecar. Main thread. */
internal fun supportController(controller: SidecarSupportViewController, closing: (String) -> Unit) =
    object : KitController<SidecarSupportSnapshot, SupportUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarSupportSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarSupportSnapshot) = snapshot.version
        override fun close() {
            closing(controller.save())
            controller.close()
        }

        override fun read(snapshot: SidecarSupportSnapshot, previous: SupportUi?): SupportUi {
            val rows = snapshot.list.rows(previous?.rows?.rows, snapshot.rows::get, ::supportRow)
            return SupportUi(
                read = snapshot.read.toPage(),
                rows = snapshot.list.toWindow(
                    supportDays(rows, snapshot.showsDays, ZoneId.systemDefault()), KitNewest.Last, snapshot.version,
                ),
                showsFilters = snapshot.showsFilters,
                unreadCount = snapshot.counts.unreadCount.toInt(),
                unreadWay = snapshot.unread?.directionId.orEmpty(),
                scrollKey = snapshot.scrollKey,
                scrollVersion = snapshot.scrollVersion,
                statusCounts = supportStatusCounts(snapshot.counts),
                filterStatusId = snapshot.filterStatusId,
                bannerId = snapshot.bannerId,
                composerId = snapshot.composerId,
                closedReasonId = snapshot.closedReasonId,
                canSend = snapshot.canSend,
                sending = snapshot.sending,
                draft = snapshot.draft,
                draftVersion = snapshot.draftVersion,
                replyEntry = snapshot.replyEntry,
                refusalId = snapshot.refusalId,
                refusalDetail = snapshot.refusalDetail,
                retryAtMillis = snapshot.retryAtMillis,
                notice = snapshot.notice?.toUi(),
                noticeBusy = snapshot.noticeBusy,
                noticeErrorId = snapshot.noticeErrorId,
                noticeWaits = snapshot.noticeWaits,
                asksSecret = snapshot.asksSecret,
                secretFileName = snapshot.secretFileName,
                attached = supportAttachments(snapshot.attached),
                attachOpen = snapshot.attachOpen,
                selection = supportAttachments(snapshot.selection),
                selectionBusy = snapshot.selectionBusy,
                selectionErrorId = snapshot.selectionErrorId,
                fileMaxCount = snapshot.fileMaxCount.toInt(),
                bundle = snapshot.bundle?.let {
                    SupportBundle(it.read.toPage(), it.eventCount.toInt(), it.omittedCount.toInt(), it.text.lines())
                },
                deviceLogs = snapshot.deviceLogs?.let(::supportDeviceLogs),
                agents = snapshot.agents.let {
                    SupportAgents(it.known, it.mayWrite, it.mayAttach, it.networkWriteOff, it.networkAttachOff, it.busy)
                },
                busyIds = sdkValues(snapshot.busyIds.len(), snapshot.busyIds::get) { it }.toSet(),
                failedActId = snapshot.failedActId,
                failedId = snapshot.failedId,
                erasure = snapshot.erasure.let { SupportErasure(it.stateId, it.entry, it.teamKeepsRow, it.entryCount.toInt(), it.erasedCount.toInt(), it.waits, it.unreadCount.toInt()) },
            )
        }
    }

private fun supportRow(row: SidecarSupportRow) = SupportRow(
    key = row.key,
    kindId = row.kindId,
    entry = row.entry,
    senderId = row.senderId,
    agentName = row.agentName,
    showsSender = row.showsSender,
    text = row.text,
    atMillis = row.atMillis,
    unread = row.unread,
    files = supportFiles(row.files),
    bundleEventCount = if (row.hasBundle) row.bundleEventCount else null,
    endsItem = row.endsItem,
    statusId = row.statusId,
    fixedVersion = row.fixedVersion,
    outboxId = row.outboxId,
    clientRef = row.clientRef,
    canReply = row.canReply,
    canDelete = row.canDelete,
    canResend = row.canResend,
    canDiscard = row.canDiscard,
)

private fun supportFiles(files: SidecarSupportFileList): List<SupportFile> =
    sdkValues(files.len(), files::get) { SupportFile(it.key, it.name, it.path, it.byteCount, it.deviceLogs) }

private fun supportDeviceLogs(logs: SidecarSupportDeviceLogs) =
    SupportDeviceLogs(logs.stateId, logs.partCount.toInt(), logs.byteCount, logs.canAdd)

private fun supportAttachments(attached: SidecarSupportAttachments) = SupportAttachments(
    files = supportFiles(attached.files),
    filesChecked = attached.filesChecked,
    bundleChecked = attached.bundleChecked,
    checkedCount = attached.checkedCount.toInt(),
)

private fun supportStatusCounts(counts: SidecarSupportCounts): List<SupportStatusCount> = listOf(
    Sdk.SidecarSupportStatusReceived to counts.receivedCount,
    Sdk.SidecarSupportStatusInProgress to counts.inProgressCount,
    Sdk.SidecarSupportStatusFixed to counts.fixedCount,
    Sdk.SidecarSupportStatusNotPlanned to counts.notPlannedCount,
    Sdk.SidecarSupportStatusClosed to counts.closedCount,
).filter { (_, count) -> 0 < count }.map { (statusId, count) -> SupportStatusCount(statusId, count.toInt()) }

/**
 * Each row under its day where [shows], as an epoch day; one with no time
 * stands with the row before it. The days come and go with the length of the
 * conversation, and a row whose day stays is the same value.
 */
internal fun supportDays(rows: List<SupportRow>, shows: Boolean, zone: ZoneId): List<SupportRow> {
    var day = ""
    return rows.map { row ->
        when {
            !shows -> day = ""
            row.atMillis != 0L -> day = Instant.ofEpochMilli(row.atMillis).atZone(zone).toLocalDate().toEpochDay().toString()
        }
        if (row.group == day) row else row.copy(group = day)
    }
}
