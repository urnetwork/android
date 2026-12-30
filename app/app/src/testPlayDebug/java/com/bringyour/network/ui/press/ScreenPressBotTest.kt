package com.bringyour.network.ui.press

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotQuestionOption
import com.bringyour.network.ui.bot.BotQuestionPart
import com.bringyour.network.ui.bot.attached.BotAttachedActions
import com.bringyour.network.ui.bot.attached.BotAttachedCards
import com.bringyour.network.ui.bot.attached.BotAttachedPrompt
import com.bringyour.network.ui.bot.attached.BotAttachedRun
import com.bringyour.network.ui.bot.attached.BotAttachedUi
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenActions
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenItem
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenItemFrame
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenPages
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenReview
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenReviewFrame
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenRow
import com.bringyour.network.ui.bot.run.BotDisclosureSheet
import com.bringyour.network.ui.bot.run.BotRunActions
import com.bringyour.network.ui.bot.run.BotRunDisclosure
import com.bringyour.network.ui.bot.run.BotRunFrame
import com.bringyour.network.ui.bot.run.BotRunNotice
import com.bringyour.network.ui.bot.run.BotRunQuestion
import com.bringyour.network.ui.bot.run.BotRunQuestionActions
import com.bringyour.network.ui.bot.run.BotRunQuestionCard
import com.bringyour.network.ui.bot.run.BotRunRequest
import com.bringyour.network.ui.bot.run.BotRunRequestActions
import com.bringyour.network.ui.bot.run.BotRunRoutes
import com.bringyour.network.ui.bot.run.BotRunSession
import com.bringyour.network.ui.bot.run.BotRunUi
import com.bringyour.network.ui.bot.run.BotThreadLinks
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.settings.approvals.ApprovalDetail
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The main things of the bot. */
@Config(qualifiers = "en-rUS-w411dp-h1600dp")
class ScreenPressBotTest : ScreenPressTest() {

    @Test
    fun aMessageIsSentTheWorkStoppedAndGoneOnWithLater() {
        val idle = BotRunUi(shown(), session = BotRunSession("a1", "r1", "limiter-fix", state = "open"), canSend = true)
        var ui by mutableStateOf(idle)
        val actions = object : BotRunActions {
            override fun send() { calls += "send" }
            override fun stopTurn() { calls += "stop" }
            override fun goOn(words: String) { calls += "go on $words" }
        }
        compose.setContent {
            URNetworkTheme {
                BotRunFrame(
                    ui = ui, host = SidecarHostState.Online, thread = null, draft = TextFieldValue("Fix the flaky test"), onDraft = {},
                    routes = BotRunRoutes(sessions = {}, harnesses = {}, models = {}, agents = {}, balance = {}, programs = {}, leftOpen = {}, details = {}),
                    actions = actions, links = object : BotThreadLinks {}, disclosures = { null },
                )
            }
        }
        compose.onNode(hasContentDescription(words(R.string.send)) and hasClickAction()).performClick()
        called("send")
        set { ui = idle.copy(notice = BotRunNotice(Sdk.SidecarBotNoticeSendFailed)) }
        says("Your message wasn’t sent")
        set { ui = idle.copy(session = idle.session?.copy(running = true), canSend = false, canStop = true) }
        // Stop is in the menu beside the composer
        compose.onNode(hasContentDescription(words(R.string.bot_run_stop)) and hasClickAction()).performClick()
        press(R.string.bot_run_stop)
        called("stop")
        // cut off by the app's close: it goes on only as the person says
        set { ui = idle.copy(session = idle.session?.copy(cutOff = true), canGoOn = true) }
        press(R.string.bot_session_go_on)
        called("go on ${words(R.string.bot_session_go_on)}")
    }

    // the question is drawn from the controller's state, which a restart reads again
    @Test
    fun anAgentsQuestionIsAnswered() {
        val part = BotQuestionPart(
            "Session length", "How long should a session last?",
            options = listOf(BotQuestionOption(0, "One hour"), BotQuestionOption(1, "A day")),
        )
        val waits = BotRunQuestion("q1", 1, Sdk.SidecarRunQuestionWaiting, parts = listOf(part), canSend = true)
        var question by mutableStateOf(waits)
        val actions = object : BotRunQuestionActions {
            override fun choose(key: String, part: Int, option: Int, chosen: Boolean) { calls += "choose $key $option $chosen" }
            override fun send(key: String) { calls += "send $key" }
        }
        compose.setContent { URNetworkTheme { BotRunQuestionCard(question, actions) } }
        node(hasText("A day", substring = true)).performClick()
        press(R.string.send)
        called("choose q1 1 true", "send q1")
        set { question = waits.copy(failedReason = "changed") }
        says(R.string.bot_thr_changed)
        set { question = waits.copy(state = Sdk.SidecarRunQuestionAnswered, answers = listOf("Session length" to "A day")) }
        says(R.string.bot_run_request_answered)
        says("A day")
    }

