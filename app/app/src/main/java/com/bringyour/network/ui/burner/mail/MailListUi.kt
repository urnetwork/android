package com.bringyour.network.ui.burner.mail

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.bringyour.network.R
import com.bringyour.network.ui.burner.MailCount
import com.bringyour.network.ui.burner.MailReceiver
import com.bringyour.network.ui.burner.toUi
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailListSnapshot
import com.bringyour.sdk.SidecarMailListViewController
import com.bringyour.sdk.SidecarMailNotice
import com.bringyour.sdk.SidecarMailRow

/** A list of mail (B3, B4, B14, B20; sdk, sidecar_mail_list_view_controller.go). */
@Immutable
internal data class MailListUi(
    val read: PageRead,
    // an Sdk.SidecarMailList*
    val place: String = "",
    val address: String = "",
    val category: String = "",
    // "" for All inboxes
    val name: String = "",
    // an Sdk.SidecarMailInbox*
    val inboxKind: String = "",
    val receives: Boolean = true,
    val unread: MailCount? = null,
    // an Sdk.SidecarMailFolder*
    val folder: String = Sdk.SidecarMailFolderInbox,
    val chips: List<MailChip> = emptyList(),
    val chip: String = "",
    val canManage: Boolean = false,
    val canEditInbox: Boolean = false,
    val receiver: MailReceiver? = null,
    val window: KitWindow<MailRow> = KitWindow(emptyList(), KitNewest.First),
    // what has arrived while the mailbox takes nothing in, apart from the rows: nothing opens or changes it
    val waiting: List<MailRow> = emptyList(),
    val waitingMore: Boolean = false,
    val paused: Boolean = false,
    val unreadable: Boolean = false,
    // null in every other folder, and where Trash is emptied after its 30 days
    val trash: MailTrash? = null,
    val notice: MailNotice? = null,
)

/** What Trash keeps past its 30 days: an Sdk.SidecarMailTrash* state, and the messages that couldn't be erased whole. */
@Immutable
internal data class MailTrash(
    val state: String = "",
    // the device that empties it is another one, "" where its name is not known
    val elsewhere: Boolean = false,
    val deviceName: String = "",
    val unerasedCount: Int = 0,
)

/** Why messages stay in Trash and what helps, null where [MailTrash.state] names nothing. A device's name fills it. */
@StringRes
internal fun mailTrashWords(trash: MailTrash): Int? = when (trash.state) {
    Sdk.SidecarMailTrashEmptied -> null
    Sdk.SidecarMailTrashClock -> when {
        !trash.elsewhere -> R.string.burner_trash_clock
        trash.deviceName.isEmpty() -> R.string.burner_trash_clock_other
        else -> R.string.burner_trash_clock_device
    }
    Sdk.SidecarMailTrashOffline -> when {
        !trash.elsewhere -> R.string.burner_trash_offline
        trash.deviceName.isEmpty() -> R.string.burner_trash_offline_other
        else -> R.string.burner_trash_offline_device
    }
    Sdk.SidecarMailTrashBusy -> R.string.burner_trash_busy
    Sdk.SidecarMailTrashQueued -> R.string.burner_trash_queued
    Sdk.SidecarMailTrashUnreadable -> R.string.burner_trash_unreadable
    else -> R.string.burner_trash_failed
}

/** One address that All inboxes, or a category that was rotated, can be narrowed to. */
@Immutable
internal data class MailChip(val address: String, val name: String)

/** A message in a list. It is someone's mail, so it is never printed. */
@Immutable
internal data class MailRow(
    override val key: String,
    // the day it stands under: an Sdk.SidecarDay*, or a month as "2026-11"
    override val group: String = "",
    // the sender's own claim, and the address that it is beside
    val senderName: String = "",
    val senderAddress: String = "",
    val senderInitial: String = "",
    val senderColor: Int = 0,
    val subject: String = "",
    val snippet: String = "",
    val timeMillis: Long = 0,
    val unread: Boolean = false,
    val flagged: Boolean = false,
    val attachmentCount: Int = 0,
    // the inbox it is in, "" in a list of one address
    val inboxName: String = "",
    // an Sdk.SidecarMailLabel*
    val label: String = "",
    val code: String = "",
    val codeText: String = "",
    // in Spam alone: an Sdk.SidecarMailSpam*, and a whole percent, -1 where it is not known
    val spamReason: String = "",
    val spamPercent: Int = -1,
    val spamModelName: String = "",
    val spamReported: Boolean = false,
    val canNotSpam: Boolean = false,
    // the rule that used this message's link to leave the list, "" for none
    val unsubscribedRuleId: String = "",
) : KitRowValue {
    override fun toString() = "MailRow"
}

