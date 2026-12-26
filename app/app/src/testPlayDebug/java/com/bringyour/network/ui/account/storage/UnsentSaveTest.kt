package com.bringyour.network.ui.account.storage

import android.app.Application
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import com.bringyour.sdk.Sdk
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Save as a file": into the folder that the person picked, with the app's own copy gone in any case. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class UnsentSaveTest {
    @get:Rule val temporary = TemporaryFolder()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val tree = DocumentsContract.buildTreeDocumentUri("com.example.documents", "root")
    private lateinit var picked: File
    private lateinit var root: File
    private lateinit var files: UnsentFiles
    private val job = Job()
    private val row = MutableStateFlow<UnsentRow?>(
        UnsentRow("q1", "changed v4", reasonId = Sdk.SidecarStorageConflictReasonChanged, mine = UnsentVersion(), canSave = true),
    )

    @Before
    fun start() {
        root = File(temporary.root, "unsent")
        picked = temporary.newFolder("picked")
        FilesProvider.root = picked
        Robolectric.buildContentProvider(FilesProvider::class.java).create(ProviderInfo().apply {
            authority = "com.example.documents"
            exported = true
            grantUriPermissions = true
            readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
            writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
        })
        files = UnsentFiles(root, application.contentResolver)
    }

    @After
    fun stop() = job.cancel()

    /** Runs a save to its end. [write] is the sdk. */
    private fun save(write: (File) -> Unit): UnsentSaved? {
        val save = UnsentSave(CoroutineScope(Dispatchers.Unconfined + job), files, { row }, { _, folder -> write(File(folder)) })
        save.save("q1", tree)
        val until = System.currentTimeMillis() + 10_000
        while (save.saved?.busy != false && System.currentTimeMillis() < until) Thread.sleep(10)
        return save.saved
    }

    private fun made(folder: File, vararg names: String) {
        val paths = names.map { name -> File(folder, name).also { it.writeText("text of $name") }.path }
        row.value = row.value?.copy(savedPaths = paths)
    }

    private fun leftHere() = root.walkTopDown().filter { it.isFile }.count()

    @Test
    fun bothVersionsGoIntoThePickedFolder() {
        val saved = save { made(it, "plan.md", "plan (nas).md") }
        assertEquals(UnsentSaved("q1", folder = "picked"), saved)
        assertEquals(setOf("plan.md", "plan (nas).md"), picked.list()?.toSet())
        assertEquals("text of plan.md", File(picked, "plan.md").readText())
        assertEquals(0, leftHere())
    }

    @Test
    fun aSaveThatStopsInTheMiddleKeepsNoHalf() {
        val saved = save {
            File(it, "plan (nas).md").apply { writeText("text") }.setReadable(false)
            row.value = row.value?.copy(savedPaths = listOf(File(it, "plan.md").apply { writeText("text") }.path, File(it, "plan (nas).md").path))
        }
        assertNull(saved?.folder)
        assertFalse(saved!!.busy)
        assertEquals(0, picked.list()?.size)
        assertEquals(0, leftHere())
    }

    @Test
    fun whatTheSdkRefusedIsNotSaid() {
        val saved = save { row.value = row.value?.copy(errorId = Sdk.SidecarStorageConflictErrorFailed) }
        assertEquals(UnsentSaved("q1"), saved)
        assertEquals(0, picked.list()?.size)
    }

    /** Only what was made in the app's own folder for this save is copied. */
    @Test
    fun aPathFromElsewhereIsNotCopied() = runBlocking {
        val other = temporary.newFile("other.txt")
        val folder = checkNotNull(files.folder())
        val mine = File(folder, "plan.md").also { it.writeText("text") }
        assertNull(files.copy(listOf(mine.path, other.path), folder, tree))
        assertNull(files.copy(emptyList(), folder, tree))
        assertEquals(0, picked.list()?.size)
    }
}
