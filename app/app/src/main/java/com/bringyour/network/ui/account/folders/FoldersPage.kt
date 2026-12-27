package com.bringyour.network.ui.account.folders

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** The row on a repository's page that leads to its rules. */
@Composable
internal fun FoldersRow(onOpen: () -> Unit) =
    KitRow(stringResource(R.string.repo_folders_title), titleLines = KIT_WHOLE, end = KitEnd.Go(), onClick = onOpen)

/** Who can change files in which folders of the repository [repository], which this app calls [name]. [onNewRepository] is the app's own "New repository". */
@Composable
internal fun FoldersPage(
    repository: String,
    name: String,
    onNewRepository: () -> Unit,
    onBack: () -> Unit,
    viewModel: FoldersViewModel = hiltViewModel(),
) {
    val page = viewModel.folders
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : FoldersActions {
            private val controller get() = page.controller

            override fun refresh() = controller?.refresh() ?: Unit
            override fun searchPeople(query: String) = controller?.setPersonQuery(query) ?: Unit
            override fun morePeople() = controller?.loadMorePeople() ?: Unit
            override fun openFolder(path: String) = controller?.openFolder(path) ?: Unit
            override fun closeFolder() = controller?.closeFolder() ?: Unit
            override fun startRule() = controller?.startRule() ?: Unit
            override fun startRuleFor(path: String) = controller?.startRuleFor(path) ?: Unit
            override fun editRule(key: String) = controller?.editRule(key) ?: Unit
            override fun askRemove(key: String) = controller?.askRemove(key) ?: Unit
            override fun askLift() = controller?.askLift() ?: Unit
            override fun askOthersWrite(on: Boolean) = controller?.askOthersWrite(on) ?: Unit
            override fun askReset(branchKey: String) = controller?.askReset(branchKey) ?: Unit
            override fun confirm(questionId: Long) = controller?.confirmQuestion(questionId) ?: Unit
            override fun cancel() = controller?.cancelQuestion() ?: Unit
            override fun updateRoles() = controller?.updateRoles() ?: Unit
            override fun putBack() = controller?.putBack() ?: Unit
            override fun dismissNotice() = controller?.dismissNotice() ?: Unit
            override fun searchWho(sheetId: Long, query: String) = controller?.setWhoQuery(sheetId, query) ?: Unit
            override fun moreChoices(sheetId: Long) = controller?.loadMoreChoices(sheetId) ?: Unit
            override fun setWho(sheetId: Long, key: String) = controller?.setWho(sheetId, key) ?: Unit
            override fun browseTo(sheetId: Long, path: String) = controller?.browseTo(sheetId, path) ?: Unit
            override fun addFolder(sheetId: Long, path: String) = controller?.addFolder(sheetId, path) ?: Unit
            override fun removeFolder(sheetId: Long, path: String) = controller?.removeFolder(sheetId, path) ?: Unit
            override fun save(sheetId: Long) = controller?.saveRule(sheetId) ?: Unit
            override fun closeSheet() = controller?.closeSheet() ?: Unit
        }
    }
    // the controller that opens after a background holds no page
    LaunchedEffect(page.holder, repository, name) { page.controller?.openPage(repository, name) }
    DisposableEffect(page) { onDispose { page.controller?.openPage("", "") } }
    // never the rules of the one that was open before
    FoldersFrame(page.shown()?.takeIf { it.key == repository }, host, actions, onNewRepository, onBack)
}

/** The pages in their frame, drawn from state alone: the rules, one folder over them, and the page that makes a rule over both. */
@Composable
internal fun FoldersFrame(ui: FoldersUi?, host: SidecarHostState, actions: FoldersActions, onNewRepository: () -> Unit, onBack: () -> Unit) {
    // what is under another keeps its place
    val places = rememberSaveableStateHolder()
    val sheet = ui?.sheet
    val folder = ui?.folder
    BackHandler {
        when {
            sheet != null -> actions.closeSheet()
            folder != null -> actions.closeFolder()
            else -> onBack()
        }
    }
    when {
        sheet != null -> FoldersRulePage(sheet, actions)
        folder != null -> places.SaveableStateProvider("folder:" + folder.path) { FolderPage(ui, folder, actions) }
        else -> places.SaveableStateProvider("rules") { RulesPage(ui, host, actions, onNewRepository, onBack) }
    }
    ui?.question?.let { FoldersQuestionSheet(it, ui.othersWrite, actions) }
}

