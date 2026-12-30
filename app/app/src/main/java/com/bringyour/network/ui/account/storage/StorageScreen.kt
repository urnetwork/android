package com.bringyour.network.ui.account.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.balance.StorageKept
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitProgress
import com.bringyour.network.ui.kit.KitProgressLines
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStaleLine
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What Storage asks for. */
internal interface StorageActions {
    fun refresh() = Unit
    fun saveCap(part: StoragePart, byteCount: Long) = Unit

    /** What follows from a cap, an Sdk.SidecarStorageCap*. */
    fun capEffect(byteCount: Long): String = Sdk.SidecarStorageCapFits
    fun setBackup(on: Boolean) = Unit
    fun export(folder: Uri) = Unit
    fun resumeExport() = Unit
    fun dismissNotice() = Unit
    fun deleteLeft(key: String) = Unit
    fun removeCompiler() = Unit

    /** Makes a git repository, or finishes the one of that name. [forTeam] lets the Team see it. */
    fun makeRepository(name: String, forTeam: Boolean) = Unit
    fun dismissRepositoryAnswer() = Unit
}

/** Where Storage leads. [chooseIndexer] is null for a person who may not choose. */
internal class StorageLinks(
    val pair: () -> Unit = {},
    val chooseIndexer: (() -> Unit)? = null,
    // CL10, for storage on a machine in the person's own cloud
    val cloudMachines: () -> Unit = {},
    // the page of one of them, by its key
    val cloudMachine: (key: String) -> Unit = {},
    // moves this network's storage to URnetwork, as Pro includes it
    val moveToHosted: () -> Unit = {},
    // moves it to this phone, or to another of the person's devices
    val moveHome: () -> Unit = {},
    val moveToDevice: () -> Unit = {},
    // the pages that the card about a plan's end opens; the export is this page's own
    val planEnd: StorageMoveLinks = StorageMoveLinks(),
    // to a storage of this device's own that isn't in use, by the id the device had with it
    val takeBack: (String) -> Unit = {},
    // ST19, the versions that each change of a file left
    val oldVersions: () -> Unit = {},
    // T45, the changes made here that the storage didn't take
    val unsent: () -> Unit = {},
    // a whole copy of what the person has, readable without the app
    val takeout: () -> Unit = {},
    // the files that this phone has beside its network's storage come into it
    val join: () -> Unit = {},
    // the devices that keep a full copy
    val copies: () -> Unit = {},
    // an export or a takeout comes back into the storage
    val bringBack: () -> Unit = {},
)

/** ST2 to ST5: where the network's data lives, this device's part of it, and an export. */
@Composable
internal fun StorageScreen(
    viewModel: StorageViewModel,
    links: StorageLinks,
    onBack: () -> Unit,
    // whether another page leads to "New repository", until its form is open
    wantsRepository: Boolean = false,
    onRepositoryOpened: () -> Unit = {},
    // the same for the export
    wantsExport: Boolean = false,
    onExportOpened: () -> Unit = {},
    // the key of the repository whose page another page leads to, "" for none
    wantedPage: String = "",
    onPageOpened: () -> Unit = {},
) {
    val page = viewModel.storage
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : StorageActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun saveCap(part: StoragePart, byteCount: Long) {
                page.controller?.saveCap(part.id, byteCount)
            }

            override fun capEffect(byteCount: Long) = page.controller?.getCapEffect(byteCount) ?: Sdk.SidecarStorageCapFits

            override fun setBackup(on: Boolean) {
                page.controller?.setBackupOn(on)
            }

            override fun export(folder: Uri) = viewModel.export(folder)

            override fun resumeExport() {
                page.controller?.resumeExport()
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }

            override fun deleteLeft(key: String) {
                viewModel.left.controller?.delete(key)
            }

            override fun removeCompiler() {
                viewModel.compiler.controller?.remove()
            }

            override fun makeRepository(name: String, forTeam: Boolean) {
                page.controller?.makeRepository(name, forTeam)
            }

            override fun dismissRepositoryAnswer() {
                page.controller?.dismissRepositoryAnswer()
            }
        }
    }
    val shown = page.shown()
    // the sdk ends that page once the storage is gone, the person has signed out or the device is in a network again
    val ended = viewModel.signedOut && shown?.read?.shown?.body == KitBody.NotAllowed
    LaunchedEffect(ended) {
        if (ended) onBack()
    }
    StorageFrame(
        shown, host, actions, links, onBack,
        left = viewModel.left.shown().orEmpty(),
        takeout = viewModel.takeout.shown(),
        compiler = viewModel.compiler.shown(),
        enclave = viewModel.enclave.shown(),
        enclaveActions = rememberEnclaveActions(viewModel.enclave),
        wantsRepository = wantsRepository,
        onRepositoryOpened = onRepositoryOpened,
        wantsExport = wantsExport,
        onExportOpened = onExportOpened,
        wantedPage = wantedPage,
        onPageOpened = onPageOpened,
        // the compute balance's own page model, which the app's graph gives
        kept = { StorageKept() },
    ) { row, new, close -> RepositoryPage(viewModel, row, new, close) }
}