/** What became of a change to a message, until it is dismissed. */
@Immutable
internal data class MailNotice(
    val number: Long,
    // an Sdk.SidecarMailChange*, and an Sdk.SidecarMailNotice*
    val change: String,
    val state: String,
    val undoes: Boolean = false,
    val canUndo: Boolean = false,
    val notLearned: Boolean = false,
    // it can be reported, to an Sdk.SidecarMailReportTo*, and only the person's tap does
    val asksReport: Boolean = false,
    val reportTo: String = "",
    // the person has read what a report sends
    val reportNoticeSeen: Boolean = false,
    // what became of the report, an Sdk.SidecarMailReport*, and the approval it waits for
    val reportState: String = "",
    val reportApprovalId: String = "",
)

internal fun mailListController(controller: SidecarMailListViewController) =
    object : KitController<SidecarMailListSnapshot, MailListUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailListSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailListSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailListSnapshot, previous: MailListUi?): MailListUi {
            val rows = snapshot.list.rows(previous?.window?.rows, snapshot.rows::get, ::mailRow)
            val days = sdkValues(snapshot.days.len(), snapshot.days::get) { it.day to it.count.toInt() }
            return MailListUi(
                read = snapshot.read.toPage(),
                place = snapshot.place,
                address = snapshot.address,
                category = snapshot.category,
                name = snapshot.name,
                inboxKind = snapshot.inboxKind,
                receives = snapshot.receives,
                unread = snapshot.unread?.toUi(),
                folder = snapshot.folder,
                chips = sdkValues(snapshot.chips.len(), snapshot.chips::get) { MailChip(it.address, it.name) },
                chip = snapshot.chip,
                canManage = snapshot.canManage,
                canEditInbox = snapshot.canEditInbox,
                receiver = snapshot.receiver?.toUi(),
                window = snapshot.list.toWindow(mailDays(rows, days), KitNewest.First, snapshot.version).let {
                    // it goes on when the person says so, and not as the end comes into view
                    if (snapshot.paused) it.copy(older = KitMore.End) else it
                },
                waiting = sdkValues(snapshot.waiting.len(), snapshot.waiting::get, ::mailRow),
                waitingMore = snapshot.waitingMore,
                paused = snapshot.paused,
                unreadable = snapshot.unreadable,
                trash = snapshot.trash?.let { MailTrash(it.state, it.elsewhere, it.deviceName, it.unerasedCount.toInt()) },
                notice = snapshot.notice?.toUi(),
            )
        }
    }

/** [rows] under their days, which count them from the first. A row that stays under its day stays itself. */
internal fun mailDays(rows: List<MailRow>, days: List<Pair<String, Int>>): List<MailRow> {
    val named = days.flatMap { (day, count) -> List(count) { day } }
    return rows.mapIndexed { index, row ->
        val day = named.getOrElse(index) { "" }
        if (row.group == day) row else row.copy(group = day)
    }
}

internal fun mailRow(row: SidecarMailRow) = MailRow(
    key = row.key,
    senderName = row.senderName,
    senderAddress = row.senderAddress,
    senderInitial = row.senderInitial,
    senderColor = row.senderColor.toInt(),
    subject = row.subject,
    snippet = row.snippet,
    timeMillis = row.timeMillis,
    unread = row.unread,
    flagged = row.flagged,
    attachmentCount = row.attachmentCount.toInt(),
    inboxName = row.inboxName,
    label = row.label,
    code = row.code,
    codeText = row.codeText,
    spamReason = row.spamReason,
    spamPercent = row.spamPercent.toInt(),
    spamModelName = row.spamModelName,
    spamReported = row.spamReported,
    canNotSpam = row.canNotSpam,
    unsubscribedRuleId = row.unsubscribedRuleId,
)

internal fun SidecarMailNotice.toUi() = MailNotice(
    number, change, state, undoes, canUndo, notLearned, asksReport, reportTo, reportNoticeSeen, reportState, reportApprovalId,
)
