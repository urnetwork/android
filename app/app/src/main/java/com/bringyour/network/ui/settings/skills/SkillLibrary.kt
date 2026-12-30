package com.bringyour.network.ui.settings.skills

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.storage.storageSize
import com.bringyour.network.ui.bot.BotPageViewModel
import com.bringyour.network.ui.bot.botPageViewModel
import com.bringyour.network.ui.bot.controller
import com.bringyour.network.ui.bot.host
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.storageWords
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMissingCommandsReport
import com.bringyour.sdk.SidecarSkillLibrarySnapshot
import com.bringyour.sdk.SidecarSkillLibraryViewController
import kotlinx.serialization.Serializable

/** T87: the skills that agents find on this device, and the report of missing commands (sdk, sidecar_skill_library_view_controller.go). */
@Immutable
internal data class SkillLibraryUi(
    // of the library and the person's own skills
    val read: PageRead,
    // an Sdk.SidecarSkillLibrary* value
    val stateId: String = "",
    // whether new sessions on this device use it
    val on: Boolean = false,
    val canSetOn: Boolean = false,
    // of the library that is here, else 0
    val skillCount: Int = 0,
    val madeAtMillis: Long = 0,
    val byteCount: Long = 0,
    // why the last download of it failed, in the core's words
    val problem: String = "",
    val canDelete: Boolean = false,
    val deleting: Boolean = false,
    val canBring: Boolean = false,
    val bringing: Boolean = false,
    val canUpdate: Boolean = false,
    val updating: Boolean = false,
    val own: List<OwnSkill> = emptyList(),
    // why the person's own can't be read now, in the core's words: [own] is then what was read before
    val ownProblem: String = "",
    val reportRead: PageRead,
    val reportOn: Boolean = false,
    val canSetReportOn: Boolean = false,
    val waiting: MissingCommands? = null,
    // the newest first
    val sent: List<MissingCommands> = emptyList(),
    // the last act that went wrong, an Sdk.SidecarSkillLibraryAct* value, the skill it was about, and why
    val errorActId: String = "",
    val errorKey: String = "",
    val errorId: String = "",
    val errorText: String = "",
)

/** One of the person's own skills. Its name is untrusted. */
@Immutable
internal data class OwnSkill(val key: String, val name: String, val removing: Boolean = false)

/** All that one report says: each command with how often it was missing, the most often first. */
@Immutable
internal data class MissingCommands(
    // 0 for the one that waits
    val sentAtMillis: Long = 0,
    val commands: List<Pair<String, Int>> = emptyList(),
    // how often one was missing whose name stays on this device
    val otherCount: Int = 0,
)

internal fun skillLibraryController(controller: SidecarSkillLibraryViewController) = object : KitController<SidecarSkillLibrarySnapshot, SkillLibraryUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarSkillLibrarySnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarSkillLibrarySnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarSkillLibrarySnapshot, previous: SkillLibraryUi?) = SkillLibraryUi(
        read = snapshot.read.toPage(),
        stateId = snapshot.libraryStateId,
        on = snapshot.libraryOn,
        canSetOn = snapshot.canSetLibraryOn,
        skillCount = snapshot.skillCount.toInt(),
        madeAtMillis = snapshot.madeAtMillis,
        byteCount = snapshot.byteCount,
        problem = snapshot.problemText,
        canDelete = snapshot.canDelete,
        deleting = snapshot.deleting,
        canBring = snapshot.canBringBack,
        bringing = snapshot.bringingBack,
        canUpdate = snapshot.canUpdate,
        updating = snapshot.updating,
        own = sdkValues(snapshot.ownSkills.len(), snapshot.ownSkills::get) { OwnSkill(it.key, it.name, it.removing) },
        ownProblem = snapshot.ownProblemText,
        reportRead = snapshot.reportRead.toPage(),
        reportOn = snapshot.reportOn,
        canSetReportOn = snapshot.canSetReportOn,
        waiting = snapshot.reportWaiting?.toUi(),
        sent = sdkValues(snapshot.reportsSent.len(), snapshot.reportsSent::get, SidecarMissingCommandsReport::toUi),
        errorActId = snapshot.errorActId,
        errorKey = snapshot.errorKey,
        errorId = snapshot.errorId,
        errorText = snapshot.errorText,
    )
}

private fun SidecarMissingCommandsReport.toUi() = MissingCommands(
    sentAtMillis = sentAtMillis,
    commands = sdkValues(commands.len(), commands::get) { it.name to it.count.toInt() },
    otherCount = otherCount.toInt(),
)

/** T87, opened from Settings. */
@Serializable
internal data object SettingsSkillsRoute