private const val CAP = "cap"
private const val EXPORT = "export"
private const val REPOSITORY = "repository:"

/** The page in its frame, drawn from state alone. */
@Composable
internal fun StorageFrame(
    ui: StorageUi?,
    host: SidecarHostState,
    actions: StorageActions,
    links: StorageLinks,
    onBack: () -> Unit,
    opened: String = "",
    left: List<LeftStorage> = emptyList(),
    // the readable copy, null until it is known: its row is there all the same
    takeout: TakeoutUi? = null,
    compiler: GoCompilerUi? = null,
    // the storage's enclave, null until something is known of it
    enclave: StorageEnclaveUi? = null,
    enclaveActions: StorageEnclaveActions = object : StorageEnclaveActions {},
    // another page leads to "New repository"
    wantsRepository: Boolean = false,
    onRepositoryOpened: () -> Unit = {},
    // another page leads to the export
    wantsExport: Boolean = false,
    onExportOpened: () -> Unit = {},
    // another page leads to a repository's, by its key
    wantedPage: String = "",
    onPageOpened: () -> Unit = {},
    // what the compute balance keeps for the files that URnetwork keeps (T35)
    kept: @Composable () -> Unit = {},
    // the page of one repository, which the Team's part belongs to
    repositoryPage: @Composable (row: Repository, onNew: () -> Unit, onClose: () -> Unit) -> Unit = { row, _, close ->
        RepositoryFrame(row, ui = null, object : RepositoryActions {}, close)
    },
) {
    var open by rememberSaveable { mutableStateOf(opened) }
    // the name that the form for a repository begins with, null while it is closed
    var form by rememberSaveable { mutableStateOf<String?>(null) }
    // in the place of what is open: how it went is said on the page itself
    val new = {
        open = ""
        form = ""
    }
    // a device that may make none stays on the page, which has no button for it either
    val canMake = ui?.repositories?.canMake == true
    LaunchedEffect(wantsRepository, canMake) {
        if (!wantsRepository || !canMake) return@LaunchedEffect
        onRepositoryOpened()
        new()
    }
    val canExport = ui?.canExport == true
    LaunchedEffect(wantsExport, canExport) {
        if (!wantsExport || !canExport) return@LaunchedEffect
        onExportOpened()
        open = EXPORT
    }
    LaunchedEffect(wantedPage) {
        if (wantedPage.isEmpty()) return@LaunchedEffect
        onPageOpened()
        open = REPOSITORY + wantedPage
    }
    val part = ui?.part
    // one that this list doesn't have any more has no page
    val repository = ui?.repositories?.rows?.firstOrNull { !it.unfinished && open == REPOSITORY + it.key }
    KitPanes(
        detail = when {
            open == CAP && part != null -> ({ CapPane(part, ui.actId == Sdk.SidecarStorageActCap, storageNotice(ui.noticeId, ui.noticeText), actions) { open = "" } })
            open == EXPORT && ui != null && ui.canExport -> ({ ExportPane(ui, actions) { open = "" } })
            repository != null -> ({ repositoryPage(repository, new) { open = "" } })
            else -> null
        },
        onCloseDetail = { open = "" },
        list = { StorageList(ui, left, host, actions, links, open, onBack, formOpen = form != null, onForm = { form = it }, takeout = takeout, compiler = compiler?.takeIf { it.shows }, enclave = enclave, enclaveActions = enclaveActions, kept = kept) { open = it } },
    )
    val repositories = ui?.repositories
    form?.let { begins -> if (repositories != null) RepositorySheet(repositories, begins, actions) { form = null } }
}

