package com.bringyour.network.ui.account.setup

import android.icu.text.NumberFormat
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.storage.OtherHolderQuestion
import com.bringyour.network.ui.account.storage.storageDay
import com.bringyour.network.ui.account.storage.storageSize
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecretKind
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitKeepsScreenOn
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPart
import com.bringyour.network.ui.kit.KitProgress
import com.bringyour.network.ui.kit.KitProgressLines
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

internal interface RestoreActions {
    fun choose(folder: Uri) = Unit
    fun restore() = Unit
    fun goOn() = Unit
    fun cancel() = Unit
    fun giveUp() = Unit
    fun cancelHolderLost() = Unit
    fun confirmHolderLost(key: String) = Unit
    fun refresh() = Unit
}

@Composable
internal fun RestoreScreen(viewModel: RestoreViewModel, onNewCode: () -> Unit, onBack: () -> Unit) {
    RestoreFrame(viewModel.page.shown(), viewModel.hostState.now(), viewModel.code, viewModel.wordsWrong, viewModel, onBack, onNewCode)
}

/**
 * The page in its frame, drawn from state alone: what the export holds and costs before anything is written, the 12 words,
 * how far it is, the days until this device is let in, a new code as the last step, and a restore that stopped.
 */
@Composable
internal fun RestoreFrame(
    ui: RestoreUi?,
    host: SidecarHostState,
    code: TypedCode,
    wordsWrong: Boolean,
    actions: RestoreActions,
    onBack: () -> Unit,
    // the page that makes a recovery code
    onNewCode: () -> Unit = {},
) {
    // it is over, and the storage runs: back to the page that waited for it
    if (host == SidecarHostState.Online) LaunchedEffect(Unit) { onBack() }
    // the last step is done, and the host has yet to say that the storage runs: nothing here is in use by another
    val settles = ui?.stateId == Sdk.SidecarStorageRestoreNone && host is SidecarHostState.Waiting && host.restores
    val read = when {
        ui != null && !settles -> ui.read
        // the host's own line for this state leads here
        host is SidecarHostState.Waiting && host.restores || host is SidecarHostState.SetUp || host == SidecarHostState.Online ->
            PageRead(KitShown(KitBody.Skeleton))
        else -> pageReadOf(host)
    }
    if (ui != null && ui.canCancel) KitKeepsScreenOn()
    // here, and not beside its button: the picker is a background, over which the page can have nothing to show
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder -> folder?.let(actions::choose) }
    // said of one export
    var noneLeft by rememberSaveable(ui?.export?.timeMillis) { mutableStateOf(false) }
    val form = RestoreForm(
        code = code,
        wordsWrong = wordsWrong,
        noneLeft = noneLeft,
        onNoneLeft = { noneLeft = it },
        onChoose = { picker.launch(null) },
        onNewCode = onNewCode,
        devicesTitle = stringResource(R.string.storage_restore_devices),
    )
    KitScreen(title = stringResource(R.string.storage_restore), onBack = onBack) {
        val words = pageWords(read, host, empty = "", failed = stringResource(R.string.load_failed))
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 1) {
                if (ui != null) content(ui, form, actions)
            }
        }
    }
    ui?.otherHolder?.let {
        OtherHolderQuestion(it, busy = ui.actId.isNotEmpty(), onKeep = actions::cancelHolderLost, onConfirm = actions::confirmHolderLost)
    }
}

/** What the person says and types here, and the words of a title. */
private class RestoreForm(
    val code: TypedCode,
    val wordsWrong: Boolean,
    val noneLeft: Boolean,
    val onNoneLeft: (Boolean) -> Unit,
    val onChoose: () -> Unit,
    val onNewCode: () -> Unit,
    val devicesTitle: String,
)

