package com.bringyour.network.ui.settings.automaticapprovals

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.approvals.ApprovalNote
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Automatic approvals over what it asked its controller for. What the check may approve is the core's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h1600dp")
class AutoApprovalsFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val opened = AutoApproved(
        "1", Sdk.SidecarAutoApprovalApproved, Sdk.SidecarAutoApprovalKindAddress, "example.com", "fetch_unlisted_url", 1_740_996_000_000, "Desktop", "Example check",
        canMark = true,
    )
    private val left = AutoApproved(
        "2", Sdk.SidecarAutoApprovalAsked, Sdk.SidecarAutoApprovalKindCalendar, "Work", "calendar_write", 1_740_995_000_000,
        reasons = listOf(ApprovalNote("It may hold an instruction."), ApprovalNote("It is new.")),
    )
    private var ui by mutableStateOf(page())
    private val asked = mutableListOf<String>()

    private val actions = object : AutoApprovalsActions {
        override fun choose(modeId: String) = say("mode $modeId")
        override fun getCheck() = say("get")
        override fun cancelGetCheck() = say("cancel get")
        override fun mark(key: String) = say("mark $key")
        override fun dismissNotice() = say("dismiss")
    }

    private fun say(what: String) {
        asked += what
    }

    private fun page(check: SafetyCheckUi = SafetyCheckUi(), modeId: String = Sdk.SidecarAutoApprovalAsk, rows: List<AutoApproved> = listOf(opened, left)) = AutoApprovalsUi(
        read = content, modeId = modeId, autoOffered = true, canChange = true, check = check, historyRead = content, history = KitWindow(rows, KitNewest.First),
    )

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        compose.setContent { URNetworkTheme { AutoApprovalsFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
    }

    private fun show(next: AutoApprovalsUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())
    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked) }

    @Test
    fun theCheckIsSaidBeforeAModeIsChosen() {
        // nothing is said of it while it isn't known
        button(R.string.auto_approvals_check_get).assertDoesNotExist()
        show(page(SafetyCheckUi(Sdk.SidecarSafetyCheckNeeded, byteCount = 300_000_000, canGet = true)))
        button(R.string.auto_approvals_check_get).assertIsDisplayed().performClick()
        show(page(SafetyCheckUi(Sdk.SidecarSafetyCheckGetting, byteCount = 300_000_000, doneByteCount = 100_000_000, canCancel = true)))
        button(R.string.auto_approvals_check_get).assertDoesNotExist()
        button(R.string.cancel).performClick()
        show(page(SafetyCheckUi(Sdk.SidecarSafetyCheckFailed, Sdk.SidecarSafetyCheckReasonSpace, canGet = true)))
        compose.onNodeWithText(words(R.string.auto_approvals_check_reason_space)).assertIsDisplayed()
        button(R.string.try_again).performClick()
        show(page(SafetyCheckUi(Sdk.SidecarSafetyCheckReady, modelName = "Example check", publisherName = "Example Labs", licenseName = "MIT")))
        compose.onNodeWithText(words(R.string.auto_approvals_check_ready)).assertIsDisplayed()
        compose.onNodeWithText("Example Labs", substring = true).assertIsDisplayed()
        assertAsked("get", "cancel get", "get")
    }

    /** The choice is the person's, for all of their devices: one that can't check says so and takes nothing away. */
    @Test
    fun aPhoneWithoutTheCheckStillTakesTheChoice() {
        val none = SafetyCheckUi(Sdk.SidecarSafetyCheckNone, Sdk.SidecarSafetyCheckReasonMemory)
        show(page(none))
        compose.onNodeWithText(words(R.string.auto_approvals_check_none)).assertIsDisplayed()
        compose.onNodeWithText(words(R.string.auto_approvals_check_reason_memory)).assertIsDisplayed()
        compose.onNodeWithText(words(R.string.auto_approvals_check_other_devices)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.auto)).performClick()
        assertAsked("mode auto")
        show(page(none, Sdk.SidecarAutoApprovalAuto))
        compose.onNodeWithText(words(R.string.auto_approvals_check_other_devices)).assertIsDisplayed()
    }

    @Test
    fun everyReasonOfAPhoneHasItsWordsAndABrowsersHasNone() {
        for (reason in listOf("memory", "device", "no_approvals", "off", "offline", "space", "changed", "absent", "engine")) {
            assertNotNull(reason, safetyCheckReason(reason))
        }
        assertNull(safetyCheckReason(Sdk.SidecarSafetyCheckReasonNone))
        assertNull(safetyCheckReason(Sdk.SidecarSafetyCheckReasonBrowser))
        // a newer sdk's
        assertNull(safetyCheckReason("made_up"))
    }

    @Test
    fun whatWasApprovedAndWhatWasLeftAreToldApart() {
        show(page().copy(todayCount = 3, todayAskedCount = -1))
        compose.onNodeWithText(words(R.string.auto_approvals_today_approved, 3)).performScrollTo().assertIsDisplayed()
        show(page().copy(todayCount = 3, todayAskedCount = 0))
        compose.onNodeWithText(words(R.string.auto_approvals_today_asked, 0), substring = true).assertExists()
        compose.onNodeWithText("Opened an address on", substring = true).assertExists()
        compose.onNodeWithText("Asked you: change events in Work", substring = true).assertExists()
        // the first reason in the list, all of them on its own page
        compose.onNodeWithText("It may hold an instruction.", substring = true).assertExists()
        compose.onAllNodesWithText("It is new.", substring = true).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        compose.onNodeWithText("Asked you: change events in Work", substring = true).performClick()
        compose.onNodeWithText("It is new.", substring = true).assertExists()
        button(R.string.auto_approvals_mark).assertDoesNotExist()
        // a record that doesn't say where it went
        show(page(rows = listOf(opened.copy(place = ""), left.copy(kindId = Sdk.SidecarAutoApprovalKindUnknown))))
        compose.onNodeWithText(words(R.string.auto_approvals_asked_other)).assertExists()
    }

    @Test
    fun anApprovedOneCanBeMarkedOnItsPage() {
        compose.onNodeWithText("Opened an address on", substring = true).performClick()
        compose.onNodeWithText(words(R.string.auto_approvals_mark_detail)).assertIsDisplayed()
        button(R.string.auto_approvals_mark).performClick()
        assertAsked("mark 1")
        show(page().copy(noticeId = Sdk.SidecarAutoApprovalsNoticeMarkFailed))
        compose.onNodeWithText(words(R.string.auto_approvals_mark_failed)).assertIsDisplayed()
        // saved: there is no way back but approving such a request
        show(page(rows = listOf(opened.copy(canMark = false, markedAtMillis = 1_740_996_100_000), left)))
        compose.onNodeWithText(words(R.string.auto_approvals_marked)).assertIsDisplayed()
        button(R.string.auto_approvals_mark).assertDoesNotExist()
    }
}
