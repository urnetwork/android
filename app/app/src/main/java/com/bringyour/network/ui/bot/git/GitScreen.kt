package com.bringyour.network.ui.bot.git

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
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import kotlinx.serialization.Serializable

/** Git and sign-ins, from Settings > Agents. With [person] it opens at the name for commits, as Bot's row asks. */
@Serializable
internal data class GitRoute(val person: Boolean = false)

/** Where the other sign-ins are, each null where the app has no such page. */
internal class GitPages(
    val connectedServices: (() -> Unit)? = null,
    val providerKeys: (() -> Unit)? = null,
    val plans: (() -> Unit)? = null,
)

/** What is open over the page. A detail or a question about one thing names it beside this. */
internal enum class GitSheet { None, Person, AddKey, Key, ReplaceKey, RemoveKey, AddRepository, Repository, RepositoryKey, RepositoryCloud, RemoveRepository, AddHost, Host, RemoveHost }

@Composable
internal fun GitScreen(onBack: () -> Unit, pages: GitPages, openPerson: Boolean = false, viewModel: GitViewModel = hiltViewModel()) {
    val host by viewModel.host.collectAsState()
    GitFrame(viewModel.page.shown() ?: GitUi(read = pageReadOf(host)), viewModel.actions, onBack, pages, host, openPerson)
}

/** The page over its values, with what is open over it. */
@Composable
internal fun GitFrame(
    ui: GitUi,
    actions: GitActions,
    onBack: () -> Unit,
    pages: GitPages,
    host: SidecarHostState = SidecarHostState.Online,
    openPerson: Boolean = false,
) {
    var sheet by rememberSaveable { mutableStateOf(GitSheet.None) }
    var about by rememberSaveable { mutableStateOf("") }
    var personOpened by rememberSaveable { mutableStateOf(!openPerson) }
    val open = { next: GitSheet, name: String ->
        // what is said of the last act isn't said of this one
        actions.dismissNotice()
        sheet = next
        about = name
    }
    LaunchedEffect(ui.canChange) {
        if (!personOpened && ui.canChange) {
            personOpened = true
            open(GitSheet.Person, "")
        }
    }
    // a form closes once what it asked for is done, and stays with its words where it was refused
    LaunchedEffect(ui.notice.id) { if (gitNoticeIsDone(ui.notice.id)) sheet = GitSheet.None }
    GitPage(ui, actions, onBack, pages, host, inSheet = sheet != GitSheet.None || ui.ask != null, open = open)
    GitSheets(ui, actions, sheet, about, open)
}

/** Whether a notice says that a change was made, or that there was none to make. */
internal fun gitNoticeIsDone(noticeId: String): Boolean =
    noticeId.isNotEmpty() && noticeId != Sdk.SidecarGitNoticeRefused && noticeId != Sdk.SidecarGitNoticeCheck

@Composable
internal fun GitPage(
    ui: GitUi,
    actions: GitActions,
    onBack: () -> Unit,
    pages: GitPages,
    host: SidecarHostState,
    inSheet: Boolean,
    open: (GitSheet, String) -> Unit,
) {
    val words = pageWords(
        read = ui.read,
        host = host,
        empty = "",
        failed = stringResource(R.string.load_failed),
        unavailable = if (ui.read.errorId.isEmpty()) null else stringResource(gitRefusalWords(ui.read.errorId).takeIf { it != 0 } ?: R.string.something_went_wrong),
    )
    val texts = GitTexts(
        keys = stringResource(R.string.git_keys),
        keysNote = stringResource(R.string.git_keys_note),
        repositories = stringResource(R.string.git_repositories),
        repositoriesNote = stringResource(R.string.git_repositories_note),
        hosts = stringResource(R.string.git_hosts),
        hostsNote = stringResource(R.string.git_hosts_note),
        signIns = stringResource(R.string.git_sign_ins),
        add = stringResource(R.string.add),
    )
    // a sheet says what became of its own act
    val notice = if (inSheet || ui.newKey != null) null else gitNoticeText(ui.notice)
    val off = if (ui.offId.isEmpty()) null else gitRefusalText(GitNotice(refusalId = ui.offId))
    val unread = if (ui.unreadCount == 0) null else pluralStringResource(R.plurals.git_unread_count, ui.unreadCount, ui.unreadCount)
    KitScreen(title = stringResource(R.string.git_title), onBack = onBack) {
        KitColumn {
            if (notice != null) {
                block("notice") { KitMessage(notice, action = KitAction(stringResource(R.string.got_it), onClick = actions::dismissNotice), inCard = true) }
            }
            read(ui.read.shown, words, actions::refresh, skeletonRows = 4) { content(ui, open, texts, off, unread) }
            signIns(pages, texts)
        }
    }
}