    @Test
    fun anAgentIsToldYesOrNoAndARefusalIsSaid() {
        val detail = ApprovalDetail(
            version = 4, key = "a", kindId = Sdk.SidecarApprovalKindRequest, approvalId = "p1", text = "Send the report to kim@example.test",
            offersApprove = true, canApprove = true, canDeny = true,
        )
        val page = ApprovalsUi(shown(), KitWindow(emptyList(), KitNewest.First), detail = detail)
        var ui by mutableStateOf(page)
        val actions = object : ApprovalsActions {
            override fun decide(detail: ApprovalDetail, decision: String) { calls += "decide ${detail.version} $decision" }
        }
        compose.setContent { URNetworkTheme { ApprovalsFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
        says("Send the report to kim@example.test")
        press(R.string.bot_run_approve)
        press(R.string.bot_run_deny)
        called("decide 4 ${Sdk.SidecarDecisionApprove}", "decide 4 ${Sdk.SidecarDecisionDeny}")
        set { ui = page.copy(outcomeId = "refused") }
        says(R.string.approval_outcome_refused)
        set { ui = page.copy(detail = null, outcomeId = Sdk.SidecarApprovalsOutcomeDone) }
        says(R.string.settings_approvals_recorded)
    }

    // the run asks before the first search: what is searched for leaves the device
    @Test
    fun theWebSearchTermsAreAcceptedAndARefusalIsSaid() {
        val terms = BotRunDisclosure(2, 1, "en", "", "What you search for goes to this service.", listOf("The words searched for"), emptyList(), "", "search:web")
        val asks = BotRunRequest("p1", 1, Sdk.SidecarRunRequestDisclosure, canAnswer = true, canCancel = true, disclosure = terms)
        var request by mutableStateOf(asks)
        val actions = object : BotRunRequestActions {
            override fun acknowledge(key: String, disclosure: BotRunDisclosure) { calls += "accept $key ${disclosure.id} ${disclosure.textVersion}" }
        }
        compose.setContent { URNetworkTheme { BotDisclosureSheet(request, actions, onDismiss = {}) } }
        says("The words searched for")
        press(R.string.bot_run_understand)
        called("accept p1 search:web 2")
        set { request = asks.copy(failedReason = "offline") }
        says(R.string.bot_thr_offline)
    }

    @Test
    fun aHarnessPromptIsAllowedOrDeniedAndARefusalIsSaid() {
        val asking = BotAttachedRun(
            "r1", device = "Studio", harness = "Claude Code", task = "Fix the login form", state = "waiting",
            prompt = BotAttachedPrompt("p1", "npm install fast-parser", "Studio", "answer", canAnswer = true),
        )
        val page = BotAttachedUi(KitShown(KitBody.Content), open = listOf(asking), runCount = 1, needsYouCount = 1, window = KitWindow(listOf(asking), KitNewest.First))
        var ui by mutableStateOf(page)
        val actions = object : BotAttachedActions {
            override fun answer(run: BotAttachedRun, prompt: BotAttachedPrompt, allow: Boolean) { calls += "${run.key} ${prompt.id} $allow" }
        }
        compose.setContent { URNetworkTheme { Column { BotAttachedCards(ui, actions, onOpen = {}, onAll = {}) } } }
        says("npm install fast-parser")
        press(R.string.hotspot_proxy_allow)
        press(R.string.bot_run_deny)
        called("r1 p1 true", "r1 p1 false")
        set { ui = page.copy(open = listOf(asking.copy(failedReason = "offline"))) }
        says(R.string.bot_thr_offline)
    }

    @Test
    fun whatIsLeftOpenIsFinishedDroppedAndBroughtBack() {
        val row = BotLeftOpenRow("w1", "repo:api", "r-w1", "work", title = "Add rate limits", canFinish = true, canDrop = true)
        var item by mutableStateOf(BotLeftOpenItem(row))
        var review by mutableStateOf<BotLeftOpenReview?>(null)
        val actions = object : BotLeftOpenActions {
            override fun finish(row: BotLeftOpenRow) { calls += "finish ${row.key}" }
            override fun drop(row: BotLeftOpenRow) { calls += "drop ${row.key}" }
            override fun restore(row: BotLeftOpenRow) { calls += "restore ${row.key}" }
            override fun confirm(version: Long) { calls += "confirm $version" }
        }
        compose.setContent {
            URNetworkTheme {
                val asked = review
                if (asked != null) {
                    BotLeftOpenReviewFrame(asked, actions)
                } else {
                    BotLeftOpenItemFrame(item, opening = false, KitShown(KitBody.Content), actions, BotLeftOpenPages(privacy = {}, editor = {}))
                }
            }
        }
        press(R.string.bot_thr_finish)
        press(R.string.bot_thr_drop)
        called("finish w1", "drop w1")
        val asked = BotLeftOpenReview(
            version = 6, shown = KitShown(KitBody.Content), verb = "drop", title = row.title,
            window = KitWindow(emptyList(), KitNewest.First), canConfirm = true,
        )
        set { review = asked }
        press(R.string.bot_thr_drop)
        called("confirm 6")
        set { review = asked.copy(outcomeId = "changed") }
        says(R.string.bot_thr_changed)
        set {
            review = null
            item = BotLeftOpenItem(row.copy(state = "dropped", canFinish = false, canDrop = false, canRestore = true, closedMillis = 1_766_780_400_000))
        }
        press(R.string.bot_thr_restore)
        called("restore w1")
    }
}
