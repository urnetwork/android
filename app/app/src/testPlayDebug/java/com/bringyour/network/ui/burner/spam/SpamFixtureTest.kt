package com.bringyour.network.ui.burner.spam

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.mail.MailNotice
import com.bringyour.network.ui.burner.mail.MailNoticeBar
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Mail tools > Spam (B18) and the first report (B20), over made-up state: no mail goes to a model and no report to URnetwork unasked. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h2400dp")
class SpamFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val said = mutableListOf<String>()
    private val actions = object : SpamActions {
        override fun choose(id: String) { said += "choose $id" }
        override fun setReports(on: Boolean) { said += "reports $on" }
        override fun setProviderReports(on: Boolean) { said += "provider $on" }
        override fun clearError() { said += "clear" }
    }
    private var ui by mutableStateOf(
        SpamUi(
            read = PageRead(kitShown("content", "", false)),
            choices = listOf(
                SpamChoice(Sdk.SidecarMailSpamModelNone, Sdk.SidecarMailSpamKindFilter, selected = true, canChoose = true),
                // on a phone that can't run one it can still be chosen, for the person's other devices
                SpamChoice(Sdk.SidecarMailSpamModelDevice, Sdk.SidecarMailSpamKindDevice, canChoose = true, notHereId = Sdk.SidecarMailSpamNoModel),
                SpamChoice("sealed-1", Sdk.SidecarMailSpamKindSealed, "Tern Large", canChoose = true),
                SpamChoice("open-1", Sdk.SidecarMailSpamKindProvider, "Heron", "Example AI", canChoose = false),
            ),
            reports = true, reportsWait = true, canSetReports = true,
        ),
    )

    private fun words(id: Int, vararg args: Any) = application.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = compose.onNodeWithText(words(id, *args), substring = true)
    private fun row(words: String) = compose.onNode(hasText(words) and hasClickAction())
    private fun show(next: SpamUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun open() = compose.setContent { URNetworkTheme { SpamFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }

    @Test
    fun onlyAModelElsewhereIsAskedAbout() {
        open()
        row(words(R.string.burner_spam_model_filter)).performClick()
        text(R.string.burner_spam_why_no_model).assertExists()
        row(words(R.string.burner_spam_model_device)).performClick()
        assertEquals(listOf("choose ", "choose device"), said)
        row("Tern Large").performClick()
        assertEquals(2, said.size)
        text(R.string.burner_spam_model_ask_line).assertExists()
        compose.onNode(hasText(words(R.string.burner_spam_model_use)) and hasAnyAncestor(isDialog())).performClick()
        assertEquals("choose sealed-1", said.last())
        text(R.string.burner_spam_model_provider_line, "Example AI").assertExists()
        row("Heron").assertIsNotEnabled()
    }

    @Test
    fun aModelThatWasRefusedSaysWhyUnderItself() {
        ui = ui.copy(refusedModelId = "sealed-1", refusedId = Sdk.SidecarMailSpamNoBalance, errorId = Sdk.SidecarMailSpamErrorOffline)
        open()
        compose.onNode(hasText(words(R.string.burner_spam_why_no_balance), substring = true) and hasText("Tern Large")).assertExists()
        text(R.string.burner_spam_offline).assertExists()
        row(words(R.string.got_it)).performClick()
        assertEquals(listOf("clear"), said)
        assertEquals(null, spamWhy(""))
        assertEquals(R.string.burner_spam_why_not_reached, spamWhy("made_up"))
    }

    @Test
    fun aReportWaitsUntilWhatItSendsWasRead() {
        open()
        text(R.string.burner_spam_report_notice).assertExists()
        text(R.string.burner_spam_report_wait).assertExists()
        row(words(R.string.burner_spam_report)).assertIsOn()
        row(words(R.string.burner_spam_report_agree)).performScrollTo().performClick()
        row(words(R.string.burner_spam_report_provider)).performClick()
        assertEquals(listOf("reports true", "provider true"), said)
        show(ui.copy(reportsWait = false, canSetReports = false))
        text(R.string.burner_spam_report_wait).assertDoesNotExist()
        row(words(R.string.burner_spam_report_agree)).assertDoesNotExist()
        // what a report sends stays to be read
        text(R.string.burner_spam_report_notice).assertExists()
        row(words(R.string.burner_spam_report)).assertIsNotEnabled()
        row(words(R.string.burner_spam_report_provider)).assertIsNotEnabled()
    }

    /** The first spam that would be reported asks. Closing the question answers nothing, and the notice with its undo stays till then. */
    @Test
    fun theFirstReportIsAskedFor() {
        var notice by mutableStateOf(MailNotice(7, Sdk.SidecarMailChangeSpam, "", canUndo = true, asksReport = true))
        compose.setContent {
            URNetworkTheme {
                MailNoticeBar(notice, onUndo = { said += "undo $it" }, onDismiss = { said += "gone $it" }, onReport = { number, yes -> said += "report $number $yes" })
            }
        }
        compose.mainClock.advanceTimeBy(60_000)
        assertEquals(emptyList<String>(), said)
        text(R.string.burner_spam_report_notice).assertExists()
        text(R.string.burner_done_spam).assertExists()
        row(words(R.string.burner_spam_report_no)).performClick()
        assertEquals(listOf("report 7 false"), said)
        compose.runOnIdle { notice = notice.copy(asksReport = false) }
        compose.mainClock.advanceTimeBy(60_000)
        compose.runOnIdle { assertEquals(listOf("report 7 false", "gone 7"), said) }
    }
}
