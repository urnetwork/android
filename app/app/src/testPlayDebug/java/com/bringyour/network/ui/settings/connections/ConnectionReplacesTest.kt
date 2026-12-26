package com.bringyour.network.ui.settings.connections

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.devices.OtherDevice
import com.bringyour.network.ui.settings.devices.OtherDevicesActions
import com.bringyour.network.ui.settings.devices.OtherDevicesFrame
import com.bringyour.network.ui.settings.devices.OtherDevicesUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What removed devices could still sign in to, over made-up state. What has ended and what has not is the sdk's word alone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class ConnectionReplacesTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val empty = PageRead(KitShown(KitBody.Empty))
    private val account = ConnectionReplace(
        "c1", Sdk.SidecarReplaceConnection, "Work", serviceId = "google", serviceName = "Google", accountName = "me@example.com",
        deviceNames = listOf("Old phone"), held = true, canReplace = true,
    )
    private val calendar = ConnectionReplace(
        "k1", Sdk.SidecarReplaceCalendar, "Family", formId = Sdk.SidecarCalendarFormCaldav, host = "caldav.example.com", reachId = Sdk.SidecarCalendarReachOther,
    )
    private val none = ConnectionsUi(
        content, KitWindow(listOf(Connection("c1", "Work", "google", "Google", "me@example.com", Sdk.SidecarConnectionActive)), KitNewest.First),
        canConnect = true, servicesRead = empty,
    )
    private var ui by mutableStateOf(none)
    private val asked = mutableListOf<String>()

    private val actions = object : ConnectionsActions {
        override fun replace(replace: ConnectionReplace) {
            asked += "replace ${replace.key}"
        }

        override fun dismissReplace(replace: ConnectionReplace) {
            asked += "dismiss ${replace.key}"
        }

        override fun setCalendarAgain(replace: ConnectionReplace) {
            asked += "again ${replace.key}"
        }

        override fun dismissNotice() {
            asked += "close"
        }

        override fun openPage(url: String) {
            asked += url
        }

        override fun cancelSignIn() {
            asked += "cancel"
        }
    }

    private fun words(id: Int, vararg args: Any) = application.getString(id, *args)
    private fun has(id: Int, vararg args: Any) = compose.onAllNodesWithText(words(id, *args), substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun inQuestion(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun show(vararg replaces: ConnectionReplace) {
        ui = none.copy(replaces = ReplacesUi(if (replaces.isEmpty()) empty else content, replaces.toList()))
        compose.setContent { URNetworkTheme { ConnectionsFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
    }

    /** The first row of that name is what is to be replaced: it stands over the connection itself. */
    private fun open(name: String) = compose.onAllNodesWithText(name)[0].performClick()

    @Test
    fun withNothingToReplaceThePageSaysNothingOfIt() {
        show()
        assertEquals(false, has(R.string.removed_access_title))
        // no answer yet, and an sdk that doesn't tell
        for (replaces in listOf(ReplacesUi(PageRead(KitShown(KitBody.Skeleton))), null)) {
            compose.runOnIdle { ui = none.copy(replaces = replaces) }
            compose.waitForIdle()
            assertEquals(false, has(R.string.removed_access_title))
            assertEquals(false, has(R.string.removed_access_failed))
        }
    }

    @Test
    fun whatCouldNotBeReadIsNotToldAsNothing() {
        show()
        for (body in listOf(KitBody.Failed, KitBody.Unavailable)) {
            compose.runOnIdle { ui = none.copy(replaces = ReplacesUi(PageRead(KitShown(body)))) }
            compose.waitForIdle()
            assertEquals(true, has(R.string.removed_access_failed))
        }
        // the page has no answer of its own: that is said once, and what is known of these stands
        val failed = PageRead(KitShown(KitBody.Failed))
        compose.runOnIdle { ui = none.copy(read = failed, replaces = ReplacesUi(failed)) }
        compose.waitForIdle()
        assertEquals(false, has(R.string.removed_access_title))
        compose.runOnIdle { ui = none.copy(read = failed, replaces = ReplacesUi(content, listOf(account))) }
        compose.waitForIdle()
        assertEquals(true, has(R.string.removed_access_title))
    }

    @Test
    fun replaceAsksFirstAndSaysThatItEndsEverySignIn() {
        show(account)
        open("Work")
        assertEquals(true, has(R.string.removed_access_held))
        assertEquals(true, has(R.string.plans_replace_body, "Google"))
        compose.onNodeWithText(words(R.string.plans_replace)).performClick()
        assertEquals(emptyList<String>(), asked)
        // said in the page and in its question
        assertEquals(true, has(R.string.plans_replace_title, "Google"))
        assertEquals(2, compose.onAllNodesWithText(words(R.string.plans_replace_body, "Google")).fetchSemanticsNodes().size)
        inQuestion(R.string.cancel).performClick()
        assertEquals(emptyList<String>(), asked)
        compose.onNodeWithText(words(R.string.plans_replace)).performClick()
        inQuestion(R.string.plans_replace).performClick()
        assertEquals(listOf("replace c1"), asked)
        // back leaves the sign-in that runs
        compose.runOnIdle { ui = ui.copy(actId = Sdk.SidecarConnectionActReplace, actKey = "c1") }
        compose.onNodeWithText(words(R.string.removed_access_dismiss)).assertIsNotEnabled()
    }

    @Test
    fun aServiceThatEndsNoSingleSignInIsSeenToAtItsPageFirst() {
        show(account.copy(keepsOld = true, pageUrl = "https://service.example/apps", held = false, renewed = true, lostOrStolen = true))
        open("Work")
        for (id in listOf(R.string.removed_access_maybe, R.string.removed_access_renewed, R.string.other_device_gone)) assertEquals(true, has(id))
        assertEquals(true, has(R.string.removed_access_page_first, "Google"))
        assertEquals(false, has(R.string.plans_replace_body, "Google"))
        compose.onNodeWithText(words(R.string.connections_provider_page)).performClick()
        compose.onNodeWithText(words(R.string.plans_replace)).performClick()
        assertEquals(2, compose.onAllNodesWithText(words(R.string.removed_access_page_first, "Google")).fetchSemanticsNodes().size)
        assertEquals(listOf("https://service.example/apps"), asked)
    }

    /** A person's own service can end no sign-in and name no page: nothing says that Replace ends the old one. */
    @Test
    fun aServiceWithoutAPageStillSaysThatItEndsNoSignIn() {
        show(account.copy(keepsOld = true))
        open("Work")
        assertEquals(true, has(R.string.removed_access_page_first, "Google"))
        assertEquals(false, has(R.string.plans_replace_body, "Google"))
        compose.onNodeWithText(words(R.string.connections_provider_page)).assertDoesNotExist()
    }

    @Test
    fun whereThisDeviceCannotSignInAnotherOneReplacesIt() {
        show(account.copy(canReplace = false))
        open("Work")
        assertEquals(true, has(R.string.removed_access_elsewhere))
        compose.onNodeWithText(words(R.string.plans_replace)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.removed_access_dismiss)).assertExists()
    }

    @Test
    fun aCalendarIsEndedAtItsProviderAndNeverHere() {
        show(calendar)
        open("Family")
        assertEquals(true, has(R.string.calendar_add_reach_other))
        assertEquals(true, has(R.string.removed_access_calendar_again))
        assertEquals(true, has(R.string.remote_harnesses_unnamed))
        compose.onNodeWithText(words(R.string.plans_replace)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.calendar_row_set_again)).performClick()
        assertEquals(listOf("again k1"), asked)
        compose.runOnIdle {
            ui = ui.copy(replaces = ReplacesUi(content, listOf(calendar.copy(formId = Sdk.SidecarCalendarFormIcs, reachId = "", gone = true))))
        }
        compose.waitForIdle()
        assertEquals(true, has(R.string.removed_access_calendar_address))
        assertEquals(true, has(R.string.removed_access_gone))
        assertEquals(false, has(R.string.removed_access_calendar_again))
        assertEquals(false, has(R.string.calendar_add_reach_other))
        // nothing is linked that could be set up again
        compose.onNodeWithText(words(R.string.calendar_row_set_again)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.removed_access_dismiss)).assertExists()
    }

    @Test
    fun whatThisAppDoesNotKnowCanOnlyBeTakenOffTheList() {
        show(account.copy(kindId = "another"))
        open("Work")
        assertEquals(true, has(R.string.removed_access_held))
        for (id in listOf(R.string.plans_replace, R.string.calendar_row_set_again)) compose.onNodeWithText(words(id)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.removed_access_dismiss)).assertExists()
        compose.runOnIdle { ui = ui.copy(replaces = ReplacesUi(content, listOf(account.copy(kindId = Sdk.SidecarReplaceCalendar, formId = "another")))) }
        compose.onNodeWithText(words(R.string.calendar_row_set_again)).assertDoesNotExist()
    }

    @Test
    fun takingItOffTheListIsThePersonsOwnWord() {
        show(calendar)
        open("Family")
        compose.onNodeWithText(words(R.string.removed_access_dismiss)).performClick()
        assertEquals(true, has(R.string.removed_access_dismiss_body))
        inQuestion(R.string.cancel).performClick()
        assertEquals(emptyList<String>(), asked)
        compose.onNodeWithText(words(R.string.removed_access_dismiss)).performClick()
        inQuestion(R.string.removed_access_dismiss).performClick()
        assertEquals(listOf("dismiss k1"), asked)
        // it left the list, and so its page
        compose.runOnIdle { ui = ui.copy(replaces = ReplacesUi(empty)) }
        compose.waitForIdle()
        assertEquals(true, has(R.string.settings_connected_services))
    }

    @Test
    fun theNoticesSayThatTheOldOneEndedOnlyWhereItDid() {
        show()
        val said = mapOf(
            Sdk.SidecarConnectionNoticeReplaced to R.string.removed_access_replaced,
            Sdk.SidecarConnectionNoticeReplacedOldStands to R.string.removed_access_replaced_old_stands,
            Sdk.SidecarConnectionNoticeReplaceUnfinished to R.string.removed_access_replace_unfinished,
        )
        for (noticeId in said.keys) {
            compose.runOnIdle { ui = none.copy(noticeId = noticeId, noticeName = "Work") }
            compose.waitForIdle()
            for ((other, words) in said) assertEquals("$noticeId $other", other == noticeId, has(words, "Work"))
        }
        compose.onNodeWithText(words(R.string.dismiss)).performClick()
        assertEquals(listOf("close"), asked)
        // what the service didn't confirm is not told as ended
        compose.runOnIdle { ui = none.copy(noticeId = Sdk.SidecarConnectionNoticeRefused, noticeName = "Work", noticeErrorId = Sdk.SidecarConnectionErrorNotRevoked) }
        compose.waitForIdle()
        assertEquals(true, has(R.string.removed_access_not_ended))
        compose.runOnIdle { ui = none.copy(noticeId = Sdk.SidecarConnectionNoticeReplaceUnfinished, noticeName = "Work") }
        // with the reason beside it, and never a refusal alone
        compose.runOnIdle { ui = ui.copy(noticeErrorId = Sdk.SidecarConnectionErrorExpired) }
        compose.waitForIdle()
        assertEquals(true, has(R.string.removed_access_replace_unfinished, "Work"))
        assertEquals(true, has(R.string.connections_expired))
    }

    @Test
    fun otherDevicesLeadsToThem() {
        val opened = mutableListOf<String>()
        val device = OtherDevice("d1", "Old phone", Sdk.SidecarDeviceLive, addedAtMillis = 0, canRevoke = true)
        var devices by mutableStateOf(OtherDevicesUi(content, KitWindow(listOf(device), KitNewest.First), replaces = ReplacesUi(empty)))
        compose.setContent {
            URNetworkTheme {
                OtherDevicesFrame(devices, SidecarHostState.Online, object : OtherDevicesActions {
                    override fun openReplaces() {
                        opened += "services"
                    }
                }, onBack = {})
            }
        }
        assertEquals(false, has(R.string.removed_access_title))
        compose.runOnIdle { devices = devices.copy(replaces = ReplacesUi(PageRead(KitShown(KitBody.Failed)))) }
        compose.waitForIdle()
        assertEquals(true, has(R.string.removed_access_failed))
        compose.runOnIdle { devices = devices.copy(replaces = ReplacesUi(content, listOf(account, calendar))) }
        compose.onNodeWithText(words(R.string.removed_access_title)).performClick()
        assertEquals(listOf("services"), opened)
        assertEquals(false, has(R.string.removed_access_failed))
    }
}
