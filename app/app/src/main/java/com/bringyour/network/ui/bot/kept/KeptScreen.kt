package com.bringyour.network.ui.bot.kept

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.git.gitRefusalWords
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarApprovalDetail
import kotlinx.serialization.Serializable

/** The folders this device keeps of sessions whose work isn't saved, from Left open (D-UI-142). */
@Serializable
internal data object KeptRoute

/** [drawPush] is the one drawing of an approval, without its buttons. Without it no push is offered. */
@Composable
internal fun KeptScreen(onBack: () -> Unit, drawPush: (@Composable (SidecarApprovalDetail) -> Unit)?, viewModel: KeptViewModel = hiltViewModel()) {
    val host by viewModel.host.collectAsState()
    KeptFrame(viewModel.page.shown() ?: KeptUi(read = pageReadOf(host)), viewModel.actions, onBack, drawPush, host)
}

@Composable
internal fun KeptFrame(
    ui: KeptUi,
    actions: KeptActions,
    onBack: () -> Unit,
    drawPush: (@Composable (SidecarApprovalDetail) -> Unit)?,
    host: SidecarHostState = SidecarHostState.Online,
) {
    var deleting by rememberSaveable { mutableStateOf("") }
    val folder = ui.folders.firstOrNull { it.key == deleting }
    LaunchedEffect(ui.notice.id) { if (ui.notice.id.isNotEmpty()) deleting = "" }
    val words = pageWords(
        read = ui.read,
        host = host,
        empty = stringResource(R.string.kept_empty),
        failed = stringResource(R.string.load_failed),
        unavailable = if (ui.read.errorId.isEmpty()) null else stringResource(keptRefusalWords(ui.read.errorId)),
    )
    val notice = keptNoticeText(ui.notice)
    val note = stringResource(R.string.kept_note)
    val diskLow = if (ui.diskLow) stringResource(R.string.kept_disk_low) else null
    val names = ui.folders.associate { it.key to keptFolderName(it) }
    KitScreen(title = stringResource(R.string.kept_title), onBack = onBack) {
        KitColumn {
            if (notice != null) {
                block("notice") { KitMessage(notice, action = KitAction(stringResource(R.string.got_it), onClick = actions::dismissNotice), inCard = true) }
            }
            read(ui.read.shown, words, actions::refresh) {
                if (diskLow != null) block("disk") { KitMessage(diskLow, inCard = true) }
                note(note, "note")
                ui.folders.forEach { folder(it, names.getValue(it.key), ui, actions, drawPush != null) { deleting = it.key } }
            }
        }
    }
    val push = ui.push
    if (folder != null) {
        KeptDelete(folder, ui, onDismiss = { deleting = "" }) { actions.deleteFolder(folder.key) }
    } else if (push != null && drawPush != null) {
        KitSheet(stringResource(R.string.kept_push_review), actions::closePush, foot = { KeptPushFoot(push, ui, actions) }) { drawPush(push.detail) }
    }
}

private fun KitColumnScope.folder(folder: KeptFolder, name: String, ui: KeptUi, actions: KeptActions, pushes: Boolean, onDelete: () -> Unit) {
    val free = !folder.busy && ui.actId.isEmpty()
    title(name, key = "folder:" + folder.key)
    group("rows:" + folder.key) {
        KitRow(
            title = if (folder.keptAtMillis <= 0) name else pageTime(folder.keptAtMillis),
            // where it stands helps on a computer alone, so a phone doesn't say it
            supporting = kitFacts(
                if (folder.former) stringResource(R.string.kept_former) else null,
                if (folder.unread) stringResource(R.string.kept_unread) else null,
                if (folder.busy) stringResource(R.string.kept_busy) else null,
            ),
            end = when {
                ui.actId == Sdk.SidecarKeptActDelete && ui.actKey == folder.key -> KitEnd.Busy(stringResource(R.string.delete))
                else -> KitEnd.Act(KitAction(stringResource(R.string.delete), danger = true, enabled = free, onClick = onDelete))
            },
        )
        folder.repositories.forEach { RepositoryRow(folder, it, ui, actions, pushes && free) }
    }
}

