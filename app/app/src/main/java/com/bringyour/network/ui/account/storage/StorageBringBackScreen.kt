package com.bringyour.network.ui.account.storage

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.account.setup.waitingTime
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecretKind
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitKeepsScreenOn
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.LocalRestoreExport
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** What "Bring files back" asks for. */
internal interface StorageBringBackActions {
    fun pickFolder(folder: Uri) = Unit
    fun pickFiles(files: List<Uri>) = Unit

    /** Looks through the full copy that this device keeps, which stays. */
    fun checkCopy() = Unit
    fun open() = Unit
    fun choose(key: String, on: Boolean) = Unit
    fun chooseAll(on: Boolean) = Unit
    fun bring() = Unit
    fun cancel() = Unit
    fun giveUp() = Unit
    fun done() = Unit
    fun refresh() = Unit
    fun dismissNotice() = Unit
}

/** An export or a takeout comes back into the storage in use: picked, opened, compared and chosen. Nothing there is overwritten. */
@Composable
internal fun StorageBringBackScreen(viewModel: StorageBringBackViewModel, onBack: () -> Unit) {
    val host by viewModel.hostState.collectAsState()
    StorageBringBackFrame(viewModel.back.shown(), host, viewModel.code, viewModel.wordsWrong, viewModel, onBack)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun StorageBringBackFrame(
    ui: StorageBringBackUi?,
    host: SidecarHostState,
    code: TypedCode,
    wordsWrong: Boolean,
    actions: StorageBringBackActions,
    onBack: () -> Unit,
) {
    // here, and not beside their buttons: a picker is a background, over which the page can have nothing to show
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(actions::pickFolder) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) actions.pickFiles(it) }
    if (ui?.canCancel == true) KitKeepsScreenOn()
    val read = ui?.read ?: pageReadOf(host)
    val unread = stringResource(R.string.storage_unread)
    val words = pageWords(read, host, empty = unread, failed = unread)
    val stays = stringResource(R.string.storage_join_stays)
    KitScreen(
        title = stringResource(R.string.storage_back_title),
        onBack = onBack,
        overflow = if (ui?.canGiveUp != true) emptyList() else {
            listOf(KitAction(stringResource(R.string.storage_back_let_go), enabled = ui.actId.isEmpty(), onClick = actions::giveUp))
        },
        foot = ui?.let { backFoot(it, actions) },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                if (ui == null) return@read
                if (ui.noticeId.isNotEmpty()) {
                    block("notice") {
                        storageNotice(ui.noticeId, ui.noticeText)?.let {
                            KitMessage(it, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true)
                        }
                    }
                }
                back(ui, code, wordsWrong, stays, actions, { folder.launch(null) }) { files.launch(arrayOf("*/*")) }
            }
        }
    }
}

