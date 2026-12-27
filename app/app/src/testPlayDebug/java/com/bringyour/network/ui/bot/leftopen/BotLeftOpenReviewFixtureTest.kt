package com.bringyour.network.ui.bot.leftopen

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A Finish, a Drop or a Restore says why it can't be made as it stands, and what it leaves, in words and never by the core's name for it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w480dp-h1600dp")
class BotLeftOpenReviewFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private var review by mutableStateOf(
        BotLeftOpenReview(version = 5, shown = KitShown(KitBody.Content), verb = "restore", title = "Add rate limits", window = KitWindow(emptyList(), KitNewest.First)),
    )

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun page() = compose.setContent { URNetworkTheme { BotLeftOpenReviewFrame(review, object : BotLeftOpenActions {}) } }

    private fun words(id: Int, vararg names: Any) = application.getString(id, *names)

    @Test
    fun itSaysWhyItCannotBeMade() {
        page()
        val another = words(R.string.burner_provider_other_device)
        val waits = listOf(
            Triple("answer", "", words(R.string.bot_thr_blocked_answer)),
            Triple("no_session", "", words(R.string.bot_thr_blocked_session)),
            Triple("run_busy", "", words(R.string.bot_thr_blocked_busy)),
            Triple("open_harness", "sam-laptop", words(R.string.bot_thr_blocked_harness, "sam-laptop")),
            Triple("open_harness", "", words(R.string.bot_thr_blocked_harness, another)),
            Triple("practice", "", words(R.string.bot_thr_one_repository)),
            Triple("approval", "", words(R.string.bot_thr_blocked_approval)),
            Triple("returning", "sam-laptop", words(R.string.bot_thr_blocked_returning, "sam-laptop")),
            Triple("enclave", "build", words(R.string.bot_thr_blocked_enclave, "build")),
            Triple("other_device", "sam-laptop", words(R.string.bot_thr_blocked_other_device, "sam-laptop")),
            Triple("other_device", "", words(R.string.bot_thr_blocked_other_device, another)),
            Triple("needs_branch", "/src/api", words(R.string.bot_thr_blocked_needs_branch, "/src/api")),
            Triple("changed", "", words(R.string.bot_thr_blocked_changed)),
            Triple("unreadable", "", words(R.string.bot_thr_blocked_unreadable)),
            Triple("other_first", "main", words(R.string.bot_thr_blocked_other_first, "main")),
        )
        for ((id, text, said) in waits) {
            compose.runOnIdle { review = review.copy(blockedId = id, blockedText = text) }
            compose.waitForIdle()
            compose.onNodeWithText(said).assertExists()
            compose.onNode(hasText(words(R.string.bot_thr_restore)) and hasClickAction()).assertIsNotEnabled()
        }
    }

    @Test
    fun itSaysWhatARestoreNeeds() {
        page()
        val notes = listOf(
            BotLeftOpenNote("archived", "sam-laptop", 30) to words(R.string.bot_thr_note_archived, 30, "sam-laptop"),
            BotLeftOpenNote("archive_partial") to words(R.string.bot_thr_note_archive_partial),
            BotLeftOpenNote("enclave_ends", "build") to words(R.string.bot_thr_note_enclave_ends, "build"),
            BotLeftOpenNote("stays_open", "api first") to words(R.string.bot_thr_note_stays_open, "api first"),
        )
        compose.runOnIdle { review = review.copy(notes = notes.map { it.first }) }
        compose.waitForIdle()
        for ((_, said) in notes) compose.onNodeWithText(said).assertExists()
    }
}
