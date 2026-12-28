package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamProject
import com.bringyour.sdk.SidecarTeamProjectAccess
import com.bringyour.sdk.SidecarTeamProjectAsk
import com.bringyour.sdk.SidecarTeamProjectNotice
import com.bringyour.sdk.SidecarTeamProjectPage
import com.bringyour.sdk.SidecarTeamProjectsSnapshot
import com.bringyour.sdk.SidecarTeamProjectsViewController

/**
 * The repositories that the Team's people show each other, and who may open
 * one of the person's own (sdk, sidecar_team_projects_view_controller.go).
 * What may be asked, by whom and for how long is decided there. Names,
 * descriptions and reasons are other people's words.
 */
@Immutable
internal data class TeamProjectsUi(
    val read: PageRead,
    val projects: List<TeamProject> = emptyList(),
    val hasMore: Boolean = false,
    val showSearch: Boolean = false,
    val query: String = "",
    // nothing is like what was searched
    val noMatch: Boolean = false,
    // the sheet that asks, null while it is closed
    val ask: TeamProjectAsk? = null,
    // the repository whose own page is open, null for none
    val page: TeamProjectPage? = null,
    // what came of the last act, until it was read
    val notice: TeamProjectNotice? = null,
) {
    /** [projects] are all that there are, and not the ones read so far or like what was searched. */
    val readsAll: Boolean get() = !hasMore && query.isBlank() && (read.shown.body == KitBody.Content || read.shown.body == KitBody.Empty)
}

@Immutable
internal data class TeamProject(
    val key: String,
    val name: String,
    val description: String = "",
    // whose it is, "" where the network has no address of them
    val personName: String = "",
    // the device where requests are answered
    val answeredOnName: String = "",
    // an Sdk.SidecarTeamProject*
    val stateId: String = Sdk.SidecarTeamProjectNone,
    // an Sdk.SidecarAccess*, and until when, 0 for no end
    val accessId: String = "",
    val untilMillis: Long = 0,
    val answerUntilMillis: Long = 0,
    val canAsk: Boolean = false,
    val closed: Boolean = false,
    val canTakeBack: Boolean = false,
    val isTakingBack: Boolean = false,
    // the row to who can change files in which folders is there
    val canOpenFolders: Boolean = false,
)

/** The sheet that asks. [id] is this opening's own, which each of its calls names. */
@Immutable
internal data class TeamProjectAsk(
    val id: Long,
    // null once it isn't shown any more
    val project: TeamProject?,
    // an Sdk.SidecarTeamStep*
    val stateId: String = Sdk.SidecarTeamStepEdit,
    val accessIds: List<String> = emptyList(),
    val accessId: String = "",
    val hourChoices: List<Long> = emptyList(),
    val hours: Long = 0,
    val reason: String = "",
    val reasonTooLong: Boolean = false,
    val canSend: Boolean = false,
    // a yes takes the place of what they have, which ends then, 0 for no end
    val replaces: Boolean = false,
    val replacesUntilMillis: Long = 0,
    // an Sdk.SidecarTeamProjectError*, "" for none
    val errorId: String = "",
) {
    val sending: Boolean get() = stateId == Sdk.SidecarTeamStepSending
}

/** Whether the Team sees one repository, and who may open it. */
@Immutable
internal data class TeamProjectPage(
    val key: String,
    // an Sdk.SidecarRead*
    val readId: String,
    // this device decides about it; else [answeredOnName] does
    val canManage: Boolean = false,
    val answeredOnName: String = "",
    val shown: Boolean = false,
    val canShow: Boolean = false,
    val isChanging: Boolean = false,
    val access: List<TeamProjectAccess> = emptyList(),
    // the question before one ends
    val end: TeamProjectEnd? = null,
)

@Immutable
internal data class TeamProjectAccess(
    val key: String,
    val personName: String,
    val deviceName: String = "",
    val oneDevice: Boolean = false,
    val accessId: String = "",
    val untilMillis: Long = 0,
    val isEnding: Boolean = false,
)

@Immutable
internal data class TeamProjectEnd(val id: Long, val access: TeamProjectAccess)

/** What came of an act: [errorId] "" where it was done. */
@Immutable
internal data class TeamProjectNotice(
    // an Sdk.SidecarTeamProjectAct*
    val actId: String,
    val errorId: String = "",
    val personName: String = "",
    val answeredOnName: String = "",
)

internal fun teamProjectsController(controller: SidecarTeamProjectsViewController) =
    object : KitController<SidecarTeamProjectsSnapshot, TeamProjectsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamProjectsSnapshot? = controller.snapshot
        override fun version(snapshot: SidecarTeamProjectsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamProjectsSnapshot, previous: TeamProjectsUi?) = TeamProjectsUi(
            read = snapshot.read.toPage(),
            projects = sdkValues(snapshot.projects.len(), snapshot.projects::get, ::teamProject),
            hasMore = snapshot.moreProjects,
            showSearch = snapshot.sizeId == Sdk.SidecarSizeMedium || snapshot.sizeId == Sdk.SidecarSizeLarge,
            query = snapshot.query,
            noMatch = snapshot.matchCount == 0L && snapshot.query.isNotBlank(),
            ask = snapshot.ask?.let(::teamProjectAsk),
            page = snapshot.page?.let(::teamProjectPage),
            notice = snapshot.notice?.let(::teamProjectNotice),
        )
    }

private fun teamProject(project: SidecarTeamProject) = TeamProject(
    key = project.key,
    name = project.name,
    description = project.description,
    personName = project.personName,
    answeredOnName = project.answeredOnName,
    stateId = project.stateId,
    accessId = project.accessId,
    untilMillis = project.untilMillis,
    answerUntilMillis = project.answerUntilMillis,
    canAsk = project.canAsk,
    closed = project.closed,
    canTakeBack = project.canTakeBack,
    isTakingBack = project.isTakingBack,
    canOpenFolders = project.canOpenFolders,
)