private fun KitColumnScope.back(
    ui: StorageBringBackUi,
    code: TypedCode,
    wordsWrong: Boolean,
    stays: String,
    actions: StorageBringBackActions,
    onFolder: () -> Unit,
    onFiles: () -> Unit,
) {
    when (ui.stateId) {
        Sdk.SidecarStorageBringBackPick -> {
            line { stringResource(R.string.storage_back_about) }
            block("pick") {
                Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                    val busy = ui.actId == Sdk.SidecarStorageBringBackActCheck
                    KitButton(KitAction(stringResource(R.string.storage_export_choose), enabled = ui.canPick, onClick = onFolder), KitWeight.Primary, fill = true, busy = busy)
                    KitButton(KitAction(stringResource(R.string.filelink_choose), enabled = ui.canPick && !busy, onClick = onFiles), KitWeight.Secondary, fill = true)
                    if (ui.canPickCopy) KitButton(KitAction(stringResource(R.string.storage_back_copy), enabled = !busy, onClick = actions::checkCopy), KitWeight.Secondary, fill = true)
                    BackError(ui.errorId)
                }
            }
        }
        Sdk.SidecarStorageBringBackChecking -> working(ui, R.string.storage_back_checking, actions)
        Sdk.SidecarStorageBringBackComparing -> working(ui, R.string.storage_back_comparing, actions)
        Sdk.SidecarStorageBringBackBringing -> working(ui, R.string.storage_back_bringing, actions)
        Sdk.SidecarStorageBringBackWords -> {
            made(ui)
            line { stringResource(R.string.storage_back_words) }
            block("words") { Words(ui, code, wordsWrong, actions::open) }
        }
        Sdk.SidecarStorageBringBackLetIn -> {
            made(ui)
            line { stringResource(R.string.storage_back_let_in, waitingTime(ui.admitsAtMillis)) }
        }
        Sdk.SidecarStorageBringBackChoose -> {
            made(ui)
            unknown(ui)
            val waits = ui.actId.isNotEmpty()
            if (ui.rows.any { it.canChoose }) {
                group("all") {
                    KitRow(stringResource(R.string.burner_all), end = KitEnd.Switch(ui.allChosen, actions::chooseAll, busy = waits))
                }
            }
            if (0 < ui.leftOutCount) block("left-out") { StorageLeftOut() }
            rows(ui.rows, key = { it.key }) { BackRow(it, waits, busy = waits && ui.actKey == it.key, actions) }
        }
        Sdk.SidecarStorageBringBackDone -> {
            line { stringResource(R.string.storage_back_done) }
            unknown(ui)
            val stayed = ui.rows.filter { it.stayedId.isNotEmpty() }
            if (stayed.isNotEmpty()) {
                title(stays, key = "stays-title")
                rows(stayed, key = { it.key }) { KitRow(backName(it), supporting = storageStays(it.stayedId)) }
            }
        }
        Sdk.SidecarStorageBringBackBusy -> line { stringResource(R.string.storage_back_busy) }
        Sdk.SidecarStorageBringBackRestore -> {
            line { stringResource(R.string.storage_back_restore) }
            block("restore") {
                LocalRestoreExport.current?.let {
                    KitButton(KitAction(stringResource(R.string.storage_restore), onClick = it), KitWeight.Primary, fill = true)
                }
            }
        }
    }
}

/** The one act on all that is chosen, or the end. */
private fun backFoot(ui: StorageBringBackUi, actions: StorageBringBackActions): (@Composable ColumnScope.() -> Unit)? = when (ui.stateId) {
    Sdk.SidecarStorageBringBackChoose -> ({
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(KitSpace.s)) {
            if (!ui.hasRoom) KitNote(stringResource(R.string.storage_back_room, storageSize(ui.chosenByteCount), storageSize(ui.freeByteCount)), tone = KitTone.Danger)
            KitButton(
                KitAction(stringResource(R.string.storage_back_bring, storageSize(ui.chosenByteCount)), enabled = ui.canBring, onClick = actions::bring),
                KitWeight.Primary,
                fill = true,
                busy = ui.actId == Sdk.SidecarStorageBringBackActBring,
            )
            BackError(ui.errorId)
        }
    })
    Sdk.SidecarStorageBringBackDone -> ({
        KitButton(
            KitAction(stringResource(R.string.done), enabled = ui.canDone, onClick = actions::done),
            KitWeight.Primary,
            fill = true,
            busy = ui.actId == Sdk.SidecarStorageBringBackActDone,
        )
    })
    else -> null
}

/** What runs, how far it is, and its end by the person. */
private fun KitColumnScope.working(ui: StorageBringBackUi, activityId: Int, actions: StorageBringBackActions) {
    block("work") { StorageBringingLines(ui.bringing, stringResource(activityId)) }
    if (ui.canCancel) {
        block("cancel") {
            KitButton(
                KitAction(stringResource(R.string.cancel), onClick = actions::cancel),
                KitWeight.Secondary,
                busy = ui.actId == Sdk.SidecarStorageBringBackActCancel,
            )
        }
    }
}

private fun KitColumnScope.made(ui: StorageBringBackUi) {
    if (ui.madeAtMillis <= 0) return
    block("made") {
        val day = storageDay(ui.madeAtMillis)
        KitNote(
            if (ui.deviceName.isEmpty()) {
                stringResource(R.string.storage_back_made, day)
            } else {
                stringResource(R.string.storage_back_made_on, day, pageName(ui.deviceName))
            },
        )
    }
}

