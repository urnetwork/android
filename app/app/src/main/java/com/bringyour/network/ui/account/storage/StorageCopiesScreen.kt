package com.bringyour.network.ui.account.storage

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.devices.signOutHint
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** What Full copies asks for. */
internal interface StorageCopiesActions {
    fun refresh() = Unit
    fun add(key: String) = Unit
    fun remove(key: String) = Unit
    fun askTakeOver(key: String) = Unit
    fun confirmTakeOver(questionVersion: Long) = Unit
    fun cancelTakeOver() = Unit

    /** After the page's question: this device's own copy goes, with the changes that the storage in use doesn't have. */
    fun delete(key: String) = Unit

    /** Takes the lost device out of the network. The device's unlock comes, and no question of the page's. */
    fun removeLost() = Unit
    fun dismissNotice() = Unit
    fun cancelHolderLost() = Unit
    fun confirmHolderLost(key: String) = Unit
}

/** The devices that keep a whole copy of the network's storage, for the day its holder is lost. */
@Composable
internal fun StorageCopiesScreen(onBack: () -> Unit, viewModel: StorageCopiesViewModel = hiltViewModel()) {
    val page = viewModel.copies
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : StorageCopiesActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun add(key: String) {
                page.controller?.add(key)
            }

            override fun remove(key: String) {
                page.controller?.remove(key)
            }

            override fun askTakeOver(key: String) {
                page.controller?.askTakeOver(key)
            }

            override fun confirmTakeOver(questionVersion: Long) {
                page.controller?.confirmTakeOver(questionVersion)
            }

            override fun cancelTakeOver() {
                page.controller?.cancelTakeOver()
            }

            override fun delete(key: String) {
                page.controller?.delete(key)
            }

            override fun removeLost() {
                page.controller?.removeLost()
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }

            override fun cancelHolderLost() {
                page.controller?.cancelHolderLost()
            }

            override fun confirmHolderLost(key: String) {
                page.controller?.confirmHolderLost(key)
            }
        }
    }
    StorageCopiesFrame(page.shown(), host, actions, onBack)
}

/**
 * The page in its frame, drawn from state alone. A row says of when its copy is, and no more: nothing here calls a
 * copy safe or complete.
 */
@Composable
internal fun StorageCopiesFrame(ui: StorageCopiesUi?, host: SidecarHostState, actions: StorageCopiesActions, onBack: () -> Unit) {
    // the row whose copy is to be removed, once the person was asked
    var removing by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    // the storage went to URnetwork meanwhile
    if (ui != null && !ui.offered && ui.read.shown.body == KitBody.Content) LaunchedEffect(Unit) { onBack() }
    val read = ui?.read ?: pageReadOf(host)
    val unread = stringResource(R.string.storage_unread)
    val words = pageWords(read, host, empty = unread, failed = unread)
    val groups = mapOf(
        Sdk.SidecarStorageCopyGroupCopies to stringResource(R.string.storage_copy_title),
        Sdk.SidecarStorageCopyGroupOther to stringResource(R.string.other_device_title),
    )
    val head = ui?.let { copiesHead(it) }.orEmpty()
    KitScreen(title = stringResource(R.string.storage_copy_title), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                if (ui == null) return@read
                if (ui.noticeId.isNotEmpty()) {
                    block("notice") {
                        storageNotice(ui.noticeId, ui.noticeText)?.let {
                            KitMessage(it, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true)
                        }
                    }
                }
                head.forEach { note(it) }
                if (ui.takeOverId == Sdk.SidecarStorageTakeOverWaits) {
                    block("lost") {
                        val old = pageName(ui.takeOverOldName)
                        KitNote(stringResource(R.string.storage_copy_lost_stays, old))
                        signOutHint(ui.signOutHintId)?.let { KitNote(it, Modifier.padding(top = KitSpace.s)) }
                        KitButton(
                            KitAction(stringResource(R.string.storage_copy_lost_remove, old), danger = true, enabled = ui.actId.isEmpty(), onClick = actions::removeLost),
                            KitWeight.Primary,
                            Modifier.padding(top = KitSpace.s),
                            fill = true,
                            busy = ui.actId == Sdk.SidecarStorageCopyActionRemoveLost,
                        )
                    }
                }
                if (ui.takeOverId == Sdk.SidecarStorageTakeOverRunning) {
                    block("take-over") {
                        StorageBringingLines(ui.takingOver, stringResource(R.string.storage_copy_taking_over, pageName(ui.takeOverName)), ui.takeOverName)
                    }
                }
                // the rows come in their groups' order
                for ((groupId, rows) in ui.rows.groupBy { it.groupId }) {
                    groups[groupId]?.let { title(it, key = "group:$groupId") }
                    rows(rows, key = { it.key }) { row -> CopyRow(row, ui, actions, onDelete = { deleting = row.key }) { removing = row.key } }
                }
            }
        }
    }
    ui?.question?.let { TakeOverSheet(it, busy = ui.actId == Sdk.SidecarStorageCopyActionTakeOver, actions) }
    ui?.otherHolder?.let {
        val busy = ui.actId == Sdk.SidecarStorageCopyActionHolderLost
        OtherHolderQuestion(it, busy, onKeep = actions::cancelHolderLost, onConfirm = actions::confirmHolderLost)
    }
    val ahead = ui?.rows?.firstOrNull { it.key == deleting && it.actionId == Sdk.SidecarStorageCopyActionDelete }
    // a question whose copy is no longer ahead goes for good: it doesn't come back with the next one
    LaunchedEffect(ahead == null) { if (ahead == null) deleting = null }
    ahead?.let { own ->
        KitConfirm(
            title = stringResource(R.string.storage_copy_delete_title, pageName(own.deviceName)),
            body = stringResource(R.string.storage_copy_delete_body),
            confirm = KitAction(stringResource(R.string.storage_copy_delete), danger = true) {
                deleting = null
                actions.delete(own.key)
            },
            onDismiss = { deleting = null },
        )
    }
    // a copy that ended by itself meanwhile takes its question with it
    val asked = ui?.rows?.firstOrNull { it.key == removing && (it.canRemove || it.actionId == Sdk.SidecarStorageCopyActionRemove) } ?: return
    KitConfirm(
        title = stringResource(R.string.storage_copy_remove_title, pageName(asked.deviceName)),
        body = stringResource(R.string.storage_copy_remove_body),
        confirm = KitAction(stringResource(R.string.storage_copy_remove), danger = true) {
            removing = null
            actions.remove(asked.key)
        },
        onDismiss = { removing = null },
    )
}

