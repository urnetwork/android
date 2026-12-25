package com.bringyour.network.ui.bot.programs

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val ARCHIVE_TYPE = "application/octet-stream"

// the most a program's file has (sidecar, ProgramSettings.CompressedMaxByteCount)
private const val ARCHIVE_BYTE_COUNT_MAX = 64L * 1024 * 1024

/**
 * A program's file in a folder of the app, between the sdk, which reads and
 * writes a path, and the document the person picked, which has none. It lives
 * for one page and is deleted with it.
 */
internal class ProgramFile private constructor(private val file: File, private val document: Uri) {
    val path: String get() = file.absolutePath

    /** Copies what the sdk wrote into [to], and deletes it here. False when it did not all arrive: it stays here for another place. */
    suspend fun place(context: Context, to: Uri = document): Boolean = withContext(Dispatchers.IO) {
        val placed = runCatching {
            checkNotNull(context.contentResolver.openOutputStream(to, "wt")).use { output ->
                file.inputStream().use { it.copyTo(output) }
            }
        }.isSuccess
        if (placed) delete()
        placed
    }

    fun delete() {
        file.delete()
        file.parentFile?.delete()
    }

    companion object {
        /** A place for the file that [document] will hold: nothing stands there yet. */
        suspend fun empty(context: Context, document: Uri): ProgramFile? = withContext(Dispatchers.IO) { staged(context, document) }

        /** A copy of [document], null when it can't be read or is larger than any program's file. */
        suspend fun copy(context: Context, document: Uri): ProgramFile? = withContext(Dispatchers.IO) {
            val staged = staged(context, document) ?: return@withContext null
            val read = runCatching {
                checkNotNull(context.contentResolver.openInputStream(document)).use { input ->
                    staged.file.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var byteCount = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            byteCount += count
                            require(byteCount <= ARCHIVE_BYTE_COUNT_MAX)
                            output.write(buffer, 0, count)
                        }
                    }
                }
            }
            if (read.isSuccess) staged else null.also { staged.delete() }
        }

        private fun staged(context: Context, document: Uri): ProgramFile? {
            if (document.scheme != ContentResolver.SCHEME_CONTENT) return null
            val folder = File(context.cacheDir, "program-" + UUID.randomUUID())
            return if (folder.mkdir()) ProgramFile(File(folder, "program.agentx"), document) else null
        }
    }
}