private fun teamProjectAsk(ask: SidecarTeamProjectAsk) = TeamProjectAsk(
    id = ask.id,
    project = ask.project?.let(::teamProject),
    stateId = ask.stateId,
    accessIds = sdkValues(ask.accessIds.len(), ask.accessIds::get) { it },
    accessId = ask.accessId,
    hourChoices = List(ask.hourChoices.len().toInt()) { ask.hourChoices.get(it.toLong()) },
    hours = ask.hours,
    reason = ask.reason,
    reasonTooLong = ask.reasonTooLong,
    canSend = ask.canSend,
    replaces = ask.replaces,
    replacesUntilMillis = ask.replacesUntilMillis,
    errorId = ask.errorId,
)

private fun teamProjectPage(page: SidecarTeamProjectPage) = TeamProjectPage(
    key = page.key,
    readId = page.readId,
    canManage = page.canManage,
    answeredOnName = page.answeredOnName,
    shown = page.shown,
    canShow = page.canShow,
    isChanging = page.isChanging,
    access = sdkValues(page.access.len(), page.access::get, ::teamProjectAccess),
    end = page.end?.let { TeamProjectEnd(it.id, teamProjectAccess(it.access)) },
)

private fun teamProjectAccess(access: SidecarTeamProjectAccess) = TeamProjectAccess(
    key = access.key,
    personName = access.personName,
    deviceName = access.deviceName,
    oneDevice = access.oneDevice,
    accessId = access.accessId,
    untilMillis = access.untilMillis,
    isEnding = access.isEnding,
)

private fun teamProjectNotice(notice: SidecarTeamProjectNotice) =
    TeamProjectNotice(notice.actId, notice.errorId, notice.personName, notice.answeredOnName)

/** What somebody may do in a repository; null for a way that this build has no words for. */
@StringRes
internal fun repoAccessWord(accessId: String): Int? = when (accessId) {
    Sdk.SidecarAccessReader -> R.string.team_rule_way_read
    Sdk.SidecarAccessWriter -> R.string.team_rule_way_write
    Sdk.SidecarAccessDeposit -> R.string.repo_access_add_only
    else -> null
}

/** A time that access can be asked for or given; null for hours that this build has no words for. */
@StringRes
internal fun repoAccessHours(hours: Long): Int? = when (hours) {
    1L -> R.string.filelink_hour
    24L -> R.string.filelink_day
    168L -> R.string.filelink_week
    720L -> R.string.filelink_month
    else -> null
}

/** Why an act did nothing, or that nobody knows yet whether it did. */
@Composable
internal fun repoAccessError(errorId: String, answeredOnName: String): String = when (errorId) {
    Sdk.SidecarTeamProjectErrorLimit -> stringResource(R.string.repo_access_error_limit)
    Sdk.SidecarTeamProjectErrorClosed -> stringResource(R.string.repo_access_error_closed)
    Sdk.SidecarTeamProjectErrorGone -> stringResource(R.string.repo_access_error_gone)
    Sdk.SidecarTeamProjectErrorElsewhere ->
        if (answeredOnName.isEmpty()) stringResource(R.string.repo_access_error_gone)
        else stringResource(R.string.repo_access_error_elsewhere, pageName(answeredOnName))
    Sdk.SidecarTeamProjectErrorOff -> stringResource(R.string.repo_access_error_off)
    Sdk.SidecarTeamProjectErrorUnsure -> stringResource(R.string.repo_access_error_unsure)
    Sdk.SidecarTeamProjectErrorNotConfirmed -> stringResource(R.string.repo_access_error_not_confirmed)
    Sdk.SidecarTeamProjectErrorOffline -> stringResource(R.string.bot_thr_offline)
    else -> stringResource(R.string.filelink_error_failed)
}

/** On which device requests are answered; null where it has no name. */
@Composable
internal fun repoAnsweredOn(deviceName: String): String? =
    if (deviceName.isEmpty()) null else stringResource(R.string.repo_access_answered_on, pageName(deviceName))

/** What came of the last act; null for one that this build doesn't know. */
@Composable
internal fun repoAccessNotice(notice: TeamProjectNotice): String? = when {
    notice.errorId.isNotEmpty() -> repoAccessError(notice.errorId, notice.answeredOnName)
    notice.actId == Sdk.SidecarTeamProjectActAsk ->
        listOfNotNull(stringResource(R.string.repo_access_asked), repoAnsweredOn(notice.answeredOnName)).joinToString(" ")
    notice.actId == Sdk.SidecarTeamProjectActTakeBack -> stringResource(R.string.repo_access_taken_back)
    notice.actId == Sdk.SidecarTeamProjectActShow -> stringResource(R.string.storage_repository_shown)
    notice.actId == Sdk.SidecarTeamProjectActHide -> stringResource(R.string.repo_access_hidden)
    notice.actId == Sdk.SidecarTeamProjectActEnd -> stringResource(R.string.repo_access_end_done, teamPersonName(notice.personName))
    else -> null
}

/** Who it is: the address, else the device that asked or that it is for. */
@Composable
internal fun repoAccessName(personName: String, deviceName: String): String =
    if (personName.isEmpty() && deviceName.isNotEmpty()) pageName(deviceName) else teamPersonName(personName)

/** "Until 3 March, 14:00"; [open] for access without an end. */
@Composable
internal fun repoAccessUntil(untilMillis: Long, open: String?): String? =
    if (untilMillis == 0L) open else stringResource(R.string.bot_thr_until, pageDate(untilMillis, time = true))
