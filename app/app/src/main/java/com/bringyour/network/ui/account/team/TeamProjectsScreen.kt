package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.folders.FoldersPage
import com.bringyour.network.ui.account.folders.FoldersRow
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.pageWritten
import com.bringyour.network.ui.kit.rememberKitFormText
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What the Team's repositories ask for. An id names the sheet that the person sees: a call for an older one does nothing. */
internal interface TeamProjectsActions {
    fun refresh() = Unit
    fun more() = Unit
    fun search(text: String) = Unit
    fun startAsk(key: String) = Unit
    fun setAccess(id: Long, accessId: String) = Unit
    fun setHours(id: Long, hours: Long) = Unit
    fun setReason(id: Long, text: String) = Unit
    fun send(id: Long) = Unit
    fun closeAsk() = Unit
    fun takeBack(key: String) = Unit
    fun dismissNotice() = Unit
    fun open(project: TeamProject) = Unit

    /** Who can change files in which folders of the one that is open. */
    fun openFolders() = Unit
}

/** Account > Team > Repositories: what the Team's people show each other, asking for access to one, and one's own page. */
@Composable
internal fun TeamProjectsPage(viewModel: TeamViewModel, place: TeamPlace, onNewRepository: () -> Unit, onBack: () -> Unit) {
    val page = viewModel.projects
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : TeamProjectsActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun more() {
                page.controller?.loadMore()
            }

            override fun search(text: String) {
                page.controller?.setQuery(text)
            }

            override fun startAsk(key: String) {
                page.controller?.startAsk(key)
            }

            override fun setAccess(id: Long, accessId: String) {
                page.controller?.setAskAccess(id, accessId)
            }

            override fun setHours(id: Long, hours: Long) {
                page.controller?.setAskHours(id, hours)
            }

            override fun setReason(id: Long, text: String) {
                page.controller?.setAskReason(id, text)
            }

            override fun send(id: Long) {
                page.controller?.sendAsk(id)
            }

            override fun closeAsk() {
                page.controller?.closeAsk()
            }

            override fun takeBack(key: String) {
                page.controller?.takeBack(key)
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }

            override fun open(project: TeamProject) = viewModel.openProject(project)
            override fun openFolders() = viewModel.open(TeamPlace.ProjectFolders)
        }
    }
    // the Team has none of this any more, or the person isn't in it: the row that led here is gone too
    val gone = ui?.read?.shown?.body.let { it == KitBody.Unavailable || it == KitBody.NotAllowed }
    LaunchedEffect(gone) { if (gone) viewModel.leaveProjects() }
    val opened = viewModel.project
    val project = opened?.let { ui?.projects.orEmpty().firstOrNull { row -> row.key == it.key } ?: it }
    // it may stand further down than the list was read, or be named otherwise than what was searched
    val left = opened != null && ui != null && ui.readsAll && ui.projects.none { it.key == opened.key }
    LaunchedEffect(left) { if (left) viewModel.projectGone() }
    when {
        place == TeamPlace.ProjectFolders && project != null -> FoldersPage(project.key, project.name, onNewRepository, onBack)
        place != TeamPlace.Projects && project != null -> TeamProjectFrame(project, ui?.notice, actions, onBack)
        else -> TeamProjectsFrame(ui, viewModel.hostState.now(), actions, onBack)
    }
    ui?.ask?.let { TeamProjectAskSheet(it, actions) }
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun TeamProjectsFrame(ui: TeamProjectsUi?, host: SidecarHostState, actions: TeamProjectsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.repo_access_empty) + "\n" + stringResource(R.string.repo_access_empty_line),
        failed = stringResource(R.string.storage_repositories_failed),
    )
    val line = stringResource(R.string.repo_access_line)
    val search = stringResource(R.string.repo_access_search)
    val noMatch = stringResource(R.string.repo_access_no_match)
    val notice = ui?.notice?.let { repoAccessNotice(it) }
    KitScreen(title = stringResource(R.string.git_repositories), onBack = onBack) {
        KitColumn {
            if (notice != null) {
                block("notice") { KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true) }
            }
            note(line, key = "line")
            if (ui?.showSearch == true) block("search") { KitListSearch(ui.query, search, actions::search) }
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                if (ui == null) return@read
                if (ui.noMatch) note(noMatch, key = "no-match")
                rows(ui.projects, { "project:" + it.key }) { TeamProjectRow(it, actions) }
                more(if (ui.hasMore) KitMore.Ready else KitMore.End, words.failed, onMore = actions::more)
            }
        }
    }
}

/** One repository's page: what the row says, with all that its owner wrote of it. */
@Composable
internal fun TeamProjectFrame(project: TeamProject, notice: TeamProjectNotice?, actions: TeamProjectsActions, onBack: () -> Unit) {
    val said = notice?.let { repoAccessNotice(it) }
    val dismiss = stringResource(R.string.dismiss)
    KitScreen(title = project.name, onBack = onBack) {
        KitColumn {
            if (said != null) block("notice") { KitMessage(said, action = KitAction(dismiss, onClick = actions::dismissNotice), inCard = true) }
            group("project") { TeamProjectRow(project, actions, ofItsPage = true) }
            if (project.canOpenFolders) group("folders") { FoldersRow(actions::openFolders) }
        }
    }
}

