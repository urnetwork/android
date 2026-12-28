package com.bringyour.network.ui.account.filelinks

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.bringyour.sdk.Sdk
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A file that a link is made for: its [name] in the list of links, and [copy], which reads it into this app's own folder. */
internal class FileToShare(val name: String, val copy: suspend () -> FileCopy)

/** A copy that this app made, since the sdk reads a path. Without a [file] there is an [errorId], an Sdk.SidecarFileLinkError*. */
internal class FileCopy(val file: File?, val errorId: String = "")

private const val DIRECTORY = "file-links"

// a full disk is one with less than this
private const val SPACE_LEFT_BYTE_COUNT = 1L shl 20

/** The folder of the copies and of files that came by a link: this app's own, in no backup. */
internal fun fileLinkDirectory(context: Context) = File(context.cacheDir, DIRECTORY)

/** Removes what an app that stopped left there. The sdk's own copy of a file, which its link serves, isn't here. */
internal fun startFileLinks(context: Context) {
    fileLinkDirectory(context).deleteRecursively()
}

/** A path in [folder] where nothing is. */
internal fun fileLinkPlace(folder: File) = File(folder, UUID.randomUUID().toString())

/** Copies [uri], a file the person picked: the system gives a stream of it and no path. */
internal suspend fun pickedToShare(context: Context, uri: Uri): FileToShare =
    FileToShare(withContext(Dispatchers.IO) { pickedName(context, uri) }) {
        copyToShare(fileLinkDirectory(context)) { file ->
            (context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()).use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
        }
    }

/** A copy in [folder] that [write] fills. Nothing stays of one that fails, or that nobody waits for any more. */
internal suspend fun copyToShare(folder: File, write: suspend CoroutineScope.(File) -> Unit): FileCopy {
    val file = fileLinkPlace(folder)
    var copied = false
    try {
        val errorId = withContext(Dispatchers.IO) {
            try {
                folder.mkdirs()
                write(file)
                ""
            } catch (_: IOException) {
                if (folder.usableSpace < SPACE_LEFT_BYTE_COUNT) Sdk.SidecarFileLinkErrorNoSpace else Sdk.SidecarFileLinkErrorNoFile
            } catch (_: SecurityException) {
                Sdk.SidecarFileLinkErrorNoFile
            }
        }
        copied = errorId.isEmpty()
        return FileCopy(file.takeIf { copied }, errorId)
    } finally {
        if (!copied) file.delete()
    }
}

/** Copies [file] to [uri], a document that the person made in the system's own dialog. */
internal suspend fun saveFile(context: Context, file: File, uri: Uri): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        (context.contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException()).use { output ->
            file.inputStream().use { it.copyTo(output) }
        }
    }.isSuccess
}

private fun pickedName(context: Context, uri: Uri): String {
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { row ->
            if (row.moveToFirst()) row.getString(0) else null
        }
    }.getOrNull()
    return name ?: uri.lastPathSegment.orEmpty()
}
