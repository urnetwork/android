package com.bringyour.network.ui.bot.review

import android.app.Application
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.layout.Column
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The files of an agent's message to support, opened whole before the person may approve it (COMPUTE 28.8). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h800dp")
class ApprovalFilesTest {
    @get:Rule
    val compose = createComposeRule()

    private val note = ApprovalFile(0, "note.txt", 12, "aa", inText = true)
    private val trace = ApprovalFile(1, "trace.txt", 90_000, "bb", inText = false)
    private val picture = ApprovalFile(2, "screen.png", 4_000, "cc", inText = false)
    private val read = mutableListOf<Long>()

    @Before
    fun useReducedMotion() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun show(vararg files: ApprovalFile, withheld: Boolean = false, content: (ApprovalFile) -> ApprovalFileContent?): ApprovalFiles {
        val named = ApprovalFiles("p1", files.toList(), withheld, ApprovalFilesShown()) { file, answer ->
            read += file.index
            answer(content(file))
        }
        compose.setContent { Column { ApprovalFilesRows(named) } }
        return named
    }

    @Test
    fun aFileIsReadAsItOpensAndCountsOnceItsTextShows() {
        val files = show(note, trace) { ApprovalFileContent("first line\nlast line", null) }
        // the card's text holds the note whole, so only the other file opens
        compose.onAllNodes(hasText("Open")).assertCountEquals(1)
        compose.onNodeWithText("Open each file before you approve.").assertIsDisplayed()
        assertEquals(listOf<Long>(), read)
        compose.onNodeWithText("Open").performClick()
        compose.onNodeWithText("first line\nlast line").assertIsDisplayed()
        assertEquals(listOf(1L), read)
        compose.runOnIdle { assertTrue(files.allShown) }
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Open again").assertIsDisplayed()
        compose.onAllNodes(hasText("Open each file before you approve.")).assertCountEquals(0)
    }

    @Test
    fun aPictureCountsOnlyWhereItDraws() {
        val bytes = ByteArrayOutputStream().also {
            Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val files = show(picture) { ApprovalFileContent("", bytes) }
        compose.onNodeWithText("Open").performClick()
        compose.waitUntil { files.allShown }
        compose.onNodeWithContentDescription("screen.png").assertIsDisplayed()
    }

    @Test
    fun aFileThatDoesNotReadLeavesTheMessageUnapproved() {
        val files = show(trace) { null }
        compose.onNodeWithText("Open").performClick()
        compose.onNodeWithText("This file can’t be shown, so you can’t approve the message here.").assertIsDisplayed()
        compose.runOnIdle { assertFalse(files.allShown) }
    }

    /** What the card's buttons are, with the files as the page knows them. */
    private fun card(files: ApprovalFilesAsked, decided: MutableList<Boolean>) = compose.setContent {
        URNetworkTheme {
            BotApprovalCard(
                BotApproval("request:p1", version = 1, text = "To support: it fails", actionId = "support_send", approvalId = "p1", canApprove = true, canDeny = true),
                onDecide = { decided += it },
                files = files,
            )
        }
    }

    @Test
    fun aMessageWithFilesIsApprovedOnItsCardOnlyOnceEachWasSeenWhole() {
        val decided = mutableListOf<Boolean>()
        val shown = ApprovalFilesShown()
        val files = ApprovalFiles("p1", listOf(note, picture), withheld = false, shown) { _, answer -> answer(null) }
        card(ApprovalFilesAsked(files, read = true), decided)
        compose.onNodeWithText("Approve").assertIsNotEnabled().performClick()
        // another request that names the same file was not seen by it
        compose.runOnIdle { shown.add("p2", picture.sha256) }
        compose.onNodeWithText("Approve").assertIsNotEnabled().performClick()
        assertEquals(listOf<Boolean>(), decided)
        compose.runOnIdle { files.showed(picture) }
        compose.onNodeWithText("Approve").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(true), decided) }
    }

    @Test
    fun aMessageWhoseFilesAreNotAllOpenedIsStillDenied() {
        val decided = mutableListOf<Boolean>()
        val held = ApprovalFiles("p1", listOf(note), withheld = true, ApprovalFilesShown()) { _, _ -> }
        card(ApprovalFilesAsked(held, read = true), decided)
        compose.onNodeWithText("Approve").assertIsNotEnabled()
        compose.onNodeWithText("Deny").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(false), decided) }
    }

    @Test
    fun aMessageWhoseFilesWereNotReadYetIsNotApproved() {
        assertFalse(ApprovalFilesAsked(files = null, read = false).allShown)
        val named = ApprovalFiles("p1", listOf(note), withheld = false, ApprovalFilesShown()) { _, _ -> }
        assertFalse(ApprovalFilesAsked(named, read = false).allShown)
        assertTrue(ApprovalFilesAsked(named, read = true).allShown)
        assertTrue(ApprovalFilesAsked.None.allShown)
    }

    @Test
    fun filesHeldOnAnotherDeviceAreNamedAndDoNotOpen() {
        val files = show(note.copy(inText = false), withheld = true) { null }
        compose.onNodeWithText("note.txt", substring = true).assertIsDisplayed()
        compose.onAllNodes(hasText("Open")).assertCountEquals(0)
        assertFalse(files.allShown)
    }
}