/** T87 on its own. */
@Composable
internal fun SkillLibraryPage(onBack: () -> Unit, pages: BotPageViewModel = botPageViewModel()) {
    val page = pages.controller(
        "skill-library", { sidecar, api -> sidecar.openSkillLibraryViewController(api) }, ::skillLibraryController, isLoading = { it.read.isLoading },
    )
    val actions = remember(page) {
        object : SkillLibraryActions {
            override fun refresh() { page.controller?.refresh() }
            override fun setOn(on: Boolean) { page.controller?.setLibraryOn(on) }
            override fun bring() { page.controller?.bringLibraryBack() }
            override fun update() { page.controller?.updateLibrary() }
            override fun delete() { page.controller?.deleteLibrary() }
            override fun removeOwn(key: String) { page.controller?.removeOwnSkill(key) }
            override fun setReportOn(on: Boolean) { page.controller?.setReportOn(on) }
        }
    }
    SkillLibraryFrame(page.shown(), pages.host(), actions, onBack)
}

/** What the page asks its controller for. */
internal interface SkillLibraryActions {
    fun refresh() = Unit
    fun setOn(on: Boolean) = Unit

    /** Has the library come to this device. */
    fun bring() = Unit

    /** Gets one that is held up now, by any connection. */
    fun update() = Unit
    fun delete() = Unit
    fun removeOwn(key: String) = Unit
    fun setReportOn(on: Boolean) = Unit
}

/** T87 in its frame, drawn from state alone: the library, the person's own skills and the report, each of which can fail apart. */
@Composable
internal fun SkillLibraryFrame(ui: SkillLibraryUi?, host: SidecarHostState, actions: SkillLibraryActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val reportRead = ui?.reportRead ?: read
    val libraryWords = pageWords(read, host, empty = "", failed = stringResource(R.string.skill_library_alone_unread))
    val ownFailed = stringResource(R.string.skills_own_failed)
    // how old the answer is stands over the library, which is of the same one
    val ownWords = pageWords(read, host, empty = "", failed = ownFailed).copy(stale = null)
    val reportWords = pageWords(reportRead, host, empty = "", failed = stringResource(R.string.missing_commands_failed))
    val mine = stringResource(R.string.skills_own)
    val none = stringResource(R.string.skills_own_none)
    var deleting by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf("") }
    val leaving = ui?.own?.firstOrNull { it.key == removing && !it.removing }
    // it went meanwhile, so nothing is left to confirm, also for one that comes later
    LaunchedEffect(ui?.canDelete) { if (ui?.canDelete != true) deleting = false }
    LaunchedEffect(leaving == null) { if (leaving == null) removing = "" }
    KitScreen(title = stringResource(R.string.skills_kind_skills), onBack = onBack) {
        KitColumn {
            if (read.shown.body in setOf(KitBody.Unavailable, KitBody.NotAllowed, KitBody.Locked)) {
                read(read.shown, libraryWords, actions::refresh, key = "library") {}
                // what keeps all of it from the person stands once
                if (reportRead.shown.body == read.shown.body) return@KitColumn
            } else {
                library(ui, read, libraryWords, actions) { deleting = true }
                title(mine)
                read(read.shown, ownWords, actions::refresh, key = "own", skeletonRows = 1, skeletonLines = 1, inCard = true) {
                    if (ui == null) return@read
                    if (ui.ownProblem.isNotEmpty()) {
                        block("own:problem") { KitMessage(kitFacts(ownFailed, untrusted(ui.ownProblem)).orEmpty(), inCard = true) }
                    } else if (ui.own.isEmpty()) {
                        block("own:none") { KitMessage(none, inCard = true) }
                    }
                    rows(ui.own, { "own:" + it.key }) { OwnSkillRow(it, ui) { removing = it.key } }
                }
            }
            report(ui, reportRead, reportWords, actions)
        }
    }
    if (deleting && ui?.canDelete == true) {
        KitConfirm(
            title = stringResource(R.string.skill_library_delete_title),
            body = stringResource(R.string.skill_library_delete_body),
            confirm = KitAction(stringResource(R.string.delete), danger = true) {
                deleting = false
                actions.delete()
            },
            onDismiss = { deleting = false },
        )
    }
    leaving?.let { skill ->
        KitConfirm(
            title = stringResource(R.string.models_remove_title, untrusted(skill.name)),
            body = stringResource(R.string.skills_own_remove_body),
            confirm = KitAction(stringResource(R.string.remove), danger = true) {
                removing = ""
                actions.removeOwn(skill.key)
            },
            onDismiss = { removing = "" },
        )
    }
}

