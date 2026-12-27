package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.account.folders.FoldersPage
import com.bringyour.network.ui.account.folders.FoldersRow
import com.bringyour.network.ui.account.team.TeamProjectAccess
import com.bringyour.network.ui.account.team.TeamProjectEnd
import com.bringyour.network.ui.account.team.TeamProjectPage
import com.bringyour.network.ui.account.team.TeamProjectsUi
import com.bringyour.network.ui.account.team.repoAccessName
import com.bringyour.network.ui.account.team.repoAccessNotice
import com.bringyour.network.ui.account.team.repoAccessUntil
import com.bringyour.network.ui.account.team.repoAccessWord
import com.bringyour.network.ui.account.team.repoAnsweredOn
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What a repository's own page asks for. */
internal interface RepositoryActions {
    /** Shows it to the Team, or takes it out of what they see. */
    fun setShown(shown: Boolean) = Unit

    /** What this phone has opened of it stays here, or not any more. */
    fun keepOffline(keep: Boolean) = Unit

    /** Asks before somebody's access ends. */
    fun askEnd(accessKey: String) = Unit
    fun cancelEnd() = Unit
    fun confirmEnd(id: Long) = Unit
    fun dismissNotice() = Unit

    /** Who can change files in which of its folders. */
    fun openFolders() = Unit
}

/** Account > Storage > a repository: its address, whether the Team sees it, and who may open it. [onNew] is "New repository". */
@Composable
internal fun RepositoryPage(viewModel: StorageViewModel, row: Repository, onNew: () -> Unit, onClose: () -> Unit) {
    val page = viewModel.projects
    // over the page, which it goes back to
    var folders by rememberSaveable(row.key) { mutableStateOf(false) }
    val actions = remember(viewModel, row.key) {
        object : RepositoryActions {
            override fun keepOffline(keep: Boolean) {
                viewModel.storage.controller?.setRepositoryKeptOffline(row.key, keep)
            }

            override fun setShown(shown: Boolean) {
                page.controller?.setShown(shown)
            }

            override fun askEnd(accessKey: String) {
                page.controller?.askEnd(accessKey)
            }

            override fun cancelEnd() {
                page.controller?.cancelEnd()
            }

            override fun confirmEnd(id: Long) {
                page.controller?.confirmEnd(id)
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }

            override fun openFolders() {
                folders = true
            }
        }
    }
    // the controller that opens after a background holds no page
    LaunchedEffect(page.holder, row.key, row.name) { page.controller?.openPage(row.key, row.name) }
    DisposableEffect(page) { onDispose { page.controller?.openPage("", "") } }
    val ui = page.shown()
    // Storage says beside each whether the Team sees it
    val done = ui?.notice?.takeIf { it.errorId.isEmpty() }?.actId
    LaunchedEffect(done) {
        if (done == Sdk.SidecarTeamProjectActShow || done == Sdk.SidecarTeamProjectActHide) viewModel.storage.controller?.refresh()
    }
    if (folders && row.canOpenFolders) {
        FoldersPage(row.key, row.name, onNewRepository = onNew, onBack = { folders = false })
        return
    }
    RepositoryFrame(row, ui, actions, onClose, storageActId = viewModel.storage.snapshot?.actId.orEmpty())
}

/**
 * The page in its frame, drawn from state alone. [ui] is null until the Team's part is known: the rest needs none of it.
 * [storageActId] is what of the storage is being saved, an Sdk.SidecarStorageAct*, or "".
 */
