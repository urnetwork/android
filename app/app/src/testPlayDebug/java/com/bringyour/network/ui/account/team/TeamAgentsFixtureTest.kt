package com.bringyour.network.ui.account.team

import android.app.Application
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.agents.AgentAnswerCard
import com.bringyour.network.ui.bot.agents.BotAgentAccessActions
import com.bringyour.network.ui.bot.agents.BotAgentActions
import com.bringyour.network.ui.bot.agents.BotAgentFrame
import com.bringyour.network.ui.bot.agents.BotAgentUi
import com.bringyour.network.ui.bot.agents.agentAccess
import com.bringyour.network.ui.bot.agents.agentAnswers
import com.bringyour.network.ui.bot.agents.botAgentAccessWords
import com.bringyour.network.ui.bot.agents.isOnBotCard
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.approvals.ApprovalAgent
import com.bringyour.network.ui.settings.approvals.ApprovalAnswer
import com.bringyour.network.ui.settings.approvals.ApprovalDetail
import com.bringyour.network.ui.settings.approvals.ApprovalField
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val UNTIL = 1_735_819_200_000L

/** A teammate's session, over what the pages asked their controllers for. Who may ask, answer, use and end is the sdk's and the core's. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TeamAgentsFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val site = TeamAgent("s1", "website", "g1", "Claude Code", "noor@example.org", "noor-desk", canAsk = true)
    private var ui by mutableStateOf<TeamAgentsUi?>(TeamAgentsUi(content, listOf(site)))
    private val asked = mutableListOf<String>()

    private val actions = object : TeamAgentsActions {
        override fun startAsk(key: String) = say("start $key")
        override fun setLevel(id: Long, levelId: String) = say("level $id $levelId")
        override fun setHours(id: Long, hours: Long) = say("hours $id $hours")
        override fun setLimit(id: Long, limitUsd: Long) = say("limit $id $limitUsd")
        override fun setReason(id: Long, text: String) = say("reason $id $text")
        override fun send(id: Long) = say("send $id")
        override fun takeBack(key: String) = say("back $key")
        override fun open(agent: TeamAgent) = say("open ${agent.key}")
        override fun openOwn(agent: TeamAgent) = say("own ${agent.name}")
        override fun sendTask(id: Long, text: String) = say("task $id $text")
        override fun stopTask(id: Long) = say("stop $id")
        override fun askGiveUp(key: String) = say("give up $key")
        override fun confirmEnd(id: Long) = say("confirm $id")
        override fun dismissNotice() = say("read")
    }

    private val own = object : BotAgentAccessActions {
        override fun setShown(shown: Boolean) = say("shown $shown")
        override fun askEnd(accessKey: String) = say("end $accessKey")
        override fun sendAnswer(id: String) = say("send answer $id")
        override fun keepAnswer(id: String) = say("keep answer $id")
    }

    private fun say(what: String) {
        asked += what
    }

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)

    private fun list() = compose.setContent { URNetworkTheme { TeamAgentsFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }

    private fun use(first: TeamAgentUse) {
        ui = TeamAgentsUi(content, use = first)
        compose.setContent { URNetworkTheme { TeamAgentUseFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
    }

    private fun sheet(first: TeamAgentAsk): (TeamAgentAsk) -> Unit {
        var shown by mutableStateOf(first)
        compose.setContent {
            URNetworkTheme {
                Column {
                    TeamAgentAskContent(shown, actions)
                    TeamAgentAskFoot(shown, actions)
                }
            }
        }
        return { next ->
            compose.runOnIdle { shown = next }
            compose.waitForIdle()
        }
    }

    private fun show(next: TeamAgentsUi?) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun noButton(name: String) = button(name).assertDoesNotExist()

    private fun has(name: String) = assertNotEquals(name, 0, compose.onAllNodesWithText(name, substring = true).fetchSemanticsNodes().size)

    private fun hasNot(name: String) = compose.onAllNodesWithText(name, substring = true).assertCountEquals(0)

    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked) }

    /** The sessions of one harness on one device stand under its name once, and that heading is no button. */
    @Test
    fun sessionsStandUnderTheirHarnessAndDevice() {
        val place = words(R.string.agent_access_on_device, "Claude Code", "noor-desk")
        val second = site.copy(key = "s2", name = "billing")
        val other = site.copy(key = "s3", name = "notes", groupKey = "g2", harnessName = "", deviceName = "mara-laptop", personName = "")
        ui = TeamAgentsUi(content, listOf(site, second, other))
        list()
        compose.onAllNodesWithText(place).assertCountEquals(1)
        compose.onNode(hasText(place) and hasClickAction()).assertDoesNotExist()
        has("noor@example.org")
        has("mara-laptop")
        for (name in listOf("website", "billing", "notes")) has(name)
    }

    @Test
    fun eachStateHasItsWordsAndItsButton() {
        list()
        val ask = words(R.string.agent_access_ask)
        val back = words(R.string.approvals_lasting_take_back)
        button(ask).performClick()
        assertAsked("start s1")
        for ((agent, line, offered) in listOf(
            Triple(site.copy(canAsk = false, closed = true), R.string.repo_access_closed, false),
            Triple(site.copy(stateId = Sdk.SidecarTeamAgentApproved, canAsk = false), R.string.repo_access_approved, false),
            Triple(site.copy(stateId = Sdk.SidecarTeamAgentDenied), R.string.repo_access_denied, true),
            Triple(site.copy(stateId = Sdk.SidecarTeamAgentExpired), R.string.repo_access_expired, true),
            Triple(site.copy(stateId = Sdk.SidecarTeamAgentEnded), R.string.repo_access_ended, true),
        )) {
            show(TeamAgentsUi(content, listOf(agent)))
            has(words(line))
            if (offered) button(ask).assertIsEnabled() else noButton(ask)
        }
        asked.clear()
        show(TeamAgentsUi(content, listOf(site.copy(stateId = Sdk.SidecarTeamAgentWaiting, answerUntilMillis = UNTIL, canAsk = false, canTakeBack = true))))
        button(back).performClick()
        val allowed = site.copy(
            stateId = Sdk.SidecarTeamAgentAllowed, levelId = Sdk.SidecarAgentLevelPrompt, limitText = "$5", workId = Sdk.SidecarAgentWorkWorks,
            untilMillis = UNTIL, canAsk = false, canOpen = true,
        )
        show(TeamAgentsUi(content, listOf(allowed)))
        has(words(R.string.agent_access_works))
        has(words(R.string.agent_access_up_to, "$5"))
        compose.onNode(hasText("website") and hasClickAction()).performClick()
        // who asked for more has what they had still, and can open it
        show(TeamAgentsUi(content, listOf(allowed.copy(stateId = Sdk.SidecarTeamAgentWaiting, answerUntilMillis = UNTIL, canTakeBack = true))))
        has(words(R.string.agent_access_works))
        has(words(R.string.agent_access_up_to, "$5"))
        has(words(R.string.repo_access_waiting, "").trim().take(8))
        show(TeamAgentsUi(content, listOf(site.copy(stateId = Sdk.SidecarTeamAgentOwn, canAsk = false))))
        compose.onNode(hasText("website") and hasClickAction()).performClick()
        assertAsked("back s1", "open s1", "own website")
    }

    @Test
    fun aTeamWhoseRulesDoNotAllowItSaysWhoCanChangeThat() {
        ui = TeamAgentsUi(content, listOf(site.copy(canAsk = false)), rulesClosed = true)
        list()
        has(words(R.string.agent_access_rules_closed))
        noButton(words(R.string.agent_access_ask))
        show(TeamAgentsUi(content, rulesClosed = true, canChangeRules = true))
        has(words(R.string.agent_access_rules_closed_admin))
    }

    private val form = TeamAgentAsk(
        7, site, levelIds = listOf(Sdk.SidecarAgentLevelLook, Sdk.SidecarAgentLevelPrompt), levelId = Sdk.SidecarAgentLevelLook,
        hourChoices = listOf(1, 24, 168, 720), hours = 24, canSend = true,
    )

    /** Tasks cost the other person money: a limit goes with them, and what the session never does for a teammate is always said. */
    @Test
    fun theSheetAsksForWhatIsOnIt() {
        val show = sheet(form)
        val cant = words(R.string.agent_access_cant, "noor@example.org")
        has(words(R.string.agent_access_answered_by, "noor@example.org"))
        hasNot(words(R.string.agent_access_limit))
        compose.onNodeWithText(words(R.string.agent_access_prompt)).performClick()
        val prompt = form.copy(levelId = Sdk.SidecarAgentLevelPrompt, limitChoices = listOf(1, 5, 20), limitUsd = 5)
        show(prompt)
        has(words(R.string.agent_access_limit_note))
        assertNotEquals(0, compose.onAllNodesWithText(cant.take(30), substring = true).fetchSemanticsNodes().size)
        compose.onNodeWithText("$20", substring = true).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("for the launch")
        button(words(R.string.send)).performClick()
        assertAsked("level 7 prompt", "limit 7 20", "reason 7 for the launch", "send 7")
        show(prompt.copy(replaces = true, replacesUntilMillis = UNTIL))
        has("the new access replaces it")
        show(prompt.copy(reasonTooLong = true, canSend = false))
        button(words(R.string.send)).assertIsNotEnabled()
        show(prompt.copy(stateId = Sdk.SidecarTeamStepFailed, errorId = Sdk.SidecarTeamAgentErrorBusy))
        has(words(R.string.agent_access_error_busy))
        // never the words that are about a repository
        show(prompt.copy(stateId = Sdk.SidecarTeamStepFailed, errorId = Sdk.SidecarTeamProjectErrorClosed))
        has(words(R.string.repo_access_error_gone))
        hasNot(words(R.string.repo_access_error_closed))
    }

    private val used = TeamAgentUse(
        3, site.copy(stateId = Sdk.SidecarTeamAgentAllowed, levelId = Sdk.SidecarAgentLevelPrompt, limitText = "$5", untilMillis = UNTIL, canAsk = false),
        Sdk.SidecarAgentUseWaits, canSend = true,
    )

    /** The field keeps a task until the session took it, so that one which didn't arrive isn't lost. */
    @Test
    fun aTaskStaysInTheFieldUntilItWasTaken() {
        use(used)
        has(words(R.string.agent_access_waits))
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("look at the start page")
        compose.onNode(hasText("look at the start page")).assertExists()
        show(TeamAgentsUi(content, use = used.copy(isSending = true, canSend = false)))
        has("look at the start page")
        show(TeamAgentsUi(content, use = used.copy(sentCount = 1)))
        hasNot("look at the start page")
    }

    @Test
    fun whatItDoesAndWhyItStopped() {
        use(used.copy(stateId = Sdk.SidecarAgentUseWorks, canStop = true))
        button(words(R.string.bot_run_stop)).performClick()
        for ((held, line) in listOf(
            Sdk.SidecarAgentHeldLimit to R.string.agent_access_held_limit, Sdk.SidecarAgentHeldEnded to R.string.agent_access_held_ended,
            Sdk.SidecarAgentHeldModel to R.string.agent_access_held_model, Sdk.SidecarAgentHeldTool to R.string.agent_access_held_tool,
            Sdk.SidecarAgentHeldTasks to R.string.agent_access_held_tasks, Sdk.SidecarAgentHeldTime to R.string.agent_access_held_time,
            Sdk.SidecarAgentHeldTerms to R.string.agent_access_held_terms,
            "made_up" to R.string.agent_access_held,
        )) {
            show(TeamAgentsUi(content, use = used.copy(heldId = held)))
            has(words(line))
        }
        // to look alone gives no field and no Stop
        show(TeamAgentsUi(content, use = used.copy(agent = used.agent.copy(levelId = Sdk.SidecarAgentLevelLook), canSend = false)))
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        button(words(R.string.agent_access_give_up)).performClick()
        show(TeamAgentsUi(content, use = used.copy(stateId = Sdk.SidecarAgentUseEnded, canSend = false, agent = used.agent.copy(canAsk = true))))
        noButton(words(R.string.agent_access_give_up))
        button(words(R.string.agent_access_ask)).performClick()
        assertAsked("stop 3", "give up s1", "start s1")
    }

    /** The list opens the session of who has access, so more is asked for on its page, in every state. */
    @Test
    fun moreIsAskedForWhileItIsUsed() {
        val look = used.copy(agent = used.agent.copy(levelId = Sdk.SidecarAgentLevelLook, canAsk = true), canSend = false)
        use(look)
        for (state in listOf(Sdk.SidecarAgentUseWaits, Sdk.SidecarAgentUseWorks, Sdk.SidecarAgentUseAway, Sdk.SidecarAgentUseEnded)) {
            show(TeamAgentsUi(content, use = look.copy(stateId = state, canStop = state == Sdk.SidecarAgentUseWorks)))
            button(words(R.string.agent_access_ask)).performClick()
        }
        assertAsked("start s1", "start s1", "start s1", "start s1")
        show(TeamAgentsUi(content, use = used))
        noButton(words(R.string.agent_access_ask))
    }

    /** The sdk opens a session of a list that it has read, and says nothing of one that isn't there any more. */
    @Test
    fun aSessionOpensOnceTheListWasReadOrItsPageIsLeft() = runTest {
        val seen = MutableStateFlow<TeamAgentsUi?>(null)
        val done = mutableListOf<String>()
        suspend fun opens(answers: Boolean) = openUse(seen, {
            done += "open"
            if (answers) seen.value = TeamAgentsUi(content, listOf(site), use = used)
        }, { done += "gone" })
        val opening = launch { opens(answers = true) }
        for (body in listOf(KitBody.Skeleton, KitBody.Failed)) {
            seen.value = TeamAgentsUi(PageRead(KitShown(body)))
            advanceUntilIdle()
            assertEquals(emptyList<String>(), done)
        }
        seen.value = TeamAgentsUi(content, listOf(site))
        opening.join()
        assertEquals(listOf("open"), done)
        // the access ended meanwhile, and with it the last session of the list
        for (list in listOf(TeamAgentsUi(content, listOf(site)), TeamAgentsUi(PageRead(KitShown(KitBody.Empty))))) {
            done.clear()
            seen.value = list
            opens(answers = false)
            assertEquals(listOf("open", "gone"), done)
        }
        // a background in between leaves the page where it is
        done.clear()
        seen.value = TeamAgentsUi(content, listOf(site))
        val left = launch { opens(answers = false) }
        runCurrent()
        seen.value = null
        left.join()
        assertEquals(listOf("open"), done)
    }

    /** The answer is shown only once its person sent it, whole and as text alone. */
    @Test
    fun theAnswerInEachOfItsStates() {
        val person = "noor@example.org"
        use(used.copy(answer = TeamAgentAnswer(Sdk.SidecarAgentAnswerWaiting)))
        has(words(R.string.agent_access_answer_waiting, "").trim().take(8))
        for ((state, line) in listOf(Sdk.SidecarAgentAnswerNotSent to R.string.agent_access_answer_not_sent, Sdk.SidecarAgentAnswerNone to R.string.agent_access_answer_none)) {
            show(TeamAgentsUi(content, use = used.copy(answer = TeamAgentAnswer(state))))
            has(words(line, person).substringAfter(person).trim())
        }
        val text = "Done.\nSee https://example.org/start"
        show(TeamAgentsUi(content, use = used.copy(answer = TeamAgentAnswer(Sdk.SidecarAgentAnswerSent, text))))
        has("https://example.org/start")
        noButton("https://example.org/start")
        button(words(R.string.copy)).assertIsEnabled()
    }

    private val answer = TeamAgentWaitingAnswer("w1", "website", "mara@example.org", "look at the start page", "All of it, to the letter.", UNTIL, canSend = true)

    @Test
    fun nothingGoesOutBeforeItsPersonSendsIt() {
        var shown by mutableStateOf(answer)
        var canManage by mutableStateOf(true)
        compose.setContent { URNetworkTheme { AgentAnswerCard(shown, canManage, elsewhere = "Answer on studio", own) } }
        has("look at the start page")
        has("All of it, to the letter.")
        val keep = words(R.string.agent_access_answer_keep)
        val send = compose.onNode(hasText("Send the answer", substring = true) and hasClickAction())
        assertAsked()
        send.performClick()
        button(keep).performClick()
        assertAsked("send answer w1", "keep answer w1")
        // neither is pressed twice, nor one after the other
        for (sent in listOf(answer.copy(canSend = false, isSending = true), answer.copy(canSend = false, isKeeping = true))) {
            compose.runOnIdle { shown = sent }
            compose.waitForIdle()
            send.assertIsNotEnabled()
            button(keep).assertIsNotEnabled()
        }
        for ((blocked, line) in listOf(Sdk.SidecarAgentBlockedLong to R.string.agent_access_answer_long, Sdk.SidecarAgentBlockedEnded to R.string.agent_access_answer_ended)) {
            compose.runOnIdle { shown = answer.copy(canSend = false, blockedId = blocked) }
            compose.waitForIdle()
            has(words(line))
            send.assertDoesNotExist()
            button(keep).assertIsEnabled()
        }
        // on another device of the person it is read here, and answered there
        hasNot("Answer on studio")
        compose.runOnIdle { canManage = false }
        compose.waitForIdle()
        has("Answer on studio")
        button(keep).assertDoesNotExist()
    }

    private fun ownPage(first: TeamAgentPage): (TeamAgentPage) -> Unit {
        var page by mutableStateOf(first)
        compose.setContent {
            URNetworkTheme {
                val shown = TeamAgentsUi(content, page = page)
                val words = botAgentAccessWords(shown)
                KitColumn {
                    agentAnswers(shown, words, own)
                    agentAccess(page, words, own)
                }
            }
        }
        return { next ->
            compose.runOnIdle { page = next }
            compose.waitForIdle()
        }
    }

    /** What a session answered and who may use it don't depend on its running: Pending approvals leads here for them. */
    @Test
    fun aSessionThatNoLongerRunsHasItsAnswersAndItsAccessStill() {
        val access = TeamAgentAccess("a1", "mara@example.org", levelId = Sdk.SidecarAgentLevelPrompt, untilMillis = UNTIL)
        val page = TeamAgentPage("", readId = Sdk.SidecarReadContent, canManage = true, access = listOf(access), answers = listOf(answer))
        var body by mutableStateOf(KitBody.Empty)
        compose.setContent {
            URNetworkTheme {
                BotAgentFrame(
                    "website", BotAgentUi(KitShown(body), name = "website", runsShown = KitShown(KitBody.Empty)), host = null, nowMillis = UNTIL,
                    actions = object : BotAgentActions {}, onBack = {}, onAgent = {}, onMessage = {}, onRun = {},
                    access = TeamAgentsUi(content, page = page), accessActions = own,
                )
            }
        }
        for (shown in listOf(KitBody.Empty, KitBody.Failed)) {
            compose.runOnIdle { body = shown }
            compose.waitForIdle()
            has("All of it, to the letter.")
            has("mara@example.org")
        }
        has(words(R.string.something_went_wrong))
        button(words(R.string.agent_access_answer_keep)).performClick()
        assertAsked("keep answer w1")
    }

    @Test
    fun anOwnSessionsPageSaysWhoUsesItAndEndsIt() {
        val access = TeamAgentAccess("a1", "mara@example.org", levelId = Sdk.SidecarAgentLevelPrompt, untilMillis = UNTIL, spentText = "$1.20", limitText = "$5", isWorking = true)
        val managed = TeamAgentPage("s9", readId = Sdk.SidecarReadContent, canManage = true, canShow = true)
        val show = ownPage(managed)
        has(words(R.string.agent_access_for_team_off))
        has(words(R.string.repo_access_nobody))
        compose.onNode(isToggleable()).performClick()
        show(managed.copy(shown = true, access = listOf(access)))
        has(words(R.string.agent_access_for_team_on))
        has(words(R.string.agent_access_spent_of, "$1.20", "$5"))
        has(words(R.string.agent_access_works_for_them))
        button(words(R.string.repo_access_end)).performClick()
        assertAsked("shown true", "end a1")
        // a session that its rules closed can't be shared, and who has access of before is there to be ended
        show(managed.copy(canShow = false, harnessName = "Codex", showReasonId = Sdk.SidecarAgentShowClosed, access = listOf(access)))
        compose.onNode(isToggleable()).assertDoesNotExist()
        has(words(R.string.agent_access_rules_closed))
        button(words(R.string.repo_access_end)).assertIsEnabled()
        // another device of the person decides
        show(managed.copy(canManage = false, answeredOnName = "studio", access = listOf(access)))
        has(words(R.string.agent_access_for_team))
        has(words(R.string.repo_access_error_elsewhere, "studio"))
        hasNot("mara@example.org")
        compose.onNode(isToggleable()).assertDoesNotExist()
    }

    private val wanted = ApprovalAgent(
        "mara@example.org", "mara-laptop", "website", Sdk.SidecarAgentLevelPrompt, "$5", UNTIL, "see https://example.org",
    )
    private val request = ApprovalDetail(
        4, "k", Sdk.SidecarApprovalKindAgentRequest, deviceName = "mara-laptop", agent = wanted, offersApprove = true, canApprove = true, canDeny = true,
        page = ApprovalPage(worded = true, fields = listOf(ApprovalField(Sdk.SidecarApprovalFieldReason, "see https://example.org"), ApprovalField(Sdk.SidecarApprovalFieldFiledBy, "mara's session"))),
    )

    @Test
    fun theApprovalSaysWhatAYesGives() {
        var detail by mutableStateOf(request)
        compose.setContent {
            URNetworkTheme {
                ApprovalsFrame(ApprovalsUi(content, KitWindow(emptyList(), KitNewest.First), detail), SidecarHostState.Online, object : ApprovalsActions {}, onBack = {})
            }
        }
        has("asks to use your session")
        has(words(R.string.agent_access_prompt))
        has("$5")
        has("see https://example.org")
        has("mara's session")
        has(words(R.string.agent_access_cant_yours))
        compose.runOnIdle { detail = request.copy(version = 5, agent = wanted.copy(levelId = Sdk.SidecarAgentLevelLook, limitText = "", replaces = true, replacesUntilMillis = UNTIL)) }
        compose.waitForIdle()
        has("If you approve, the new access replaces it.")
        hasNot(words(R.string.agent_access_cant_yours))
        // a session that this device doesn't know is warned of, never named
        compose.runOnIdle { detail = request.copy(version = 6, agent = wanted.copy(agentName = "")) }
        compose.waitForIdle()
        has(words(R.string.agent_access_agent_unknown))
        hasNot("asks to use your session")
    }

    @Test
    fun theApprovalSaysWhatBoundsAnotherMakersSession() {
        val way = TeamAgentWay(Sdk.SidecarAgentWayProgram, Sdk.SidecarAgentBoundProgram, taskCount = 12, taskMinutes = 30, harnessName = "Codex")
        var agent by mutableStateOf(wanted.copy(way = TeamAgentWay("")))
        compose.setContent {
            URNetworkTheme {
                ApprovalsFrame(
                    ApprovalsUi(content, KitWindow(emptyList(), KitNewest.First), request.copy(agent = agent)), SidecarHostState.Online,
                    object : ApprovalsActions {}, onBack = {},
                )
            }
        }
        val program = words(R.string.agent_access_bound_program, "Codex", 12, 30)
        val time = words(R.string.agent_access_bound_time, 12, 30)
        val terms = words(R.string.agent_access_way_program_terms, "Codex")
        val models = words(R.string.agent_access_limit_note_yours)
        // one of our own harness is bounded by its limit alone
        has("$5")
        has(models)
        hasNot(terms)
        compose.runOnIdle { agent = wanted.copy(way = way.copy(id = Sdk.SidecarAgentWayCopy, boundId = Sdk.SidecarAgentBoundSpend)) }
        has(words(R.string.agent_access_bound_spend))
        has(models)
        hasNot(terms)
        compose.runOnIdle { agent = wanted.copy(way = way) }
        has("$5")
        has(program)
        has(terms)
        hasNot(models)
        compose.runOnIdle { agent = wanted.copy(limitText = "", way = way.copy(boundId = Sdk.SidecarAgentBoundTime)) }
        has(time)
        has(terms)
        has(words(R.string.agent_access_cant_yours))
        hasNot(words(R.string.agent_access_limit))
        // a bound that this build has no words for: the request's own lines say all of it
        compose.runOnIdle { agent = wanted.copy(way = way.copy(boundId = "made_up")) }
        hasNot("asks to use your session")
        has("mara's session")
    }

    @Test
    fun aTeammateSeesWhatBoundsTheirTasksAndNeverWhatIsLeft() {
        val way = TeamAgentWay(Sdk.SidecarAgentWayProgram, Sdk.SidecarAgentBoundProgram, taskCount = 12, taskMinutes = 30, harnessName = "Codex")
        use(used)
        hasNot(words(R.string.agent_access_limit))
        show(TeamAgentsUi(content, use = used.copy(way = way, heldId = Sdk.SidecarAgentHeldProgram)))
        has(words(R.string.agent_access_limit))
        has(words(R.string.agent_access_tasks_yours, 12, 30))
        has(words(R.string.agent_access_held_program, "Codex"))
        show(TeamAgentsUi(content, use = used.copy(way = way.copy(boundId = Sdk.SidecarAgentBoundTime))))
        hasNot(words(R.string.agent_access_limit))
        has(words(R.string.agent_access_tasks_yours, 12, 30))
    }

    @Test
    fun theTasksOfAnotherMakersSessionAreCounted() {
        val access = TeamAgentAccess(
            "a1", "mara@example.org", levelId = Sdk.SidecarAgentLevelPrompt, untilMillis = UNTIL, spentText = "$1.20", limitText = "$5",
            boundId = Sdk.SidecarAgentBoundProgram, taskUsedCount = 3, taskCount = 12,
        )
        val managed = TeamAgentPage("s9", readId = Sdk.SidecarReadContent, canManage = true, shown = true, canShow = true, access = listOf(access))
        val show = ownPage(managed)
        has(words(R.string.agent_access_spent_of, "$1.20", "$5"))
        has(words(R.string.agent_access_tasks_used, 3, 12))
        show(managed.copy(access = listOf(access.copy(spentText = "", limitText = "", boundId = Sdk.SidecarAgentBoundTime))))
        has(words(R.string.agent_access_tasks_used, 3, 12))
        hasNot(" spent")
    }

    private fun answersStayInView(how: String) {
        compose.setContent {
            URNetworkTheme {
                ApprovalsFrame(ApprovalsUi(content, KitWindow(emptyList(), KitNewest.First), request), SidecarHostState.Online, object : ApprovalsActions {}, onBack = {})
            }
        }
        val approve = button(words(R.string.bot_run_approve))
        val deny = button(words(R.string.bot_run_deny))
        deny.assertIsDisplayed().assertIsEnabled()
        approve.assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText(words(R.string.approval_more_below)).assertIsDisplayed().performClick()
        approve.assertIsDisplayed().assertIsEnabled()
        // the end of what a yes gives was what Approve waited for
        val given = compose.onNodeWithText(words(R.string.agent_access_cant_yours)).getUnclippedBoundsInRoot()
        assertTrue("$how: ${given.bottom}", given.bottom <= deny.getUnclippedBoundsInRoot().top)
    }

    /** What a yes gives is long: where it would push the answers out of a small screen, it stands at the request's end instead. */
    @Test
    @Config(qualifiers = "en-rUS-w360dp-h640dp", fontScale = 2f)
    fun theLargestTextOnASmallPhoneLeavesTheAnswersInView() = answersStayInView("upright")

    @Test
    @Config(qualifiers = "en-rUS-w780dp-h360dp-land", fontScale = 2f)
    fun theLargestTextOnAPhoneOnItsSideLeavesTheAnswersInView() = answersStayInView("on its side")

    /** The Bot area's card would offer Approve without what a yes gives: a teammate's request is decided in Pending approvals alone. */
    @Test
    fun aTeammatesRequestIsNoCardOfASession() {
        assertEquals(false, isOnBotCard(reviewRunId = "", Sdk.SidecarApprovalKindAgentRequest))
        assertEquals(false, isOnBotCard(reviewRunId = "r1", actionId = ""))
        assertEquals(true, isOnBotCard(reviewRunId = "", actionId = "mail_send"))
    }

    /** An answer that waits is a row of its own over the requests, without a word of it, and leads to its session. */
    @Test
    fun anAnswerThatWaitsStandsInPendingApprovals() {
        val waits = ApprovalsUi(PageRead(KitShown(KitBody.Empty)), KitWindow(emptyList(), KitNewest.First), answers = listOf(ApprovalAnswer("w1", "website", "mara@example.org")))
        compose.setContent {
            URNetworkTheme { ApprovalsFrame(waits, SidecarHostState.Online, object : ApprovalsActions {}, onBack = {}, openSession = { say("session $it") }) }
        }
        hasNot(words(R.string.settings_approvals_empty))
        compose.onNode(hasText("has an answer for", substring = true) and hasClickAction()).performClick()
        assertAsked("session website")
    }
}