/** What the copy doesn't have is lost with the old device, so all of it is on the screen before the person can say yes. */
@Composable
private fun TakeOverSheet(question: StorageTakeOverQuestion, busy: Boolean, actions: StorageCopiesActions) {
    val words = takeOverWords(question)
    // another list or time is another question
    val asked = rememberKitAsked((listOf(question.version.toString()) + words + question.missingNames).joinToString("\n"))
    KitSheet(
        title = stringResource(R.string.storage_copy_take_over_title, pageName(question.deviceName)),
        onDismiss = actions::cancelTakeOver,
        asked = asked,
        foot = { TakeOverFoot(question, asked.read, busy, actions) },
    ) { TakeOverContent(question) }
}

/** The question's sentences without its names, from the top. */
@Composable
private fun takeOverWords(question: StorageTakeOverQuestion): List<String> {
    val old = pageName(question.oldName)
    return listOfNotNull(
        stringResource(R.string.storage_copy_take_over_body, pageName(question.deviceName), old),
        signOutHint(question.signOutHintId),
        if (0 < question.currentAtMillis) {
            stringResource(R.string.storage_copy_take_over_time, copyMoment(question.currentAtMillis), old)
        } else {
            stringResource(R.string.storage_copy_take_over_unfinished)
        },
    )
}

@Composable
internal fun TakeOverContent(question: StorageTakeOverQuestion) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        for (line in takeOverWords(question)) KitText(line, KitType.body, TextPrimary)
        if (!question.missingKnown) {
            StorageBringingLines(StorageBringing(), stringResource(R.string.storage_copy_take_over_checking))
            return@Column
        }
        if (0 < question.leftOutCount) StorageLeftOut()
        if (question.missingCount <= 0) return@Column
        KitText(copyCount(R.plurals.storage_copy_take_over_missing, question.missingCount), KitType.body, TextPrimary)
        KitGroup { for (name in question.missingNames) KitRow(pageName(name), titleLines = KIT_WHOLE) }
        if (0 < question.moreCount) KitNote(copyCount(R.plurals.storage_copy_take_over_missing_more, question.moreCount))
    }
}

@Composable
internal fun TakeOverFoot(question: StorageTakeOverQuestion, read: Boolean, busy: Boolean, actions: StorageCopiesActions) = KitButtonPair(
    secondary = { KitButton(KitAction(stringResource(R.string.cancel), enabled = !busy, onClick = actions::cancelTakeOver), KitWeight.Secondary, fill = true) },
    primary = {
        KitButton(
            KitAction(stringResource(R.string.storage_copy_take_over), danger = true, enabled = question.canConfirm && read) { actions.confirmTakeOver(question.version) },
            KitWeight.Primary,
            fill = true,
            busy = busy,
        )
    },
)

@Composable
private fun copyCount(words: Int, count: Long): String {
    val shown = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return pluralStringResource(words, shown, shown)
}