private fun KitColumnScope.unknown(ui: StorageBringBackUi) {
    if (ui.unknownCount <= 0) return
    val count = ui.unknownCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    block("unknown") { KitNote(pluralStringResource(R.plurals.storage_back_unknown, count, count)) }
}

@Composable
private fun BackRow(row: StorageBackRow, waits: Boolean, busy: Boolean, actions: StorageBringBackActions) {
    val name = backName(row)
    KitRow(
        title = name,
        supporting = kitFacts(
            backState(row),
            if (row.asName.isEmpty()) null else stringResource(R.string.storage_back_as, pageName(row.asName)),
            // said before anything is chosen; the other reasons are for the end
            if (row.stayedId in listOf(Sdk.SidecarStorageStaysNewReaders, Sdk.SidecarStorageStaysGit, Sdk.SidecarStorageStaysGitFile)) storageStays(row.stayedId) else null,
        ),
        enabled = row.canChoose,
        end = when {
                        row.canChoose -> KitEnd.Switch(row.chosen, onChange = { actions.choose(row.key, it) }, busy = waits && row.canChoose)
            else -> KitEnd.None
        },
    )
}

/** The logins and the settings have no name of their own. */
@Composable
private fun backName(row: StorageBackRow): String = row.name.ifEmpty { storageBroughtKind(row.kindId, row.count).orEmpty() }

@Composable
private fun backState(row: StorageBackRow): String? = when (row.stateId) {
    Sdk.SidecarStorageBringBackMissing -> stringResource(R.string.storage_back_missing)
    Sdk.SidecarStorageBringBackDiffers -> row.count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt().let { pluralStringResource(R.plurals.storage_back_differs, it, it) }
    Sdk.SidecarStorageBringBackErased -> stringResource(R.string.storage_back_erased)
    Sdk.SidecarStorageBringBackSame -> stringResource(R.string.storage_back_same)
    Sdk.SidecarStorageBringBackClosed -> stringResource(R.string.storage_back_closed)
    else -> null
}

@Composable
private fun Words(ui: StorageBringBackUi, code: TypedCode, wordsWrong: Boolean, onOpen: () -> Unit) {
    // the words are on the screen
    SecureWindow()
    val busy = ui.actId == Sdk.SidecarStorageBringBackActOpen
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        key(code.field) {
            SecretField(stringResource(R.string.recovery_code), code.text, { code.text = it }, enabled = !busy, kind = SecretKind.Lines)
        }
        if (wordsWrong) Said(stringResource(R.string.storage_restore_words_wrong)) else BackError(ui.errorId)
        KitButton(
            KitAction(stringResource(R.string.continue_txt), enabled = ui.canOpen && code.text.isNotBlank(), onClick = onOpen),
            KitWeight.Primary,
            fill = true,
            busy = busy,
        )
    }
}

/** Why the last step did nothing, an Sdk.SidecarStorageBringBackError*. */
@Composable
private fun BackError(errorId: String) {
    val id = when (errorId) {
        Sdk.SidecarStorageBringBackErrorNone -> return
        Sdk.SidecarStorageBringBackErrorFiles -> R.string.storage_back_error_files
        Sdk.SidecarStorageBringBackErrorFolder -> R.string.storage_back_error_folder
        Sdk.SidecarStorageBringBackErrorNetwork -> R.string.storage_back_error_network
        Sdk.SidecarStorageBringBackErrorWords -> R.string.storage_back_error_words
        Sdk.SidecarStorageBringBackErrorRoom -> R.string.storage_back_error_room
        Sdk.SidecarStorageBringBackErrorRoomThere -> R.string.storage_back_error_room_there
        Sdk.SidecarStorageBringBackErrorRules -> R.string.storage_back_error_rules
        else -> R.string.storage_back_error_retry
    }
    Said(stringResource(id))
}

@Composable
private fun Said(text: String) = KitText(text, KitType.detail, TextDanger, Modifier.semantics { liveRegion = LiveRegionMode.Polite })

// what the page says now, read out as it changes
private fun KitColumnScope.line(text: @Composable () -> String) = block("line") {
    KitText(text(), KitType.body, TextPrimary, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}