private fun KitColumnScope.content(ui: RestoreUi, form: RestoreForm, actions: RestoreActions) {
    when (ui.actId) {
        Sdk.SidecarStorageRestoreActCheck -> return working(ui, R.string.storage_restore_checking, actions)
        Sdk.SidecarStorageRestoreActRestore -> return working(ui, R.string.storage_restore_running, actions)
        Sdk.SidecarStorageRestoreActGiveUp -> return block("work") {
            KitProgressLines(KitProgress.Indefinite, KitDot.Working, stringResource(R.string.storage_restore_giving_up))
        }
    }
    when (ui.stateId) {
        "" -> Unit
        Sdk.SidecarStorageRestoreReady -> {
            if (ui.export == null) line { stringResource(R.string.storage_restore_about_app) }
            export(ui, form, actions)
        }
        Sdk.SidecarStorageRestoreStopped -> {
            line { stringResource(R.string.storage_restore_stopped) }
            if (0 < ui.stoppedExportMillis) note("stopped-made") { stringResource(R.string.storage_restore_stopped_made, storageDay(ui.stoppedExportMillis)) }
            export(ui, form, actions)
            if (ui.canGiveUp) block("give-up") { GiveUp(ui.stoppedByteCount, actions::giveUp) }
        }
        Sdk.SidecarStorageRestoreUnfiled -> goOn(ui, R.string.storage_restore_unfiled, form, actions)
        Sdk.SidecarStorageRestoreLapsed -> goOn(ui, R.string.storage_restore_lapsed, form, actions)
        Sdk.SidecarStorageRestoreAdmitted -> goOn(ui, R.string.storage_restore_admitted_app, form, actions)
        // the old words open nothing any more
        Sdk.SidecarStorageRestoreNewCode -> {
            line { stringResource(R.string.storage_restore_new_code) }
            restoreError(ui.errorId)?.let { id -> block("error") { RestoreSaid(stringResource(id)) } }
            block("new-code") { KitButton(KitAction(stringResource(R.string.recovery_code_create_new), onClick = form.onNewCode), KitWeight.Primary, fill = true) }
        }
        Sdk.SidecarStorageRestoreWaiting -> {
            line { stringResource(R.string.storage_restore_waiting) }
            days(ui.admitsAtMillis, ui.lapsesAtMillis)
        }
        // this device's storage is in use, so nothing is written into it
        else -> line { stringResource(R.string.storage_restore_in_use_app) }
    }
}

/** What runs, how far it is, and its end by the person. */
private fun KitColumnScope.working(ui: RestoreUi, activityId: Int, actions: RestoreActions) {
    block("work") {
        val activity = stringResource(activityId)
        if (ui.totalByteCount <= 0) {
            KitProgressLines(KitProgress.Indefinite, KitDot.Working, activity)
        } else {
            val share = (ui.doneByteCount.toDouble() / ui.totalByteCount).coerceIn(0.0, 1.0)
            val percent = NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0])
            KitProgressLines(KitProgress.Filled(KitPart(share.toFloat())), KitDot.Working, percent.format(share), activity = activity)
        }
    }
    if (ui.actId == Sdk.SidecarStorageRestoreActRestore) note("open") { stringResource(R.string.storage_restore_open_app) }
    if (ui.canCancel) block("cancel") { KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::cancel), KitWeight.Secondary) }
}

/** The folder of an export, what the chosen one says of itself, and the words that open it. */
private fun KitColumnScope.export(ui: RestoreUi, form: RestoreForm, actions: RestoreActions) {
    val export = ui.export
    if (export == null) {
        restoreError(ui.errorId)?.let { id -> block("error") { RestoreSaid(stringResource(id)) } }
        return choose(KitWeight.Primary, form)
    }
    // an export that doesn't say when it was made has no day to count from
    if (0 < export.timeMillis) line("made") { stringResource(R.string.storage_restore_made, storageDay(export.timeMillis)) }
    line("erased") { stringResource(if (0 < export.timeMillis) R.string.storage_restore_erased else R.string.storage_import_erased) }
    group("size") {
        KitRow(
            title = stringResource(R.string.storage_move_size),
            supporting = if (export.freeByteCount < 0) {
                null
            } else {
                stringResource(R.string.storage_restore_room, storageSize(export.needByteCount), storageSize(export.freeByteCount))
            },
            end = KitEnd.Value(storageSize(export.byteCount)),
        )
    }
    val refusal = when {
        export.memberCount > 1 -> R.string.storage_restore_members_app
        !export.hasCode -> R.string.storage_restore_no_words
        !export.hasRoom -> R.string.storage_restore_no_room_app
        else -> 0
    }
    if (refusal != 0) {
        block("refusal") { RestoreSaid(stringResource(refusal)) }
        return choose(KitWeight.Primary, form)
    }
    title(form.devicesTitle, key = "devices-title")
    group("devices") {
        for (device in export.devices) {
            // the device that started the network was let in by nobody, so its export has no day
            val since = if (0 < device.admittedMillis) stringResource(R.string.storage_restore_device, storageDay(device.admittedMillis)) else null
            KitRow(title = device.id, supporting = since)
        }
    }
    if (export.signOutHintId == Sdk.SidecarSignOutHintEnds) note("signs-out") { stringResource(R.string.storage_restore_none_left_signs_out) }
    note("other") { stringResource(R.string.storage_restore_other_device_app) }
    days(export.admitsAtMillis, export.lapsesAtMillis)
    group("none-left") {
        KitRow(title = stringResource(R.string.storage_restore_none_left), end = KitEnd.Switch(form.noneLeft, form.onNoneLeft))
    }
    block("words") { Words(ui, form, R.string.bot_thr_restore, allowed = form.noneLeft, actions::restore) }
    choose(KitWeight.Text, form)
}