@Composable
private fun StorageList(
    ui: StorageUi?,
    left: List<LeftStorage>,
    host: SidecarHostState,
    actions: StorageActions,
    links: StorageLinks,
    open: String,
    onBack: () -> Unit,
    formOpen: Boolean,
    onForm: (String) -> Unit,
    takeout: TakeoutUi?,
    // null where none was downloaded
    compiler: GoCompilerUi?,
    enclave: StorageEnclaveUi?,
    enclaveActions: StorageEnclaveActions,
    kept: @Composable () -> Unit,
    onOpen: (String) -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val unread = stringResource(R.string.storage_unread)
    val words = pageWords(read, host, empty = unread, failed = unread)
    val notice = ui?.let { storageNotice(it.noticeId, it.noticeText) }
    val partUnread = stringResource(R.string.storage_part_unread)
    val about = storageAbout(ui)
    val notOpen = ui?.let { storageNotOpen(it.notOpenId) }
    val thisDevice = stringResource(R.string.manage_devices_this_device)
    val leftWords = leftStorageWords()
    // what this page can't show at all is said once
    // out of the network the page is where the storage is, why, and the export: nothing on it leads to another page
    val signedOut = ui?.apartId == Sdk.SidecarStorageApartSignedOut
    val repositories = ui?.repositories?.takeIf { !signedOut && (read.shown.body == KitBody.Content || read.shown.body == KitBody.Failed) }
    val repositoryWords = repositories?.let { repositoriesWords(it, host) }
    KitScreen(title = stringResource(R.string.account_storage), onBack = onBack) {
        KitColumn {
            // over the page's own read too: it can fail for this very reason
            if (enclave != null && enclave.says) {
                block("enclave") { StorageEnclaveLine(enclave, enclaveActions, onMove = links.moveToDevice, onMachine = links.cloudMachine) }
            }
            ui?.planEnd?.let { end -> block("plan-end") { StoragePlanEndCard(end, links.planEnd) } }
            // it is tried again by itself, so there is nothing to press
            if (notOpen != null) block("not-open") { KitMessage(notOpen, inCard = true) }
            if (notice != null) {
                block("notice") {
                    KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true)
                }
            }
            // over the read, which fails meanwhile
            ui?.moving?.let { moving -> block("moving") { KitMessage(storageMovingLine(moving), inCard = true) } }
            read(read.shown, words, onRetry = actions::refresh) {
                if (ui == null) return@read
                if (ui.keysMissing) block("keys") { KitAttention(stringResource(R.string.storage_keys_missing), emptyList()) }
                if (ui.fullHolderName.isNotEmpty()) block("full") { FullStore(ui) { onOpen(CAP) } }
                if (ui.partsUnread) block("parts") { KitStaleLine(partUnread, onRetry = actions::refresh) }
                if (ui.where == null && ui.whereNotKnown) {
                    block("where") { KitMessage(stringResource(R.string.storage_where_not_known)) }
                } else if (ui.where == null) {
                    block("where") { KitMessage(unread, action = KitAction(stringResource(R.string.retry), onClick = actions::refresh)) }
                } else {
                    group("where") { WhereRow(ui.where, ui.sync, links.cloudMachines.takeUnless { signedOut }) }
                }
                if (ui.joinStateId.isNotEmpty()) {
                    group("join") {
                        KitRow(
                            title = stringResource(R.string.storage_join_title),
                            titleLines = KIT_WHOLE,
                            supporting = storageJoinLine(ui.joinStateId, ui.joinHolderKindId, pageName(ui.joinHolderName)),
                            end = KitEnd.Go(),
                            onClick = links.join,
                        )
                    }
                }
                about.forEach { note(it) }
                apart(ui)
                if (ui.where?.id == Sdk.SidecarStorageWhereHosted) block("hosted") { Column { kept() } }
                if (ui.part != null || ui.backup != null || compiler != null) {
                    title(thisDevice, key = "part-title")
                    group("part") {
                        ui.part?.let { PartRow(it, busy = ui.actId == Sdk.SidecarStorageActCap, selected = open == CAP) { onOpen(CAP) } }
                        ui.backup?.let { BackupRow(it, busy = ui.actId == Sdk.SidecarStorageActBackup, actions::setBackup) }
                        compiler?.let { GoCompilerRow(it, actions::removeCompiler) }
                    }
                }
                if (0 < ui.unsentCount) unsent(ui.unsentCount, links.unsent)
                if (!signedOut) oldVersions(links.oldVersions)
                val choose = links.chooseIndexer.takeIf { ui.canChooseIndexer }
                group("more") {
                    if (ui.canPair) {
                        KitRow(
                            title = stringResource(R.string.storage_pair_title),
                            end = KitEnd.Go(ui.pairedCount.takeIf { it != 0L }?.toString()),
                            onClick = links.pair,
                        )
                    }
                    if (choose != null) {
                        KitRow(
                            title = stringResource(R.string.storage_indexer),
                            end = KitEnd.Go(ui.where?.holderName?.ifEmpty { null } ?: stringResource(R.string.none)),
                            onClick = choose,
                        )
                    }
                    if (ui.canKeepCopies) {
                        val copies = ui.copyCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        KitRow(
                            title = stringResource(R.string.storage_copy_title),
                            supporting = if (copies == 0) {
                                stringResource(R.string.storage_copy_none)
                            } else {
                                pluralStringResource(R.plurals.storage_copy_count, copies, copies)
                            },
                            end = KitEnd.Go(),
                            onClick = links.copies,
                        )
                    }
                    if (ui.canMoveToHosted) KitRow(stringResource(R.string.storage_move_to_urnetwork), end = KitEnd.Go(), onClick = links.moveToHosted)
                    if (ui.canMoveHome) KitRow(stringResource(R.string.storage_home_row), titleLines = KIT_WHOLE, end = KitEnd.Go(), onClick = links.moveHome)
                    if (ui.canMoveToDevice) KitRow(stringResource(R.string.storage_device_row), titleLines = KIT_WHOLE, end = KitEnd.Go(), onClick = links.moveToDevice)
                    if (!signedOut) TakeoutRow(takeout, links.takeout)
                    if (ui.canExport) {
                        KitRow(
                            title = stringResource(R.string.programs_export),
                            supporting = exportLine(ui),
                            end = KitEnd.Go(),
                            selected = open == EXPORT,
                            onClick = { onOpen(EXPORT) },
                        )
                    }
                    if (ui.canBringBack) KitRow(stringResource(R.string.storage_back_title), end = KitEnd.Go(), onClick = links.bringBack)
                }
            }
            // these are there also while the rest of the page can't be read
            if (!signedOut && read.shown.body != KitBody.Content && !read.isLoading) {
                oldVersions(links.oldVersions)
                group("takeout") { TakeoutRow(takeout, links.takeout) }
                if (compiler != null) group("compiler") { GoCompilerRow(compiler, actions::removeCompiler) }
            }
            if (repositories != null && repositoryWords != null) {
                repositories(repositories, repositoryWords, formOpen, actions, onForm, openKey = open.removePrefix(REPOSITORY)) { onOpen(REPOSITORY + it) }
            }
            // it is there also while the network's own storage can't be read
            leftStorage(left, leftWords, actions::deleteLeft, links.takeBack)
        }
    }
}

