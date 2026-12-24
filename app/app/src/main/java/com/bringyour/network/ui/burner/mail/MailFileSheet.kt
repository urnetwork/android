package com.bringyour.network.ui.burner.mail

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.bringyour.network.R
import com.bringyour.network.ui.burner.compose.removePickedFiles
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.sdk.Sdk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A file as the sdk wrote it for this app alone, or why it did not. */
@Immutable
internal class MailFileRead(
    val path: String = "",
    // an Sdk.SidecarMailFileCopy*, "" for a file
    val errorId: String = Sdk.SidecarMailFileCopyFailed,
    val receiver: String = "",
)

/** Where the sdk writes a file before the system saves or opens it: a folder of this app's own. */
internal fun mailFileDirectory(context: Context) = File(context.cacheDir, "share/mail").path

/** Removes what an app that stopped left of the files it read or attached. */
internal fun startMailFiles(context: Context) {
    Sdk.removeSidecarMailFiles(mailFileDirectory(context))
    removePickedFiles(context)
}

/** What became of Save or Open. */
@Immutable
internal sealed interface MailFileStep {
    data object None : MailFileStep
    data object Reading : MailFileStep
    data object Saved : MailFileStep
    data object NotSaved : MailFileStep
    data class NotRead(val errorId: String, val receiver: String) : MailFileStep
}

/**
 * A file that came with a message. It goes where the person puts it, or to the app
 * they choose, by the system's own dialogs, and nothing of it opens by itself.
 */
@Composable
internal fun MailFileSheet(file: MailFile, read: suspend () -> MailFileRead, drop: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember(file.number) { mutableStateOf<MailFileStep>(MailFileStep.None) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            step = MailFileStep.Reading
            scope.launch {
                try {
                    step = saveMailFile(context, uri, read)
                } finally {
                    drop()
                }
            }
        }
    }
    MailFileSheetFrame(
        file = file,
        step = step,
        // a device can come without the system's dialog
        onSave = { runCatching { create.launch(file.name) }.onFailure { step = MailFileStep.NotSaved } },
        onOpen = {
            step = MailFileStep.Reading
            scope.launch {
                val copy = read()
                step = if (copy.path.isEmpty()) {
                    MailFileStep.NotRead(copy.errorId, copy.receiver)
                } else {
                    // it stays until the page is left: the app that opens it reads it when it likes
                    openMailFile(context, File(copy.path))
                    MailFileStep.None
                }
            }
        },
        onClose = {
            if (step == MailFileStep.Reading) drop()
            onClose()
        },
    )
}

@Composable
internal fun MailFileSheetFrame(file: MailFile, step: MailFileStep, onSave: () -> Unit = {}, onOpen: () -> Unit = {}, onClose: () -> Unit = {}) {
    val save = KitAction(stringResource(R.string.save), enabled = step != MailFileStep.Reading, onClick = onSave)
    val open = KitAction(stringResource(R.string.migration_bar_open), enabled = step != MailFileStep.Reading, onClick = onOpen)
    KitSheet(
        title = file.name.ifEmpty { stringResource(R.string.burner_attachment) },
        onDismiss = onClose,
        foot = {
            if (file.canOpen) {
                KitButtonPair(
                    secondary = { KitButton(save, KitWeight.Secondary) },
                    primary = { KitButton(open, KitWeight.Primary) },
                )
            } else {
                KitButton(save, if (file.runs || file.disagrees) KitWeight.Secondary else KitWeight.Primary)
            }
        },
    ) {
        MailFileFacts(file, step)
    }
}

/** What the file is, what is wrong with it, and what became of Save or Open. */
@Composable
internal fun MailFileFacts(file: MailFile, step: MailFileStep) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitNote(kitFacts(file.format.ifEmpty { null }, Formatter.formatShortFileSize(context, file.byteCount)).orEmpty())
        if (file.disagrees) Warning(file.otherKind())
        if (file.runs) Warning(stringResource(R.string.burner_file_runs))
        step.words()?.let { words -> KitNote(words) }
    }
}

@Composable
private fun Warning(text: String) = Text(text, style = KitType.body, color = TextDanger)

/** Its name says one kind of file and its content is another. */
@Composable
private fun MailFile.otherKind(): String =
    if (format.isEmpty() || nameFormat.isEmpty() || format == nameFormat) {
        stringResource(R.string.burner_file_other_kind)
    } else {
        stringResource(R.string.burner_file_name_says, nameFormat, format)
    }

@Composable
private fun MailFileStep.words(): String? = when (this) {
    MailFileStep.None -> null
    MailFileStep.Reading -> stringResource(R.string.burner_file_reading)
    MailFileStep.Saved -> stringResource(R.string.burner_file_saved)
    MailFileStep.NotSaved -> stringResource(R.string.burner_file_save_failed)
    is MailFileStep.NotRead -> when (errorId) {
        Sdk.SidecarMailFileCopyGone -> stringResource(R.string.burner_gone)
        Sdk.SidecarMailFileCopyOffline ->
            stringResource(R.string.burner_search_device_offline, receiver.ifEmpty { stringResource(R.string.burner_provider_other_device) })
        else -> stringResource(R.string.burner_file_failed)
    }
}

/** Reads the file and writes it where the person chose. What could not be written whole leaves no file there. */
internal suspend fun saveMailFile(context: Context, target: Uri, read: suspend () -> MailFileRead): MailFileStep {
    var saved = false
    try {
        val copy = read()
        if (copy.path.isEmpty()) return MailFileStep.NotRead(copy.errorId, copy.receiver)
        saved = withContext(Dispatchers.IO) {
            try {
                val out = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException("no output")
                out.use { File(copy.path).inputStream().use { input -> input.copyTo(it) } }
                true
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
        return if (saved) MailFileStep.Saved else MailFileStep.NotSaved
    } finally {
        // the dialog made an empty file as the person chose the place
        if (!saved) {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
            }
        }
    }
}

/** Offers the apps that open such a file. The system says so where there is none. */
private fun openMailFile(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, context.contentResolver.getType(uri) ?: "application/octet-stream")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(view, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}
