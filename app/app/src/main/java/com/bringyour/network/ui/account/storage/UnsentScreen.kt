package com.bringyour.network.ui.account.storage

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/**
 * Account > Storage > Changes that aren't in your storage (T45). Only a tap
 * here decides: no notification, intent or agent chooses, compares or saves.
 */
@Composable
internal fun UnsentScreen(viewModel: UnsentViewModel, onBack: () -> Unit) {
    val page = viewModel.changes
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : UnsentActions {
            override fun refresh() = page.controller?.refresh() ?: Unit
            override fun compare(key: String) = page.controller?.compareConflict(key) ?: Unit
            override fun save(key: String, folder: android.net.Uri) = viewModel.save.save(key, folder)
            override fun settle(key: String, versionKey: String, takeId: String) = page.controller?.settleConflict(key, versionKey, takeId) ?: Unit
            override fun clearDone() = page.controller?.clearConflictDone() ?: Unit
        }
    }
    UnsentFrame(page.shown(), host, viewModel.save.saved, actions, onBack)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun UnsentFrame(ui: UnsentUi?, host: SidecarHostState, saved: UnsentSaved?, actions: UnsentActions, onBack: () -> Unit) {
    // a row's key, its version's and what was pressed: the question is about what was on the screen then
    var asked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // the row that the folder is picked for
    var picking by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(WritableFolder()) { folder ->
        if (folder != null && picking.isNotEmpty()) actions.save(picking, folder)
        picking = ""
    }
    val read = ui?.read ?: pageReadOf(host)
    val rows = ui?.rows.orEmpty()
    val words = pageWords(read, host, empty = stringResource(R.string.unsent_none), failed = stringResource(R.string.storage_unread))
    val intro = stringResource(R.string.unsent_intro)
    KitScreen(title = stringResource(R.string.unsent_title), onBack = onBack) {
        KitColumn {
            if (rows.isNotEmpty()) note(intro, "intro")
            // without words the change just left the list
            ui?.done?.takeIf { it.copyName.isNotEmpty() || it.waits }?.let { done -> block("done") { DoneMessage(done, actions::clearDone) } }
            read(read.shown, words, onRetry = actions::refresh) {
                for (row in rows) {
                    change(
                        row, saved?.takeIf { it.key == row.key }, saved?.busy == true, actions,
                        onSave = {
                            picking = row.key
                            picker.launch(null)
                        },
                    ) { choice ->
                        if (choice.asks) asked = listOf(row.key, row.versionKey, choice.takeId) else actions.settle(row.key, row.versionKey, choice.takeId)
                    }
                }
            }
        }
    }
    // one that changed since is looked at again first
    val about = rows.firstOrNull { it.key == asked.getOrNull(0) && it.versionKey == asked[1] && it.takingId.isEmpty() }
    val choice = about?.let { row -> (choicesOf(row) + listOfNotNull(deletionOf(row))).firstOrNull { it.takeId == asked[2] && it.asks } }
    if (about != null && choice != null) {
        KitConfirm(
            title = stringResource(choice.title),
            body = choice.lines.map { stringResource(it) }.joinToString("\n\n"),
            confirm = KitAction(stringResource(choice.label), danger = choice.danger) {
                asked = emptyList()
                actions.settle(about.key, about.versionKey, choice.takeId)
            },
            onDismiss = { asked = emptyList() },
        )
    }
}

/** What a row offers, and what is asked before it: without a [title] nothing is, since nothing is lost. */
internal class UnsentChoice(
    // an Sdk.SidecarStorageConflictTake*
    val takeId: String,
    @param:StringRes val label: Int,
    val danger: Boolean = false,
    @param:StringRes val title: Int = 0,
    val lines: List<Int> = emptyList(),
) {
    val asks: Boolean get() = title != 0
}

