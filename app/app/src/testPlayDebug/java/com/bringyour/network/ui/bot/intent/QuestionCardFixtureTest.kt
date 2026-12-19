package com.bringyour.network.ui.bot.intent

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class QuestionCardFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val question = Question(
        "Pick one export format", "Format",
        listOf(Option("Plain", "Plain text"), Option("List", "Bullets", "• Example")), recommended = 1,
    )
    private val card = RunQuestion(
        "00000000-0000-4000-8000-000000000011",
        "00000000-0000-4000-8000-000000000012",
        "00000000-0000-4000-8000-000000000013",
        listOf(question), working = true, tainted = false, attended = true, askedAt = "2026-12-18T10:00:00Z",
    )
    private val active = mutableStateOf(QuestionRow(card, "host.example", pending = true))
    private val sent = mutableListOf<List<Answer>>()

    @Before
    fun open() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        compose.setContent { URNetworkTheme { QuestionCard(active.value) { _, answers -> sent.add(answers) } } }
    }

    @Test
    fun recommendationAndPreviewKeepNativePosition() {
        compose.onNodeWithText("Still working on what this answer won’t change").assertExists()
        compose.onNodeWithText("Waiting").assertDoesNotExist()
        compose.onNodeWithText("host.example").assertExists()
        compose.onNodeWithText("• Example").assertExists()
        compose.onNodeWithText("Approve").assertDoesNotExist()
        compose.onNodeWithText("List").performClick()
        compose.runOnIdle { assertEquals(listOf(Answer(0, listOf(1))), sent.single()) }
    }

    @Test
    fun anIdenticalCardInAnotherOpeningDropsTheUnsentReview() {
        compose.onNodeWithText("Use the recommended answer").performClick()
        compose.onNodeWithText("Send").assertExists()
        compose.runOnIdle {
            active.value = QuestionRow(card, "host.example", pending = true)
        }
        compose.onNodeWithText("Send").assertDoesNotExist()
        compose.onNodeWithText("Use the recommended answer").assertExists()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    @Test
    fun reviewPrecedesRecommendedSendAndWithdrawalRemovesTheChoices() {
        compose.onNodeWithText("Use the recommended answer").performClick()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onNodeWithText("Send").performClick()
        compose.runOnIdle {
            assertEquals(listOf(Answer(0, listOf(1))), sent.single())
            val result = QuestionResolution(card.id, card.agent, card.run, "withdrawn", why = "Found a note")
            active.value = QuestionRow(card, resolution = result)
        }
        compose.onNodeWithText("Withdrawn").assertExists()
        compose.onNodeWithText("Found a note").assertExists()
        compose.onNodeWithText("List").assertDoesNotExist()
    }

    @Test
    fun waitingAndDecidedAreSeparateFromAnExplicitAnswer() {
        compose.runOnIdle { active.value = QuestionRow(card.copy(working = false), pending = true) }
        compose.onNodeWithText("Waiting").assertExists()
        compose.runOnIdle {
            val result = QuestionResolution(card.id, card.agent, card.run, "unattended", listOf(Answer(0, listOf(1))))
            active.value = QuestionRow(card.copy(attended = false), resolution = result)
        }
        compose.onNodeWithText("Decided for you").assertExists()
        compose.onNodeWithText("Format · List").assertExists()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }
}
