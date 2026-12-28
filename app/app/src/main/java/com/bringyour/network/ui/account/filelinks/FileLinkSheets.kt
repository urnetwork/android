package com.bringyour.network.ui.account.filelinks

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecretKind
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitKeepsScreenOn
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitProgressBar
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitProgress
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.launch

/** The sheet that is open: the one that makes a link, or the one that gets a file. */
@Composable
internal fun FileLinkSheets(links: FileLinksViewModel) {
    val sheets = links.sheets
    if (!sheets.isActive) return
    val ui = links.page.shown()
    val controller = links.page.controller
    LaunchedEffect(ui, controller) { sheets.saw(ui) }
    val context = LocalContext.current
    val file = sheets.sharing
    val getting = sheets.getting
    if (file != null) {
        val copy = rememberKitCopy()
        val label = stringResource(R.string.filelink_title)
        FileLinkMakeSheet(
            file.name, ui, sheets.preparing || sheets.leaving, sheets.copyErrorId,
            onMake = sheets::make,
            onCopy = { copyLink(sheets.madeLink()) { copy(label, it, true) } },
            onSend = { copyLink(sheets.madeLink()) { sendLink(context, label, it) } },
            onClose = sheets::closeShare,
        )
    } else if (getting != null) {
        FileLinkGetSheet(getting, ui, onGet = sheets::getFile, onClose = sheets::closeGet)
    }
}

// the sdk has none past the sign-in it was made in
private inline fun copyLink(link: String, use: (String) -> Unit) {
    if (link.isNotEmpty()) use(link)
}

/** Hands the link to the system's sheet, whose choice is the person's. */
private fun sendLink(context: Context, title: String, link: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TITLE, title).putExtra(Intent.EXTRA_TEXT, link)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** For how many and for how long a link is, as the person has it on the sheet. */
internal class FileLinkChoice(useCount: Long = Sdk.SidecarFileLinkUsesOnce, expiresMillis: Long = Sdk.SidecarFileLinkDay) {
    var useCount by mutableLongStateOf(useCount)
    var expiresMillis by mutableLongStateOf(expiresMillis)
}

private val fileLinkChoiceSaver = listSaver<FileLinkChoice, Long>(
    save = { listOf(it.useCount, it.expiresMillis) },
    restore = { (useCount, expiresMillis) -> FileLinkChoice(useCount, expiresMillis) },
)

@Composable
private fun FileLinkMakeSheet(
    name: String,
    ui: FileLinksUi?,
    preparing: Boolean,
    copyErrorId: String,
    onMake: (useCount: Long, expiresMillis: Long) -> Unit,
    onCopy: () -> Unit,
    onSend: () -> Unit,
    onClose: () -> Unit,
) {
    val choice = rememberSaveable(saver = fileLinkChoiceSaver) { FileLinkChoice() }
    val made = ui?.makeStepId == Sdk.SidecarFileLinkStepDone && !preparing
    // the link stands nowhere else: a stray tap or Back keeps it until it was copied or sent. Done closes it either way
    var taken by remember { mutableStateOf(false) }
    KitSheet(
        title = stringResource(if (made) R.string.filelink_made else R.string.filelink_make),
        onDismiss = { if (!made || taken) onClose() },
        foot = {
            if (made) {
                FileLinkMadeFoot({ taken = true; onCopy() }, { taken = true; onSend() })
                KitButton(KitAction(stringResource(R.string.done), onClick = onClose), KitWeight.Text, fill = true)
            }
            else FileLinkMakeFoot(ui, preparing, copyErrorId, onClose) { onMake(choice.useCount, choice.expiresMillis) }
        },
    ) {
        if (made) FileLinkMadeContent(name, ui) else FileLinkMakeContent(name, ui, preparing, copyErrorId, choice)
    }
}

/** Why there is no link yet, an Sdk.SidecarFileLinkError*, or "". */
private fun makeError(ui: FileLinksUi?, preparing: Boolean, copyErrorId: String): String = when {
    preparing -> ""
    copyErrorId.isNotEmpty() -> copyErrorId
    ui?.makeStepId == Sdk.SidecarFileLinkStepFailed -> ui.makeErrorId.ifEmpty { Sdk.SidecarFileLinkErrorFailed }
    else -> ""
}

