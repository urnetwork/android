package com.bringyour.network.ui.burner.allowed

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.compose.ComposeActions
import com.bringyour.network.ui.burner.compose.ComposeAllowAsk
import com.bringyour.network.ui.burner.compose.ComposeAllowing
import com.bringyour.network.ui.burner.compose.ComposeFrame
import com.bringyour.network.ui.burner.compose.ComposeSent
import com.bringyour.network.ui.burner.compose.ComposeTexts
import com.bringyour.network.ui.burner.compose.ComposeUi
import com.bringyour.network.ui.burner.compose.SentDomain
import com.bringyour.network.ui.burner.records.RecordsActions
import com.bringyour.network.ui.burner.records.RecordsFrame
import com.bringyour.network.ui.burner.records.RecordsUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Mail to a domain whose server can't be authenticated: allowed for some days, by the person alone. What stands is the sdk's word. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class MailAllowedTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val empty = PageRead(KitShown(KitBody.Empty))
    private val name = pageAddress("post.example")
    private val shown = AllowedDomain("post.example", canAllow = true)
    private val asked = mutableListOf<String>()
    private var allowing by mutableStateOf(ComposeAllowing(MailAllowedUi(empty)))
    private var allowed by mutableStateOf(MailAllowedUi(empty))

    private val message = ComposeUi(
        kind = Sdk.SidecarMailComposeNew,
        state = Sdk.SidecarMailComposeStateSent,
        read = content,
        sent = ComposeSent(
            Sdk.SidecarMailOutboxProblem, from = "sam@net.example", subject = "The flat", read = content,
            domains = listOf(
                SentDomain("post.example", listOf("lee@post.example"), Sdk.SidecarMailOutcomeTlsRefused, canAllow = true),
                // refused for another reason: nobody may allow it
                SentDomain("other.example", listOf("kim@other.example"), Sdk.SidecarMailOutcomeTlsRefused),
            ),
        ),
    )

    private fun words(id: Int, vararg args: Any) = application.getString(id, *args)
    private fun count(id: Int, vararg args: Any) = compose.onAllNodesWithText(words(id, *args), substring = true).fetchSemanticsNodes().size
    private fun yes() = compose.onNode(hasText(words(R.string.burner_allow_domain, name)) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun showMessage() = compose.setContent {
        URNetworkTheme {
            ComposeFrame(message, ComposeTexts(), SidecarHostState.Online, object : ComposeActions {
                override fun askAllow(domain: String) {
                    asked += "ask $domain"
                    allowing = allowing.copy(domain = domain, ui = allowing.ui?.copy(shown = shown.takeIf { domain.isNotEmpty() }))
                }

                override fun setAllowDays(days: Long) {
                    allowing = allowing.copy(days = days)
                }

                override fun allow(domain: String, days: Long) {
                    asked += "allow $domain $days"
                }

                override fun allowEndMillis(days: Long) = days

                override fun sendToAllowed(domain: String) {
                    asked += "write $domain"
                }
            }, onBack = {}, allowing = allowing)
        }
    }

    private fun showSettings() = compose.setContent {
        URNetworkTheme {
            RecordsFrame(RecordsUi(empty, mailState = Sdk.SidecarNetworkMailOn), SidecarHostState.Online, object : RecordsActions {
                override fun endAllowed(domain: String) {
                    asked += "end $domain"
                }

                override fun refreshAllowed() {
                    asked += "again"
                }
            }, onBack = {}, allowed = allowed)
        }
    }

    @Test
    fun onlyADomainThatMayBeAllowedHasTheButtonAndItAsksForHowLong() {
        showMessage()
        assertEquals(1, count(R.string.burner_allow_domain, name))
        assertEquals(0, count(R.string.burner_allow_domain, pageAddress("other.example")))
        compose.onNodeWithText(words(R.string.burner_allow_domain, name)).performClick()
        assertEquals(1, count(R.string.burner_allow_domain_body, name))
        assertEquals(listOf("ask post.example"), asked)
        // a week is marked
        yes().performClick()
        compose.onNodeWithText("30 days").performClick()
        yes().performClick()
        assertEquals(listOf("ask post.example", "allow post.example 7", "allow post.example 30"), asked)
    }

    @Test
    fun theApprovalIsWaitedForAndTheSamePressMakesTheChoice() {
        allowing = ComposeAllowing(MailAllowedUi(empty, shown = shown.copy(canAllow = false, task = MailTask(Sdk.SidecarMailTaskRunning))), "post.example", days = 30)
        showMessage()
        yes().assertIsNotEnabled()
        compose.runOnIdle { allowing = allowing.copy(ui = MailAllowedUi(empty, shown = shown.copy(task = MailTask(Sdk.SidecarMailTaskWaiting)))) }
        assertEquals(1, count(R.string.waiting_for_approval))
        yes().assertIsEnabled().performClick()
        // the days stay the ones that were approved
        assertEquals(listOf("allow post.example 30"), asked)
        // the sheet goes once it is allowed, and the message is written to that domain again
        compose.runOnIdle { allowing = allowing.copy(ui = MailAllowedUi(content, listOf(shown.copy(allowed = true, endMillis = 9)))) }
        compose.waitForIdle()
        assertEquals(0, count(R.string.burner_allow_domain_body, name))
        compose.onNodeWithText(words(R.string.burner_allow_domain_write, name)).performClick()
        assertEquals(listOf("allow post.example 30", "ask ", "write post.example"), asked)
    }

    @Test
    fun whyItWasNotAllowedIsSaidAndNothingElse() {
        allowing = ComposeAllowing(MailAllowedUi(empty, shown = shown.copy(task = MailTask(Sdk.SidecarMailTaskRefused, Sdk.SidecarMailErrorAllowedFull))), "post.example")
        showMessage()
        assertEquals(1, count(R.string.burner_allowed_full))
        compose.runOnIdle { allowing = allowing.copy(ui = MailAllowedUi(empty, shown = shown.copy(task = MailTask(Sdk.SidecarMailTaskUnknown)))) }
        assertEquals(1, count(R.string.burner_group_write_unknown))
        // a page that may not be read offers no choice
        compose.runOnIdle { allowing = allowing.copy(ui = MailAllowedUi(PageRead(KitShown(KitBody.Failed)))) }
        assertEquals(0, count(R.string.burner_allow_domain_body, name))
        assertEquals(1, count(R.string.load_failed))
    }

    @Test
    fun theSettingsListThemAndEndOneWithoutAQuestion() {
        showSettings()
        // none, or no answer yet
        assertEquals(0, count(R.string.burner_allowed_domains))
        compose.runOnIdle { allowed = MailAllowedUi(PageRead(KitShown(KitBody.Skeleton))) }
        assertEquals(0, count(R.string.burner_allowed_domains))
        compose.runOnIdle {
            allowed = MailAllowedUi(content, listOf(AllowedDomain("post.example", allowed = true, canEnd = true)))
        }
        // one from the command line has no end
        assertEquals(1, count(R.string.burner_allowed_no_end))
        assertEquals(1, count(R.string.burner_allowed_domains_note))
        compose.onNodeWithText(words(R.string.burner_allowed_end)).performClick()
        assertEquals(listOf("end post.example"), asked)
    }

    @Test
    fun aListThatCouldNotBeReadIsNotToldAsNone() {
        allowed = MailAllowedUi(PageRead(KitShown(KitBody.Failed, retry = true)))
        showSettings()
        assertEquals(1, count(R.string.burner_allowed_domains))
        assertEquals(1, count(R.string.load_failed))
        assertEquals(0, count(R.string.burner_allowed_domains_note))
    }

    @Test
    fun noDomainStandsInALog() {
        val ui = MailAllowedUi(content, listOf(shown), shown)
        for (said in listOf(ui.toString(), ComposeAllowing(ui, "post.example").toString())) assertFalse(said, said.contains("post.example"))
    }

    // the days outlive the sheet, for the way to the approval, and are never those of another domain
    @Test
    fun theDaysAreThoseOfOneDomain() {
        val asking = ComposeAllowAsk()
        asking.about("post.example")
        assertEquals(Sdk.SidecarMailAllowWeek, asking.days)
        asking.days = Sdk.SidecarMailAllowMonth
        asking.about("")
        asking.about("post.example")
        assertEquals(Sdk.SidecarMailAllowMonth, asking.days)
        asking.about("")
        asking.about("mail.example")
        assertEquals(Sdk.SidecarMailAllowWeek, asking.days)
    }
}
