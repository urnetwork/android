package com.bringyour.network.ui.shell

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.ui.account.storage.StorageMoveSamples
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The line above every tab: one sentence for each kind that the sdk has, and none for another. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h800dp")
class ShellBarTest {
    @get:Rule val compose = createComposeRule()

    private val bar = ShellBar(
        kindId = "waiting", repoCount = 3, byteCount = 1_200_000_000, movedByteCount = 400_000_000, holderName = "sam-phone", destinationName = "nas",
        skippedRepoNames = listOf("ledger", "notes"), daysLeft = 3, actionId = "move", screenId = "storage_move",
    )

    @Test
    fun eachKindHasItsSentence() {
        var shown by mutableStateOf(bar)
        val opened = mutableListOf<String>()
        compose.setContent { URNetworkTheme { ShellBarLine(shown) { opened += it } } }
        for ((kind, names) in mapOf(
            "waiting" to listOf("3 repos", "sam-phone", "nas"),
            "outside" to listOf("isn’t in your network’s current store"),
            "moving" to listOf("Moving to", "nas"),
            "skipped" to listOf("ledger", "notes", "sam-phone"),
            "countdown" to listOf("sam-phone", "in 3 days"),
            "ends" to listOf("Your network’s storage ends", "in 3 days"),
        )) {
            compose.runOnIdle { shown = bar.copy(kindId = kind) }
            for (name in names) compose.onNodeWithText(name, substring = true).assertExists(kind)
        }
        compose.onNode(hasText("Move") and hasClickAction()).performClick()
        assertEquals(listOf("storage_move"), opened)
        // the days before a plan's files are deleted, in the sdk's own sentences
        compose.runOnIdle { shown = bar.copy(kindId = "plan_end", actionId = "open", screenId = "storage", lines = StorageMoveSamples.barLines) }
        for (text in listOf("Your plan has ended", "URnetwork keeps your mail, sessions and files until")) compose.onNodeWithText(text, substring = true).assertExists()
        compose.onNode(hasText("Open") and hasClickAction()).performClick()
        assertEquals(listOf("storage_move", "storage"), opened)
        // what the plan's storage can take, and from where (ST13), with its button on the device that has it alone
        compose.runOnIdle { shown = bar.copy(kindId = "offer", lines = StorageMoveSamples.offerLines) }
        for (text in listOf("Your hosted storage is ready. Move", "41", "nas")) compose.onNodeWithText(text, substring = true).assertExists()
        compose.onNode(hasText("Move") and hasClickAction()).performClick()
        assertEquals(listOf("storage_move", "storage", "storage_move"), opened)
        compose.runOnIdle { shown = bar.copy(kindId = "offer", actionId = "", screenId = "", lines = StorageMoveSamples.offerLines) }
        compose.onNodeWithText("Your hosted storage is ready. Move", substring = true).assertExists()
        compose.onNode(hasClickAction()).assertDoesNotExist()
        // one that a later sdk names takes no room
        compose.runOnIdle { shown = bar.copy(kindId = "later") }
        compose.onNode(hasClickAction()).assertDoesNotExist()
    }
}