private class GitTexts(
    val keys: String,
    val keysNote: String,
    val repositories: String,
    val repositoriesNote: String,
    val hosts: String,
    val hostsNote: String,
    val signIns: String,
    val add: String,
)

private fun KitColumnScope.content(ui: GitUi, open: (GitSheet, String) -> Unit, texts: GitTexts, off: String?, unread: String?) {
    if (off != null) block("off") { KitMessage(off, inCard = true) }
    group("person") { PersonRow(ui) { open(GitSheet.Person, "") } }
    val add = { sheet: GitSheet -> if (ui.canChange) KitAction(texts.add, onClick = { open(sheet, "") }) else null }
    title(texts.keys, key = "keys", action = add(GitSheet.AddKey))
    if (ui.keys.isEmpty()) block("keys:none") { KitMessage(stringResource(R.string.git_refused_no_key), inCard = true) }
    rows(ui.keys, { "key:" + it.key }) { KeyRow(it, ui.actKey == it.key) { open(GitSheet.Key, it.key) } }
    note(texts.keysNote)
    title(texts.repositories, key = "repositories", action = add(GitSheet.AddRepository))
    if (ui.repositories.isEmpty()) block("repositories:none") { KitMessage(stringResource(R.string.git_repositories_none), inCard = true) }
    rows(ui.repositories, { "repository:" + it.name }) { RepositoryRow(it, ui.actKey == it.name) { open(GitSheet.Repository, it.name) } }
    note(texts.repositoriesNote)
    title(texts.hosts, key = "hosts", action = add(GitSheet.AddHost))
    rows(ui.hosts, { "host:" + it.name }) { HostRow(it, ui.actKey == it.name) { open(GitSheet.Host, it.name) } }
    note(texts.hostsNote)
    if (unread != null) note(unread, "unread")
}

/** The other credentials an agent's tools use, each on the page that has it already. */
private fun KitColumnScope.signIns(pages: GitPages, texts: GitTexts) {
    val rows = listOfNotNull(
        pages.connectedServices?.let { R.string.settings_connected_services to it },
        pages.providerKeys?.let { R.string.git_provider_keys to it },
        pages.plans?.let { R.string.account_plans to it },
    )
    if (rows.isEmpty()) return
    title(texts.signIns, key = "signins")
    rows(rows, { "signin:" + it.first }) { (name, go) -> KitRow(stringResource(name), end = KitEnd.Go(), onClick = go) }
}

@Composable
private fun PersonRow(ui: GitUi, onClick: () -> Unit) {
    val person = ui.person
    KitRow(
        title = stringResource(R.string.git_person),
        supporting = if (person == null) stringResource(R.string.git_person_none) else person.name + "\n" + pageAddress(person.email),
        end = if (person == null && ui.askPersonId.isNotEmpty()) KitEnd.Chip(stringResource(R.string.git_person_needed), KitTone.Caution) else KitEnd.Go(),
        enabled = ui.canChange,
        onClick = onClick,
    )
}

@Composable
private fun KeyRow(key: GitKey, busy: Boolean, onClick: () -> Unit) {
    KitRow(
        title = gitKeyName(key),
        supporting = gitKeyLine(key) ?: key.fingerprint?.let { gitFingerprintText(it) },
        end = if (busy) KitEnd.Busy(gitKeyName(key)) else KitEnd.Go(),
        onClick = onClick,
    )
}

@Composable
private fun RepositoryRow(repository: GitRepository, busy: Boolean, onClick: () -> Unit) {
    KitRow(
        // a person tells two repositories apart by the end of the name
        title = pageAddress(repository.name),
        titleLines = KIT_WHOLE,
        supporting = if (repository.blockedId.isEmpty()) null else gitRefusalText(GitNotice(refusalId = repository.blockedId, hostName = repository.hostName)),
        end = if (busy) KitEnd.Busy(repository.name) else KitEnd.Go(),
        onClick = onClick,
    )
}

@Composable
private fun HostRow(host: GitHost, busy: Boolean, onClick: () -> Unit) {
    KitRow(
        title = pageAddress(host.name),
        titleLines = KIT_WHOLE,
        supporting = when {
            host.needsOwnConnection && !host.ownConnection -> stringResource(R.string.git_refused_own_connection)
            host.known -> stringResource(R.string.git_host_known)
            0 < host.confirmedAtMillis -> stringResource(R.string.git_host_confirmed, pageTime(host.confirmedAtMillis))
            else -> stringResource(R.string.git_refused_host_unknown)
        },
        end = if (busy) KitEnd.Busy(host.name) else KitEnd.Go(),
        onClick = onClick,
    )
}
