package com.bringyour.network.ui.bot.folders

import android.content.ContentResolver
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarGivenFolderCheck
import com.bringyour.sdk.SidecarGivenFolderFile
import com.bringyour.sdk.SidecarGivenFolderFiles
import com.bringyour.sdk.SidecarGivenFolderHost
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

private const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION
private const val WRITE = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
private const val DONE = ""

/** What opens a folder that the person picked: the address of its document tree, whose right Android keeps for the app. */
internal fun givenFolderBookmark(tree: Uri): ByteArray = tree.toString().encodeToByteArray()

/** Keeps the right to [tree] past this start of the app: to read and write, or to read where its app gives no more. */
internal fun ContentResolver.keepGivenFolder(tree: Uri): Boolean =
    runCatching { takePersistableUriPermission(tree, READ or WRITE) }.isSuccess || runCatching { takePersistableUriPermission(tree, READ) }.isSuccess

/**
 * The folders of the phone, and of other apps, that the person gave to their
 * agents (harness_given_folder.go), over Android's document trees. The core
 * says which folder and which file; this opens it, and nothing outside a tree
 * can be named by it. Each path is looked up anew, since another app may have
 * moved its files since.
 *
 * Called on the sdk's threads, and never throws across.
 */
internal class GivenFolderFiles(
    private val resolver: ContentResolver,
    // the open file goes to the sdk, which closes it
    private val handOver: (ParcelFileDescriptor) -> Int = ParcelFileDescriptor::detachFd,
    // whether Android still lets the app into a tree
    private val held: (Uri) -> Boolean = { tree -> resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission } },
) : SidecarGivenFolderHost {

    private class Entry(val uri: Uri, val name: String, val directory: Boolean, val byteCount: Long, val modifiedMillis: Long)

    /** What went wrong, an Sdk.SidecarGivenFolderError* value. */
    private class Refused(val errorId: String) : Exception(errorId)

    override fun checkFolder(bookmark: ByteArray?): SidecarGivenFolderCheck = Sdk.newSidecarGivenFolderCheck().also { check ->
        check.errorId = answer {
            val root = root(bookmark)
            check.name = resolver.query(root, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null).orAway(root).use {
                if (!it.moveToFirst()) throw Refused(Sdk.SidecarGivenFolderErrorGone)
                it.text(Document.COLUMN_DISPLAY_NAME)
            }
        }
    }

    override fun listFolder(bookmark: ByteArray?, directory: String): SidecarGivenFolderFiles = Sdk.newSidecarGivenFolderFiles().also { files ->
        files.errorId = answer {
            entries(directory(root(bookmark), directory)).forEach {
                if (it.directory) files.addFolder(it.name) else files.addFile(it.name, it.byteCount, it.modifiedMillis)
            }
        }
    }

    override fun openFile(bookmark: ByteArray?, path: String): SidecarGivenFolderFile = Sdk.newSidecarGivenFolderFile().also { file ->
        file.errorId = answer {
            val opened = resolver.openFileDescriptor(file(root(bookmark), path).uri, "r") ?: throw Refused(Sdk.SidecarGivenFolderErrorAway)
            file.descriptor = handOver(opened)
        }
    }

    // The bytes go to a file of their own first, and the old file only goes
    // once the new one stands in its place: a document is never half written,
    // and one that can't be replaced is there as before.
    override fun writeFile(bookmark: ByteArray?, path: String, data: ByteArray?, replaces: Boolean): String = answer {
        val (above, name) = split(path)
        val parent = directory(root(bookmark), above, make = !replaces)
        val there = entries(parent).filter { it.name == name }
        when {
            !replaces && there.isNotEmpty() -> throw Refused(Sdk.SidecarGivenFolderErrorExists)
            replaces && there.isEmpty() -> throw Refused(Sdk.SidecarGivenFolderErrorNoFile)
            1 < there.size || there.any { it.directory } -> throw Refused(Sdk.SidecarGivenFolderErrorFailed)
        }
        val bytes = data ?: ByteArray(0)
        val part = write(parent, ".${UUID.randomUUID()}.part", bytes)
        val old = there.singleOrNull()
        val aside = old?.let {
            rename(it.uri, ".${UUID.randomUUID()}.old") ?: run {
                delete(part)
                throw Refused(Sdk.SidecarGivenFolderErrorFailed)
            }
        }
        val put = rename(part, name)
        if (put != null && nameOf(put) == name) {
            aside?.let(::delete)
            return@answer
        }
        delete(put ?: part)
        if (aside != null) {
            rename(aside, name)
            throw Refused(Sdk.SidecarGivenFolderErrorFailed)
        }
        // an app that renames nothing: the new file has its name from the start
        val made = write(parent, name, bytes)
        if (nameOf(made) != name) {
            delete(made)
            throw Refused(Sdk.SidecarGivenFolderErrorFailed)
        }
    }

    override fun removeFile(bookmark: ByteArray?, path: String): String = answer {
        if (!DocumentsContract.deleteDocument(resolver, file(root(bookmark), path).uri)) throw Refused(Sdk.SidecarGivenFolderErrorFailed)
    }

    override fun dropFolder(bookmark: ByteArray?) {
        val tree = Uri.parse(bookmark?.decodeToString().orEmpty())
        val kept = resolver.persistedUriPermissions.firstOrNull { it.uri == tree } ?: return
        runCatching {
            resolver.releasePersistableUriPermission(tree, (if (kept.isReadPermission) READ else 0) or (if (kept.isWritePermission) WRITE else 0))
        }
    }

    private fun answer(call: () -> Unit): String = try {
        call()
        DONE
    } catch (refused: Refused) {
        refused.errorId
    } catch (_: SecurityException) {
        Sdk.SidecarGivenFolderErrorRight
    } catch (_: FileNotFoundException) {
        Sdk.SidecarGivenFolderErrorNoFile
    } catch (_: Exception) {
        Sdk.SidecarGivenFolderErrorFailed
    }

    /** The tree's own document. */
    private fun root(bookmark: ByteArray?): Uri {
        val tree = Uri.parse(bookmark?.decodeToString().orEmpty())
        if (!held(tree)) throw Refused(Sdk.SidecarGivenFolderErrorRight)
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    }

    private fun split(path: String) = Pair(path.substringBeforeLast('/', ""), path.substringAfterLast('/'))

    private fun file(root: Uri, path: String): Entry {
        val (above, name) = split(path)
        val found = entries(directory(root, above)).filter { it.name == name && !it.directory }
        // some apps keep two files of one name, and which of them is meant can't be known
        return if (found.size <= 1) found.firstOrNull() ?: throw Refused(Sdk.SidecarGivenFolderErrorNoFile) else throw Refused(Sdk.SidecarGivenFolderErrorFailed)
    }

    /** The directory at [path] in [root], made with those above it when asked. */
    private fun directory(root: Uri, path: String, make: Boolean = false): Uri {
        var at = root
        for (name in path.split('/').filter { it.isNotEmpty() }) {
            val found = entries(at).firstOrNull { it.name == name }
            at = when {
                found?.directory == true -> found.uri
                found != null || !make -> throw Refused(Sdk.SidecarGivenFolderErrorNoFile)
                else -> create(at, Document.MIME_TYPE_DIR, name)
            }
        }
        return at
    }

    private fun entries(directory: Uri): List<Entry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(directory, DocumentsContract.getDocumentId(directory))
        return resolver.query(children, COLUMNS, null, null).orAway(directory).use { rows ->
            generateSequence { if (rows.moveToNext()) rows else null }.map {
                Entry(
                    uri = DocumentsContract.buildDocumentUriUsingTree(directory, it.text(Document.COLUMN_DOCUMENT_ID)),
                    name = it.text(Document.COLUMN_DISPLAY_NAME),
                    directory = it.text(Document.COLUMN_MIME_TYPE) == Document.MIME_TYPE_DIR,
                    byteCount = it.number(Document.COLUMN_SIZE),
                    modifiedMillis = it.number(Document.COLUMN_LAST_MODIFIED),
                )
            }.toList()
        }
    }

    private fun create(directory: Uri, type: String, name: String): Uri =
        DocumentsContract.createDocument(resolver, directory, type, name) ?: throw Refused(Sdk.SidecarGivenFolderErrorFailed)

    /** A new file with all of [bytes], or none. */
    private fun write(directory: Uri, name: String, bytes: ByteArray): Uri {
        val made = create(directory, BYTES, name)
        try {
            (resolver.openOutputStream(made, "w") ?: throw IOException("no stream")).use { it.write(bytes) }
        } catch (failed: Exception) {
            delete(made)
            throw failed
        }
        return made
    }

    /** The document's address with its new name, null where its app didn't rename it. */
    private fun rename(document: Uri, name: String): Uri? =
        runCatching { DocumentsContract.renameDocument(resolver, document, name) ?: document }.getOrNull()

    private fun delete(document: Uri) {
        runCatching { DocumentsContract.deleteDocument(resolver, document) }
    }

    private fun nameOf(document: Uri): String? = runCatching {
        resolver.query(document, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null)?.use { if (it.moveToFirst()) it.text(Document.COLUMN_DISPLAY_NAME) else null }
    }.getOrNull()

    // Android answers with nothing both for a document that is gone and for an
    // app that fails. The phone's own files are always there to ask.
    private fun Cursor?.orAway(document: Uri): Cursor = this ?: throw Refused(
        if (document.authority == GIVEN_FOLDER_PHONE) Sdk.SidecarGivenFolderErrorGone else Sdk.SidecarGivenFolderErrorAway,
    )

    // an app may answer with its own columns in its own order, whatever was asked
    private fun Cursor.text(column: String): String = getString(getColumnIndexOrThrow(column)).orEmpty()

    private fun Cursor.number(column: String): Long = getColumnIndex(column).let { if (it < 0 || isNull(it)) 0 else getLong(it) }

    private companion object {
        const val BYTES = "application/octet-stream"
        val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
        )
    }
}

/** The provider of the phone's own files and its memory cards. */
internal const val GIVEN_FOLDER_PHONE = "com.android.externalstorage.documents"
