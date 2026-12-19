package com.bringyour.network.ui.bot.programs

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.theme.URNetworkTheme
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T13 drawn in the Android theme from the sdk's own List golden
 * (testdata/app/programs/list-status.json), decoded and held as on the phone
 * (ProgramsJson, ProgramsScreenModel), through the page's frame: each program
 * once under its section, its facts, and its row status's words; then the
 * failed read and Retry.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class ProgramsPageFixtureTest {
    @get:Rule
    val compose = createComposeRule()

    // the goldens' world reads its ages at 2026-12-15T12:00:00Z
    private val goldenNow = 1_797_336_000_000L

    @Before
    fun useReducedMotion() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun golden(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/programs/$name.json")) { name }
            .bufferedReader().use { it.readText() }

    private fun speech(fragment: String) = compose.onNodeWithContentDescription(fragment, substring = true)

    private class TextPrograms(private val answers: ArrayDeque<BotRead<ProgramsList>>) : ProgramsController, ProgramCommands {
        var reads = 0
        override val refinement: ProgramRefineController? = null
        override fun request(request: ProgramRequest, answer: (BotRead<ProgramAnswer>) -> Unit) {
            check(request.action == ProgramAction.SHOW)
            val id = requireNotNull(request.programId)
            val page = """{"program":{"id":"$id","name":"Repo migration","agents_running":1,"agents_total":1},
                "description":"Move the selected repos","actions":["favorite","stop","export","share","schedule"],
                "nodes":[{"name":"worker","model":"example"}]}"""
            answer(BotRead.Ok(ProgramAnswer.Detail(ProgramDetail.read(id, page))))
        }


        override fun list(answer: (BotRead<ProgramsList>) -> Unit) {
            reads += 1
            answer(answers.removeFirst())
        }

        override fun listen(on: Boolean) = Unit

        override fun close() = Unit
    }

    private fun model(vararg answers: BotRead<ProgramsList>): Pair<ProgramsScreenModel, TextPrograms> {
        val programs = TextPrograms(ArrayDeque(answers.toList()))
        // the frame is drawn on the test's main thread, so the model's posts run at once
        val model = ProgramsScreenModel(post = { it() }, clock = { goldenNow })
        model.setTarget(SidecarHostState.Online, "sidecar under one sign-in") { programs }
        model.show()
        retried.model = model
        return model to programs
    }

    private val retried = object : ProgramsActions {
        var model: ProgramsScreenModel? = null
        override val programs get() = requireNotNull(model).programs

        override fun retry() {
            model?.retry()
        }
    }

    @Test
    fun theSdksListDrawsEachProgramUnderItsSectionWithItsStatus() {
        val (model, _) = model(BotRead.Ok(ProgramsJson.list(golden("list-status"), withStatus = true)))
        compose.setContent {
            URNetworkTheme { ProgramsFrame(ui = model.ui, actions = retried, onBack = {}, zone = ZoneOffset.UTC) }
        }
        compose.onAllNodesWithTag(PROGRAMS_ROW_TAG).assertCountEquals(4)
        for (heading in listOf("Running", "Favorites", "Recent", "Other programs")) {
            compose.onNodeWithText(heading).assertIsDisplayed()
        }
        for (name in listOf("Repo migration", "Weekly report", "Support mail", "Nightly review")) {
            compose.onAllNodes(hasText(name)).assertCountEquals(1)
        }
        compose.onNodeWithText("1 of 1 agent running · This device · $0.00 today").assertIsDisplayed()
        compose.onNodeWithContentDescription("Favorite").assertIsDisplayed()
        // the running program's row status, read as one summary: its goal, its count, Working and Needs you
        speech("Migrate the repos").assertIsDisplayed()
        speech("1 of 2 steps done").assertIsDisplayed()
        speech("Working").assertIsDisplayed()
        speech("Needs you, 1 request").assertIsDisplayed()
        // a favorite with no run seen
        compose.onNodeWithText("No runs yet").assertIsDisplayed()
        // idle on another device with no plan, and a run stopped where it stopped
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("row-00000000-0000-4000-8000-000000000104")
        speech("No goal").assertIsDisplayed()
        speech("Idle").assertIsDisplayed()
        speech("Stopped at 12 of 20").assertIsDisplayed()
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("row-00000000-0000-4000-8000-000000000101")
        compose.onNode(hasClickAction() and hasText("Repo migration")).performClick()
        compose.onNodeWithTag("program_detail").assertIsDisplayed()
        compose.onNodeWithText("Move the selected repos").assertIsDisplayed()
        compose.onNodeWithText("worker").assertIsDisplayed()
        compose.onNodeWithText("Export").performClick()
        compose.onNodeWithText("Review").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Move the selected repos").assertIsDisplayed()
    }

    @Test
    fun aFailedReadSaysSoAndRetryReadsAgain() {
        val (model, programs) = model(
            BotRead.Failed(""),
            BotRead.Ok(ProgramsJson.list(golden("list-status"), withStatus = true)),
        )
        retried.model = model
        compose.setContent {
            URNetworkTheme { ProgramsFrame(ui = model.ui, actions = retried, onBack = {}, zone = ZoneOffset.UTC) }
        }
        compose.onNodeWithText("Couldn't load your programs.").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        compose.waitForIdle()
        assertEquals(2, programs.reads)
        compose.onAllNodesWithTag(PROGRAMS_ROW_TAG).assertCountEquals(4)
    }
}