@Composable
internal fun RepositoryFrame(row: Repository, ui: TeamProjectsUi?, actions: RepositoryActions, onClose: () -> Unit, storageActId: String = "") {
    // never the part of the one that was open before
    val access = ui?.page?.takeIf { it.key == row.key }
    val notice = ui?.notice?.takeIf { access != null }?.let { repoAccessNotice(it) }
    val title = stringResource(R.string.approval_field_access)
    val who = stringResource(R.string.repo_access_who)
    val nobody = stringResource(R.string.repo_access_nobody)
    val elsewhere = repoAnsweredOn(access?.answeredOnName.orEmpty())
    KitScreen(title = row.title, onBack = onClose) {
        KitColumn {
            if (notice != null) {
                block("notice") { KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true) }
            }
            group("repository") { RepositoryRow(row) }
            if (row.canKeepOffline) group("offline") { KeepOfflineRow(row.keepsOffline, storageActId, actions::keepOffline) }
            if (row.canOpenFolders) group("folders") { FoldersRow(actions::openFolders) }
            when {
                access == null -> Unit
                access.readId == Sdk.SidecarReadLoading -> block("access-loading") { KitSkeleton(1) }
                access.readId != Sdk.SidecarReadContent -> Unit
                !access.canManage -> if (elsewhere != null) {
                    title(title, key = "access-title")
                    note(elsewhere, key = "elsewhere")
                }
                else -> managed(access, title, who, nobody, actions)
            }
        }
    }
    access?.end?.let { RepositoryEndQuestion(it, row, actions) }
}

/** The switch shows what is saved and never the press: a second one waits until the first is. */
@Composable
private fun KeepOfflineRow(keeps: Boolean, storageActId: String, onKeep: (Boolean) -> Unit) {
    val words = stringResource(R.string.storage_keep_offline)
    KitRow(
        title = words,
        titleLines = KIT_WHOLE,
        supporting = stringResource(R.string.storage_keep_offline_note),
        end = if (storageActId == Sdk.SidecarStorageActOffline) KitEnd.Busy(words) else KitEnd.Switch(keeps, onKeep),
        enabled = storageActId.isEmpty(),
    )
}

private fun KitColumnScope.managed(access: TeamProjectPage, title: String, who: String, nobody: String, actions: RepositoryActions) {
    if (access.canShow) {
        title(title, key = "access-title")
        group("shown") { RepositoryShownRow(access, actions) }
    }
    title(who, key = "who-title")
    if (access.access.isEmpty()) note(nobody, key = "nobody")
    rows(access.access, { "access:" + it.key }) { RepositoryAccessRow(it, actions) }
}

@Composable
private fun RepositoryShownRow(access: TeamProjectPage, actions: RepositoryActions) {
    val words = stringResource(R.string.storage_repository_for_team)
    KitRow(
        title = words,
        titleLines = KIT_WHOLE,
        supporting = stringResource(if (access.shown) R.string.storage_repository_for_team_note else R.string.repo_access_show_note),
        end = if (access.isChanging) KitEnd.Busy(words) else KitEnd.Switch(access.shown, actions::setShown),
    )
}

@Composable
private fun RepositoryAccessRow(access: TeamProjectAccess, actions: RepositoryActions) {
    val end = stringResource(R.string.repo_access_end)
    KitRow(
        title = repoAccessName(access.personName, access.deviceName),
        supporting = kitFacts(
            repoAccessWord(access.accessId)?.let { stringResource(it) },
            repoAccessUntil(access.untilMillis, open = stringResource(R.string.approvals_lasting_no_end)),
            if (access.oneDevice && access.deviceName.isNotEmpty()) stringResource(R.string.repo_access_one_device, pageName(access.deviceName)) else null,
        ),
        end = if (access.isEnding) KitEnd.Busy(end) else KitEnd.Act(KitAction(end, danger = true) { actions.askEnd(access.key) }),
    )
}

@Composable
private fun RepositoryEndQuestion(end: TeamProjectEnd, row: Repository, actions: RepositoryActions) = KitConfirm(
    title = repositoryEndTitle(end, row),
    body = stringResource(R.string.repo_access_end_line),
    confirm = KitAction(stringResource(R.string.repo_access_end), danger = true) { actions.confirmEnd(end.id) },
    onDismiss = actions::cancelEnd,
)

@Composable
internal fun repositoryEndTitle(end: TeamProjectEnd, row: Repository): String =
    stringResource(R.string.repo_access_end_title, repoAccessName(end.access.personName, end.access.deviceName), pageName(row.title))