/** The whole copy that is readable without the app, on every plan: once one has ended too. */
@Composable
private fun TakeoutRow(takeout: TakeoutUi?, onOpen: () -> Unit) =
    KitRow(stringResource(R.string.takeout_title), titleLines = KIT_WHOLE, supporting = takeoutLine(takeout), end = KitEnd.Go(), onClick = onOpen)

/**
 * Why this device is apart from its network's storage. One that keeps a storage
 * of its own has the row that brings its files in, and no sentence that it
 * can't (owner decision 1593). A reason that this app doesn't know says nothing.
 */
private fun KitColumnScope.apart(ui: StorageUi) {
    val words = when (ui.apartId) {
        Sdk.SidecarStorageApartSignedOut -> R.string.storage_apart_signed_out
        Sdk.SidecarStorageApartFurther -> R.string.storage_apart_further
        Sdk.SidecarStorageApartSomeLeft -> R.string.storage_apart_some_left
        else -> return
    }
    block("apart") {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
            KitNote(stringResource(words))
            if (ui.apartId != Sdk.SidecarStorageApartSomeLeft) return@Column
            for (name in ui.apartNames) KitNote(pageName(name))
            if (0 < ui.apartMoreCount) {
                val count = ui.apartMoreCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                KitNote(pluralStringResource(R.plurals.storage_copy_take_over_missing_more, count, count))
            }
        }
    }
}