/** Whether new sessions use the library, and under it where it is. A device that keeps none has no card for it. */
private fun KitColumnScope.library(ui: SkillLibraryUi?, read: PageRead, words: KitReadWords, actions: SkillLibraryActions, onDelete: () -> Unit) {
    if (read.isLoading) {
        block("library:loading") {
            SkeletonGroup {
                KitGroup {
                    SwitchSkeleton(stringResource(R.string.skill_library_title), stringResource(R.string.skill_library_line_unknown))
                    RowSkeleton { KitRow(stringResource(R.string.skill_library_not_here)) }
                }
            }
        }
        return
    }
    read(read.shown, words, actions::refresh, key = "library", inCard = true) {
        if (ui == null || ui.stateId == Sdk.SidecarSkillLibraryNone) return@read
        group("library:card") {
            SkillSwitchRow(
                title = stringResource(R.string.skill_library_title),
                line = if (ui.skillCount == 0) {
                    stringResource(R.string.skill_library_line_unknown)
                } else {
                    // the words have a plain %1$d, and "2233" wants its separator
                    pluralStringResource(R.plurals.skill_library_line, ui.skillCount).replace("%1\$d", kitCount(ui.skillCount))
                },
                on = ui.on,
                enabled = ui.canSetOn,
                errorId = if (ui.errorActId == Sdk.SidecarSkillLibraryActSetOn) ui.errorId else "",
                errorText = ui.errorText,
                onChange = actions::setOn,
            )
            LibraryRow(ui, actions, onDelete)
            // the end of the row above is for Download now, and a download can be ended all the same
            if (ui.canDelete && (ui.canUpdate || ui.updating)) KitRow(stringResource(R.string.delete), danger = true, onClick = onDelete)
        }
    }
}

/** Where the library is, and the one thing to do about it. */
@Composable
private fun LibraryRow(ui: SkillLibraryUi, actions: SkillLibraryActions, onDelete: () -> Unit) = Column {
    val delete = stringResource(R.string.delete)
    val download = stringResource(R.string.models_pull)
    val downloadNow = stringResource(R.string.auto_approvals_check_get)
    // the last try's reason, which the next one leaves behind
    val failed = ui.stateId == Sdk.SidecarSkillLibraryComing && ui.problem.isNotEmpty() && !ui.updating
    KitRow(
        title = when {
            ui.stateId == Sdk.SidecarSkillLibraryHere -> kitFacts(pageDate(ui.madeAtMillis), storageSize(ui.byteCount)).orEmpty()
            ui.stateId == Sdk.SidecarSkillLibraryDeleted -> stringResource(R.string.skill_library_not_here)
            ui.stateId == Sdk.SidecarSkillLibraryWaiting && !ui.updating -> stringResource(R.string.skill_library_waiting)
            failed -> stringResource(R.string.skill_library_failed_download)
            else -> stringResource(R.string.skill_library_coming)
        },
        // of a try that the person asked for, the line under the row has the reason
        supporting = if (failed && ui.errorActId != Sdk.SidecarSkillLibraryActUpdate) untrusted(ui.problem) else null,
        supportingTone = KitTone.Danger,
        end = when {
            ui.deleting -> KitEnd.Busy(delete)
            ui.bringing -> KitEnd.Busy(download)
            ui.updating -> KitEnd.Busy(downloadNow)
            ui.canBring -> KitEnd.Act(KitAction(download, onClick = actions::bring))
            ui.canUpdate -> KitEnd.Act(KitAction(downloadNow, onClick = actions::update))
            ui.canDelete -> KitEnd.Act(KitAction(delete, danger = true, onClick = onDelete))
            else -> KitEnd.None
        },
    )
    if (ui.errorActId in LIBRARY_ACTS) SkillLibraryProblem(ui.errorId, ui.errorText)
}

private val LIBRARY_ACTS = setOf(Sdk.SidecarSkillLibraryActBringBack, Sdk.SidecarSkillLibraryActUpdate, Sdk.SidecarSkillLibraryActDelete)

@Composable
private fun OwnSkillRow(skill: OwnSkill, ui: SkillLibraryUi, onRemove: () -> Unit) {
    val remove = stringResource(R.string.remove)
    KitRow(
        title = untrusted(skill.name),
        end = if (skill.removing) KitEnd.Busy(remove) else KitEnd.Act(KitAction(remove, danger = true, onClick = onRemove)),
    )
    if (ui.errorActId == Sdk.SidecarSkillLibraryActRemoveSkill && ui.errorKey == skill.key) {
        SkillLibraryProblem(ui.errorId, ui.errorText, failed = R.string.skills_own_remove_failed)
    }
}