/** The question before what takes a yes. Its button alone answers it. */
@Composable
private fun FoldersQuestionSheet(question: FoldersQuestion, othersWrite: Boolean, actions: FoldersActions) {
    val words = foldersAsk(question, othersWrite) ?: return
    KitConfirm(
        title = words.title,
        body = words.text,
        confirm = KitAction(words.yes, danger = words.danger) { actions.confirm(question.id) },
        onDismiss = actions::cancel,
    )
}

/** The scroll of a page with a [notice] at its top: one that comes while the person is further down is brought into view, once. */
@Composable
internal fun rememberFoldersList(notice: FoldersNotice?): LazyListState {
    val list = rememberLazyListState()
    // by its number, so that no name is kept with the page's place
    var told by rememberSaveable { mutableIntStateOf(0) }
    val tells = notice?.hashCode() ?: 0
    LaunchedEffect(tells) {
        if (notice != null && tells != told) list.scrollToItem(0)
        told = tells
    }
    return list
}

internal fun KitColumnScope.foldersNotice(words: String?, dismiss: String, actions: FoldersActions) {
    if (words == null) return
    block("notice") { KitMessage(words, action = KitAction(dismiss, onClick = actions::dismissNotice), inCard = true) }
}

// read here, since a column's own scope is no composition
private class RulesWords(
    val dismiss: String,
    val offers: String,
    val newRepository: String,
    val waiting: String,
    val update: String,
    val rules: String,
    val free: String,
    val start: String,
    val lift: String,
    val branches: String,
    val breaches: String,
    val breachesNote: String,
    val putBack: String,
    val people: String,
    val look: String,
    val search: String,
    val noMatch: String,
    val changes: String,
)

@Composable
private fun rulesWords() = RulesWords(
    dismiss = stringResource(R.string.dismiss),
    offers = stringResource(R.string.repo_folders_new_repository),
    newRepository = stringResource(R.string.storage_repository_new),
    waiting = stringResource(R.string.repo_folders_waiting),
    update = stringResource(R.string.repo_folders_update),
    rules = stringResource(R.string.rules),
    free = stringResource(R.string.repo_folders_free),
    start = stringResource(R.string.repo_folders_start),
    lift = stringResource(R.string.repo_folders_lift),
    branches = stringResource(R.string.skills_branches),
    breaches = stringResource(R.string.repo_folders_breaches),
    breachesNote = stringResource(R.string.repo_folders_breaches_note),
    putBack = stringResource(R.string.repo_folders_put_back),
    people = stringResource(R.string.repo_folders_people),
    look = stringResource(R.string.repo_folders_folder_look),
    search = stringResource(R.string.team_people_search),
    noMatch = stringResource(R.string.bot_agents_no_match),
    changes = stringResource(R.string.repo_folders_changes),
)

@Composable
private fun RulesPage(ui: FoldersUi?, host: SidecarHostState, actions: FoldersActions, onNewRepository: () -> Unit, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.repo_folders_error_failed)
    val readWords = pageWords(read, host, empty = failed, failed = failed, notAllowed = stringResource(R.string.storage_repository_closed))
    val words = rulesWords()
    val notes = ui?.noteIds.orEmpty().mapNotNull { id -> foldersNote(id)?.let { id to stringResource(it) } }
    val notice = ui?.notice?.let { foldersNotice(it) }
    KitScreen(title = stringResource(R.string.repo_folders_title), onBack = onBack) {
        KitColumn(state = rememberFoldersList(ui?.notice)) {
            if (!ui?.name.isNullOrEmpty()) note(othersName(ui.name), key = "name")
            foldersNotice(notice, words.dismiss, actions)
            read(read.shown, readWords, onRetry = actions::refresh, skeletonRows = 6) {
                if (ui == null) return@read
                notes.forEach { (id, text) ->
                    note(text, key = "note:$id")
                    if (id == Sdk.SidecarFoldersNoteReadsAll && ui.offersRepository) {
                        block("offers") { KitMessage(words.offers, action = KitAction(words.newRepository, onClick = onNewRepository), inCard = true) }
                    }
                }
                when (ui.stateId) {
                    Sdk.SidecarFoldersWaiting -> block("waiting") { KitMessage(words.waiting, inCard = true) }
                    Sdk.SidecarFoldersUpdate -> block("update") { KitMessage(words.update, inCard = true) }
                    else -> {
                        rules(ui, words, actions)
                        branches(ui, words, actions)
                        breaches(ui, words, actions)
                        people(ui, words, actions)
                    }
                }
                changes(ui, words)
            }
        }
    }
}

