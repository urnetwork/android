package com.bringyour.network.ui.burner.records

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerFillState
import com.bringyour.network.ui.burner.BurnerHomeActions
import com.bringyour.network.ui.burner.BurnerHomeFrame
import com.bringyour.network.ui.burner.BurnerHomeUi
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.FillRow
import com.bringyour.network.ui.burner.InboxRow
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput

/** Mail off for the whole network, and on again (B21, B1; D-UI-140): asked once, by who may, and told to everybody. */
@Config(qualifiers = WindowSizes.COMPACT)
class MailSwitchTest : ScreenshotTest() {
    private val shown = PageRead(KitShown(KitBody.Content))
    private val on = RecordsUi(read = shown, mailState = Sdk.SidecarNetworkMailOn, domains = listOf(DomainRow("net.example", Sdk.SidecarMailDomainSet)))
    private val off = RecordsUi(read = PageRead(KitShown(KitBody.Empty)), mailState = Sdk.SidecarNetworkMailOff, turnedOff = true)

    private val asked = mutableListOf<String>()
    private val actions = object : RecordsActions {
        override fun turnOff() {
            asked += "off"
        }

        override fun turnOn() {
            asked += "on"
        }

        override fun turnOffHere() {
            asked += "off here"
        }

        override fun receiveHere() {
            asked += "receive here"
        }

        override fun searchDomains(query: String) {
            asked += "domains $query"
        }

        override fun searchRecords(query: String) {
            asked += "records $query"
        }
    }

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun shows(id: Int, count: Int) = assertEquals(text(id), count, compose.onAllNodesWithText(text(id), substring = true).fetchSemanticsNodes().size)

    private fun records(ui: () -> RecordsUi) =
        compose.setContent { URNetworkTheme { RecordsFrame(ui(), SidecarHostState.Online, actions, onBack = {}) } }

    /** Many domains, and many records of one, are searched by the shared code. A search without a match can be cleared. */
    @Test
    fun manyDomainsAndRecordsCanBeSearched() {
        var ui by mutableStateOf(on)
        records { ui }
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.runOnIdle { ui = on.copy(canSearch = true) }
        compose.onNode(hasSetTextAction()).performTextInput("shop")
        compose.runOnIdle {
            assertEquals("domains shop", asked.last())
            ui = on.copy(canSearch = true, query = "shop", domains = emptyList())
        }
        shows(R.string.bot_agents_no_match, 1)
        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.runOnIdle {
            assertEquals("domains ", asked.last())
            ui = on.copy(page = DomainPage(on.domains[0], canSearch = true))
        }
        compose.onNode(hasSetTextAction()).performTextInput("mx")
        compose.runOnIdle { assertEquals("records mx", asked.last()) }
    }

    @Test
    fun turningItOffIsAskedOnceAndSaysWhatItDoes() {
        var ui by mutableStateOf(on.copy(canTurnOff = true, ownDomains = listOf("shop.example")))
        records { ui }
        compose.onNodeWithText(text(R.string.turn_off)).performClick()
        shows(R.string.burner_mail_turn_off_network_note, 1)
        shows(R.string.burner_mail_turn_off_network_waiting, 1)
        assertEquals(1, compose.onAllNodesWithText("shop.example", substring = true).fetchSemanticsNodes().size)
        compose.runOnIdle { assertEquals(emptyList<String>(), asked) }

        // it went off meanwhile, or the person may not any more: nothing is left to confirm
        compose.runOnIdle { ui = ui.copy(canTurnOff = false) }
        shows(R.string.burner_mail_turn_off_network_ask, 0)
        compose.runOnIdle { ui = ui.copy(canTurnOff = true) }

        // and it doesn't come back by itself
        shows(R.string.burner_mail_turn_off_network_ask, 0)
        compose.onNodeWithText(text(R.string.turn_off)).performClick()
        // the row's button, and the question's after it
        compose.onAllNodesWithText(text(R.string.turn_off))[1].performClick()
        compose.runOnIdle { assertEquals(listOf("off"), asked) }
        shows(R.string.burner_mail_turn_off_network_ask, 0)
    }

    @Test
    fun whoMayNotHasNoButton() {
        var ui by mutableStateOf(on)
        records { ui }
        shows(R.string.burner_mail_turn_off_network, 0)
        compose.runOnIdle { ui = off }
        shows(R.string.burner_mail_turned_off, 1)
        shows(R.string.burner_mail_turned_off_ask, 1)
        shows(R.string.burner_mail_turn_on_again, 0)
    }

