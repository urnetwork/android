package com.bringyour.network.ui.settings.assistants

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.lastingapprovals.LastingApproval
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Settings > Agents > Assistants from state alone: what each state says and offers, and what each tap asks of the sdk. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h2400dp")
class AssistantsTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private val approval = LastingApproval(
        key = "a1", kindId = Sdk.SidecarStandingKindAssistant, name = "Contoso Assistant", deviceName = "studio", approvedOnName = "Pixel 9",
        approvedAtMillis = 1_772_444_460_000, expiresAtMillis = 1_775_036_460_000, canTakeBack = true,
    )
    private val assistant = Assistant(approval, "assistant.example", readsFiles = true, readsSessions = true)
    private var ui by mutableStateOf(AssistantsUi(PageRead(KitShown(KitBody.Content))))
    private val actions = object : AssistantsActions {
        override fun askTurnOn() { asked += "turn on" }
        override fun askTurnOff() { asked += "turn off" }
        override fun connect() { asked += "connect" }
        override fun askTurnOnCloud(key: String) { asked += "turn on $key" }
        override fun askTurnOffCloud(key: String) { asked += "turn off $key" }
        override fun connectCloud(key: String) { asked += "connect $key" }
        override fun askRemove(key: String) { asked += "remove $key" }
        override fun confirm(revision: String) { asked += "yes $revision" }
        override fun cancelReview() { asked += "no" }
        override fun dismissNotice() { asked += "dismiss" }
    }

    private fun words(id: Int, vararg with: Any) = application.getString(id, *with)
    private fun has(text: String) = compose.onNodeWithText(text, substring = true).assertExists()
    private fun hasNot(text: String) = compose.onNodeWithText(text, substring = true).assertDoesNotExist()
    private fun button(id: Int): SemanticsNodeInteraction = compose.onNode(hasText(words(id)) and hasClickAction())
    private fun answer(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun show(first: AssistantsUi) {
        ui = first
        compose.setContent { URNetworkTheme { AssistantsPage(ui, SidecarHostState.Online, actions, onBack = {}, openApprovals = { asked += "approvals" }) } }
    }

    private fun becomes(next: AssistantsUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    @Test
    fun aPhoneServesNoneAndShowsThoseOfTheComputers() {
        show(ui.copy(computers = listOf(AssistantsComputer("d1", "", "https://studio.example/mcp")), assistants = listOf(assistant)))
        has(words(R.string.assistants_refused_phone))
        for (id in listOf(R.string.assistants_connect, R.string.assistants_turn_on, R.string.assistants_turn_off)) button(id).assertDoesNotExist()
        has(words(R.string.remote_harnesses_unnamed))
        has("https://studio.example/mcp")
        has(words(R.string.assistants_through, "studio"))
        becomes(AssistantsUi(ui.read, computersUnread = true, assistantsUnread = true))
        has(words(R.string.assistants_computers_unread))
        has(words(R.string.assistants_list_unread))
        hasNot(words(R.string.assistants_empty))
        becomes(AssistantsUi(ui.read))
        has(words(R.string.assistants_empty))
        // a newer sdk's own reason
        becomes(AssistantsUi(ui.read, AssistantsHere(refusalId = "later")))
        has(words(R.string.assistants_refused_device))
    }

    @Test
    fun eachStateOfAComputerSaysWhatHoldsAndOffersWhatTheSdkAllows() {
        val on = AssistantsHere(Sdk.SidecarAssistantsOn, "", "https://here.example/mcp", waitingCount = 2, canConnect = true, canTurnOff = true)
        show(ui.copy(here = on))
        has(words(R.string.assistants_on))
        has("https://here.example/mcp")
        compose.onNodeWithText("2 requests wait under Approvals").performClick()
        button(R.string.assistants_connect).performClick()
        button(R.string.assistants_turn_off).performClick()
        for ((state, line) in listOf(
            Sdk.SidecarAssistantsOff to R.string.assistants_off, Sdk.SidecarAssistantsConnecting to R.string.assistants_connecting,
            Sdk.SidecarAssistantsUnread to R.string.assistants_unread,
        )) {
            becomes(ui.copy(here = AssistantsHere(state, "", canTurnOn = true)))
            has(words(line))
            button(R.string.assistants_connect).assertDoesNotExist()
        }
        becomes(ui.copy(here = on.copy(stateId = Sdk.SidecarAssistantsTaking, windowEndMillis = 1_772_444_460_000)))
        has("Taking new assistants until")
        assertEquals(listOf("approvals", "connect", "turn off"), asked)
    }

    /** Nothing is turned on, turned off or removed before the question's own button. */
    @Test
    fun eachActHasItsQuestion() {
        show(ui.copy(assistants = listOf(assistant)))
        compose.onNodeWithText("Contoso Assistant").performClick()
        has(words(R.string.assistants_own_name))
        has("assistant.example")
        has(words(R.string.approval_word_assistant_files))
        has(words(R.string.approval_word_assistant_sessions))
        hasNot(words(R.string.approval_word_assistant_mail))
        has(words(R.string.approval_word_assistant_reads_only))
        button(R.string.assistants_remove).performClick()
        becomes(ui.copy(review = AssistantsReview("r1", Sdk.SidecarAssistantsActRemove, assistantName = "Contoso Assistant")))
        has(words(R.string.assistants_remove_body))
        answer(R.string.cancel).performClick()
        answer(R.string.assistants_remove).performClick()
        becomes(ui.copy(review = AssistantsReview("r2", Sdk.SidecarAssistantsActTurnOn)))
        has(words(R.string.assistants_turn_on_ask))
        answer(R.string.assistants_turn_on).performClick()
        becomes(ui.copy(review = AssistantsReview("r3", Sdk.SidecarAssistantsActTurnOff)))
        has(words(R.string.assistants_turn_off_none))
        becomes(ui.copy(review = AssistantsReview("r4", Sdk.SidecarAssistantsActTurnOff, assistantCount = 2)))
        has("2 assistants of this computer are removed at once")
        answer(R.string.assistants_turn_off).performClick()
        // an act of a newer sdk is never put to the person without its words
        becomes(ui.copy(review = AssistantsReview("r5", "later")))
        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(listOf("remove a1", "no", "yes r1", "yes r2", "yes r4"), asked)
    }

    @Test
    fun whatCameOfAnActIsSaid() {
        show(ui)
        for ((id, line) in listOf(
            Sdk.SidecarAssistantsNoticeTurnedOff to R.string.assistants_turned_off, Sdk.SidecarAssistantsNoticeNotKept to R.string.assistants_not_kept,
            Sdk.SidecarAssistantsNoticeRefused to R.string.assistants_refused, Sdk.SidecarAssistantsNoticeUnanswered to R.string.assistants_unanswered,
        )) {
            becomes(ui.copy(notice = AssistantsNotice(id)))
            has(words(line))
        }
        becomes(ui.copy(notice = AssistantsNotice(Sdk.SidecarAssistantsNoticeRemove, Sdk.SidecarStandingOutcomeOffline, approval)))
        has(words(R.string.bot_thr_offline))
        // one that didn't go says so in its row, and one that is gone closes its page
        becomes(ui.copy(notice = null, assistants = listOf(assistant.copy(approval = approval.copy(outcomeId = Sdk.SidecarStandingOutcomeUnsure)))))
        has(words(R.string.approvals_lasting_unsure))
        compose.onNodeWithText("Contoso Assistant").performClick()
        has(words(R.string.assistants_own_name))
        becomes(ui.copy(assistants = emptyList()))
        hasNot(words(R.string.assistants_own_name))
        has(words(R.string.assistants_empty))
    }

    private fun cloud(stateId: String, refusalId: String = "", actId: String = "", change: AssistantsHere.() -> AssistantsHere = { this }) =
        ui.copy(clouds = listOf(AssistantsCloud("c1", "Build box", AssistantsHere(stateId, refusalId).change(), actId)))

    /** A phone turns a cloud computer on, connects to it and turns it off, each by the computer's own key. */
    @Test
    fun aCloudComputerIsSwitchedFromHere() {
        show(cloud(Sdk.SidecarAssistantsOff) { copy(canTurnOn = true) })
        has(words(R.string.assistants_clouds_note))
        has("Build box")
        has(words(R.string.assistants_off))
        button(R.string.assistants_turn_on).performClick()
        // while it runs the sdk offers nothing, and the button shows that it works
        becomes(cloud(Sdk.SidecarAssistantsOff, actId = Sdk.SidecarAssistantsActTurnOn))
        compose.onNodeWithText("Build box").assertExists()
        compose.onNode(hasText(words(R.string.assistants_turn_on))).assertIsNotEnabled()
        becomes(cloud(Sdk.SidecarAssistantsAsked) { copy(canTurnOff = true) })
        compose.onNodeWithText(words(R.string.assistants_cloud_asked), substring = true).performClick()
        button(R.string.assistants_turn_off).performClick()
        becomes(cloud(Sdk.SidecarAssistantsOn) { copy(address = "https://box.example/mcp", waitingCount = 1, canConnect = true, canTurnOff = true) })
        has("https://box.example/mcp")
        hasNot(words(R.string.assistants_awake))
        button(R.string.assistants_connect).performClick()
        assertEquals(listOf("turn on c1", "approvals", "turn off c1", "connect c1"), asked)
    }

    @Test
    fun aCloudComputerThatCantServeSaysWhyAndCanStillBeTurnedOff() {
        show(cloud(Sdk.SidecarAssistantsCantServe, Sdk.SidecarAssistantsRefusedNoInternet))
        has(words(R.string.assistants_refused_no_internet))
        button(R.string.assistants_turn_off).assertDoesNotExist()
        becomes(cloud(Sdk.SidecarAssistantsCantServe, Sdk.SidecarAssistantsRefusedUnreachable) { copy(canTurnOff = true) })
        has(words(R.string.assistants_refused_unreachable))
        button(R.string.assistants_turn_off).performClick()
        becomes(ui.copy(clouds = emptyList(), cloudsUnread = true))
        has(words(R.string.assistants_clouds_unread))
        hasNot(words(R.string.assistants_clouds_note))
        becomes(ui.copy(cloudsUnread = false))
        hasNot(words(R.string.assistants_clouds_unread))
        assertEquals(listOf("turn off c1"), asked)
    }

    /** Who else could read there is part of the question, and a warning without words here asks nothing. */
    @Test
    fun theQuestionNamesTheCloudComputerAndWarnsOfItsProvider() {
        val on = AssistantsReview("r1", Sdk.SidecarAssistantsActTurnOn, cloudName = "Build box")
        show(ui.copy(review = on))
        has(words(R.string.assistants_cloud_turn_on_ask, "Build box"))
        has(words(R.string.assistants_cloud_turn_on_body))
        hasNot(words(R.string.assistants_cloud_cathedral))
        becomes(ui.copy(review = on.copy(warningId = Sdk.SidecarAssistantsWarningCathedral)))
        has(words(R.string.assistants_cloud_cathedral))
        answer(R.string.assistants_turn_on).performClick()
        becomes(ui.copy(review = on.copy(warningId = "later")))
        compose.onNode(isDialog()).assertDoesNotExist()
        becomes(ui.copy(review = null, notice = AssistantsNotice(Sdk.SidecarAssistantsNoticeAsked, cloudName = "Build box")))
        has("Build box\n" + words(R.string.assistants_cloud_asked))
        assertEquals(listOf("yes r1"), asked)
    }
}
