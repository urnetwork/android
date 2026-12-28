package com.bringyour.network.ui.burner.compose

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowIcon
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.text
import com.bringyour.sdk.Sdk
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The files the person picked last: they are being copied, or one of them couldn't be. */
@Immutable
internal data class ComposePicks(val busy: Boolean = false, val failed: Boolean = false)

/** Attaches files, and says before any is chosen how much one message takes. */
@Composable
internal fun AttachButton(ui: ComposeUi, picks: ComposePicks, actions: ComposeActions) {
    if (!ui.canAttach) return
    KitButton(
        KitAction(
            stringResource(R.string.burner_attach_files, Formatter.formatShortFileSize(LocalContext.current, ui.filesMaxByteCount)),
            onClick = actions::attach,
        ),
        KitWeight.Text,
        busy = picks.busy,
    )
}

/** What goes along, a row each. A tap takes one off. Under them, that some files of a message that is sent on are not there. */
@Composable
internal fun AttachedFiles(ui: ComposeUi, actions: ComposeActions) {
    if (ui.files.isEmpty()) return
    val context = LocalContext.current
    KitGroup {
        for (file in ui.files) {
            KitRow(
                title = file.name,
                supporting = when {
                    file.reading -> stringResource(R.string.burner_attach_adding)
                    file.missing -> stringResource(R.string.burner_attach_missing)
                    else -> kitFacts(file.format.ifEmpty { null }, Formatter.formatShortFileSize(context, file.byteCount))
                },
                end = when {
                    ui.locked -> KitEnd.None
                    else -> KitEnd.Act(KitAction(stringResource(R.string.remove)) { actions.removeFile(file.id) })
                },
                leading = { KitRowIcon(Icons.Outlined.AttachFile) },
            )
        }
    }
    if (ui.canCopyFilesAgain) {
        KitNote(stringResource(R.string.burner_files_not_copied), Modifier.padding(top = KitSpace.s))
        KitButton(KitAction(stringResource(R.string.try_again), onClick = actions::copyFilesAgain), KitWeight.Text)
    }
}

/** Why the last file isn't attached, and what Send waits for. */
@Composable
internal fun AttachLines(ui: ComposeUi, picks: ComposePicks) {
    val context = LocalContext.current
    val words = when {
        ui.attachErrorId == Sdk.SidecarMailAttachTooLarge ->
            stringResource(R.string.burner_attach_too_large, ui.attachErrorName, Formatter.formatShortFileSize(context, ui.filesMaxByteCount))
        ui.attachErrorId == Sdk.SidecarMailAttachTooMany -> stringResource(R.string.burner_attach_too_many, ui.attachErrorName, ui.fileMaxCount)
        ui.attachErrorId.isNotEmpty() || picks.failed -> stringResource(R.string.burner_attach_failed)
        ui.files.any { it.missing } -> stringResource(R.string.burner_attach_missing_help)
        else -> return
    }
    Column(Modifier.padding(bottom = KitSpace.s)) { Text(words, style = KitType.detail, color = KitTone.Danger.text) }
}

private const val PICKED_DIRECTORY = "mail-attach"

/** What a stopped app left of its copies. The sdk removes each one as it is attached. */
internal fun removePickedFiles(context: Context) {
    File(context.cacheDir, PICKED_DIRECTORY).deleteRecursively()
}

/**
 * Copies [uri] into a folder of this app alone, since the system gives a stream and
 * the sdk reads a path: the copy's path, null where it can't be read or isn't
 * [wanted] any more. Of a file past [maxByteCount] no more than one byte over it is
 * copied: the sdk refuses it for its size, by its name.
 */
internal suspend fun copyPicked(context: Context, uri: Uri, maxByteCount: Long, wanted: () -> Boolean = { true }): String? {
    val file = File(File(context.cacheDir, PICKED_DIRECTORY), UUID.randomUUID().toString())
    var copied = false
    try {
        copied = withContext(Dispatchers.IO) {
            try {
                file.parentFile?.mkdirs()
                (context.contentResolver.openInputStream(uri) ?: throw IOException("no input")).use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var left = maxByteCount + 1
                        while (0 < left) {
                            ensureActive()
                            if (!wanted()) return@withContext false
                            val count = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            left -= count
                        }
                    }
                }
                true
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
        return if (copied) file.path else null
    } finally {
        // also where the page closed meanwhile
        if (!copied) file.delete()
    }
}

/** The names of [picked], in its order. */
internal suspend fun pickedNames(context: Context, picked: List<Uri>): List<String> =
    withContext(Dispatchers.IO) { picked.map { pickedName(context.contentResolver, it) } }

/** The name the person knows the file by. The sdk makes it one that is safe to send. */
private fun pickedName(resolver: ContentResolver, uri: Uri): String {
    val name = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { row ->
            if (row.moveToFirst()) row.getString(0) else null
        }
    }.getOrNull()
    return name ?: uri.lastPathSegment.orEmpty()
}
