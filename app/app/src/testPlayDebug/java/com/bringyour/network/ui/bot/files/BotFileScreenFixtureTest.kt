package com.bringyour.network.ui.bot.files

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A synthetic file exercises the UI without credentials or platform writes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w599dp-h800dp")
class BotFileScreenFixtureTest {
    @get:Rule val compose = createComposeRule()

    private val actions = mutableListOf<String>()
    private val model = BotFileScreenModel()
    private val initial = BotFileRevision("id", "a.md", "1", "hello", "opened", "", 1024)
    private val fake = object : BotFilePort {
        lateinit var draw: (BotFileUi) -> Unit
        val screen = BotFileUi(version = 1, selection = BotFileSelection(path = "a.md"))
        val editor = screen.copy(version = 2, revision = initial, text = "hello", editable = true, canExport = true)
        override fun observe(draw: (BotFileUi) -> Unit) { this.draw = draw }
        override fun close() = Unit
        override fun current() = true
        override fun show(words: String, agent: String, exact: Boolean) {
            draw(screen.copy(cards = BotFileCards(
                listOf(BotFileCard("a.md", "a.md", "here", 5, 0, "writer", "hello", "", "", emptyList())),
            )))
        }
        override fun search(words: String, namesOnly: Boolean) = Unit
        override fun choose(path: String, draft: String) = draw(editor)
        override fun checkpoint() = Unit
        override fun history(forward: Boolean) = Unit
        override fun find(query: String, advance: Boolean) = Unit
        override fun back(discard: Boolean) = Unit
        override fun edit(text: String, cursor: Int) {
            actions.add("edit $text")
            draw(editor.copy(version = 3, text = text, cursor = cursor, canSave = true, dirty = true))
        }
        override fun save(choice: String) {
            actions.add("save $choice")
            val conflict = initial.copy(state = "conflict", text = "conflict text", writer = "writer")
            draw(if (choice.isEmpty()) editor.copy(version = 4, conflict = conflict) else editor.copy(version = 5))
        }
        override fun export(share: Boolean) { actions.add(if (share) "share" else "export") }
        override fun handOver(path: String, share: Boolean) { actions.add((if (share) "share " else "export ") + path) }
    }

    private fun open() {
        model.bind(fake)
        model.show("a.md", "", exact = true)
        val picker = BotFileHost(ApplicationProvider.getApplicationContext())
        compose.setContent {
            val ui by model.ui.collectAsState()
            MaterialTheme { BotFileScreen(ui, model, picker) }
        }
        compose.onNodeWithText("hello").assertIsDisplayed()
        compose.onNodeWithText("Open").performClick()
    }

    @Test
    fun changedVersionNeedsExplicitChoice() {
        open()
        compose.onNode(hasSetTextAction()).performTextReplacement("mine")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Changed while you edited").assertIsDisplayed()
        compose.onNodeWithText("conflict text").assertIsDisplayed()
        compose.onNodeWithText("Keep mine").performClick()
        compose.runOnIdle { assertEquals(listOf("edit mine", "save ", "save mine"), actions) }
    }

    @Test
    fun cancelExportDoesNotDisclose() {
        open()
        compose.onNodeWithText("Export").performClick()
        compose.onNodeWithText("Exported files are no longer protected by sidecar.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
        compose.onNodeWithText("Share").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
    }

    /** A picture opens in no editor, so its card alone offers Share and Export, each under the warning. */
    @Test
    fun aPicturesCardHandsItOver() {
        val reply = """{"cards":[{"path":"map.png","name":"map.png","location":"here","size":9,"kind":"image/png",
            "read_only":"Can't be edited here yet","hand_over":true},{"path":"b.md","name":"b.md","location":"there","size":5,
            "preview":"list","open_in":"vim","open_on":"dana-laptop"}]}"""
        model.bind(fake)
        val picker = BotFileHost(ApplicationProvider.getApplicationContext())
        compose.setContent {
            val ui by model.ui.collectAsState()
            MaterialTheme { BotFileScreen(ui, model, picker) }
        }
        compose.runOnIdle { fake.draw(fake.screen.copy(cards = botFileCards(reply))) }
        compose.onNodeWithText("Can’t be edited here yet").assertIsDisplayed()
        compose.onNodeWithText("Open in vim on dana-laptop").assertIsDisplayed()
        // the one Open is the text file's
        compose.onNodeWithText("Open").assertIsDisplayed()
        compose.onNodeWithText("Share").performClick()
        compose.onNodeWithText("Exported files are no longer protected by sidecar.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
        listOf("Share", "Export").forEach { action ->
            compose.onNodeWithText(action).performClick()
            compose.onNode(hasText(action) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        }
        compose.runOnIdle { assertEquals(listOf("share map.png", "export map.png"), actions) }
    }

    @Test
    fun editorRejectsForeignSessionReplies() {
        val reply = """{"session_id":"old","path":"a.md","version":"1","text":"mine","state":"draft","edit_byte_count":1,"draft_interval_millis":0}"""
        assertTrue(runCatching { botFileRevision(reply, "new") }.isFailure)
        assertEquals("mine", botFileRevision(reply, "old").text)
    }
}
