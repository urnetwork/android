package com.bringyour.network.ui.bot.folders

import android.app.Application
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import com.bringyour.network.ui.account.storage.FilesProvider
import com.bringyour.network.ui.account.storage.ShadowGivenFolderCheck
import com.bringyour.network.ui.account.storage.ShadowGivenFolderFile
import com.bringyour.network.ui.account.storage.ShadowSdkFolders
import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val AUTHORITY = "com.example.given"

/** A given folder over a documents provider that keeps files in a directory: a write is whole or changes nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    instrumentedPackages = ["go.", "com.bringyour.sdk."],
    shadows = [ShadowSdkFolders::class, ShadowGivenFolderCheck::class, ShadowGivenFolderFile::class],
)
class GivenFolderFilesTest {
    @get:Rule
    val directory = TemporaryFolder()

    private var held = true
    private lateinit var files: GivenFolderFiles
    private val bookmark = givenFolderBookmark(DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root"))
    private val root get() = directory.root

    @Before
    fun aFolderIsGiven() {
        FilesProvider.root = root
        FilesProvider.renames = { it }
        Robolectric.buildContentProvider(FilesProvider::class.java).create(ProviderInfo().apply {
            authority = AUTHORITY
            exported = true
            grantUriPermissions = true
            readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
            writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
        })
        // a JVM has no descriptor to detach, and keeps no grant
        files = GivenFolderFiles(RuntimeEnvironment.getApplication().contentResolver, { file -> file.close().let { 7 } }) { held }
    }

    private fun write(path: String, text: String, replaces: Boolean = false) = files.writeFile(bookmark, path, text.encodeToByteArray(), replaces)

    private fun names() = root.walk().filter { it.isFile }.map { it.relativeTo(root).path }.sorted().toList()

    @Test
    fun aNewFileComesWithItsFolders() {
        assertEquals("", write("2026/taxes/a.txt", "one"))
        assertEquals("one", File(root, "2026/taxes/a.txt").readText())
        assertEquals(Sdk.SidecarGivenFolderErrorExists, write("2026/taxes/a.txt", "two"))
        assertEquals("one", File(root, "2026/taxes/a.txt").readText())
        assertEquals(listOf("2026/taxes/a.txt"), names())
        val opened = files.openFile(bookmark, "2026/taxes/a.txt")
        assertEquals("", opened.errorId)
        assertEquals("the sdk's to close", 7, opened.descriptor)
        assertEquals(Sdk.SidecarGivenFolderErrorNoFile, files.openFile(bookmark, "2026/taxes").errorId)
    }

    @Test
    fun aFileIsReplacedWhole() {
        assertEquals(Sdk.SidecarGivenFolderErrorNoFile, write("a.txt", "two", replaces = true))
        File(root, "a.txt").writeText("one")
        assertEquals("", write("a.txt", "two", replaces = true))
        assertEquals("two", File(root, "a.txt").readText())
        assertEquals(listOf("a.txt"), names())
    }

    /** The provider gives the new file another name: the old one is back in its place. */
    @Test
    fun aFileThatCantBeReplacedStays() {
        File(root, "a.txt").writeText("one")
        var asked = 0
        FilesProvider.renames = { name -> if (name == "a.txt" && ++asked == 1) "a (1).txt" else name }
        assertEquals(Sdk.SidecarGivenFolderErrorFailed, write("a.txt", "two", replaces = true))
        assertEquals("one", File(root, "a.txt").readText())
        assertEquals(listOf("a.txt"), names())
    }

    @Test
    fun aRemoveTakesOneFileAndNoFolder() {
        File(root, "2026").mkdir()
        File(root, "2026/a.txt").writeText("one")
        assertEquals(Sdk.SidecarGivenFolderErrorNoFile, files.removeFile(bookmark, "2026"))
        assertEquals("", files.removeFile(bookmark, "2026/a.txt"))
        assertEquals(emptyList<String>(), names())
    }

    @Test
    fun aLostRightIsSaid() {
        held = false
        assertEquals(Sdk.SidecarGivenFolderErrorRight, files.checkFolder(bookmark).errorId)
        assertEquals(Sdk.SidecarGivenFolderErrorRight, write("a.txt", "one"))
        assertEquals(emptyList<String>(), names())
    }
}