@Composable
private fun TeamProjectRow(project: TeamProject, actions: TeamProjectsActions, ofItsPage: Boolean = false) {
    val ask = stringResource(R.string.repo_access_ask)
    val takeBack = stringResource(R.string.approvals_lasting_take_back)
    KitRow(
        title = project.name,
        titleLines = if (ofItsPage) KIT_WHOLE else 0,
        supporting = listOfNotNull(
            // in the list one line of what the owner wrote, however they wrote it
            if (ofItsPage) project.description.trim().ifEmpty { null }?.let(::pageWritten)
            else project.description.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.let { pageName(it.shortened()) },
            if (project.personName.isEmpty()) null else pageAddress(project.personName),
            teamProjectState(project),
        ).joinToString("\n"),
        end = when {
            project.isTakingBack -> KitEnd.Busy(takeBack)
            project.canTakeBack -> KitEnd.Act(KitAction(takeBack) { actions.takeBack(project.key) })
            project.canAsk -> KitEnd.Act(KitAction(ask) { actions.startAsk(project.key) })
            ofItsPage -> KitEnd.None
            else -> KitEnd.Go()
        },
        onClick = if (ofItsPage) null else ({ actions.open(project) }),
    )
}

private const val DESCRIPTION_CHARS = 80

private fun String.shortened(): String = if (length <= DESCRIPTION_CHARS) this else take(DESCRIPTION_CHARS - 1).trimEnd() + "…"

/** What the repository is to the person; null for one that they have nothing of and may ask for. */
@Composable
internal fun teamProjectState(project: TeamProject): String? = when (project.stateId) {
    Sdk.SidecarTeamProjectNone -> if (project.closed) stringResource(R.string.repo_access_closed) else null
    Sdk.SidecarTeamProjectWaiting -> listOfNotNull(
        stringResource(R.string.repo_access_waiting, pageDate(project.answerUntilMillis, time = true)),
        repoAnsweredOn(project.answeredOnName),
    ).joinToString(" ")
    Sdk.SidecarTeamProjectApproved -> stringResource(R.string.repo_access_approved)
    Sdk.SidecarTeamProjectAllowed ->
        kitFacts(repoAccessWord(project.accessId)?.let { stringResource(it) }, repoAccessUntil(project.untilMillis, open = null))
    Sdk.SidecarTeamProjectDenied -> stringResource(R.string.repo_access_denied)
    Sdk.SidecarTeamProjectExpired -> stringResource(R.string.repo_access_expired)
    Sdk.SidecarTeamProjectEnded -> stringResource(R.string.repo_access_ended)
    Sdk.SidecarTeamProjectOwn -> stringResource(R.string.bot_file_yours)
    else -> null
}

@Composable
private fun TeamProjectAskSheet(ask: TeamProjectAsk, actions: TeamProjectsActions) = KitSheet(
    title = teamProjectAskTitle(ask),
    // one that is being sent goes once it was
    onDismiss = actions::closeAsk,
    foot = { TeamProjectAskFoot(ask, actions) },
) { TeamProjectAskContent(ask, actions) }

@Composable
internal fun teamProjectAskTitle(ask: TeamProjectAsk): String =
    if (ask.project == null) stringResource(R.string.repo_access_ask) else stringResource(R.string.repo_access_ask_title, pageName(ask.project.name))

/** What to ask for: to do what, for how long, and why. It gives nothing away, and says what a yes would replace. */
@Composable
internal fun TeamProjectAskContent(ask: TeamProjectAsk, actions: TeamProjectsActions) {
    val enabled = !ask.sending && ask.project != null
    val reason = rememberKitFormText(ask.reason)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        repoAnsweredOn(ask.project?.answeredOnName.orEmpty())?.let { KitNote(it) }
        val ways = ask.accessIds.mapNotNull { id -> repoAccessWord(id)?.let { KitOption(id, stringResource(it), enabled = ask.project != null) } }
        if (1 < ways.size) {
            Labeled(stringResource(R.string.approval_field_access)) { KitChoice(ways, ask.accessId, onSelect = { actions.setAccess(ask.id, it) }, busy = ask.sending) }
        } else {
            repoAccessWord(ask.accessId)?.let { way ->
                KitGroup { KitRow(stringResource(R.string.approval_field_access), end = KitEnd.Value(stringResource(way))) }
            }
        }
        val times = ask.hourChoices.mapNotNull { hours -> repoAccessHours(hours)?.let { KitOption(hours, stringResource(it), enabled = ask.project != null) } }
        Labeled(stringResource(R.string.repo_access_how_long), stringResource(R.string.repo_access_shorter)) {
            KitChoice(times, ask.hours, onSelect = { actions.setHours(ask.id, it) }, busy = ask.sending)
        }
        URTextInput(
            value = reason.field,
            onValueChange = { next -> reason.type(next) { actions.setReason(ask.id, it) } },
            label = stringResource(R.string.repo_access_reason),
            isValid = !ask.reasonTooLong,
            supportingText = if (ask.reasonTooLong) stringResource(R.string.repo_access_reason_long) else null,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            maxLines = REASON_LINES,
        )
        if (ask.replaces) {
            KitNote(
                if (ask.replacesUntilMillis == 0L) stringResource(R.string.repo_access_replaces_yours_open)
                else stringResource(R.string.repo_access_replaces_yours, pageDate(ask.replacesUntilMillis, time = true)),
                tone = KitTone.Caution,
            )
        }
    }
}

private const val REASON_LINES = 5

@Composable
private fun Labeled(label: String, note: String? = null, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
    KitNote(label)
    content()
    if (note != null) KitNote(note)
}

@Composable
internal fun ColumnScope.TeamProjectAskFoot(ask: TeamProjectAsk, actions: TeamProjectsActions) {
    if (ask.errorId.isNotEmpty()) {
        KitMessage(repoAccessError(ask.errorId, ask.project?.answeredOnName.orEmpty()), inCard = true)
    }
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !ask.sending, onClick = actions::closeAsk), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.send), enabled = ask.canSend && !ask.sending) { actions.send(ask.id) },
                KitWeight.Primary,
                fill = true,
                busy = ask.sending,
            )
        },
    )
}
