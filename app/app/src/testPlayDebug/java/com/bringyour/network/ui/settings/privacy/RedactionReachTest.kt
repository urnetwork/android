package com.bringyour.network.ui.settings.privacy

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a redaction reaches and what it doesn't, before and after it (T39), and a private value that was not confirmed (T42). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RedactionReachTest {
    @get:Rule
    val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        URNetworkTheme { Column(Modifier.verticalScroll(rememberScrollState())) { content() } }
    }

    private fun said(text: String) = compose.onNodeWithText(text, substring = true)

    @Test
    fun previewNamesTheMemoryThreadsAndOtherRecordsThatHoldTheValue() {
        val preview = mutableStateOf(PrivacyPreview(3, 0, 0, complete = true))
        show { PrivacyPreviewDialog(PrivacyUi(), preview.value, onDecide = {}) }
        said(app.getString(R.string.private_counts, 3, 0, 0)).assertExists()
        said(app.getString(R.string.private_counts_more, 0, 0, 0)).assertDoesNotExist()
        for ((notes, threads, others) in listOf(Triple(2L, 0L, 0L), Triple(0L, 1L, 0L), Triple(0L, 0L, 4L))) {
            compose.runOnIdle { preview.value = PrivacyPreview(3, 0, 0, complete = true, noteCount = notes, threadCount = threads, otherCount = others) }
            said(app.getString(R.string.private_counts_more, notes, threads, others)).assertExists()
        }
    }

    @Test
    fun aRedactionNamesThePlacesNoProgramReachesAndWhoWasSentTheValue() {
        val ui = mutableStateOf(PrivacyUi())
        show { privacyNotices(ui.value).forEach { Text(it) } }
        val unreached = app.getString(R.string.private_unreached)
        said(unreached).assertDoesNotExist()
        compose.runOnIdle {
            ui.value = PrivacyUi(unreached = true, copies = listOf(PriorCopy(listOf("Example provider", "example-model"), 0, rotate = true)))
        }
        said(unreached).assertExists()
        said("Example provider · example-model").assertExists()
        said(app.getString(R.string.private_sent)).assertExists()
    }

    /** With no question left in the run, its card still says who has the value. */
    @Test
    fun theRunSaysWhoWasSentWhatWasJustRedacted() {
        val ui = mutableStateOf(PrivacyUi(copies = listOf(PriorCopy(listOf("Example provider"), 0, rotate = false))))
        show { RunPrivacyCard(ui.value, "run", "fix-login", { _, _, _ -> }, openPrivacy = null) }
        said("Example provider").assertExists()
        said("fix-login").assertDoesNotExist()
        compose.runOnIdle { ui.value = ui.value.copy(entries = listOf(PrivacyEntry("1", 0, canKeep = true))) }
        said("Example provider").assertExists()
        said("fix-login").assertExists()
    }

    @Test
    fun anUnconfirmedSubmitSaysThatNothingWasSent() {
        val prompt = mutableStateOf(PrivatePrompt(1, answer = "unavailable", agent = "Fixture", call = "POST", destination = "https://example.invalid"))
        show { Column { PrivateInputForm(prompt.value, onSubmit = {}, onCancel = {}) } }
        val notice = app.getString(R.string.private_unverified)
        said(notice).assertDoesNotExist()
        compose.runOnIdle { prompt.value = prompt.value.copy(unverified = true) }
        said(notice).assertExists()
        said("example.invalid").assertExists()
    }
}