private fun KitColumnScope.rules(ui: FoldersUi, words: RulesWords, actions: FoldersActions) {
    ui.own?.let { own -> group("own") { OwnRow(own) } }
    if (ui.roleChangeId.isNotEmpty()) group("roles") { RolesRow(ui, actions) }
    title(words.rules, key = "title:rules")
    if (ui.stateId == Sdk.SidecarFoldersFree) note(words.free, key = "free")
    else rows(ui.rules, key = { "rule:" + it.key }) { FoldersRuleRow(it, actions) }
    if (ui.canChange) block("start") { KitButton(KitAction(words.start, enabled = ui.canStart, onClick = actions::startRule), KitWeight.Secondary, fill = true) }
    if (ui.stateId == Sdk.SidecarFoldersHeld) group("others") { OthersRow(ui, actions) }
    if (ui.canLift) block("lift") { KitButton(KitAction(words.lift, danger = true, onClick = actions::askLift), KitWeight.Text) }
}

@Composable
private fun OwnRow(own: FoldersPerson) {
    val words = ownWords(own) ?: return
    KitRow(stringResource(words), titleLines = KIT_WHOLE, supporting = if (own.writesId == Sdk.SidecarFoldersWritesSome) folderLines(own.folders) else null)
}

@Composable
private fun RolesRow(ui: FoldersUi, actions: FoldersActions) {
    val words = rolesWords(ui.roleChangeId) ?: return
    val update = stringResource(R.string.repo_folders_roles_update)
    KitRow(
        stringResource(words),
        titleLines = KIT_WHOLE,
        end = when {
            ui.updatesRoles -> KitEnd.Busy(update)
            ui.roleChangeId == Sdk.SidecarFoldersRolesAsk -> KitEnd.Act(KitAction(update, onClick = actions::updateRoles))
            else -> KitEnd.None
        },
    )
}

/** The switch shows what holds and never the press: a press asks first. */
@Composable
private fun OthersRow(ui: FoldersUi, actions: FoldersActions) {
    val words = stringResource(R.string.repo_folders_others)
    KitRow(
        words,
        titleLines = KIT_WHOLE,
        end = if (ui.savesOthers) KitEnd.Busy(words) else KitEnd.Switch(ui.othersWrite, actions::askOthersWrite),
        enabled = ui.canSetOthers || ui.savesOthers,
    )
}

/** A rule: whom it is about, and where they may change files. */
@Composable
internal fun FoldersRuleRow(rule: FoldersRule, actions: FoldersActions) {
    val name = whoName(rule.who)
    KitRow(
        name,
        titleLines = KIT_WHOLE,
        supporting = listOfNotNull(
            if (rule.everywhere) stringResource(R.string.repo_folders_writes_all) else folderLines(rule.folders),
            whoFacts(rule.who),
        ).ifEmpty { null }?.joinToString("\n"),
        supportingTone = if (rule.who.gone) KitTone.Caution else KitTone.Neutral,
        end = when {
            rule.isChanging -> KitEnd.Busy(name)
            rule.canChange -> KitEnd.Menu(
                listOf(KitAction(stringResource(R.string.repo_folders_take_away), danger = true) { actions.askRemove(rule.key) }),
                label = stringResource(R.string.burner_more),
            )
            else -> KitEnd.None
        },
        onClick = if (rule.canChange && !rule.isChanging) ({ actions.editRule(rule.key) }) else null,
    )
}