/** For whom, how often and how long, before there is a link. */
@Composable
internal fun FileLinkMakeContent(name: String, ui: FileLinksUi?, preparing: Boolean, copyErrorId: String, choice: FileLinkChoice) {
    val busy = preparing || ui?.makeStepId == Sdk.SidecarFileLinkStepRuns
    val errorId = makeError(ui, preparing, copyErrorId)
    if (busy) KitKeepsScreenOn()
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (errorId.isNotEmpty()) KitMessage(stringResource(fileLinkError(errorId)), inCard = true)
        KitGroup { KitRow(title = name, supporting = if (busy) stringResource(R.string.filelink_making) else null) }
        Labeled(R.string.filelink_uses) {
            KitChoice(
                listOf(
                    KitOption(Sdk.SidecarFileLinkUsesOnce, stringResource(R.string.filelink_uses_once), enabled = !busy),
                    KitOption(Sdk.SidecarFileLinkUsesTen, stringResource(R.string.filelink_uses_ten), enabled = !busy),
                    KitOption(Sdk.SidecarFileLinkUsesAny, stringResource(R.string.filelink_uses_any), enabled = !busy),
                ),
                choice.useCount,
                onSelect = { choice.useCount = it },
            )
        }
        Labeled(R.string.filelink_ends) {
            KitChoice(
                listOf(
                    KitOption(Sdk.SidecarFileLinkHour, stringResource(R.string.filelink_hour), enabled = !busy),
                    KitOption(Sdk.SidecarFileLinkDay, stringResource(R.string.filelink_day), enabled = !busy),
                    KitOption(Sdk.SidecarFileLinkWeek, stringResource(R.string.filelink_week), enabled = !busy),
                    KitOption(Sdk.SidecarFileLinkThirtyDay, stringResource(R.string.filelink_month), enabled = !busy),
                ),
                choice.expiresMillis,
                onSelect = { choice.expiresMillis = it },
            )
        }
        Column {
            KitNote(stringResource(R.string.filelink_who))
            WhileNote(ui)
        }
    }
}

@Composable
private fun Labeled(label: Int, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
    KitNote(stringResource(label))
    content()
}

@Composable
private fun WhileNote(ui: FileLinksUi?) {
    ui?.whileId?.let(::fileLinkWhile)?.let { KitNote(stringResource(it)) }
}

@Composable
internal fun FileLinkMakeFoot(ui: FileLinksUi?, preparing: Boolean, copyErrorId: String, onClose: () -> Unit, onMake: () -> Unit) {
    val busy = preparing || ui?.makeStepId == Sdk.SidecarFileLinkStepRuns
    val again = fileLinkFailedTryAgain(makeError(ui, preparing, copyErrorId))
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onClose), KitWeight.Secondary, fill = true) },
        primary = {
            KitButton(
                KitAction(stringResource(if (again) R.string.try_again else R.string.filelink_make_button), enabled = ui != null && !busy, onClick = onMake),
                KitWeight.Primary,
                fill = true,
                busy = busy,
            )
        },
    )
}

/** The link is ready, and stands nowhere: Copy and Send alone have it. */
@Composable
internal fun FileLinkMadeContent(name: String, ui: FileLinksUi) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        KitGroup {
            KitRow(
                title = name,
                supporting = kitFacts(fileLinkUses(if (ui.madeUseCount == Sdk.SidecarFileLinkUsesAny) -1 else ui.madeUseCount), fileLinkUntil(ui.madeEndsAtMillis)),
            )
        }
        Column {
            KitNote(stringResource(R.string.filelink_made_line))
            KitNote(stringResource(R.string.filelink_made_how))
            WhileNote(ui)
        }
    }
}

@Composable
internal fun FileLinkMadeFoot(onCopy: () -> Unit, onSend: () -> Unit) = KitButtonPair(
    secondary = { KitButton(KitAction(stringResource(R.string.filelink_send), onClick = onSend), KitWeight.Secondary, fill = true) },
    primary = { KitButton(KitAction(stringResource(R.string.vless_copy_link), onClick = onCopy), KitWeight.Primary, fill = true) },
)