    @Test
    fun receivingInThePlaceOfADeviceThatIsGoneIsAskedFirst() {
        var ui by mutableStateOf(on.copy(hereState = Sdk.SidecarMailHereOff, others = Sdk.SidecarMailOthersNone, canReceiveHere = true))
        records { ui }
        // in the place of the switch, which could only fail
        shows(R.string.storage_on_this_device, 0)
        compose.onNodeWithText(text(R.string.burner_mail_receive_here)).performClick()
        shows(R.string.burner_mail_receive_here_ask, 1)
        compose.runOnIdle { assertEquals(emptyList<String>(), asked) }
        // the other device is back: nothing is left to confirm, also when it goes again
        compose.runOnIdle { ui = ui.copy(canReceiveHere = false, others = Sdk.SidecarMailOthersReceive) }
        shows(R.string.burner_mail_receive_here_ask, 0)
        shows(R.string.storage_on_this_device, 1)
        compose.runOnIdle { ui = ui.copy(canReceiveHere = true) }
        shows(R.string.burner_mail_receive_here_ask, 0)
        compose.onNodeWithText(text(R.string.burner_mail_receive_here)).performClick()
        // the row, the question's title and its yes
        compose.onAllNodesWithText(text(R.string.burner_mail_receive_here))[2].performClick()
        compose.runOnIdle { assertEquals(listOf("receive here"), asked) }
    }

    @Test
    fun whyThisDeviceDoesNotReceiveIsSaid() {
        val refused = MailTask(Sdk.SidecarMailTaskRefused, Sdk.SidecarMailErrorReceiveHere)
        var ui by mutableStateOf(on.copy(act = Sdk.SidecarMailRecordsActReceiveHere, task = refused, others = Sdk.SidecarMailOthersReceive))
        records { ui }
        shows(R.string.burner_mail_off_here_other_receives, 1)
        compose.runOnIdle { ui = ui.copy(others = Sdk.SidecarMailOthersNone) }
        shows(R.string.burner_mail_off_here_other_receives, 0)
        shows(R.string.burner_unavailable, 1)
        // it may be on: never told as failed
        compose.runOnIdle { ui = ui.copy(task = MailTask(Sdk.SidecarMailTaskUnknown)) }
        shows(R.string.burner_group_write_unknown, 1)
    }

    @Test
    fun anOldSignInIsNamed() {
        assertEquals(R.string.api_error_sign_in_again, recordsRefusal(Sdk.SidecarTeamErrorSignInAgain))
        assertEquals(R.string.burner_unavailable, recordsRefusal("something newer"))
    }

    @Test
    fun theHomeTellsWhoHasAddressesAndKeepsThem() {
        val home = BurnerHomeUi(
            read = shown, body = Sdk.SidecarBurnerHomeMail, turnedOff = true, inboxCount = 1,
            inboxes = listOf(InboxRow("sam", Sdk.SidecarMailInboxMain, "sam@net.example")),
        )
        var records by mutableStateOf<RecordsNeed?>(null)
        val opened = mutableListOf<BurnerRoute>()
        compose.setContent {
            URNetworkTheme {
                BurnerHomeFrame(
                    home, SidecarHostState.Online, null, records, FillRow(BurnerFillState.OFF) {}, object : BurnerHomeActions {}, open = { opened += it },
                )
            }
        }
        // who may is not known yet, so nothing is said of it
        shows(R.string.burner_mail_turned_off, 1)
        shows(R.string.burner_mail_turned_off_ask, 0)
        shows(R.string.burner_new_message, 0)
        compose.runOnIdle { records = RecordsNeed(0, canTurnOn = false) }
        shows(R.string.burner_mail_turned_off_ask, 1)
        compose.runOnIdle { records = RecordsNeed(0, canTurnOn = true) }
        shows(R.string.burner_mail_turned_off_ask, 0)
        // the way back is asked on the settings' page, not here
        compose.onNodeWithText(text(R.string.burner_mail_turn_on_again)).performClick()
        compose.runOnIdle { assertEquals(listOf<BurnerRoute>(BurnerRoute.Records), opened) }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("sam@net.example", substring = true))
    }
}
