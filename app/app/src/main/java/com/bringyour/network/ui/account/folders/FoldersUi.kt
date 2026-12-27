package com.bringyour.network.ui.account.folders

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarFoldersBranch
import com.bringyour.sdk.SidecarFoldersBreach
import com.bringyour.sdk.SidecarFoldersBrowse
import com.bringyour.sdk.SidecarFoldersChange
import com.bringyour.sdk.SidecarFoldersFolder
import com.bringyour.sdk.SidecarFoldersNotice
import com.bringyour.sdk.SidecarFoldersPerson
import com.bringyour.sdk.SidecarFoldersPersonList
import com.bringyour.sdk.SidecarFoldersQuestion
import com.bringyour.sdk.SidecarFoldersRule
import com.bringyour.sdk.SidecarFoldersRuleList
import com.bringyour.sdk.SidecarFoldersSheet
import com.bringyour.sdk.SidecarFoldersWho
import com.bringyour.sdk.SidecarRepositoryFoldersSnapshot
import com.bringyour.sdk.SidecarRepositoryFoldersViewController
import com.bringyour.sdk.StringList
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Who can change files in which folders of one repository (sdk, sidecar_repository_folders_view_controller.go). */
@Immutable
internal data class FoldersUi(
    // the repository's
    val key: String,
    val name: String,
    val read: PageRead,
    // an Sdk.SidecarFolders* state
    val stateId: String = Sdk.SidecarFoldersFree,
    val canChange: Boolean = false,
    // "Add a rule" is offered now: no sheet, no question and no act stands
    val canStart: Boolean = false,
    // Sdk.SidecarFoldersNote* values, in their order
    val noteIds: List<String> = emptyList(),
    val offersRepository: Boolean = false,
    // what this person may do themself, null while it isn't known
    val own: FoldersPerson? = null,
    val rules: List<FoldersRule> = emptyList(),
    val othersWrite: Boolean = true,
    val canSetOthers: Boolean = false,
    val savesOthers: Boolean = false,
    val canLift: Boolean = false,
    // an Sdk.SidecarFoldersRoles* value
    val roleChangeId: String = "",
    val updatesRoles: Boolean = false,
    val people: List<FoldersPerson> = emptyList(),
    val morePeople: Boolean = false,
    val personQuery: String = "",
    // null while none is open
    val folder: FoldersFolder? = null,
    val branches: List<FoldersBranch> = emptyList(),
    val breaches: List<FoldersBreach> = emptyList(),
    val breachCount: Long = 0,
    val canPutBack: Boolean = false,
    val putsBack: Boolean = false,
    val changes: List<FoldersChange> = emptyList(),
    val sheet: FoldersSheet? = null,
    val question: FoldersQuestion? = null,
    val notice: FoldersNotice? = null,
)

/** Whom a rule names. [kindId] is an Sdk.SidecarFoldersWho*; [name] is "" where the network has none. */
@Immutable
internal data class FoldersWho(
    val key: String,
    val kindId: String,
    val name: String = "",
    // of a built-in role
    val roleId: String = "",
    val peopleCount: Long = 0,
    val deviceCount: Long = 0,
    val own: Boolean = false,
    val canChangeRules: Boolean = false,
    val gone: Boolean = false,
)

@Immutable
internal data class FoldersRule(
    val key: String,
    val who: FoldersWho,
    val everywhere: Boolean = false,
    val folders: List<String> = emptyList(),
    val canChange: Boolean = false,
    val isChanging: Boolean = false,
)

/** What the rules come to for one person. [writesId] is an Sdk.SidecarFoldersWrites*, [whyId] an Sdk.SidecarFoldersWhy*. */
@Immutable
internal data class FoldersPerson(
    val key: String,
    val name: String,
    val own: Boolean = false,
    val writesId: String = Sdk.SidecarFoldersWritesAll,
    val folders: List<String> = emptyList(),
    val whyId: String = "",
    val deviceDiffers: Boolean = false,
)

/** The folders in [path], which is "" at the repository's top. [readId] is an Sdk.SidecarRead*. */
@Immutable
internal data class FoldersBrowse(val path: String = "", val readId: String, val names: List<String> = emptyList(), val more: Boolean = false)

/** One folder, and who may change files in it. */
@Immutable
internal data class FoldersFolder(
    val path: String,
    val everybody: Boolean = false,
    val writers: List<FoldersPerson> = emptyList(),
    val partly: List<FoldersPerson> = emptyList(),
    // of servers and devices
    val rules: List<FoldersRule> = emptyList(),
    val browse: FoldersBrowse,
)