private fun KitColumnScope.unsent(count: Long, onOpen: () -> Unit) = group("unsent") {
    val shown = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    KitRow(pluralStringResource(R.plurals.unsent_row, shown, shown), titleLines = KIT_WHOLE, end = KitEnd.Go(), onClick = onOpen)
}

private fun KitColumnScope.oldVersions(onOpen: () -> Unit) = group("old-versions") {
    KitRow(
        stringResource(R.string.old_versions_title),
        titleLines = KIT_WHOLE,
        supporting = stringResource(R.string.old_versions_row_line),
        end = KitEnd.Go(),
        onClick = onOpen,
    )
}

/** Where bringing this phone's files in stands, as the page of it says it. */
@Composable
private fun storageJoinLine(stateId: String, holderKindId: String, holder: String): String? = when (stateId) {
    Sdk.SidecarStorageJoinAway -> stringResource(R.string.storage_join_away, holder)
    Sdk.SidecarStorageJoinCompare, Sdk.SidecarStorageJoinAsk -> storageJoinAbout(holderKindId, holder)
    Sdk.SidecarStorageJoinLetIn -> stringResource(R.string.storage_join_let_in, holder)
    Sdk.SidecarStorageJoinLooking -> stringResource(R.string.storage_join_looking)
    Sdk.SidecarStorageJoinBringing -> stringResource(R.string.storage_join_bringing)
    Sdk.SidecarStorageJoinDeclined -> stringResource(R.string.storage_join_declined)
    Sdk.SidecarStorageJoinDone -> stringResource(R.string.storage_join_done)
    Sdk.SidecarStorageJoinDoneSome -> stringResource(R.string.storage_join_done_some)
    else -> null
}

/** Why the storage that this phone is to hold isn't open, null while it is. */
@Composable
internal fun storageNotOpen(notOpenId: String): String? = when (notOpenId) {
    Sdk.SidecarStorageNotOpenNone -> null
    Sdk.SidecarStorageNotOpenUnsupported -> stringResource(R.string.storage_not_open_unsupported)
    Sdk.SidecarStorageNotOpenHeld -> stringResource(R.string.storage_not_open_held)
    Sdk.SidecarStorageNotOpenDiskFull -> stringResource(R.string.storage_not_open_disk_full)
    Sdk.SidecarStorageNotOpenUnreachable -> stringResource(R.string.storage_not_open_unreachable)
    else -> stringResource(R.string.storage_not_open_failed)
}

