package com.bringyour.network.ui.account.storage

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageFolders
import com.bringyour.sdk.StringList

private const val REFUSED = -1
private const val DONE = 0

/**
 * What a person picked, as the sdk's folder of an export. A folder is a
 * document tree: its dir is the tree's address and names are paths in it. A
 * provider finds a document by its id alone, so the ids of a directory are
 * read once and kept, and read again when one of them no longer answers.
 * Single files are a folder of their own ([filesDir]), which is only read.
 *
 * Called on the sdk's threads, one call at a time, and never throws across.
 */
internal class DocumentFolders(
    private val resolver: ContentResolver,
    // the open file goes to the sdk, which closes it
    private val handOver: (ParcelFileDescriptor) -> Int = ParcelFileDescriptor::detachFd,
) : SidecarStorageFolders {
    // the entries by name, for each directory of each tree by path
    private val directories = HashMap<String, HashMap<String, Entry>>()

    private class Entry(val id: String, val directory: Boolean)

    @Synchronized
    override fun createFile(dir: String, name: String): Int = answer(dir, REFUSED) { tree ->
        val (path, file) = split(name)
        val parent = directory(tree, path, make = true) ?: return@answer REFUSED
        if (file in entries(tree, path, parent)) return@answer REFUSED
        val made = create(tree, path, parent, BYTES, file) ?: return@answer REFUSED
        resolver.openFileDescriptor(DocumentsContract.buildDocumentUriUsingTree(tree, made.id), "w")?.let(handOver) ?: REFUSED
    }

    @Synchronized
    override fun openFile(dir: String, name: String): Int = answer(dir, REFUSED) { tree ->
        val document = (if (isFiles(dir)) pickedFiles(dir)[name] else file(tree, name)) ?: return@answer REFUSED
        resolver.openFileDescriptor(document, "r")?.let(handOver) ?: REFUSED
    }

    @Synchronized
    override fun listFiles(dir: String): StringList = answer(dir, Sdk.newStringList()) { tree ->
        directories.clear()
        val names = Sdk.newStringList()
        if (isFiles(dir)) {
            pickedFiles(dir).keys.forEach(names::add)
            return@answer names
        }
        fun list(path: String, id: String) {
            for ((name, entry) in entries(tree, path, id)) {
                val at = if (path.isEmpty()) name else "$path/$name"
                if (entry.directory) list(at, entry.id) else names.add(at)
            }
        }
        list("", DocumentsContract.getTreeDocumentId(tree))
        names
    }

    // A provider never renames over a file, so the old one goes first. Killed
    // between the two, the export finds the part and writes the file again.
    @Synchronized
    override fun renameFile(dir: String, from: String, to: String): Int = answer(dir, REFUSED) { tree ->
        val (path, old) = split(from)
        val (toPath, new) = split(to)
        val document = file(tree, from)
        if (path != toPath || document == null || !remove(tree, to)) return@answer REFUSED
        val renamed = DocumentsContract.renameDocument(resolver, document, new) ?: document
        val held = checkNotNull(directories["$tree $path"])
        held.remove(old)
        if (nameOf(renamed) != new) {
            // it took another name, which the export would never find
            DocumentsContract.deleteDocument(resolver, renamed)
            return@answer REFUSED
        }
        held[new] = Entry(DocumentsContract.getDocumentId(renamed), directory = false)
        DONE
    }

    @Synchronized
    override fun removeFile(dir: String, name: String): Int = answer(dir, REFUSED) { tree -> if (remove(tree, name)) DONE else REFUSED }

    // two files of one name can't both be what the name says, so neither is
    private fun pickedFiles(dir: String): Map<String, Uri> =
        filesOf(dir).groupBy { checkNotNull(nameOf(it)) }.filterValues { it.size == 1 }.mapValues { it.value.single() }

    private fun <T> answer(dir: String, refused: T, call: (Uri) -> T): T = try {
        call(Uri.parse(dir))
    } catch (_: Exception) {
        // the folder went away, or its provider did: its ids are read again
        directories.clear()
        refused
    }

    private fun split(name: String) = Pair(name.substringBeforeLast('/', ""), name.substringAfterLast('/'))

    private fun remove(tree: Uri, name: String): Boolean {
        val document = file(tree, name) ?: return true
        if (!DocumentsContract.deleteDocument(resolver, document)) return false
        val (path, file) = split(name)
        directories["$tree $path"]?.remove(file)
        return true
    }

    private fun file(tree: Uri, name: String): Uri? {
        val (path, file) = split(name)
        val parent = directory(tree, path, make = false) ?: return null
        val entry = entries(tree, path, parent)[file]?.takeIf { !it.directory } ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(tree, entry.id)
    }

    /** The id of the directory at [path], made with its parents when asked. */
    private fun directory(tree: Uri, path: String, make: Boolean): String? {
        if (path.isEmpty()) return DocumentsContract.getTreeDocumentId(tree)
        val (above, name) = split(path)
        val parent = directory(tree, above, make) ?: return null
        val held = entries(tree, above, parent)[name]
        if (held != null) return held.id.takeIf { held.directory }
        return if (make) create(tree, above, parent, Document.MIME_TYPE_DIR, name)?.id else null
    }

    private fun create(tree: Uri, path: String, parent: String, type: String, name: String): Entry? {
        val at = DocumentsContract.buildDocumentUriUsingTree(tree, parent)
        val made = DocumentsContract.createDocument(resolver, at, type, name) ?: return null
        if (nameOf(made) != name) {
            DocumentsContract.deleteDocument(resolver, made)
            return null
        }
        return Entry(DocumentsContract.getDocumentId(made), type == Document.MIME_TYPE_DIR).also { entries(tree, path, parent)[name] = it }
    }

    private fun nameOf(document: Uri): String? =
        resolver.query(document, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null)?.use { if (it.moveToFirst()) it.text(Document.COLUMN_DISPLAY_NAME) else null }

    private fun entries(tree: Uri, path: String, id: String): HashMap<String, Entry> = directories.getOrPut("$tree $path") {
        val found = HashMap<String, Entry>()
        val columns = arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID, Document.COLUMN_MIME_TYPE)
        val rows = checkNotNull(resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null))
        rows.use {
            while (it.moveToNext()) {
                found[it.text(Document.COLUMN_DISPLAY_NAME)] =
                    Entry(it.text(Document.COLUMN_DOCUMENT_ID), it.text(Document.COLUMN_MIME_TYPE) == Document.MIME_TYPE_DIR)
            }
        }
        found
    }

    // a provider may answer with its own columns in its own order, whatever was asked
    private fun Cursor.text(column: String): String = getString(getColumnIndexOrThrow(column))
}

private const val BYTES = "application/octet-stream"

private const val FILES = "files:"

/** Several picked files as one dir: their addresses, which have no space in them. */
internal fun filesDir(files: List<Uri>): String = FILES + files.joinToString(" ")

private fun isFiles(dir: String) = dir.startsWith(FILES)

/** The addresses that a dir stands on: the folder, or each file. */
internal fun filesOf(dir: String): List<Uri> = if (isFiles(dir)) dir.removePrefix(FILES).split(' ').map(Uri::parse) else listOf(Uri.parse(dir))
