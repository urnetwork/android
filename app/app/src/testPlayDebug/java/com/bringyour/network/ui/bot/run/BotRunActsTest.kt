package com.bringyour.network.ui.bot.run

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.screenshots.ShadowSdk
import com.bringyour.network.ui.bot.sessions.BotRemoteSessionActions
import com.bringyour.network.ui.bot.sessions.BotRemoteSessionRoute
import com.bringyour.network.ui.bot.sessions.BotRemoteSessionScreen
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One job of a run is stopped, and a message that the agent hasn't read comes back into the composer, over made-up state. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1200dp",
    instrumentedPackages = ["go.", "com.bringyour.sdk."], shadows = [ShadowSdk::class],
)
class BotRunActsTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val said = mutableListOf<String>()
    private val actions = object : BotRemoteSessionActions {
        override fun stopJob(jobId: String) { said += "stop $jobId" }
        override fun takeBack(messageId: String) { said += "back $messageId" }
    }

    private fun tool(jobId: String, state: String) = BotThreadRow(jobId, 1, "tool", part = BotThreadTool("Bash", "make $jobId", state, jobId = jobId))
    private val mine = BotQueuedMessage("m1", Sdk.SidecarThreadSaySteer, "Leave the tests alone.", canTakeBack = true)
    private val theirs = BotQueuedMessage("m2", Sdk.SidecarThreadSayFollowUp, "A schedule wrote this.")
    private var ui by mutableStateOf(
        BotThreadUi(
            PageRead(kitShown("content", "", false)), follow = Sdk.SidecarThreadLive,
            window = KitWindow(
                listOf(tool("build", Sdk.SidecarThreadToolBackground), tool("next", Sdk.SidecarThreadToolQueued), tool("over", Sdk.SidecarThreadToolDone)), KitNewest.Last,
            ),
            running = true, queued = listOf(mine, theirs),
            can = BotThreadCan(prompt = true, steer = true, stopJob = true, takeBack = true),
        ),
    )

    private fun words(id: Int) = application.getString(id)
    private fun count(id: Int) = compose.onAllNodesWithText(words(id)).fetchSemanticsNodes().size
    private fun show(next: BotThreadUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun open() = compose.setContent {
        URNetworkTheme { BotRemoteSessionScreen(BotRemoteSessionRoute("h1", "a1", holder = "build-box"), ui, null, actions, {}, null) }
    }

    @Test
    fun aJobIsStoppedByItsOwnRow() {
        open()
        // not one that has ended
        assertEquals(2, count(R.string.run_act_stop_job))
        compose.onAllNodesWithText(words(R.string.run_act_stop_job))[0].performClick()
        assertEquals(listOf("stop build"), said)
        show(ui.copy(acts = BotRunActs(stopping = listOf("build"))))
        assertEquals(1, count(R.string.run_act_stop_job))
        compose.onNodeWithText(words(R.string.run_act_stopping)).assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        // a device that doesn't take it has no button for it
        show(ui.copy(can = BotThreadCan(prompt = true), acts = BotRunActs()))
        assertEquals(0, count(R.string.run_act_stop_job))
        assertEquals(0, count(R.string.run_act_take_back))
    }

    @Test
    fun aMessageComesBackOverWhatWasWrittenSince() {
        open()
        compose.onNodeWithText("Leave the tests alone.", substring = true).assertExists()
        compose.onNodeWithText("A schedule wrote this.", substring = true).assertExists()
        // only the person's own
        compose.onAllNodesWithText(words(R.string.run_act_take_back)).assertCountEquals(1)
        compose.onNodeWithText(words(R.string.run_act_take_back)).performClick()
        assertEquals(listOf("back m1"), said)
        compose.onNode(hasSetTextAction()).performTextReplacement("And the docs.")
        show(ui.copy(queued = emptyList(), acts = BotRunActs(returnedCount = 1, returnedText = "Leave the tests alone.")))
        assertEquals(0, count(R.string.run_act_queued))
        compose.onNode(hasSetTextAction()).assertTextEquals("Leave the tests alone.\n\nAnd the docs.").assertIsFocused()
        // the same one comes back once
        show(ui.copy(running = false))
        compose.onNode(hasSetTextAction()).assertTextEquals("Leave the tests alone.\n\nAnd the docs.")
    }

    @Test
    fun aDeviceFromBeforeTheListTellsTheTextsAlone() {
        open()
        assertEquals(0, compose.onAllNodesWithText("The docs too.", substring = true).fetchSemanticsNodes().size)
        show(ui.copy(waitingToGo = listOf("The docs too.")))
        // said by the list already
        assertEquals(0, compose.onAllNodesWithText("The docs too.", substring = true).fetchSemanticsNodes().size)
        show(ui.copy(queued = emptyList()))
        compose.onNodeWithText("The docs too.", substring = true).assertExists()
        assertEquals(0, count(R.string.run_act_queued))
        assertEquals(0, count(R.string.run_act_take_back))
    }

    @Test
    fun anActThatDidNothingSaysWhy() {
        open()
        show(ui.copy(acts = BotRunActs(failed = Sdk.SidecarRunActTakeBack, failedId = Sdk.SidecarRunActTaken)))
        compose.onNodeWithText(words(R.string.run_act_failed_taken)).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        assertNull(actFailedWords(BotRunActs()))
        fun failed(act: String, id: String) = actFailedWords(BotRunActs(failed = act, failedId = id))
        assertEquals(R.string.run_act_failed_refused_job, failed(Sdk.SidecarRunActStopJob, Sdk.SidecarRunActRefused))
        assertEquals(R.string.run_act_failed_refused_message, failed(Sdk.SidecarRunActTakeBack, Sdk.SidecarRunActRefused))
        // nobody is told that nothing happened where that isn't known
        for (id in listOf(Sdk.SidecarRunActUnsure, "made_up")) assertEquals(R.string.run_act_failed_unsure, failed(Sdk.SidecarRunActStopJob, id))
    }
}
