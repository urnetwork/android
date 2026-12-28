package com.bringyour.network.ui.bot.folders

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.storage.WritableFolder
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import kotlinx.serialization.Serializable

/** The route names no folder. */
@Serializable
internal data object GivenFoldersRoute

/** Settings > Agents > Folders on this device. */
@Composable
internal fun GivenFoldersScreen(onBack: () -> Unit, viewModel: GivenFoldersViewModel = hiltViewModel()) {
    val host by viewModel.host.collectAsState()
    // the folder that is chosen again, "" for a new one, while the system's picker is open
    var again by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(WritableFolder()) { folder -> folder?.let { viewModel.picked(it, again) } }
    // a folder may have gone, or come back, while another app was open
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    GivenFoldersFrame(viewModel.page.shown() ?: GivenFoldersUi(read = pageReadOf(host)), host, viewModel, onBack) { key ->
        again = key
        picker.launch(null)
    }
}

/** The page over its values. [pick] opens the system's picker, for a folder that is chosen again by its key. */
@Composable
internal fun GivenFoldersFrame(ui: GivenFoldersUi, host: SidecarHostState, actions: GivenFoldersActions, onBack: () -> Unit, pick: (key: String) -> Unit) {
    var removing by rememberSaveable { mutableStateOf("") }
    val unread = stringResource(R.string.given_folders_unread)
    val words = pageWords(ui.read, host, empty = stringResource(R.string.given_folders_none), failed = unread)
    val hint = stringResource(R.string.given_folders_hint)
    val writeHint = stringResource(R.string.given_folders_write_hint)
    KitScreen(title = stringResource(R.string.given_folders_title), onBack = onBack) {
        KitColumn {
            note(hint)
            if (ui.errorId.isNotEmpty()) block("error") {
                KitMessage(
                    stringResource(if (ui.errorId == Sdk.SidecarGivenFoldersMany) R.string.given_folders_many else R.string.given_folders_not_saved),
                    action = KitAction(stringResource(R.string.got_it), onClick = actions::dismissError),
                    inCard = true,
                )
            }
            read(ui.read.shown, words, actions::refresh, skeletonRows = 1) {
                rows(ui.folders, { it.key }) { GivenFolderRows(it, actions, pick) { removing = it.key } }
                if (ui.folders.isNotEmpty()) note(writeHint)
            }
            // what there is isn't known yet
            if (ui.read.isLoading) return@KitColumn
            block("add") { KitButton(KitAction(stringResource(R.string.given_folders_add), enabled = !ui.busy) { pick("") }, KitWeight.Secondary) }
        }
    }
    ui.folders.firstOrNull { it.key == removing }?.let { folder ->
        KitConfirm(
            title = folder.name,
            body = stringResource(R.string.given_folders_remove_body),
            confirm = KitAction(stringResource(R.string.given_folders_remove), danger = true) {
                removing = ""
                actions.remove(folder.key)
            },
            onDismiss = { removing = "" },
        )
    }
}

/** One folder: what it is, and under it what agents may do there, or why they can't. */
@Composable
private fun GivenFolderRows(folder: GivenFolderUi, actions: GivenFoldersActions, pick: (key: String) -> Unit, remove: () -> Unit) {
    KitRow(
        folder.name,
        supporting = folder.place.ifEmpty { null },
        titleLines = KIT_WHOLE,
        end = if (folder.busy) KitEnd.Busy(folder.name) else {
            KitEnd.Menu(
                listOf(KitAction(stringResource(R.string.given_folders_remove), danger = true, onClick = remove)),
                stringResource(R.string.burner_more) + " · " + folder.name,
            )
        },
    )
    val problem = when (folder.stateId) {
        Sdk.SidecarGivenFolderErrorRight -> R.string.given_folders_right_lost
        Sdk.SidecarGivenFolderErrorGone -> R.string.given_folders_gone
        Sdk.SidecarGivenFolderErrorAway -> R.string.given_folders_away
        else -> null
    }
    if (problem == null) {
        KitRow(
            stringResource(R.string.given_folders_write),
            enabled = !folder.busy,
            end = KitEnd.Switch(folder.canWrite) { actions.setCanWrite(folder.key, it) },
        )
        return
    }
    val act = if (folder.stateId == Sdk.SidecarGivenFolderErrorAway) KitAction(stringResource(R.string.retry), enabled = !folder.busy, onClick = actions::refresh) else {
        KitAction(stringResource(R.string.given_folders_choose_again), enabled = !folder.busy) { pick(folder.key) }
    }
    KitRow(stringResource(problem), titleLines = KIT_WHOLE, supportingTone = KitTone.Danger, end = KitEnd.Act(act))
}
