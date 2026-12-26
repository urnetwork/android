package com.bringyour.network.ui.account.filelinks

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What this app does around a file link: its copies of files, and what its pages say. The links themselves are the sdk's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class FileLinksFixtureTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    /** The sdk's controller, which only writes down what it was asked. */
    private class Port : FileLinksPort {
        val asked = mutableListOf<String>()
        var path = ""
        override fun version(): Long = 1
        override fun makeLink(path: String, name: String, useCount: Long, expiresMillis: Long) {
            this.path = path
            asked += "make $name $useCount $expiresMillis"
        }
        override fun madeLink(): String = "secret"
        override fun closeMade() {
            asked += "close made"
        }
        override fun openLink(text: String, path: String) {
            this.path = path
            asked += "open $text"
        }
        override fun closeOpened() {
            asked += "close opened"
        }
    }

    private var port: Port? = Port()
    private val copies by lazy { File(folder.root, "copies") }
    private val original by lazy { folder.newFile("plan.pdf").apply { writeText("plan") } }
    private val sheets by lazy { FileLinkSheetsState(scope, copies, { port }, isFileLink = { it.startsWith("link") }) }

    private fun file() = FileToShare("plan.pdf") { FileCopy(fileLinkPlace(copies).also { copies.mkdirs(); original.copyTo(it) }) }

    private fun step(version: Long, makeStepId: String = "", openStepId: String = "") =
        FileLinksUi(content, version, makeStepId = makeStepId, openStepId = openStepId)

    private fun copyCount() = copies.list()?.size ?: 0

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @After
    fun end() = scope.cancel()

    @Test
    fun theCopyGoesOnceTheLinkIsMadeAndTheFileStays() {
        sheets.share(file())
        sheets.make(1, 3600000)
        assertEquals(listOf("make plan.pdf 1 3600000"), port!!.asked)
        assertEquals("plan", File(port!!.path).readText())
        sheets.saw(step(2, Sdk.SidecarFileLinkStepRuns))
        assertEquals(1, copyCount())
        sheets.saw(step(3, Sdk.SidecarFileLinkStepDone))
        assertEquals(0, copyCount())
        assertEquals("plan", original.readText())
        assertEquals("secret", sheets.madeLink())
        sheets.closeShare()
        assertEquals("close made", port!!.asked.last())
        assertEquals("", sheets.madeLink())
        assertFalse(sheets.isActive)
    }

    @Test
    fun aFailedOneIsTriedAgainWithTheCopyThatIsThere() {
        sheets.share(file())
        sheets.make(10, 86400000)
        val first = port!!.path
        sheets.saw(step(2, Sdk.SidecarFileLinkStepFailed))
        sheets.make(10, 86400000)
        assertEquals(first, port!!.path)
        assertEquals(2, port!!.asked.size)
        // what the sdk said before it was asked again changes nothing
        sheets.saw(step(1, Sdk.SidecarFileLinkStepFailed))
        assertTrue(sheets.preparing)
        sheets.saw(step(3, Sdk.SidecarFileLinkStepFailed))
        sheets.closeShare()
        assertEquals(0, copyCount())
    }

    @Test
    fun aLinkIsMadeStillWhenItsSheetClosed() {
        sheets.share(file())
        sheets.make(1, 3600000)
        sheets.closeShare()
        // the sdk reads the copy, so it stays, and the page follows until then
        assertEquals(1, copyCount())
        assertTrue(sheets.isActive)
        sheets.saw(step(2, Sdk.SidecarFileLinkStepRuns))
        assertEquals(1, copyCount())
        // another file waits for its turn
        sheets.share(file())
        sheets.make(1, 3600000)
        assertEquals(1, port!!.asked.size)
        sheets.saw(step(3, Sdk.SidecarFileLinkStepDone))
        assertEquals("close made", port!!.asked.last())
        assertEquals(0, copyCount())
        // the link is the closed sheet's, and this one says nothing of it
        assertEquals("", sheets.madeLink())
        assertNotNull(sheets.sharing)
        assertFalse(sheets.leaving)
    }

    @Test
    fun overABackgroundTheSheetClosesAndLeavesNothing() {
        sheets.share(file())
        sheets.make(1, 3600000)
        sheets.saw(step(2, Sdk.SidecarFileLinkStepDone))
        port = Port()
        sheets.saw(null)
        assertNull(sheets.sharing)
        assertEquals("", sheets.madeLink())
        assertEquals(0, copyCount())
        assertEquals(emptyList<String>(), port!!.asked)
    }

    @Test
    fun aSheetThatClosesWhileItsFileIsReadMakesNoLink() {
        val read = CompletableDeferred<Unit>()
        sheets.share(FileToShare("plan.pdf") { copyToShare(copies) { it.writeText("pl"); read.await() } })
        sheets.make(1, 3600000)
        assertTrue(sheets.preparing)
        sheets.closeShare()
        assertFalse(sheets.preparing)
        read.complete(Unit)
        runBlocking { while (0 < copyCount()) kotlinx.coroutines.delay(5) }
        assertEquals(emptyList<String>(), port!!.asked)
    }

    @Test
    fun aFileThatCannotBeReadSaysSoAndLeavesNothing() = runBlocking {
        val copy = copyToShare(copies) { it.writeText("pl"); throw IOException() }
        assertNull(copy.file)
        assertTrue(copy.errorId in listOf(Sdk.SidecarFileLinkErrorNoFile, Sdk.SidecarFileLinkErrorNoSpace))
        assertEquals(0, copyCount())
        sheets.share(FileToShare("plan.pdf") { FileCopy(null, Sdk.SidecarFileLinkErrorNoFile) })
        sheets.make(1, 3600000)
        assertEquals(Sdk.SidecarFileLinkErrorNoFile, sheets.copyErrorId)
        assertEquals(emptyList<String>(), port!!.asked)
    }

    @Test
    fun aFileIsGotAgainAtTheSamePlaceAndGoesWithItsSheet() {
        sheets.get()
        val getting = sheets.getting!!
        getting.paste("no such thing")
        getting.name = TextFieldValue("plan.pdf")
        assertFalse(getting.canGet)
        getting.paste("link one")
        assertTrue(getting.canGet)
        sheets.getFile()
        val path = port!!.path
        // a second tap asks for nothing
        sheets.getFile()
        assertEquals(listOf("open link one"), port!!.asked)
        sheets.saw(step(2, openStepId = Sdk.SidecarFileLinkStepFailed))
        sheets.getFile()
        assertEquals(path, port!!.path)
        File(path).writeText("plan")
        sheets.saw(step(3, openStepId = Sdk.SidecarFileLinkStepDone))
        assertTrue(getting.got)
        // it is here, whatever becomes of the controller
        port = null
        sheets.saw(null)
        assertTrue(getting.got)
        sheets.closeGet()
        assertEquals(0, copyCount())
        assertEquals("", getting.link)
        assertFalse(getting.toString().contains("link one"))
    }

    @Test
    fun aLinkEndsOnlyAfterTheQuestion() {
        val ended = mutableListOf<String>()
        val links = listOf(
            FileLinkUi("a", "plan.pdf", useLeftCount = 1, endsAtMillis = 1_740_996_000_000),
            FileLinkUi("b", "photo.jpg", useLeftCount = -1, endsAtMillis = 1_740_996_000_000, serving = false),
            FileLinkUi("c", "old.txt", useLeftCount = 0, endsAtMillis = 0, unread = true),
        )
        compose.setContent {
            URNetworkTheme {
                FileLinksFrame(
                    FileLinksUi(content, links = links), SidecarHostState.Online,
                    object : FileLinksActions { override fun end(id: String) { ended += id } }, onBack = {},
                )
            }
        }
        compose.onNodeWithText("1 left", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Waiting for a connection", substring = true).assertIsDisplayed()
        compose.onNodeWithText("This link can’t be read and no longer works").assertIsDisplayed()
        val end = hasText("End link") and hasClickAction()
        compose.onAllNodes(end)[0].performClick()
        compose.onNodeWithText("End this link?").assertIsDisplayed()
        compose.onNode(hasText("Cancel") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(emptyList<String>(), ended) }
        compose.onAllNodes(end)[0].performClick()
        // the question's own button comes last
        val buttons = compose.onAllNodes(end)
        buttons[buttons.fetchSemanticsNodes().size - 1].performClick()
        compose.runOnIdle { assertEquals(listOf("a"), ended) }
    }

    @Test
    fun theSheetSaysForWhomAndHowLongBeforeThereIsALink() {
        val choice = FileLinkChoice()
        val made = mutableListOf<Pair<Long, Long>>()
        val ui = FileLinksUi(content, whileId = Sdk.SidecarFileLinkWhileAppOpen)
        compose.setContent {
            URNetworkTheme {
                Column {
                    FileLinkMakeContent("plan.pdf", ui, preparing = false, copyErrorId = "", choice)
                    FileLinkMakeFoot(ui, preparing = false, copyErrorId = "", onClose = {}) { made += choice.useCount to choice.expiresMillis }
                }
            }
        }
        compose.onNodeWithText("For people and devices in your network").assertExists()
        compose.onNodeWithText("It works only while this app is open on your screen.", substring = true).assertExists()
        val make = compose.onNode(hasText("Make link") and hasClickAction()).assertIsEnabled()
        make.performClick()
        compose.onNodeWithText("7 days").performClick()
        make.performClick()
        assertEquals(listOf(1L to 86400000L, 1L to 604800000L), made)
    }

    @Test
    fun whileAFileIsPreparedNothingElseIsAskedFor() {
        val ui = FileLinksUi(content, makeStepId = Sdk.SidecarFileLinkStepRuns)
        compose.setContent { URNetworkTheme { Column { FileLinkMakeFoot(ui, preparing = false, copyErrorId = "", onClose = {}, onMake = {}) } } }
        compose.onNode(hasText("Make link") and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun everyReasonHasItsOwnWords() {
        val reasons = listOf(
            "offline", "file_changed", "no_file", "no_space", "no_link", "other_network", "not_allowed", "not_served", "ended", "spent", "changed", "cut_off", "exists", "failed",
        )
        assertEquals(reasons.size, reasons.map(::fileLinkError).distinct().size)
        assertEquals(R.string.filelink_error_failed, fileLinkError("made_up"))
    }
}
