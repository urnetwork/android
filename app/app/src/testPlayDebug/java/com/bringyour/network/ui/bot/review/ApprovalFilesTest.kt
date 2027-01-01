package com.bringyour.network.ui.bot.review

import android.app.Application
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.bot.agents.BotApproval
import com.bringyour.network.ui.bot.agents.BotApprovalCard
import com.bringyour.network.ui.theme.URNetworkTheme
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The files of an agent's message to support, opened whole before the person may approve it (COMPUTE 28.8). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h800dp")
class ApprovalFilesTest {
    @get:Rule
    val compose = createComposeRule()

    private val note = ApprovalFile(0, "note.txt", 12, inText = true)
    private val trace = ApprovalFile(1, "trace.txt", 90_000, inText = false)
    private val picture = ApprovalFile(2, "screen.png", 4_000, inText = false)
    private val read = mutableListOf<Long>()
    private val said = mutableListOf<Long>()

    @Before
    fun useReducedMotion() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun show(vararg files: ApprovalFile, withheld: Boolean = false, content: (Long) -> ApprovalFileContent?) {
        val reads = object : ApprovalFileReads {
            override suspend fun read(approvalId: String, index: Long): ApprovalFileContent? {
                read += index
                return content(index)
            }

            override fun sayShown(approvalId: String, index: Long) {
                assertEquals("p1", approvalId)
                said += index
            }
        }
        compose.setContent { Column { ApprovalFilesRows("p1", ApprovalFiles(files.toList(), withheld), reads = { reads }) } }
    }

    private fun png(): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    // the system's own decoder reads the picture, beside the test's clock
    private fun assertFailed() {
        compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodes(hasText("This file can’t be shown, so you can’t approve the message here.")).fetchSemanticsNodes().isNotEmpty() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertEquals(listOf<Long>(), said) }
        compose.onNodeWithText("Close").performClick()
        compose.onAllNodes(hasText("Open again")).assertCountEquals(0)
    }

    @Test
    fun aFileIsReadAsItOpensAndSaidToBeShownOnceItsTextIs() {
        show(note, trace) { ApprovalFileContent("first line\nlast line", null) }
        // the card's text holds the note whole, so only the other file opens
        compose.onAllNodes(hasText("Open")).assertCountEquals(1)
        compose.onNodeWithText("Open each file before you approve.").assertIsDisplayed()
        assertEquals(listOf<Long>(), read)
        compose.onNodeWithText("Open").performClick()
        compose.onNodeWithText("first line\nlast line").assertIsDisplayed()
        compose.waitUntil { said.isNotEmpty() }
        assertEquals(listOf(1L), read)
        assertEquals(listOf(1L), said)
        compose.onNodeWithText("Close").performClick()
        // the button knows it before the sdk says so
        compose.onNodeWithText("Open again").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aPictureIsSaidToBeShownOnlyWhereItDraws() {
        val bytes = png()
        show(picture) { ApprovalFileContent("", bytes) }
        compose.onNodeWithText("Open").performClick()
        // the decoder answers beside the test's clock, and its answer is taken up only as the screen settles
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.waitForIdle()
            said.isNotEmpty()
        }
        compose.onNodeWithContentDescription("screen.png").assertIsDisplayed()
        assertEquals(listOf(2L), said)
    }

    /** An agent can write a file that begins like a picture and is none (decision 1623). */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aFileThatOnlyBeginsLikeAPictureIsNeverSaidToBeShown() {
        val bytes = png().copyOf(24)
        show(picture) { ApprovalFileContent("", bytes) }
        compose.onNodeWithText("Open").performClick()
        assertFailed()
    }

    @Test
    fun aFileThatDoesNotReadIsNeverSaidToBeShown() {
        show(trace) { null }
        compose.onNodeWithText("Open").performClick()
        assertFailed()
    }

    @Test
    fun aFileThatCameEmptyIsNeverSaidToBeShown() {
        show(picture) { ApprovalFileContent("", null) }
        compose.onNodeWithText("Open").performClick()
        assertFailed()
    }

    @Test
    fun filesHeldOnAnotherDeviceAreNamedAndDoNotOpen() {
        show(note.copy(inText = false, shown = false), withheld = true) { null }
        compose.onNodeWithText("note.txt", substring = true).assertIsDisplayed()
        compose.onAllNodes(hasText("Open")).assertCountEquals(0)
        compose.onAllNodes(hasText("Open each file before you approve.")).assertCountEquals(0)
    }

    /** Approve stands there from the start, and the sdk alone says when it counts; Deny never waits. */
    @Test
    fun theCardApprovesOnlyOnceTheSdkSaysThatEachFileWasSeen() {
        val decided = mutableListOf<String>()
        var approval by mutableStateOf(
            BotApproval(
                "request:p1", version = 1, text = "To support: it fails", actionId = "support_send", approvalId = "p1",
                files = ApprovalFiles(listOf(note, picture)), canApprove = false, offersApprove = true, canDeny = true,
            ),
        )
        compose.setContent { URNetworkTheme { BotApprovalCard(approval, onDecide = { decided += it }) } }
        compose.onNodeWithText("Open each file before you approve.").assertExists()
        compose.onNodeWithText("Approve").assertIsNotEnabled().performClick()
        compose.onNodeWithText("Deny").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf("deny"), decided)
            approval = approval.copy(version = 2, files = ApprovalFiles(listOf(note, picture.copy(shown = true))), canApprove = true)
        }
        compose.onAllNodes(hasText("Open each file before you approve.")).assertCountEquals(0)
        compose.onNodeWithText("Approve").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("deny", "approve"), decided) }
    }
}