/** In the page's order. None is marked or chosen for the person. */
internal fun choicesOf(row: UnsentRow): List<UnsentChoice> {
    val deletes = row.mine.removed
    val keepLine = listOf(if (row.keepsNoOldVersions) R.string.unsent_keep_line_none else R.string.unsent_keep_line)
    return listOfNotNull(
        // it never goes over a newer version
        if (!row.canTakeAgain) null else UnsentChoice(Sdk.SidecarStorageConflictTakeAgain, R.string.unsent_again),
        when {
            !row.canTakeMine -> null
            deletes -> UnsentChoice(Sdk.SidecarStorageConflictTakeMine, R.string.unsent_keep_deleted, danger = true, R.string.unsent_keep_deleted_title, keepLine)
            row.theirs?.removed == true -> UnsentChoice(Sdk.SidecarStorageConflictTakeMine, R.string.unsent_keep_back)
            else -> UnsentChoice(Sdk.SidecarStorageConflictTakeMine, R.string.bot_file_keep, title = R.string.unsent_keep_title, lines = keepLine)
        },
        when {
            !row.canTakeTheirs -> null
            deletes -> UnsentChoice(Sdk.SidecarStorageConflictTakeTheirs, R.string.unsent_take_kept)
            else -> UnsentChoice(
                Sdk.SidecarStorageConflictTakeTheirs, R.string.bot_file_take, danger = true, R.string.unsent_take_title,
                listOfNotNull(R.string.unsent_take_line, if (row.theirs == null) R.string.unsent_take_unseen else null),
            )
        },
        if (!row.canTakeBoth) null else UnsentChoice(Sdk.SidecarStorageConflictTakeBoth, R.string.bot_file_copy),
    )
}

/** Deleting what the storage refused, after everything that keeps it. */
private fun deletionOf(row: UnsentRow): UnsentChoice? = when {
    !row.canDelete -> null
    row.mine.removed -> UnsentChoice(Sdk.SidecarStorageConflictTakeDelete, R.string.unsent_forget)
    else -> UnsentChoice(
        Sdk.SidecarStorageConflictTakeDelete, R.string.delete, danger = true, R.string.unsent_delete_title, listOf(R.string.unsent_delete_line),
    )
}

/** One change: what it is of and why it is here, each version there is, and what the person may do. */
private fun KitColumnScope.change(
    row: UnsentRow,
    saved: UnsentSaved?,
    // a save of any row: there is one at a time
    saves: Boolean,
    actions: UnsentActions,
    onSave: () -> Unit,
    onChoose: (UnsentChoice) -> Unit,
) {
    group("change:" + row.key) {
        KitRow(
            title = when (row.kindId) {
                Sdk.SidecarStorageConflictKindFile -> pageName(row.name)
                Sdk.SidecarStorageConflictKindDeposit -> stringResource(R.string.unsent_deposit)
                else -> stringResource(R.string.unsent_mail)
            },
            titleLines = KIT_WHOLE,
            supporting = listOfNotNull(
                pageAddress(row.folderPath).takeIf { row.folderPath.isNotEmpty() },
                stringResource(unsentReason(row.reasonId)),
            ).joinToString("\n"),
        )
        KitRow(mineLine(row.mine), titleLines = KIT_WHOLE, supporting = textLine(row.mine))
        if (row.theirs != null || row.reasonId == Sdk.SidecarStorageConflictReasonChanged) {
            KitRow(theirsLine(row), titleLines = KIT_WHOLE, supporting = row.theirs?.let { textLine(it) })
        }
    }
    // each under the line that says whose it is
    for ((side, version) in listOf("mine" to row.mine, "theirs" to row.theirs)) {
        if (version == null || version.textStateId != Sdk.SidecarStorageConflictTextShown) continue
        block("text:$side:" + row.key) {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                KitNote(if (side == "mine") mineLine(version) else theirsLine(row))
                KitCode(version.text, words = true)
            }
        }
    }
    block("choices:" + row.key) { Choices(row, saved, saves, actions, onSave, onChoose) }
}

