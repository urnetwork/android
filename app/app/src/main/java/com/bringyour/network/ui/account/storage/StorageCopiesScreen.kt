package com.bringyour.network.ui.account.storage

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Box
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
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What Full copies asks for. */
internal interface StorageCopiesActions {
    fun refresh() = Unit
    fun add(key: String) = Unit
    fun remove(key: String) = Unit
    fun takeOver(key: String) = Unit
    fun dismissNotice() = Unit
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

            override fun takeOver(key: String) {
                page.controller?.takeOver(key)
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }
        }
    }
    StorageCopiesFrame(page.shown(), host, actions, onBack)
}

/** What the person is asked before it is done: [actionId] is an Sdk.SidecarStorageCopyAction*. */
private data class CopyQuestion(val key: String, val actionId: String)

/**
 * The page in its frame, drawn from state alone. A row says until when its copy has everything, and no more: nothing
 * here calls a copy safe or complete.
 */
@Composable
internal fun StorageCopiesFrame(ui: StorageCopiesUi?, host: SidecarHostState, actions: StorageCopiesActions, onBack: () -> Unit) {
    var question by remember { mutableStateOf<CopyQuestion?>(null) }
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
                if (ui.takeOverId == Sdk.SidecarStorageTakeOverRunning || ui.takeOverId == Sdk.SidecarStorageTakeOverWaits) {
                    block("take-over") {
                        StorageBringingLines(ui.takingOver, stringResource(R.string.storage_copy_taking_over, pageName(ui.takeOverName)), ui.takeOverName)
                    }
                }
                // the rows come in their groups' order
                for ((groupId, rows) in ui.rows.groupBy { it.groupId }) {
                    groups[groupId]?.let { title(it, key = "group:$groupId") }
                    rows(rows, key = { it.key }) { row -> CopyRow(row, ui, actions) { question = CopyQuestion(row.key, it) } }
                }
            }
        }
    }
    // a copy that ended by itself meanwhile takes its question with it
    val asked = question?.let { asks -> ui?.rows?.firstOrNull { it.key == asks.key && it.may(asks.actionId) } } ?: return
    val name = pageName(asked.deviceName)
    if (question?.actionId == Sdk.SidecarStorageCopyActionRemove) {
        KitConfirm(
            title = stringResource(R.string.storage_copy_remove_title, name),
            body = stringResource(R.string.storage_copy_remove_body),
            confirm = KitAction(stringResource(R.string.storage_copy_remove), danger = true) {
                question = null
                actions.remove(asked.key)
            },
            onDismiss = { question = null },
        )
    } else {
        KitConfirm(
            title = stringResource(R.string.storage_copy_take_over_title, name),
            body = stringResource(R.string.storage_copy_take_over_body, name, pageDate(asked.currentAtMillis, time = true), pageName(ui?.holderName.orEmpty())),
            confirm = KitAction(stringResource(R.string.storage_copy_take_over), danger = true) {
                question = null
                actions.takeOver(asked.key)
            },
            onDismiss = { question = null },
        )
    }
}

private fun StorageCopyRow.may(asked: String) = actionId == asked || asked == Sdk.SidecarStorageCopyActionRemove && canRemove

/** What the copies are for, and what is wrong with the device that holds the storage. */
@Composable
private fun copiesHead(ui: StorageCopiesUi): List<String> {
    val holder = pageName(ui.holderName)
    return listOfNotNull(
        stringResource(R.string.storage_copy_about, holder),
        when {
            ui.holderRemoved -> stringResource(R.string.storage_copy_removed, holder)
            0 < ui.awaySinceMillis -> stringResource(R.string.storage_copy_away, holder, copyMoment(ui.awaySinceMillis))
            else -> null
        },
        if (ui.takeOverId == Sdk.SidecarStorageTakeOverDone) stringResource(R.string.storage_copy_took_over, pageName(ui.takeOverName)) else null,
    )
}

@Composable
private fun CopyRow(row: StorageCopyRow, ui: StorageCopiesUi, actions: StorageCopiesActions, onAsk: (String) -> Unit) {
    val waits = ui.actId.isNotEmpty()
    val busy = waits && ui.actKey == row.key
    val unreadable = row.unreadCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val remove = KitAction(stringResource(R.string.storage_copy_remove), danger = true, enabled = !waits) { onAsk(Sdk.SidecarStorageCopyActionRemove) }
    KitRow(
        title = row.deviceName,
        supporting = kitFacts(
            if (row.thisDevice) stringResource(R.string.manage_devices_this_device) else null,
            copyState(row),
            if (0 < unreadable) pluralStringResource(R.plurals.storage_copy_unread, unreadable, unreadable) else null,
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
    if (row.actionId == Sdk.SidecarStorageCopyActionTakeOver) {
        Box(Modifier.fillMaxWidth().padding(start = KitSpace.edge, end = KitSpace.edge, bottom = KitSpace.m)) {
            KitButton(
                KitAction(stringResource(R.string.storage_copy_take_over), danger = true, enabled = !waits) { onAsk(Sdk.SidecarStorageCopyActionTakeOver) },
                KitWeight.Secondary,
            )
        }
    }
}

@Composable
private fun copyState(row: StorageCopyRow): String? = when (row.stateId) {
    Sdk.SidecarStorageCopyAsked -> stringResource(R.string.storage_copy_asked, pageName(row.deviceName))
    Sdk.SidecarStorageCopyCopying -> stringResource(R.string.storage_copy_copying, storageSize(row.doneByteCount), storageSize(row.totalByteCount))
    Sdk.SidecarStorageCopyCurrent -> stringResource(R.string.storage_copy_current, copyMoment(row.currentAtMillis))
    Sdk.SidecarStorageCopyBehind -> stringResource(R.string.storage_copy_behind, copyMoment(row.currentAtMillis))
    Sdk.SidecarStorageCopyFull -> stringResource(R.string.storage_copy_full, pageName(row.deviceName))
    Sdk.SidecarStorageCopyDamaged -> stringResource(R.string.storage_copy_damaged)
    Sdk.SidecarStorageCopyLeaving -> stringResource(R.string.storage_copy_leaving)
    else -> null
}

/** The time where it is today, else the day. */
@Composable
private fun copyMoment(millis: Long): String =
    if (DateUtils.isToday(millis)) DateUtils.formatDateTime(LocalContext.current, millis, DateUtils.FORMAT_SHOW_TIME) else pageDate(millis)