/** The words once more: they start the wait, start it over, or end it. */
private fun KitColumnScope.goOn(ui: RestoreUi, lineId: Int, form: RestoreForm, actions: RestoreActions) {
    line { stringResource(lineId) }
    block("words") { Words(ui, form, R.string.continue_txt, allowed = true, actions::goOn) }
}

@Composable
private fun Words(ui: RestoreUi, form: RestoreForm, actId: Int, allowed: Boolean, onAct: () -> Unit) {
    // the words are on the screen
    SecureWindow()
    val code = form.code
    val busy = ui.actId.isNotEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        key(code.field) {
            SecretField(stringResource(R.string.recovery_code), code.text, { code.text = it }, enabled = !busy, kind = SecretKind.Lines)
        }
        if (form.wordsWrong) RestoreSaid(stringResource(R.string.storage_restore_words_wrong)) else restoreError(ui.errorId)?.let { RestoreSaid(stringResource(it)) }
        KitButton(
            KitAction(stringResource(actId), enabled = allowed && code.text.isNotBlank(), onClick = onAct),
            KitWeight.Primary,
            fill = true,
            busy = busy,
        )
    }
}

/** The three days: when to come back, what works until then, and what may be lost. */
private fun KitColumnScope.days(admitsAtMillis: Long, lapsesAtMillis: Long) {
    if (0 < admitsAtMillis && 0 < lapsesAtMillis) {
        block("dates") {
            Text(
                stringResource(R.string.storage_restore_dates_app, waitingTime(admitsAtMillis), waitingTime(lapsesAtMillis)),
                style = KitType.body,
                color = TextPrimary,
            )
        }
    }
    note("meanwhile") { stringResource(R.string.storage_restore_meanwhile) }
    note("mail") { stringResource(R.string.storage_restore_mail) }
}

private fun KitColumnScope.choose(weight: KitWeight, form: RestoreForm) = block("choose") {
    KitButton(KitAction(stringResource(R.string.storage_restore_folder), onClick = form.onChoose), weight, fill = weight == KitWeight.Primary)
}

/** Removes what a stopped restore wrote, once the person said yes to its size. */
@Composable
private fun GiveUp(byteCount: Long, onGiveUp: () -> Unit) {
    var asks by rememberSaveable { mutableStateOf(false) }
    if (asks) {
        KitConfirm(
            title = stringResource(R.string.storage_restore_give_up_title),
            body = stringResource(R.string.storage_restore_give_up_body, storageSize(byteCount)),
            confirm = KitAction(stringResource(R.string.remove), danger = true) {
                asks = false
                onGiveUp()
            },
            onDismiss = { asks = false },
        )
    }
    KitButton(KitAction(stringResource(R.string.storage_restore_give_up), danger = true) { asks = true }, KitWeight.Text)
}

/** Why the last act did nothing, null for none. */
internal fun restoreError(id: String): Int? = when (id) {
    "" -> null
    Sdk.SidecarStorageRestoreErrorWordsOther -> R.string.storage_restore_words_other
    Sdk.SidecarStorageRestoreErrorWordsReplaced -> R.string.storage_restore_words_replaced
    Sdk.SidecarStorageRestoreErrorNoWords -> R.string.storage_restore_no_words
    Sdk.SidecarStorageRestoreErrorMembers -> R.string.storage_restore_members_app
    Sdk.SidecarStorageRestoreErrorIndexer -> R.string.storage_restore_indexer_app
    // before the restore, or at its end
    Sdk.SidecarStorageRestoreErrorElsewhere -> R.string.storage_restore_elsewhere_app
    // at its end alone, after the wait: the same again is what helps
    Sdk.SidecarStorageRestoreErrorSignedIn -> R.string.storage_restore_signed_in_app
    Sdk.SidecarStorageRestoreErrorKnown -> R.string.storage_restore_known_app
    Sdk.SidecarStorageRestoreErrorOtherHolder -> R.string.storage_other_holder_kept
    Sdk.SidecarStorageRestoreErrorInUse -> R.string.storage_restore_in_use_app
    Sdk.SidecarStorageRestoreErrorOtherExport -> R.string.storage_restore_other_export
    Sdk.SidecarStorageRestoreErrorFiles -> R.string.storage_restore_files_app
    Sdk.SidecarStorageRestoreErrorFolder -> R.string.storage_restore_folder_unread
    Sdk.SidecarStorageRestoreErrorNoRoom -> R.string.storage_restore_no_room_app
    else -> R.string.storage_restore_retry
}

@Composable
private fun RestoreSaid(text: String) {
    Text(text, style = KitType.detail, color = TextDanger, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

// what the page says now, read out as it changes
private fun KitColumnScope.line(key: String = "line", text: @Composable () -> String) = block(key) {
    Text(text(), style = KitType.body, color = TextPrimary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

private fun KitColumnScope.note(key: String, text: @Composable () -> String) = block(key) { KitNote(text()) }