@Composable
private fun RepositoryRow(folder: KeptFolder, repository: KeptRepository, ui: KeptUi, actions: KeptActions, pushes: Boolean) {
    val reviewing = ui.actId == Sdk.SidecarKeptActReviewPush && ui.actKey == folder.key
    KitRow(
        title = if (repository.name.isEmpty()) stringResource(R.string.kept_made_here) else pageAddress(repository.name),
        titleLines = KIT_WHOLE,
        supporting = kitFacts(keptWork(repository), keptWay(repository.wayId)),
        end = when {
            repository.wayId != Sdk.SidecarKeptPushes -> KitEnd.None
            reviewing -> KitEnd.Busy(stringResource(R.string.kept_push_review))
            else -> KitEnd.Act(KitAction(stringResource(R.string.kept_push_review), enabled = pushes, onClick = { actions.reviewPush(folder.key, repository.directory) }))
        },
    )
}

@Composable
private fun KeptPushFoot(push: KeptPush, ui: KeptUi, actions: KeptActions) {
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::closePush), KitWeight.Secondary, fill = true) },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.kept_push_send), onClick = { actions.sendPush(push.digest) }),
                KitWeight.Primary, fill = true, busy = ui.actId == Sdk.SidecarKeptActPush,
            )
        },
    )
}

/** What is lost by name before it is: nobody can bring it back. */
@Composable
private fun KeptDelete(folder: KeptFolder, ui: KeptUi, onDismiss: () -> Unit, onDelete: () -> Unit) {
    KitConfirm(
        title = stringResource(R.string.kept_delete_ask),
        body = stringResource(R.string.kept_delete_note),
        confirm = KitAction(stringResource(R.string.delete), danger = true, onClick = onDelete),
        onDismiss = onDismiss,
        busy = ui.actId.isNotEmpty(),
        extra = {
            KitNote(keptFolderName(folder))
            folder.repositories.forEach { repository ->
                val name = if (repository.name.isEmpty()) stringResource(R.string.kept_made_here) else pageAddress(repository.name)
                KitNote(kitFacts(name, keptWork(repository)).orEmpty())
            }
            if (folder.unread) KitNote(stringResource(R.string.kept_unread))
        },
    )
}

@Composable
private fun keptFolderName(folder: KeptFolder): String = if (folder.name.isEmpty()) stringResource(R.string.kept_unnamed) else pageName(folder.name)

@Composable
private fun keptWork(repository: KeptRepository): String? = kitFacts(
    if (repository.commitCount == 0) null else pluralStringResource(R.plurals.kept_commits, repository.commitCount, repository.commitCount),
    if (repository.fileCount == 0) null else pluralStringResource(R.plurals.kept_files, repository.fileCount, repository.fileCount),
)

@Composable
private fun keptWay(wayId: String): String = stringResource(
    when (wayId) {
        Sdk.SidecarKeptSaves -> R.string.kept_saves
        Sdk.SidecarKeptPushes -> R.string.kept_pushes
        // a way this version doesn't know offers nothing
        else -> R.string.kept_stays
    },
)

/** Why an act on a folder was refused, by the sdk's id: its own, else a git host's. */
@StringRes
internal fun keptRefusalWords(refusalId: String): Int = when (refusalId) {
    Sdk.SidecarKeptRefusedBusy -> R.string.kept_refused_busy
    Sdk.SidecarKeptRefusedNotListed -> R.string.kept_refused_not_listed
    Sdk.SidecarKeptRefusedNothing -> R.string.kept_refused_nothing
    Sdk.SidecarKeptRefusedChanged -> R.string.kept_refused_changed
    Sdk.SidecarKeptRefusedHost -> R.string.kept_refused_refused
    Sdk.SidecarKeptRefusedUncertain -> R.string.kept_refused_uncertain
    // the page has no host to name here, and the page of hosts shows the two keys
    Sdk.SidecarGitRefusedHostChanged -> R.string.git_refused_host_unknown
    else -> gitRefusalWords(refusalId)
}

@Composable
private fun keptNoticeText(notice: KeptNotice): String? {
    val said = when (notice.id) {
        Sdk.SidecarKeptNoticeDeleted -> stringResource(R.string.kept_deleted, pageName(notice.name.ifEmpty { stringResource(R.string.kept_unnamed) }))
        Sdk.SidecarKeptNoticePushed -> stringResource(R.string.kept_pushed, pageAddress(notice.name))
        Sdk.SidecarKeptNoticeIsThere -> stringResource(R.string.kept_is_there, pageAddress(notice.name))
        Sdk.SidecarKeptNoticeRefused -> stringResource(keptRefusalWords(notice.refusalId))
        Sdk.SidecarKeptNoticeCheck -> stringResource(R.string.git_check)
        else -> return null
    }
    val gone = notice.folderGone && notice.id != Sdk.SidecarKeptNoticeDeleted
    return if (gone) said + "\n" + stringResource(R.string.kept_gone) else said
}
