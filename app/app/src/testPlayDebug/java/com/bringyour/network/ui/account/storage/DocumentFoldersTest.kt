package com.bringyour.network.ui.account.storage

import android.app.Application
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val AUTHORITY = "com.example.documents"

/** An export's folder over a documents provider that keeps files in a directory, as a phone's own does. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    instrumentedPackages = ["go.", "com.bringyour.sdk."],
    shadows = [ShadowSdkFolders::class, ShadowStringList::class],
)
class DocumentFoldersTest {
    @get:Rule
    val directory = TemporaryFolder()

    private lateinit var folders: DocumentFolders
    private val tree = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root").toString()
    private val root get() = directory.root

    @Before
    fun aFolderIsPicked() {
        FilesProvider.root = root
        FilesProvider.renames = { it }
        Robolectric.buildContentProvider(FilesProvider::class.java).create(ProviderInfo().apply {
            authority = AUTHORITY
            exported = true
            grantUriPermissions = true
            readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
            writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
        })
        // a JVM has no descriptor to detach
        folders = DocumentFolders(RuntimeEnvironment.getApplication().contentResolver) { file -> file.close().let { 7 } }
    }

    @Test
    fun aFileIsMadeWithItsDirectoriesAndOnce() {
        assertTrue(0 <= folders.createFile(tree, "packs/one/a.part"))
        assertTrue(File(root, "packs/one/a.part").isFile)
        assertEquals("a file is never written over", -1, folders.createFile(tree, "packs/one/a.part"))
        assertTrue(0 <= folders.openFile(tree, "packs/one/a.part"))
        assertEquals(-1, folders.openFile(tree, "packs/one/b"))
        assertEquals("a directory is no file", -1, folders.openFile(tree, "packs/one"))
    }

    @Test
    fun severalPickedFilesAreAFolderOfTheirOwn() {
        File(root, "a").mkdir()
        File(root, "takeout-1.zip").writeText("one")
        File(root, "takeout-2.zip").writeText("two")
        File(root, "a/takeout-2.zip").writeText("another two")
        fun picked(vararg ids: String) = filesDir(ids.map { DocumentsContract.buildDocumentUri(AUTHORITY, it) })
        fun names(dir: String) = folders.listFiles(dir).let { list -> List(list.len().toInt()) { list.get(it.toLong()) } }.sorted()

        val both = picked("root/takeout-1.zip", "root/takeout-2.zip")
        assertEquals(listOf("takeout-1.zip", "takeout-2.zip"), names(both))
        assertTrue(0 <= folders.openFile(both, "takeout-2.zip"))
        assertEquals("one that wasn't picked", -1, folders.openFile(picked("root/takeout-1.zip"), "takeout-2.zip"))
        assertEquals("which of two is meant can't be said", listOf("takeout-1.zip"), names(picked("root/takeout-1.zip", "root/takeout-2.zip", "root/a/takeout-2.zip")))
        assertEquals("picked files are only read", -1, folders.createFile(both, "takeout-3.zip"))
        assertEquals(-1, folders.removeFile(both, "takeout-1.zip"))
        assertTrue(File(root, "takeout-1.zip").isFile)
    }

    @Test
    fun aRenameTakesTheOldFilesPlace() {
        folders.createFile(tree, "packs/a.part")
        File(root, "packs/a.part").writeText("new")
        folders.createFile(tree, "packs/a")
        assertEquals(0, folders.renameFile(tree, "packs/a.part", "packs/a"))
        assertEquals("new", File(root, "packs/a").readText())
        assertFalse(File(root, "packs/a.part").exists())
        assertEquals("a rename stays in its directory", -1, folders.renameFile(tree, "packs/a", "a"))
        assertEquals(-1, folders.renameFile(tree, "packs/gone", "packs/b"))
    }

    @Test
    fun aProviderThatChoosesAnotherNameLeavesNothing() {
        assertTrue(0 <= folders.createFile(tree, "a.part"))
        assertTrue(File(root, "a.part").isFile)
        FilesProvider.renames = { "$it (1)" }
        assertEquals(-1, folders.renameFile(tree, "a.part", "a"))
        assertEquals(emptyList<String>(), root.list().orEmpty().toList())
    }

    @Test
    fun removingWhatIsGoneIsDone() {
        folders.createFile(tree, "packs/a")
        assertEquals(0, folders.removeFile(tree, "packs/a"))
        assertFalse(File(root, "packs/a").exists())
        assertEquals(0, folders.removeFile(tree, "packs/a"))
        assertTrue("its name is free again", 0 <= folders.createFile(tree, "packs/a"))
    }

    @Test
    fun aFolderThatWentAwayIsRefused() {
        assertTrue(0 <= folders.createFile(tree, "a"))
        assertTrue(0 <= folders.openFile(tree, "a"))
        FilesProvider.root = File(root, "gone")
        assertEquals(-1, folders.createFile(tree, "b"))
        assertEquals(-1, folders.openFile(tree, "a"))
    }
}

/** Documents whose ids are their paths under "root". Its rows have its own columns, not those asked for. */
class FilesProvider : DocumentsProvider() {
    private fun file(id: String) = File(root, id.removePrefix("root").trimStart('/'))
        .also { if (!it.exists()) throw FileNotFoundException(id) }

    private fun row(cursor: MatrixCursor, id: String) = cursor.apply {
        val file = file(id)
        newRow().add(Document.COLUMN_DOCUMENT_ID, id).add(Document.COLUMN_DISPLAY_NAME, file.name)
            .add(Document.COLUMN_MIME_TYPE, if (file.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream")
    }

    override fun onCreate() = true

    override fun isChildDocument(parentDocumentId: String, documentId: String) = documentId.startsWith(parentDocumentId)

    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID))

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor = row(MatrixCursor(columns), documentId)

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
        val cursor = MatrixCursor(columns)
        file(parentDocumentId).list().orEmpty().forEach { row(cursor, "$parentDocumentId/$it") }
        return cursor
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.parseMode(mode))

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val made = File(file(parentDocumentId), displayName)
        if (mimeType == Document.MIME_TYPE_DIR) made.mkdir() else made.createNewFile()
        return "$parentDocumentId/$displayName"
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val name = renames(displayName)
        file(documentId).let { it.renameTo(File(it.parentFile, name)) }
        return documentId.substringBeforeLast('/') + "/" + name
    }

    override fun deleteDocument(documentId: String) {
        file(documentId).deleteRecursively()
    }

    companion object {
        private val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        lateinit var root: File
        var renames: (String) -> String = { it }
    }
}
