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
            hasReports = true, reports = true, reportsWait = true, canSetReports = true,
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
        text(R.string.burner_spam_report_tap).assertExists()
        // the switches are where the network's mail comes in
        show(ui.copy(hasReports = false))
        text(R.string.burner_spam_report_notice).assertDoesNotExist()
        text(R.string.burner_spam_report_tap).assertDoesNotExist()
        row(words(R.string.burner_spam_report)).assertDoesNotExist()
    }

    private var notice by mutableStateOf(MailNotice(7, Sdk.SidecarMailChangeSpam, "", canUndo = true, asksReport = true, reportTo = Sdk.SidecarMailReportToUrnetwork))

    private fun openNotice() = compose.setContent {
        URNetworkTheme {
            MailNoticeBar(
                notice, onUndo = { said += "undo $it" }, onDismiss = { said += "gone $it" },
                onReport = { number, yes -> said += "report $number $yes" }, onApproval = { said += "approval $it" },
            )
        }
    }

    private fun show(next: MailNotice) {
        compose.runOnIdle { notice = next }
        compose.waitForIdle()
    }

    /** Before the first report the person reads what one sends. Closing the question answers nothing, and the notice with its undo stays till then. */
    @Test
    fun theFirstReportIsAskedFor() {
        openNotice()
        compose.mainClock.advanceTimeBy(60_000)
        assertEquals(emptyList<String>(), said)
        text(R.string.burner_spam_report_notice).assertExists()
        text(R.string.burner_done_spam).assertExists()
        row(words(R.string.burner_spam_report_no)).performClick()
        assertEquals(listOf("report 7 false"), said)
        // it is drawn without the question before its time runs
        show(notice.copy(asksReport = false))
        assertEquals(listOf("report 7 false"), said)
        compose.mainClock.advanceTimeBy(60_000)
        compose.runOnIdle { assertEquals(listOf("report 7 false", "gone 7"), said) }
    }

    /** After that a report is one tap beside the undo, and the notice says what became of it. */
    @Test
    fun aReportIsATapAndSaysWhatBecameOfIt() {
        notice = notice.copy(reportNoticeSeen = true)
        openNotice()
        text(R.string.burner_spam_report_notice).assertDoesNotExist()
        row(words(R.string.burner_spam_report_yes)).performClick()
        assertEquals(listOf("report 7 true"), said)
        show(notice.copy(asksReport = false, canUndo = false, reportState = Sdk.SidecarMailReportSending))
        text(R.string.burner_spam_report_sending).assertExists()
        // it stays while the report goes out
        compose.mainClock.advanceTimeBy(60_000)
        assertEquals(1, said.size)
        show(notice.copy(asksReport = true, canUndo = true, reportState = Sdk.SidecarMailReportFailed))
        text(R.string.burner_spam_report_failed).assertExists()
        row(words(R.string.burner_spam_report_yes)).assertExists()
        show(notice.copy(asksReport = false, reportState = Sdk.SidecarMailReportWaiting, reportApprovalId = "a1"))
        text(R.string.burner_spam_report_waiting).assertExists()
        row(words(R.string.bot_thr_review)).performClick()
        assertEquals("approval a1", said.last())
        show(notice.copy(reportState = Sdk.SidecarMailReportSent, canUndo = false))
        text(R.string.burner_spam_reported).assertExists()
        compose.mainClock.advanceTimeBy(60_000)
        compose.runOnIdle { assertEquals("gone 7", said.last()) }
    }

    /** Report on a message in Spam waits for who it would tell, and says nothing of a change. */
    @Test
    fun aReportFromTheMenuWaitsForItsAnswer() {
        notice = MailNotice(8, Sdk.SidecarMailActReport, Sdk.SidecarMailNoticeDone)
        openNotice()
        compose.mainClock.advanceTimeBy(60_000)
        compose.runOnIdle { assertEquals(emptyList<String>(), said) }
        show(notice.copy(asksReport = true, reportTo = Sdk.SidecarMailReportToProvider))
        text(R.string.burner_spam_report_ask_provider).assertExists()
        show(notice.copy(asksReport = false, reportState = Sdk.SidecarMailReportNobody))
        text(R.string.burner_spam_report_nobody).assertExists()
    }
}