@Composable
private fun FileLinkGetSheet(getting: FileGetting, ui: FileLinksUi?, onGet: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        getting.place = FilePlace.Saving
        scope.launch {
            val saved = saveFile(context, getting.file, uri)
            if (saved) getting.file.delete()
            getting.place = if (saved) FilePlace.Saved else FilePlace.Failed
        }
    }
    val save = { runCatching { create.launch(getting.name.text.trim()) }.onFailure { getting.place = FilePlace.Failed } }
    // once by itself, and again with the button
    var offered by remember(getting) { mutableStateOf(false) }
    LaunchedEffect(getting.got) {
        if (getting.got && !offered) {
            offered = true
            save()
        }
    }
    KitSheet(
        title = stringResource(R.string.filelink_open),
        onDismiss = onClose,
        foot = { FileLinkGetFoot(getting, ui, onGet, onSave = { save() }, onClose) },
    ) { FileLinkGetContent(getting, ui) }
}

private fun getErrorId(getting: FileGetting, ui: FileLinksUi?): String =
    if (getting.asked || getting.got || ui?.openStepId != Sdk.SidecarFileLinkStepFailed) "" else ui.openErrorId.ifEmpty { Sdk.SidecarFileLinkErrorFailed }

/** The link and what the file is to be called, and then how far it is. */
@Composable
internal fun FileLinkGetContent(getting: FileGetting, ui: FileLinksUi?) {
    SecureWindow()
    val context = LocalContext.current
    val busy = getting.asked || !getting.got && ui?.openStepId == Sdk.SidecarFileLinkStepRuns
    if (busy) KitKeepsScreenOn()
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (getting.got) {
            KitGroup {
                KitRow(
                    title = getting.name.text.trim(),
                    supporting = when (getting.place) {
                        FilePlace.Saved -> stringResource(R.string.filelink_got)
                        FilePlace.Failed -> stringResource(R.string.burner_file_save_failed)
                        else -> null
                    },
                )
            }
            return@Column
        }
        val errorId = getErrorId(getting, ui)
        if (errorId.isNotEmpty()) KitMessage(stringResource(fileLinkError(errorId)), inCard = true)
        SecretField(
            label = stringResource(R.string.filelink_paste),
            begins = getting.link,
            onEdit = getting::paste,
            enabled = !busy,
            kind = SecretKind.Password,
            eye = true,
        )
        if (!getting.isBlank && !getting.isLink) KitNote(stringResource(R.string.filelink_error_no_link))
        URTextInput(
            value = getting.name,
            onValueChange = { getting.name = it },
            label = stringResource(R.string.filelink_name),
            supportingText = stringResource(R.string.filelink_name_line),
            enabled = !busy,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        )
        if (busy) {
            val words = stringResource(R.string.filelink_getting)
            val came = ui?.openByteCount ?: 0
            val total = ui?.openTotalByteCount ?: 0
            KitNote(
                kitFacts(
                    words,
                    if (total <= 0) null else Formatter.formatShortFileSize(context, came) + " / " + Formatter.formatShortFileSize(context, total),
                ).orEmpty(),
            )
            KitProgressBar(kitProgress(came, 0, total), words)
        }
    }
}

@Composable
internal fun FileLinkGetFoot(getting: FileGetting, ui: FileLinksUi?, onGet: () -> Unit, onSave: () -> Unit, onClose: () -> Unit) {
    if (getting.place == FilePlace.Saved) {
        KitButton(KitAction(stringResource(R.string.done), onClick = onClose), KitWeight.Primary, fill = true)
        return
    }
    val busy = getting.asked || !getting.got && ui?.openStepId == Sdk.SidecarFileLinkStepRuns
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onClose), KitWeight.Secondary, fill = true) },
        primary = {
            if (getting.got) {
                val saving = getting.place == FilePlace.Saving
                KitButton(KitAction(stringResource(R.string.save), enabled = !saving, onClick = onSave), KitWeight.Primary, fill = true, busy = saving)
            } else {
                val again = fileLinkFailedTryAgain(getErrorId(getting, ui))
                KitButton(
                    KitAction(stringResource(if (again) R.string.try_again else R.string.filelink_get), enabled = ui != null && !busy && getting.canGet, onClick = onGet),
                    KitWeight.Primary,
                    fill = true,
                    busy = busy,
                )
            }
        },
    )
}
