package com.bringyour.network.screenshots

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.intent.BotAgentInstructions
import com.bringyour.network.ui.bot.intent.BotAgentInstructionsActions
import com.bringyour.network.ui.bot.intent.BotAgentInstructionsFrame
import com.bringyour.network.ui.bot.intent.BotAgentInstructionsUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The person's instructions (T34) at the compact and the expanded width, and
 * at the compact width alone while they are changed, beside a newer text,
 * offline and where they can't be read. Save names the revision that was
 * drawn. The content is a fixed snapshot of the sdk's controller, whose tests
 * cover how it comes to be.
 */
class BotAgentInstructionsScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = page("bot-instructions-compact")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidth() = page("bot-instructions-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aNewerText() = page(
        "bot-instructions-newer-compact",
        sample.copy(instructions = draft.copy(hasNewer = true, text = "Use metric. Write in British English."), failedReason = "changed"),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun offline() = page(
        "bot-instructions-offline-compact",
        BotAgentInstructionsUi(PageRead(KitShown(KitBody.Content, KitStale.Offline, retry = true)), draft, failedReason = "offline"),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aFirstReadThatFailed() = page("bot-instructions-failed-compact", BotAgentInstructionsUi(PageRead(KitShown(KitBody.Failed, retry = true))))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun saveNamesWhatWasDrawn() {
        val said = mutableListOf<String>()
        val actions = object : BotAgentInstructionsActions {
            override fun save(revision: String) { said += "save $revision" }
            override fun discardDraft() { said += "cancel" }
        }
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                BotAgentInstructionsFrame(sample.copy(instructions = draft), SidecarHostState.Online, actions, {})
            }
        }
        compose.onNode(hasText("Save") and hasClickAction()).performClick()
        compose.onNode(hasText("Cancel") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(listOf("save r1", "cancel"), said) }
    }

    private fun page(name: String, ui: BotAgentInstructionsUi = sample) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                BotAgentInstructionsFrame(ui, SidecarHostState.Online, object : BotAgentInstructionsActions {}, {})
            }
        }
        compose.captureWindow(name)
    }

    private val text = BotAgentInstructions(
        "Use metric. Ask before a new dependency.", "r1", changedMillis = System.currentTimeMillis() - 3 * 24 * 3_600_000L,
        byteCount = 40, maxByteCount = 8192, canEdit = true,
    )

    private val draft = text.copy(draft = "Use metric. Keep commits small.", hasDraft = true, canSave = true, byteCount = 31)

    private val sample = BotAgentInstructionsUi(PageRead(KitShown(KitBody.Content)), text)
}