private fun KitColumnScope.branches(ui: FoldersUi, words: RulesWords, actions: FoldersActions) {
    if (ui.branches.isEmpty()) return
    title(words.branches, key = "title:branches")
    rows(ui.branches, key = { "branch:" + it.key }) { BranchRow(it, actions) }
}

@Composable
private fun BranchRow(branch: FoldersBranch, actions: FoldersActions) {
    val reset = stringResource(R.string.repo_folders_reset)
    val stopped = branch.stateId == Sdk.SidecarFoldersBranchStopped
    KitRow(
        branchName(branch.name),
        titleLines = KIT_WHOLE,
        supporting = listOfNotNull(
            branchWords(branch),
            if (branch.deviceName.isBlank()) null else othersName(branch.deviceName),
            if (branch.resetElsewhere) stringResource(R.string.repo_folders_reset_elsewhere) else null,
        ).ifEmpty { null }?.joinToString("\n"),
        supportingTone = if (stopped) KitTone.Caution else KitTone.Neutral,
        end = when {
            branch.isResetting -> KitEnd.Busy(reset)
            branch.canReset -> KitEnd.Act(KitAction(reset, danger = true) { actions.askReset(branch.key) })
            else -> KitEnd.None
        },
    )
}

private fun KitColumnScope.breaches(ui: FoldersUi, words: RulesWords, actions: FoldersActions) {
    if (ui.breachCount == 0L) return
    val more = ui.breaches.size < ui.breachCount
    title(if (more) kitFacts(words.breaches, kitCount(ui.breachCount)).orEmpty() else words.breaches, key = "title:breaches")
    note(words.breachesNote, key = "breaches:note")
    rows(ui.breaches, key = { "breach:" + it.key }) { breach ->
        KitRow(breachWords(breach), titleLines = KIT_WHOLE, supporting = byLine(breach.deviceName, breach.atMillis))
    }
    if (ui.canPutBack || ui.putsBack) {
        block("put-back") { KitButton(KitAction(words.putBack, onClick = actions::putBack), KitWeight.Secondary, fill = true, busy = ui.putsBack) }
    }
}

private fun KitColumnScope.people(ui: FoldersUi, words: RulesWords, actions: FoldersActions) {
    title(words.people, key = "title:people", action = KitAction(words.look) { actions.openFolder("") })
    block("people:search") { KitListSearch(ui.personQuery, words.search, actions::searchPeople) }
    if (ui.people.isEmpty() && ui.personQuery.isNotBlank()) note(words.noMatch, key = "people:none")
    rows(ui.people, key = { "person:" + it.key }) { FoldersPersonRow(it) }
    more(if (ui.morePeople) KitMore.Ready else KitMore.End, failed = "", key = "people:more", onMore = actions::morePeople)
}

/** What the rules come to for one person. */
@Composable
internal fun FoldersPersonRow(person: FoldersPerson) = KitRow(
    if (person.name.isBlank()) stringResource(R.string.repo_folders_who_unnamed) else othersName(person.name),
    titleLines = KIT_WHOLE,
    supporting = personLines(person),
    end = if (person.own) KitEnd.Value(stringResource(R.string.team_people_you)) else KitEnd.None,
)

private fun KitColumnScope.changes(ui: FoldersUi, words: RulesWords) {
    if (ui.changes.isEmpty()) return
    title(words.changes, key = "title:changes")
    rows(ui.changes, key = { "change:" + it.key }) { change ->
        KitRow(
            stringResource(R.string.repo_folders_change, somebody(change.personName)),
            titleLines = KIT_WHOLE,
            supporting = byLine(
                change.deviceName,
                change.atMillis,
                if (change.now) stringResource(R.string.repo_folders_change_now) else null,
                if (change.unreadable) stringResource(R.string.repo_folders_change_unreadable) else null,
            ),
        )
    }
}