/** Whether new sessions report the commands that ur bash is missing, and under it every word that goes out and went out. */
private fun KitColumnScope.report(ui: SkillLibraryUi?, read: PageRead, words: KitReadWords, actions: SkillLibraryActions) {
    if (read.isLoading) {
        block("report:loading") {
            SkeletonGroup {
                KitGroup { SwitchSkeleton(stringResource(R.string.missing_commands), stringResource(R.string.missing_commands_line)) }
            }
        }
        return
    }
    read(read.shown, words, actions::refresh, key = "report", inCard = true) {
        if (ui == null) return@read
        val reports = listOfNotNull(ui.waiting) + ui.sent
        rows(List(1 + reports.size) { it }, { "report:$it" }) { at ->
            if (at == 0) {
                SkillSwitchRow(
                    title = stringResource(R.string.missing_commands),
                    line = stringResource(R.string.missing_commands_line),
                    on = ui.reportOn,
                    enabled = ui.canSetReportOn,
                    errorId = if (ui.errorActId == Sdk.SidecarSkillLibraryActSetReport) ui.errorId else "",
                    errorText = ui.errorText,
                    onChange = actions::setReportOn,
                )
            } else {
                MissingCommandsRow(reports[at - 1])
            }
        }
    }
}

/** "rsync (4) · watch (2)": the whole of what one report says, under when it went. */
@Composable
private fun MissingCommandsRow(report: MissingCommands) {
    val named = report.commands.map { (name, count) -> stringResource(R.string.bot_sessions_group_count, untrusted(name), count) }
    val other = if (report.otherCount == 0) null else {
        stringResource(R.string.bot_sessions_group_count, stringResource(R.string.missing_commands_other), report.otherCount)
    }
    KitRow(
        title = if (report.sentAtMillis == 0L) stringResource(R.string.missing_commands_waiting) else stringResource(R.string.missing_commands_sent, pageDate(report.sentAtMillis)),
        supporting = kitFacts(named + other),
    )
}

/** A switch of the skill library with the line that says what it does, and why its last change was not kept: then it is back where it was. */
@Composable
internal fun SkillSwitchRow(
    title: String,
    on: Boolean,
    errorId: String,
    errorText: String,
    line: String? = null,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) = Column {
    KitRow(title = title, supporting = line, enabled = enabled, end = KitEnd.Switch(on, onChange))
    SkillLibraryProblem(errorId, errorText)
}

/** Why the last thing asked of a row of the skill library was not done, under that row. A screen reader says it as it comes. */
@Composable
internal fun SkillLibraryProblem(
    errorId: String,
    errorText: String,
    // what stands before the core's own words
    @StringRes failed: Int = R.string.go_app_error_failed,
) {
    val words = when (errorId) {
        "" -> return
        Sdk.SidecarSkillLibraryErrorNotAllowed -> stringResource(R.string.skill_library_error_agent)
        Sdk.SidecarSkillLibraryErrorGone -> stringResource(R.string.bot_agent_gone)
        Sdk.SidecarStaleOffline -> stringResource(R.string.connected_apps_unconfirmed)
        Sdk.SidecarViewNotBuilt -> stringResource(R.string.not_available_yet)
        Sdk.SidecarViewUpdateRequired -> stringResource(R.string.sidecar_update_required)
        else -> storageWords(errorId) ?: kitFacts(stringResource(failed), untrusted(errorText)).orEmpty()
    }
    KitNote(
        words,
        Modifier.padding(start = KitSpace.edge, end = KitSpace.edge, bottom = KitSpace.m).semantics { liveRegion = LiveRegionMode.Polite },
        KitTone.Danger,
    )
}

/** As tall as the switch's row will be, however its line wraps. */
@Composable
private fun SwitchSkeleton(title: String, line: String) = RowSkeleton(wraps = true) {
    KitRow(title = title, supporting = line, enabled = false, end = KitEnd.Switch(false) {})
}

/** [row] laid out but not drawn, under the bars that stand for it. */
@Composable
private fun RowSkeleton(wraps: Boolean = false, row: @Composable () -> Unit) = Box {
    Box(Modifier.alpha(0f)) { row() }
    Column(
        Modifier.matchParentSize().padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
        verticalArrangement = if (wraps) Arrangement.spacedBy(KitSpace.xs) else Arrangement.Center,
    ) {
        SkeletonText("Harness session", KitType.body)
        if (wraps) Box(Modifier.weight(1f).fillMaxWidth().clip(KitShape.small).background(MainBorderBase).skeletonShimmer())
    }
}