/** The page that makes a rule or changes one. */
@Immutable
internal data class FoldersSheet(
    val id: Long,
    val isNew: Boolean,
    // an Sdk.SidecarTeamStep*
    val stateId: String = Sdk.SidecarTeamStepEdit,
    val choices: List<FoldersWho> = emptyList(),
    val moreChoices: Boolean = false,
    val whoQuery: String = "",
    // null until one was picked
    val who: FoldersWho? = null,
    val folders: List<String> = emptyList(),
    val browse: FoldersBrowse,
    // an Sdk.SidecarFoldersPath*
    val pathErrorId: String = "",
    val noteIds: List<String> = emptyList(),
    val canSave: Boolean = false,
    val errorId: String = "",
) {
    val sending: Boolean get() = stateId == Sdk.SidecarTeamStepSending
}

/** What a yes is asked for: [actId] is an Sdk.SidecarFoldersAct*. */
@Immutable
internal data class FoldersQuestion(val id: Long, val actId: String, val who: FoldersWho? = null, val branchName: String = "")

/** A branch, or with no [name] the files of a repository without git. [stateId] is an Sdk.SidecarFoldersBranch*. */
@Immutable
internal data class FoldersBranch(
    val key: String,
    val name: String,
    val stateId: String,
    val personName: String = "",
    val deviceName: String = "",
    // the first one of the push that the rules refuse
    val path: String = "",
    // now: not while another act runs
    val canReset: Boolean = false,
    // stopped, and an administrator of the repository sets it back
    val resetElsewhere: Boolean = false,
    val isResetting: Boolean = false,
)

/** A change against the rules, which no device follows. [kindId] is an Sdk.SidecarFoldersBreach*. */
@Immutable
internal data class FoldersBreach(
    val key: String,
    val path: String,
    val kindId: String,
    val personName: String = "",
    val deviceName: String = "",
    val atMillis: Long = 0,
)

/** A change of the rules themselves. */
@Immutable
internal data class FoldersChange(
    val key: String,
    val personName: String = "",
    val deviceName: String = "",
    // 0 where this device doesn't know
    val atMillis: Long = 0,
    val now: Boolean = false,
    val unreadable: Boolean = false,
)

/** What came of the last act, an Sdk.SidecarFoldersAct*. [errorId] is an Sdk.SidecarFoldersError*, "" where it was done. */
@Immutable
internal data class FoldersNotice(
    val actId: String,
    val errorId: String = "",
    val who: FoldersWho? = null,
    val count: Long = 0,
    val leftCount: Long = 0,
)

/** What the pages of a repository's rules ask for. Only [confirm] and [save] change them, and nothing but a button calls these. */
internal interface FoldersActions {
    fun refresh() = Unit
    fun searchPeople(query: String) = Unit
    fun morePeople() = Unit
    fun openFolder(path: String) = Unit
    fun closeFolder() = Unit
    fun startRule() = Unit
    fun startRuleFor(path: String) = Unit
    fun editRule(key: String) = Unit
    fun askRemove(key: String) = Unit
    fun askLift() = Unit
    fun askOthersWrite(on: Boolean) = Unit
    fun askReset(branchKey: String) = Unit
    fun confirm(questionId: Long) = Unit
    fun cancel() = Unit
    fun updateRoles() = Unit
    fun putBack() = Unit
    fun dismissNotice() = Unit
    fun searchWho(sheetId: Long, query: String) = Unit
    fun moreChoices(sheetId: Long) = Unit
    fun setWho(sheetId: Long, key: String) = Unit
    fun browseTo(sheetId: Long, path: String) = Unit
    fun addFolder(sheetId: Long, path: String) = Unit
    fun removeFolder(sheetId: Long, path: String) = Unit
    fun save(sheetId: Long) = Unit
    fun closeSheet() = Unit
}