/** What an act that did not simply succeed says. The storage page, its pairings and its moves share the ids. */
@Composable
internal fun storageNotice(noticeId: String, text: String): String? = when (noticeId) {
    Sdk.SidecarStorageNoticeNone -> null
    // NoUnlock is of a computer that has no window to ask in: nothing was done there either
    Sdk.SidecarStorageNoticeRefused, Sdk.SidecarStorageNoticeNoUnlock -> text.ifEmpty { stringResource(R.string.storage_act_refused) }
    else -> stringResource(R.string.storage_act_check)
}

@Composable
private fun WhereRow(where: StoragePlace, sync: StorageSync?, onCloudMachines: (() -> Unit)?) {
    val inCloud = where.id == Sdk.SidecarStorageWhereCloudVm || where.id == Sdk.SidecarStorageWhereCloudEnclave
    val opens = onCloudMachines.takeIf { inCloud }
    KitRow(
        title = when (where.id) {
            Sdk.SidecarStorageWhereHosted -> stringResource(R.string.storage_hosted)
            Sdk.SidecarStorageWhereIsland -> stringResource(R.string.storage_on_this_device)
            Sdk.SidecarStorageWhereIndexer -> stringResource(R.string.storage_on_indexer, pageName(where.holderName))
            Sdk.SidecarStorageWhereCloudVm -> where.holderName
            else -> stringResource(R.string.storage_on_enclave)
        },
        supporting = kitFacts(
            if (where.id != Sdk.SidecarStorageWhereCloudVm) null else stringResource(
                if (where.cloudId == Sdk.SidecarStorageCloudAws) R.string.storage_on_cloud_vm_aws else R.string.storage_on_cloud_vm_gcp,
                pageName(where.holderName),
                pageName(where.accountName),
            ),
            sync?.let { storageSyncLine(it) },
        ),
        end = if (opens != null) KitEnd.Go() else KitEnd.None,
        onClick = opens,
    )
}

/** ST2: "12 changes waiting for nas", or that nas is away. */
@Composable
internal fun storageSyncLine(sync: StorageSync): String {
    val count = sync.queuedCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return when {
        sync.waitsId == Sdk.SidecarStorageWaitsFull -> pluralStringResource(R.plurals.unsaved_waits_full, count, count)
        sync.waitsId == Sdk.SidecarStorageWaitsLocked -> pluralStringResource(R.plurals.unsaved_waits_locked, count, count)
        sync.stateId != Sdk.SidecarStorageSyncOffline ->
            pluralStringResource(R.plurals.storage_sync_waiting_for_holder, count, count, pageName(sync.holderName))
        count == 0 -> stringResource(R.string.storage_sync_offline, pageName(sync.holderName))
        else -> pluralStringResource(R.plurals.storage_sync_offline_waiting, count, pageName(sync.holderName), count)
    }
}

/** Until this phone uses the network's store its reads and saves fail, and none is lost. */
@Composable
internal fun storageMovingLine(moving: StorageMoving): String = when (moving.stateId) {
    Sdk.SidecarStorageMovingFinishes -> stringResource(R.string.storage_finishing_writes)
    Sdk.SidecarStorageMovingWaits -> stringResource(R.string.storage_moving_waits, pageName(moving.holderName))
    Sdk.SidecarStorageMovingWaitsUnnamed -> stringResource(R.string.storage_moving_waits_unnamed)
    else -> stringResource(R.string.storage_moving)
}

