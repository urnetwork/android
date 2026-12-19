package com.bringyour.network.ui.bot

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
class BotThreadScreenTest {
    @get:Rule val compose = createComposeRule()
    private val source = BotThreadFixture()
    private val model = BotThreadModel()

    @Before
    fun reducedMotion() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun open() {
        model.bind(source)
        model.open()
        compose.setContent { URNetworkTheme { BotThreadScreen(model) } }
    }

    @Test fun reportsAreOneProblemAndResolvingRequiresTheVisibleReview() {
        open()
        compose.onNodeWithTag("thread-count").assertIsDisplayed()
        compose.onNodeWithText("No toolchain").assertIsDisplayed()
        compose.onNodeWithTag("thread-row-${source.thread}").performClick()
        compose.onNodeWithText("b".repeat(32)).assertIsDisplayed()
        compose.onNodeWithText("a".repeat(32)).assertIsDisplayed()
        compose.onNodeWithText("Fixed").performClick()
        compose.onNodeWithText("Report two").assertIsDisplayed()
        compose.runOnIdle { assertTrue(source.actions.isEmpty()) }
        compose.onNodeWithTag("thread-confirm").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("finish", source.actions.single().first) }
    }

    @Test fun aChangedDropReviewRevokesConfirmationAndRestoreUsesItsOwnVerb() {
        source.preview = source.preview.copy(title = "Archive", lines = listOf("Ignored cache 43 B", "Same holder required"))
        open()
        compose.onNodeWithTag("thread-row-${source.thread}").performClick()
        compose.onNodeWithText("Drop").performClick()
        compose.onNodeWithText("Ignored cache 43 B").assertIsDisplayed()
        compose.onNodeWithText("Same holder required").assertIsDisplayed()
        compose.runOnIdle {
            source.changed(source.review.copy(
                cursor = "d".repeat(64), problems = 0, amber = false,
                groups = listOf(BotThreadGroup("dropped", "Dropped", listOf(
                    source.row.copy(state = "dropped", revision = "3".repeat(32), amber = false, restoreUntilMillis = 1L),
                ))),
            ))
            source.preview = source.preview.copy(title = "Recover", lines = listOf("Reopen the problem"))
        }
        compose.onNodeWithTag("thread-confirm").assertDoesNotExist()
        compose.onNodeWithTag("thread-row-${source.thread}").performClick()
        compose.onNodeWithText("Restore").performClick()
        compose.onNodeWithText("Reopen the problem").assertIsDisplayed()
        compose.runOnIdle { assertTrue(source.actions.isEmpty()) }
        compose.onNodeWithTag("thread-confirm").performClick()
        compose.runOnIdle { assertEquals("restore", source.actions.single().first) }
    }

    @Test fun blockedPreviewCannotSpendAndPrivacyRequiresTheDedicatedScreen() {
        source.preview = source.preview.copy(blocked = "No session open")
        open()
        compose.onNodeWithTag("thread-row-${source.thread}").performClick()
        compose.onNodeWithText("Fixed").performClick()
        compose.onNodeWithText("No session open").assertIsDisplayed()
        compose.onNodeWithTag("thread-confirm").assertDoesNotExist()
        compose.runOnIdle {
            source.changed(source.review.copy(
                cursor = "a".repeat(64), questions = 1, problems = 0,
                groups = listOf(BotThreadGroup("waiting", "Waiting", listOf(
                    source.row.copy(kind = "question", what = "redacted", revision = "4".repeat(32)),
                ))),
            ))
        }
        compose.onNodeWithTag("thread-row-${source.thread}").performClick()
        compose.onNodeWithText("Privacy").assertIsNotEnabled()
        compose.onNodeWithText("Drop").assertDoesNotExist()
        compose.runOnIdle { assertTrue(source.actions.isEmpty()) }
    }

    @Test fun wideBadgeShowsBothCountsThenAQuietZero() {
        val review = mutableStateOf(source.review.copy(questions = 2, work = 3, problems = 0))
        compose.setContent { URNetworkTheme { BotThreadBadge(review.value) } }
        compose.onNodeWithText("2 questions · 3 unmerged").assertIsDisplayed()
        compose.runOnIdle {
            review.value = review.value.copy(questions = 0, work = 0, amber = false, groups = emptyList())
        }
        compose.onNodeWithText("Nothing left behind").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h560dp")
    fun narrowBadgeCountsEachDistinctProblemOnce() {
        val review = source.review.copy(questions = 2, work = 2, problems = 1)
        compose.setContent { URNetworkTheme { BotThreadBadge(review) } }
        compose.onNodeWithText("5 open").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w390dp-h940dp")
    fun phoneFoldsOlderGroupsAndSearchFindsTheirContents() {
        source.changed(source.grouped(101))
        open()
        compose.onNodeWithTag("thread-group-1").performScrollTo().performClick()
        compose.onNodeWithTag("thread-search").performScrollTo().performTextInput("item 100")
        compose.onNodeWithText("Item 100").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("thread-filter-0").performClick()
        compose.onNodeWithText("Item 100").assertDoesNotExist()
        compose.runOnIdle { assertTrue(source.actions.isEmpty()) }
    }
}
