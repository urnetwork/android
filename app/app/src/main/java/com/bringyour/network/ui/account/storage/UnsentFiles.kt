package com.bringyour.network.ui.account.storage

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File
import java.util.UUID

/**
 * "Save as a file" of a change that the storage didn't take. The sdk writes
 * into a folder of the app's own under [root], which no other app can open,
 * and what it made is copied from there into the folder that the person
 * picked. The app's own copy goes in any case. Off the main thread, one call
 * at a time.
 */
internal class UnsentFiles(private val root: File, private val resolver: ContentResolver) {
    /** Also what an app that was ended in the middle left. */
    fun clear() {
        root.deleteRecursively()
    }

    /** An empty folder for the sdk to write into, null where there is none. */
    fun folder(): File? {
        clear()
        return File(root, UUID.randomUUID().toString()).takeIf { it.mkdirs() }
    }

    /**
     * Copies [paths], which the sdk made in [from], into [picked] and answers that folder's name, null where it didn't
     * work: then none of them stays there. No file is replaced: a name that is taken gets a number.
     */
    fun copy(paths: List<String>, from: File, picked: Uri): String? {
        val files = paths.map(::File).filter { it.parentFile == from && it.isFile }
        if (files.isEmpty() || files.size != paths.size) return null
        val made = mutableListOf<Uri>()
        return try {
            val folder = DocumentsContract.buildDocumentUriUsingTree(picked, DocumentsContract.getTreeDocumentId(picked))
            for (file in files) {
                val document = checkNotNull(DocumentsContract.createDocument(resolver, folder, BYTES, file.name))
                made += document
                checkNotNull(resolver.openOutputStream(document)).use { out -> file.inputStream().use { it.copyTo(out) } }
            }
            nameOf(folder)
        } catch (_: Exception) {
            for (document in made) runCatching { DocumentsContract.deleteDocument(resolver, document) }
            null
        }
    }

    private fun nameOf(folder: Uri): String =
        checkNotNull(resolver.query(folder, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)).use {
            check(it.moveToFirst())
            it.getString(it.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME))
        }

    private companion object {
        const val BYTES = "application/octet-stream"
    }
}