/** What the place means for the person's data: who else sees what of it, and until when it is there. */
@Composable
private fun storageAbout(ui: StorageUi?): List<String> {
    val where = ui?.where ?: return emptyList()
    val aws = where.cloudId == Sdk.SidecarStorageCloudAws
    val ends = where.endsAtMillis.takeIf { it != 0L } ?: where.graceEndsAtMillis
    return listOfNotNull(
        if (ui.joinedAfterStartOver) stringResource(R.string.storage_start_joined, pageName(where.holderName)) else null,
        when (where.id) {
            Sdk.SidecarStorageWhereHosted -> stringResource(R.string.storage_hosted_line)
            Sdk.SidecarStorageWhereIsland ->
                stringResource(if (ui.backup?.applied == true && ui.backup.on) R.string.storage_where_devices else R.string.storage_where_devices_only)
            Sdk.SidecarStorageWhereCloudVm ->
                stringResource(if (aws) R.string.storage_cloud_vm_memory_aws else R.string.storage_cloud_vm_memory_gcp)
            Sdk.SidecarStorageWhereProviderEnclave -> stringResource(R.string.storage_enclave_provider, pageName(where.providerName))
            Sdk.SidecarStorageWhereCloudEnclave ->
                stringResource(if (aws) R.string.storage_enclave_cloud_aws else R.string.storage_enclave_cloud_gcp, pageName(where.accountName))
            else -> null
        },
        if (ui.includedByteCount <= 0L) null else {
            stringResource(R.string.storage_included, storageSize(ui.hostedByteCount), storageSize(ui.includedByteCount))
        },
        if (ends == 0L) null else stringResource(R.string.storage_ends_on, storageDay(ends)),
        if (ui.canPair) stringResource(R.string.storage_devices_own) else null,
    )
}

@Composable
private fun FullStore(ui: StorageUi, onCap: () -> Unit) {
    val holder = ui.part?.id == Sdk.SidecarStoragePartStore
    KitAttention(
        title = stringResource(R.string.storage_full_on_holder, pageName(ui.fullHolderName)),
        body = stringResource(R.string.storage_full_body),
        actions = if (holder) listOf(KitAction(stringResource(R.string.storage_cap_change), onClick = onCap)) else emptyList(),
    )
}

@Composable
private fun PartRow(part: StoragePart, busy: Boolean, selected: Boolean, onCap: () -> Unit) {
    val store = part.id == Sdk.SidecarStoragePartStore
    val free = part.diskFreeByteCount.takeIf { store && part.diskByteCount != 0L }
    KitRow(
        title = stringResource(if (store) R.string.storage_part_store else R.string.storage_part_cache),
        supporting = if (free == null) storageSize(part.usedByteCount) else {
            stringResource(R.string.storage_size_and_room, storageSize(part.usedByteCount), storageSize(free))
        },
        end = if (busy) KitEnd.Busy(stringResource(R.string.storage_cap)) else KitEnd.Go(capWords(part.capByteCount)),
        selected = selected,
        onClickLabel = stringResource(R.string.storage_cap_change),
        onClick = onCap,
    )
}

@Composable
private fun capWords(byteCount: Long): String =
    if (byteCount == 0L) stringResource(R.string.storage_cap_none) else stringResource(R.string.storage_cap_of, storageSize(byteCount))

/** The backup is spoken of as on only once this phone's backup has the store in it. */
@Composable
private fun BackupRow(backup: StorageBackup, busy: Boolean, onChange: (Boolean) -> Unit) {
    KitRow(
        title = stringResource(R.string.storage_backup_switch),
        supporting = stringResource(
            if (backup.on && !backup.applied) R.string.storage_backup_not_yet else R.string.storage_backup_line,
        ),
        end = KitEnd.Switch(backup.on, onChange, busy = busy),
    )
}

