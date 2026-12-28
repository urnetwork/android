package com.bringyour.network.ui.account.netshares

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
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
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The page of the shares with other networks over what it asked its controller for. Who may share, and every act, are the sdk's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class NetworkSharesFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val printer = NetworkShareTargetUi("t1", "Printer", "office", Sdk.SidecarNetworkShareKindService, "10.1.0.4", "tcp", "443, 8000-8080")
    private val accepted = NetworkShareUi(
        "s1", given = true, Sdk.SidecarNetworkShareStateAccepted, networkName = "Example Labs", networkId = "a1b2-c3d4", targets = listOf(printer),
        checkNumber = "123 456", actIds = listOf(Sdk.SidecarNetworkShareActTurnOn, Sdk.SidecarNetworkShareActWithdraw),
    )
    private val ready = NetworkShareUi(
        "s2", given = false, Sdk.SidecarNetworkShareStateReady, networkName = "Partner", networkId = "f0e1-d2c3",
        targets = listOf(printer.copy(address = "", hereAddress = "10.9.0.7")), actIds = listOf(Sdk.SidecarNetworkShareActUse, Sdk.SidecarNetworkShareActEnd),
    )
    private var ui by mutableStateOf<NetworkSharesUi?>(NetworkSharesUi(content, mayShare = true, given = listOf(accepted), taken = listOf(ready)))
    private val asked = mutableListOf<String>()

    private val actions = object : NetworkSharesActions {
        override fun select(key: String) = say("select $key")
        override fun startShare(targetKey: String) = say("start $targetKey")
        override fun setTarget(key: String, on: Boolean) = say("target $key $on")
        override fun cancelShare() = say("cancel share")
        override fun makeInvite(revision: Long) = say("invite $revision")
        override fun look(code: String) = say("look $code")
        override fun cancelLook() = say("cancel look")
        override fun accept(revision: Long) = say("accept $revision")
        override fun ask(key: String, actId: String) = say("ask $key $actId")
        override fun setLifetime(lifetimeId: String) = say("lifetime $lifetimeId")
        override fun cancelReview() = say("cancel review")
        override fun confirm(revision: Long) = say("confirm $revision")
        override fun dismissNotice() = say("dismiss")
    }

    private fun say(what: String) {
        asked += what
    }

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun open() = compose.setContent {
        URNetworkTheme { NetworkSharesFrame(ui, SidecarHostState.Online, actions, openApprovals = { say("approvals") }, onBack = { say("leave") }) }
    }

    private fun show(next: NetworkSharesUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked) }

    @Test
    fun aNetworkStandsWithWhatTellsItApart() {
        open()
        compose.onNodeWithText("a1b2-c3d4", substring = true).assertExists()
        compose.onNodeWithText("Example Labs accepted. Check and turn on", substring = true).assertExists()
        show(ui!!.copy(selected = accepted))
        compose.onNodeWithText("123 456", substring = true).assertExists()
        // every address and port that the other network gets
        compose.onNodeWithText("443, 8000-8080", substring = true).assertExists()
        button("Turn on").performClick()
        button("Withdraw invite").performClick()
        assertAsked("ask s1 turn_on", "ask s1 withdraw")
    }

    /** A pause goes on by itself once the person is an admin again, so it isn't told as an end. */
    @Test
    fun aPauseSaysWhoIsNoAdminNow() {
        open()
        val left = Sdk.SidecarNetworkShareReasonMakerLeft
        val lines = listOf(
            Triple(true, Sdk.SidecarNetworkShareStatePaused, R.string.netshare_reason_maker_no_admin),
            Triple(false, Sdk.SidecarNetworkShareStatePaused, R.string.netshare_reason_accepter_no_admin),
            Triple(true, Sdk.SidecarNetworkShareStateEnded, R.string.netshare_reason_maker_left),
        )
        for ((given, state, words) in lines) {
            val share = accepted.copy(given = given, stateId = state, reasonId = left, actIds = emptyList())
            show(NetworkSharesUi(content, mayShare = true, given = listOf(share).filter { given }, taken = listOf(share).filterNot { given }))
            for (each in lines.map { it.third }) {
                compose.onAllNodesWithText(application.getString(each), substring = true).assertCountEquals(if (each == words) 1 else 0)
            }
        }
    }

    @Test
    fun whoMayNotShareIsToldWhy() {
        open()
        show(ui!!.copy(mayShare = false, blockedId = Sdk.SidecarNetworkSharesBlockedNotAdmin))
        compose.onNodeWithText("Only an admin can share with other networks.").assertIsDisplayed()
        button("Share something").assertDoesNotExist()
        button("Enter a code").assertDoesNotExist()
        // the lists are there still
        compose.onNodeWithText("Partner").assertExists()
    }

    @Test
    fun anInviteIsMadeOfWhatWasPicked() {
        open()
        button("Share something").performClick()
        show(ui!!.copy(draft = NetworkShareDraftUi(7, listOf(printer))))
        button("Make the code").assertIsNotEnabled()
        compose.onNodeWithText("Printer").performClick()
        show(ui!!.copy(draft = NetworkShareDraftUi(8, listOf(printer.copy(isOn = true)), pickedCount = 1, canMake = true)))
        button("Make the code").performClick()
        assertAsked("start ", "target t1 true", "invite 8")
    }

    @Test
    fun nothingIsAcceptedBeforeItWasShown() {
        val look = NetworkShareLookUi(3, Sdk.SidecarNetworkShareLookReady, "Example Labs", "a1b2-c3d4", listOf(printer))
        val code = NetworkShareCode().apply { type(" abcd-efgh ") }
        var shown by mutableStateOf<NetworkShareLookUi?>(null)
        compose.setContent {
            URNetworkTheme {
                Column {
                    LookContent(shown, code)
                    LookFoot(shown, code, actions, onClose = {})
                }
            }
        }
        button("Accept").assertDoesNotExist()
        button("Continue").performClick()
        compose.runOnIdle { shown = look }
        compose.onNodeWithText("Example Labs shares this with your network:").assertExists()
        compose.onNodeWithText("Network ID a1b2-c3d4").assertExists()
        compose.onNodeWithText("Printer").assertExists()
        compose.onNodeWithText("Nothing of yours is shared.", substring = true).assertExists()
        button("Accept").performClick()
        assertAsked("look abcd-efgh", "accept 3")
        // a code that doesn't work offers nothing to accept
        compose.runOnIdle { shown = NetworkShareLookUi(4, Sdk.SidecarNetworkShareLookNoCode) }
        compose.onNodeWithText("This code doesn’t work. Ask for a new one.").assertExists()
        button("Accept").assertDoesNotExist()
    }

    @Test
    fun turningOnNamesTheRevisionThatWasShown() {
        var review by mutableStateOf(
            NetworkShareReviewUi(5, Sdk.SidecarNetworkShareActTurnOn, accepted, listOf("hour", "day", "week", "month"), "week", isReading = true),
        )
        compose.setContent {
            URNetworkTheme { NetworkShareSheets(NetworkSharesUi(content, review = review), entering = false, actions, openApprovals = {}, onEntered = {}) }
        }
        button("Turn on").assertIsNotEnabled()
        compose.runOnIdle { review = review.copy(revision = 6, isReading = false) }
        compose.onNodeWithText("Example Labs can then reach:").assertExists()
        compose.onNodeWithText("If it differs, don’t turn it on.", substring = true).assertExists()
        compose.onNodeWithText("1 hour").performClick()
        button("Turn on").assertIsEnabled().performClick()
        button("Cancel").performClick()
        assertAsked("lifetime hour", "confirm 6", "cancel review")
    }

    @Test
    fun endingIsAskedAndSaysWhatStays() {
        open()
        show(ui!!.copy(review = NetworkShareReviewUi(9, Sdk.SidecarNetworkShareActEnd, ready)))
        compose.onNodeWithText("It ends on both sides, at once and for everybody. What was sent stays sent.").assertIsDisplayed()
        button("Cancel").performClick()
        button("End sharing").performClick()
        assertAsked("cancel review", "confirm 9")
    }

    @Test
    fun aQuestionSaysWhatTheServersLearnByIt() {
        open()
        val learnOn = application.getString(R.string.netshare_servers_turn_on)
        val learnUse = application.getString(R.string.netshare_servers_use)
        show(ui!!.copy(review = NetworkShareReviewUi(3, Sdk.SidecarNetworkShareActTurnOn, accepted, listOf("week"), "week", serversLearnId = "turn_on")))
        compose.onNodeWithText(learnOn).assertExists()
        show(ui!!.copy(review = NetworkShareReviewUi(4, Sdk.SidecarNetworkShareActUse, ready, serversLearnId = "use")))
        compose.onNodeWithText(learnUse).assertExists()
        // ending tells them nothing new
        show(ui!!.copy(review = NetworkShareReviewUi(5, Sdk.SidecarNetworkShareActEnd, ready)))
        compose.onNodeWithText(learnOn).assertDoesNotExist()
        compose.onNodeWithText(learnUse).assertDoesNotExist()
    }

    /** With the device that holds the storage offline a share ends all the same, and what needs that device says so. */
    @Test
    fun aStorageThatIsOfflineIsNamed() {
        open()
        val over = accepted.copy(stateId = Sdk.SidecarNetworkShareStateEnded, reasonId = Sdk.SidecarNetworkShareReasonEndedHere, actIds = emptyList())
        show(ui!!.copy(given = listOf(over.copy(storageDeviceName = "Home server"))))
        compose.onNodeWithText(application.getString(R.string.netshare_reason_ended_here, "Home server"), substring = true).assertExists()
        show(ui!!.copy(given = listOf(over)))
        compose.onNodeWithText(application.getString(R.string.netshare_reason_ended_here_unnamed), substring = true).assertExists()
        show(ui!!.copy(outcomeId = Sdk.SidecarNetworkShareOutcomeStorageOffline))
        compose.onNodeWithText("The device that holds your storage is offline. Nothing changed.").assertIsDisplayed()
    }

    @Test
    fun anActThatNeedsAnApprovalLeadsToThem() {
        open()
        show(ui!!.copy(waiting = true, outcomeId = Sdk.SidecarNetworkShareOutcomeUnsure))
        button("Review").performClick()
        compose.onNodeWithText("No answer came. The list will show how it went.").assertIsDisplayed()
        button("Got it").performClick()
        assertAsked("approvals", "dismiss")
    }

    /** An act that failed leaves what the person has open as it is, so it is told there: on a phone that covers the list. */
    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp")
    fun whatCameOfAnActStandsOnWhatIsOpen() {
        open()
        val list = ui!!
        val news = list.copy(waiting = true, outcomeId = Sdk.SidecarNetworkShareOutcomeUnsure)
        for (shown in listOf(
            news.copy(selected = accepted, outcomeKey = "s1", waitingKey = "s1"), news.copy(selectedGone = true, outcomeKey = "s9", waitingKey = "s9"), news.copy(draft = NetworkShareDraftUi(7, listOf(printer))),
            news.copy(look = NetworkShareLookUi(3, Sdk.SidecarNetworkShareLookReady, "Example Labs", "a1b2-c3d4", listOf(printer))),
        )) {
            asked.clear()
            show(shown)
            // once, on what lies on top
            val top = compose.onNode(hasText("Got it") and hasClickAction() and if (shown.look == null) isDialog().not() else hasAnyAncestor(isDialog()))
            top.performClick()
            assertAsked("dismiss")
            show(list)
        }
    }

    /** The sdk keeps the notice while another share is opened, whose page would say that it ended. */
    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp")
    fun whatIsAboutOneShareIsNotSaidOfAnother() {
        open()
        val ended = ui!!.copy(outcomeId = Sdk.SidecarNetworkShareOutcomeEnded, outcomeKey = "s1", waiting = true, waitingKey = "s1")
        for (other in listOf(
            ended.copy(selected = ready), ended.copy(selectedGone = true), ended.copy(draft = NetworkShareDraftUi(7, listOf(printer))),
        )) {
            show(other)
            button("Got it").assertDoesNotExist()
            button("Review").assertDoesNotExist()
        }
        // the list has it still
        show(ended)
        button("Got it").assertIsDisplayed()
        button("Review").assertIsDisplayed()
    }

    /** Beside the list on a wide window it is told once: on its share, else in the list. */
    @Test
    fun aWideWindowTellsItOnce() {
        open()
        val news = ui!!.copy(outcomeId = Sdk.SidecarNetworkShareOutcomeUnsure, outcomeKey = "s1", waiting = true, waitingKey = "s1")
        for (open in listOf(accepted, ready)) {
            asked.clear()
            show(news.copy(selected = open))
            button("Got it").performClick()
            button("Review").performClick()
            assertAsked("dismiss", "approvals")
        }
    }

    @Test
    fun anotherNetworksNameIsOnlyALineOfText() {
        assertEquals("Example Labs", foreignName(" Example\n\tLabs ").filter { it.code < 0x2000 })
        // no mark turns what follows
        assertFalse(foreignName("abc\u202Egnp.exe").contains('\u202E'))
        assertTrue(foreignName("x".repeat(500)).length < 80)
    }

    @Test
    fun everyIdHasItsWordsAndAnUnknownOneOffersNothing() {
        val outcomes = listOf(
            "invited", "accepted", "on", "using", "ended", "withdrawn", "removed", "changed", "not_confirmed", "not_allowed", "plan", "standing", "no_room", "too_large",
            "no_code", "offline", "storage_offline", "unsure",
        )
        assertEquals(outcomes.size, outcomes.map(::shareOutcome).distinct().size)
        assertEquals(R.string.storage_act_refused, shareOutcome("made_up"))
        assertNull(shareAct("made_up"))
        assertNull(lookRefusal(Sdk.SidecarNetworkShareLookReady))
        assertEquals(R.string.storage_act_refused, lookRefusal("made_up"))
    }

    @Test
    fun aCodeStandsInNoLog() {
        assertFalse(NetworkShareInviteUi("abcd-efgh", 0).toString().contains("abcd"))
        assertFalse(NetworkSharesUi(content, invite = NetworkShareInviteUi("abcd-efgh", 0)).toString().contains("abcd"))
        assertFalse(NetworkShareCode().apply { type("abcd-efgh") }.toString().contains("abcd"))
    }
}