@Composable
private fun Choices(
    row: UnsentRow,
    saved: UnsentSaved?,
    saves: Boolean,
    actions: UnsentActions,
    onSave: () -> Unit,
    onChoose: (UnsentChoice) -> Unit,
) {
    val free = row.takingId.isEmpty() && !row.saving && saved?.busy != true
    val versions = listOf(row.mine, row.theirs)
    val both = versions.all { it != null && !it.removed }
    @Composable
    fun Choice(choice: UnsentChoice) = KitButton(
        KitAction(stringResource(choice.label), danger = choice.danger, enabled = free) { onChoose(choice) },
        KitWeight.Text,
        busy = row.takingId == choice.takeId,
    )
    val error = when {
        row.errorId.isNotEmpty() -> stringResource(unsentError(row.errorId))
        // the sdk made the files, and the folder didn't take them
        saved != null && !saved.busy && saved.folder == null -> stringResource(R.string.unsent_error_folder)
        else -> null
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (error != null) KitNote(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, KitTone.Danger)
        saved?.folder?.let { KitNote(stringResource(R.string.unsent_saved, pageName(it)), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (row.canTakeAgain && row.reasonId == Sdk.SidecarStorageConflictReasonUncertain) KitNote(stringResource(R.string.unsent_again_twice))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            choicesOf(row).forEach { Choice(it) }
            // what it says can be read before anything is chosen
            if (row.canSave && versions.all { it == null || it.textStateId.isEmpty() || it.textStateId == Sdk.SidecarStorageConflictTextFailed }) {
                KitButton(KitAction(stringResource(R.string.unsent_compare), enabled = free) { actions.compare(row.key) }, KitWeight.Text)
            }
            if (row.canSave) {
                KitButton(
                    KitAction(stringResource(if (both) R.string.unsent_save_both else R.string.unsent_save_one), enabled = free && !saves, onClick = onSave),
                    KitWeight.Text,
                    busy = row.saving || saved?.busy == true,
                )
            }
            deletionOf(row)?.let { Choice(it) }
        }
    }
}

@Composable
private fun mineLine(mine: UnsentVersion): String {
    val date = pageDate(mine.atMillis, time = true)
    return when {
        mine.removed -> stringResource(if (mine.byAgent) R.string.unsent_here_deleted_agent else R.string.unsent_here_deleted, date)
        else -> stringResource(if (mine.byAgent) R.string.unsent_here_agent else R.string.unsent_here, date, storageSize(mine.byteCount))
    }
}

@Composable
private fun theirsLine(row: UnsentRow): String {
    val theirs = row.theirs
        ?: return stringResource(if (row.theirsOffline) R.string.unsent_there_offline else R.string.unsent_there_unread)
    val device = if (theirs.deviceName.isBlank()) stringResource(R.string.bot_sessions_another_device) else pageName(theirs.deviceName)
    val date = pageDate(theirs.atMillis, time = true)
    return when {
        theirs.atMillis == 0L -> kitFacts(device, if (theirs.removed) stringResource(R.string.old_versions_removed) else null).orEmpty()
        !theirs.removed -> stringResource(R.string.unsent_there, device, date)
        theirs.deviceName.isBlank() -> stringResource(R.string.unsent_there_deleted_unnamed, date)
        else -> stringResource(R.string.unsent_there_deleted, device, date)
    }
}

/** What stands in place of a version's text. */
@Composable
private fun textLine(version: UnsentVersion): String? = when (version.textStateId) {
    Sdk.SidecarStorageConflictTextReading -> stringResource(R.string.loading)
    Sdk.SidecarStorageConflictTextOther -> stringResource(R.string.unsent_text_other)
    Sdk.SidecarStorageConflictTextFailed -> stringResource(R.string.unsent_text_failed)
    else -> null
}

@Composable
private fun DoneMessage(done: UnsentDone, onGotIt: () -> Unit) = KitMessage(
    listOfNotNull(
        if (done.copyName.isEmpty()) null else stringResource(R.string.unsent_done_copy, pageName(done.copyName)),
        if (done.waits) stringResource(R.string.unsent_done_waits) else null,
    ).joinToString("\n"),
    action = KitAction(stringResource(R.string.got_it), onClick = onGotIt),
    inCard = true,
)

/** Why it isn't in the storage. One that this app doesn't know was refused. */
@StringRes
internal fun unsentReason(id: String): Int = when (id) {
    Sdk.SidecarStorageConflictReasonChanged -> R.string.unsent_reason_changed
    Sdk.SidecarStorageConflictReasonNotAllowed -> R.string.unsent_reason_not_allowed
    Sdk.SidecarStorageConflictReasonRepositoryGone -> R.string.unsent_reason_repository_gone
    Sdk.SidecarStorageConflictReasonNoRoom -> R.string.unsent_reason_no_room
    Sdk.SidecarStorageConflictReasonNotStorable -> R.string.unsent_reason_not_storable
    Sdk.SidecarStorageConflictReasonFailed -> R.string.unsent_reason_failed
    Sdk.SidecarStorageConflictReasonUncertain -> R.string.unsent_reason_uncertain
    Sdk.SidecarStorageConflictReasonContentLost -> R.string.unsent_reason_content_lost
    else -> R.string.unsent_reason_refused
}

/** Why nothing was done. After an answer that was lost nothing is sent again by itself. */
@StringRes
internal fun unsentError(id: String): Int = when (id) {
    Sdk.SidecarStorageConflictErrorMoved -> R.string.unsent_error_moved
    Sdk.SidecarStorageConflictErrorWaits -> R.string.unsent_error_waits
    Sdk.SidecarStorageConflictErrorHolderOffline -> R.string.unsent_error_holder_offline
    Sdk.SidecarStorageConflictErrorFolder -> R.string.unsent_error_folder
    Sdk.SidecarStorageConflictErrorUnsure -> R.string.unsent_error_unsure
    else -> R.string.unsent_error_failed
}
