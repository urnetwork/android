package com.bringyour.network.ui.burner

import android.app.Application
import android.net.Uri
import com.bringyour.network.ui.burner.compose.copyPicked
import com.bringyour.network.ui.burner.compose.pickedNames
import com.bringyour.network.ui.burner.compose.removePickedFiles
import com.bringyour.network.ui.burner.mail.MailFileRead
import com.bringyour.network.ui.burner.mail.MailFileStep
import com.bringyour.network.ui.burner.mail.saveMailFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A message's files between the system's dialogs, which give a stream, and the sdk, which reads and writes a path (B12). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MailFilesTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val context get() = RuntimeEnvironment.getApplication()
    private val picked = Uri.parse("content://com.example.documents/lease.pdf")
    private val copies get() = File(context.cacheDir, "mail-attach")

    private fun pick(input: InputStream, maxByteCount: Long, wanted: () -> Boolean = { true }) = runBlocking {
        shadowOf(context.contentResolver).registerInputStream(picked, input)
        copyPicked(context, picked, maxByteCount, wanted)?.let { File(it) }
    }

    @Test
    fun aPickedFileIsCopiedWholeUnderAnotherName() {
        val bytes = ByteArray(20_000) { it.toByte() }
        val file = pick(ByteArrayInputStream(bytes), 20_000)!!
        assertEquals(listOf("lease.pdf"), runBlocking { pickedNames(context, listOf(picked)) })
        assertArrayEquals(bytes, file.readBytes())
        // the name it came with is no path here
        assertTrue(file.name != "lease.pdf" && file.parentFile == copies)
        removePickedFiles(context)
        assertTrue(!copies.exists())
    }

    @Test
    fun ofAFileThatIsTooLongNoMoreIsCopiedThanTheSdkNeedsToSaySo() {
        val endless = object : InputStream() {
            override fun read() = 1
            override fun read(buffer: ByteArray, offset: Int, length: Int) = length
        }
        assertEquals(100_001L, pick(endless, 100_000)!!.length())
    }

    @Test
    fun aFileThatCannotBeReadLeavesNothing() {
        val broken = object : InputStream() {
            private var count = 0
            override fun read(): Int = if (count++ < 10) 1 else throw IOException("gone")
        }
        assertNull(pick(broken, 1_000))
        assertEquals(0, copies.listFiles()!!.size)
    }

    @Test
    fun aCopyEndsOnceItsFileIsTakenOff() {
        var reads = 0
        val endless = object : InputStream() {
            override fun read() = 1
            override fun read(buffer: ByteArray, offset: Int, length: Int) = length.also { reads++ }
        }
        assertNull(pick(endless, Long.MAX_VALUE - 1) { reads < 3 })
        assertEquals(3, reads)
        assertEquals(0, copies.listFiles()!!.size)
    }

    private fun save(output: OutputStream, read: suspend () -> MailFileRead) = runBlocking {
        shadowOf(context.contentResolver).registerOutputStream(picked, output)
        saveMailFile(context, picked, read)
    }

    @Test
    fun aFileIsSavedWholeOrSaidNotToBe() {
        val file = directory.newFile("lease.pdf").apply { writeBytes(ByteArray(20_000) { it.toByte() }) }
        val saved = ByteArrayOutputStream()
        assertEquals(MailFileStep.Saved, save(saved) { MailFileRead(file.path, errorId = "") })
        assertArrayEquals(file.readBytes(), saved.toByteArray())
        val full = object : OutputStream() {
            override fun write(byte: Int) = throw IOException("no space")
        }
        assertEquals(MailFileStep.NotSaved, save(full) { MailFileRead(file.path, errorId = "") })
        assertEquals(
            MailFileStep.NotRead("file_offline", "sam-laptop"),
            save(ByteArrayOutputStream()) { MailFileRead(errorId = "file_offline", receiver = "sam-laptop") },
        )
    }
}