/** What the copies are for, and what is wrong with the device that holds the storage. */
@Composable
private fun copiesHead(ui: StorageCopiesUi): List<String> {
    val holder = pageName(ui.holderName)
    return listOfNotNull(
        // a copy that stayed after the storage went to URnetwork is of no device there
        if (ui.holderKindId == Sdk.SidecarStorageHolderHosted) null else stringResource(R.string.storage_copy_about, holder),
        when {
            ui.holderRemoved -> stringResource(R.string.storage_copy_removed, holder)
            0 < ui.awaySinceMillis -> stringResource(R.string.storage_copy_away, holder, copyMoment(ui.awaySinceMillis))
            else -> null
        },
        if (ui.holderLocked) stringResource(R.string.storage_copy_holder_locked, holder) else null,
        when (ui.takeOverId) {
            // it is there in both: with the first the lost device is still in the network
            Sdk.SidecarStorageTakeOverWaits, Sdk.SidecarStorageTakeOverDone -> stringResource(R.string.storage_copy_took_over, pageName(ui.takeOverName))
            else -> null
        },
    )
}

@Composable
private fun CopyRow(row: StorageCopyRow, ui: StorageCopiesUi, actions: StorageCopiesActions, onDelete: () -> Unit, onRemove: () -> Unit) {
    val waits = ui.actId.isNotEmpty()
    val busy = waits && ui.actKey == row.key
    val remove = KitAction(stringResource(R.string.storage_copy_remove), danger = true, enabled = !waits, onClick = onRemove)
    KitRow(
        title = row.deviceName,
        supporting = kitFacts(
            if (row.thisDevice) stringResource(R.string.manage_devices_this_device) else null,
            copyState(row),
            if (0 < row.unreadCount) copyCount(R.plurals.storage_copy_unread, row.unreadCount) else null,
        ),
        end = when {
            busy -> KitEnd.Busy(row.deviceName)
            row.actionId == Sdk.SidecarStorageCopyActionAdd ->
                KitEnd.Act(KitAction(stringResource(R.string.storage_copy_add), enabled = !waits) { actions.add(row.key) })
            row.actionId == Sdk.SidecarStorageCopyActionRemove -> KitEnd.Act(remove)
            row.canRemove -> KitEnd.Menu(listOf(remove), row.deviceName)
            else -> KitEnd.None
        },
    )
    if (0 < row.leftOutCount) {
        StorageLeftOut(Modifier.padding(start = KitSpace.edge, end = KitSpace.edge, bottom = KitSpace.m))
    }
    // what stands under the row, before removing, which is in its menu then
    val act = when (row.actionId) {
        Sdk.SidecarStorageCopyActionTakeOver -> KitAction(stringResource(R.string.storage_copy_take_over), danger = true, enabled = !waits) { actions.askTakeOver(row.key) }
        Sdk.SidecarStorageCopyActionDelete -> KitAction(stringResource(R.string.storage_copy_delete), danger = true, enabled = !waits, onClick = onDelete)
        else -> return
    }
    Box(Modifier.fillMaxWidth().padding(start = KitSpace.edge, end = KitSpace.edge, bottom = KitSpace.m)) { KitButton(act, KitWeight.Secondary) }
}

@Composable
private fun copyState(row: StorageCopyRow): String? = when (row.stateId) {
    Sdk.SidecarStorageCopyAsked -> stringResource(R.string.storage_copy_asked, pageName(row.deviceName))
    Sdk.SidecarStorageCopyCopying -> stringResource(R.string.storage_copy_copying, storageSize(row.doneByteCount), storageSize(row.totalByteCount))
    Sdk.SidecarStorageCopyCurrent, Sdk.SidecarStorageCopyPartial -> stringResource(R.string.storage_copy_current, copyMoment(row.currentAtMillis))
    Sdk.SidecarStorageCopyBehind -> stringResource(R.string.storage_copy_behind, copyMoment(row.currentAtMillis))
    Sdk.SidecarStorageCopyFull -> stringResource(R.string.storage_copy_full, pageName(row.deviceName))
    // no time and no bar: it is neither changed nor deleted
    Sdk.SidecarStorageCopyAhead -> stringResource(R.string.storage_copy_ahead)
    Sdk.SidecarStorageCopyDamaged -> stringResource(R.string.storage_copy_damaged)
    Sdk.SidecarStorageCopyLeaving -> stringResource(R.string.storage_copy_leaving)
    // where the storage was before a move that lost its new place
    Sdk.SidecarStorageCopyLeft -> stringResource(R.string.storage_copy_left)
    else -> null
}

/** The time where it is today, else the day with its time. */
@Composable
private fun copyMoment(millis: Long): String =
    if (DateUtils.isToday(millis)) DateUtils.formatDateTime(LocalContext.current, millis, DateUtils.FORMAT_SHOW_TIME) else pageDate(millis, time = true)