internal fun foldersController(controller: SidecarRepositoryFoldersViewController) =
    object : KitController<SidecarRepositoryFoldersSnapshot, FoldersUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarRepositoryFoldersSnapshot? = controller.snapshot
        override fun version(snapshot: SidecarRepositoryFoldersSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarRepositoryFoldersSnapshot, previous: FoldersUi?) = FoldersUi(
            key = snapshot.key,
            name = snapshot.name,
            read = snapshot.read.toPage(),
            stateId = snapshot.stateId,
            canChange = snapshot.canChange,
            canStart = snapshot.canStart,
            noteIds = snapshot.noteIds.values(),
            offersRepository = snapshot.offersRepository,
            own = snapshot.own?.let(::person),
            rules = snapshot.rules.values(),
            othersWrite = snapshot.othersWrite,
            canSetOthers = snapshot.canSetOthers,
            savesOthers = snapshot.isSavingOthers,
            canLift = snapshot.canLift,
            roleChangeId = snapshot.roleChangeId,
            updatesRoles = snapshot.isUpdatingRole,
            people = snapshot.people.values(),
            morePeople = snapshot.morePeople,
            personQuery = snapshot.personQuery,
            folder = snapshot.folder?.let(::folder),
            branches = sdkValues(snapshot.branches.len(), snapshot.branches::get, ::branch),
            breaches = sdkValues(snapshot.breaches.len(), snapshot.breaches::get, ::breach),
            breachCount = snapshot.breachCount,
            canPutBack = snapshot.canPutBack,
            putsBack = snapshot.isPuttingBack,
            changes = sdkValues(snapshot.changes.len(), snapshot.changes::get, ::change),
            sheet = snapshot.sheet?.let(::sheet),
            question = snapshot.question?.let(::question),
            notice = snapshot.notice?.let(::notice),
        )
    }

private fun StringList.values(): List<String> = sdkValues(len(), ::get) { it }

private fun SidecarFoldersRuleList.values(): List<FoldersRule> = sdkValues(len(), ::get, ::rule)

private fun SidecarFoldersPersonList.values(): List<FoldersPerson> = sdkValues(len(), ::get, ::person)

private fun who(who: SidecarFoldersWho) = FoldersWho(
    who.key, who.kindId, who.name, who.roleId, who.peopleCount, who.deviceCount, who.own, who.canChangeRules, who.gone,
)

private fun rule(rule: SidecarFoldersRule) =
    FoldersRule(rule.key, who(rule.who), rule.everywhere, rule.folders.values(), rule.canChange, rule.isChanging)

private fun person(person: SidecarFoldersPerson) =
    FoldersPerson(person.key, person.name, person.own, person.writesId, person.folders.values(), person.whyId, person.deviceDiffers)

private fun browse(browse: SidecarFoldersBrowse) = FoldersBrowse(browse.path, browse.readId, browse.names.values(), browse.more)

private fun folder(folder: SidecarFoldersFolder) = FoldersFolder(
    folder.path, folder.everybody, folder.writers.values(), folder.partly.values(), folder.rules.values(), browse(folder.browse),
)

private fun sheet(sheet: SidecarFoldersSheet) = FoldersSheet(
    id = sheet.id,
    isNew = sheet.isNew,
    stateId = sheet.stateId,
    choices = sdkValues(sheet.choices.len(), sheet.choices::get, ::who),
    moreChoices = sheet.moreChoices,
    whoQuery = sheet.whoQuery,
    who = sheet.who?.let(::who),
    folders = sheet.folders.values(),
    browse = browse(sheet.browse),
    pathErrorId = sheet.pathErrorId,
    noteIds = sheet.noteIds.values(),
    canSave = sheet.canSave,
    errorId = sheet.errorId,
)

private fun question(question: SidecarFoldersQuestion) =
    FoldersQuestion(question.id, question.actId, question.who?.let(::who), question.branchName)

private fun branch(branch: SidecarFoldersBranch) = FoldersBranch(
    branch.key, branch.name, branch.stateId, branch.personName, branch.deviceName, branch.path, branch.canReset, branch.resetElsewhere,
    branch.isResetting,
)

private fun breach(breach: SidecarFoldersBreach) =
    FoldersBreach(breach.key, breach.path, breach.kindId, breach.personName, breach.deviceName, breach.atMillis)

private fun change(change: SidecarFoldersChange) =
    FoldersChange(change.key, change.personName, change.deviceName, change.atMillis, change.now, change.unreadable)

private fun notice(notice: SidecarFoldersNotice) =
    FoldersNotice(notice.actId, notice.errorId, notice.who?.let(::who), notice.count, notice.leftCount)

/** The rules of the one repository whose page is open. */
@HiltViewModel
internal class FoldersViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val folders = sidecarPage(host, access, { sidecar, api -> sidecar.openRepositoryFoldersViewController(api) }, ::foldersController)
}