/** ST4: no cap or a size, with what follows from one below what is used. */
@Composable
private fun CapPane(part: StoragePart, saving: Boolean, notice: String?, actions: StorageActions, onClose: () -> Unit) {
    // the choice is of the cap it was made over
    var chosen by rememberSaveable(part.id, part.capByteCount) { mutableLongStateOf(part.capByteCount) }
    val choices = if (part.hasUsualCap) listOf(Sdk.SidecarStorageCapUsual) + part.capChoices else part.capChoices
    val store = part.id == Sdk.SidecarStoragePartStore
    val used = stringResource(R.string.storage_used_now, storageSize(part.usedByteCount))
    val effect = when (remember(actions, chosen, part) { actions.capEffect(chosen) }) {
        Sdk.SidecarStorageCapRefuses -> stringResource(R.string.storage_cap_refuses)
        Sdk.SidecarStorageCapLetsGo -> stringResource(R.string.storage_cap_lets_go)
        else -> stringResource(if (store) R.string.storage_cap_store_note else R.string.storage_cap_cache_note)
    }
    KitScreen(
        title = stringResource(R.string.storage_cap),
        onBack = onClose,
        foot = {
            KitButton(
                KitAction(stringResource(R.string.save), enabled = chosen != part.capByteCount) { actions.saveCap(part, chosen) },
                KitWeight.Primary,
                fill = true,
                busy = saving,
            )
        },
    ) {
        KitColumn {
            // the page that says it lies under this one on a phone
            if (notice != null) note(notice, key = "notice")
            note(used, key = "used")
            group("sizes") {
                choices.forEach { byteCount ->
                    KitRow(
                        title = when (byteCount) {
                            Sdk.SidecarStorageCapUsual -> stringResource(R.string.storage_cache_default)
                            0L -> stringResource(R.string.storage_cap_none)
                            else -> storageSize(byteCount)
                        },
                        end = KitEnd.Choice(byteCount == chosen, busy = saving),
                        onClick = { chosen = byteCount },
                    )
                }
            }
            note(effect, key = "effect")
        }
    }
}

@Composable
private fun exportLine(ui: StorageUi): String? = when (ui.export?.stateId) {
    Sdk.SidecarStorageExportRunning -> stringResource(R.string.storage_exporting, storageSize(ui.export.byteCount))
    Sdk.SidecarStorageExportFailed -> stringResource(R.string.storage_export_stopped)
    else -> ui.exportWaitsForName.ifEmpty { null }?.let { stringResource(R.string.storage_export_waits, it) }
}

/** ST5: a sealed copy of the store in a folder the person chose. */
@Composable
private fun ExportPane(ui: StorageUi, actions: StorageActions, onClose: () -> Unit) {
    val picker = rememberLauncherForActivityResult(WritableFolder()) { folder -> folder?.let(actions::export) }
    val export = ui.export
    val running = export?.stateId == Sdk.SidecarStorageExportRunning
    val failed = export?.stateId == Sdk.SidecarStorageExportFailed
    val about = stringResource(R.string.storage_export_about)
    val open = stringResource(R.string.storage_export_open_app)
    val waits = ui.exportWaitsForName.ifEmpty { null }?.let { stringResource(R.string.storage_export_waits, it) }
    KitScreen(
        title = stringResource(R.string.programs_export),
        onBack = onClose,
        foot = if (running) null else {
            {
                KitButton(
                    if (failed) {
                        KitAction(stringResource(R.string.templates_resume), onClick = actions::resumeExport)
                    } else {
                        KitAction(stringResource(R.string.storage_export_choose), enabled = waits == null) { picker.launch(null) }
                    },
                    KitWeight.Primary,
                    fill = true,
                )
            }
        },
    ) {
        KitColumn {
            note(about, key = "about")
            waits?.let { note(it, key = "waits") }
            if (export != null) {
                block("export") {
                    val size = storageSize(export.byteCount)
                    when {
                        running -> KitProgressLines(KitProgress.Indefinite, KitDot.Working, size, activity = stringResource(R.string.storage_export_copying))
                        failed -> KitMessage(export.errorText.ifEmpty { stringResource(R.string.storage_export_stopped) }, inCard = true)
                        else -> KitProgressLines(null, KitDot.Good, stringResource(R.string.storage_export_done, size))
                    }
                }
            }
            if (export != null && !running && !failed && 0 < export.leftOutCount) block("left-out") { StorageLeftOut() }
            if (running) note(open, key = "open")
        }
    }
}

/** A folder the app may read and write from now on: an export resumes in it. */
internal class WritableFolder : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent = super.createIntent(context, input).addFlags(
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
    )
}

/** The day a grace or a provider's disk ends. */
@Composable
internal fun storageDay(millis: Long): String =
    DateUtils.formatDateTime(LocalContext.current, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR)

@Composable
internal fun storageSize(byteCount: Long): String = Formatter.formatShortFileSize(LocalContext.current, byteCount)
