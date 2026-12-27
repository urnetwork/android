package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.TeamAgent
import com.bringyour.network.ui.account.team.TeamAgentAccess
import com.bringyour.network.ui.account.team.TeamAgentAnswer
import com.bringyour.network.ui.account.team.TeamAgentAsk
import com.bringyour.network.ui.account.team.TeamAgentAskContent
import com.bringyour.network.ui.account.team.TeamAgentAskFoot
import com.bringyour.network.ui.account.team.TeamAgentEnd
import com.bringyour.network.ui.account.team.TeamAgentNotice
import com.bringyour.network.ui.account.team.TeamAgentPage
import com.bringyour.network.ui.account.team.TeamAgentUse
import com.bringyour.network.ui.account.team.TeamAgentUseFrame
import com.bringyour.network.ui.account.team.TeamAgentWaitingAnswer
import com.bringyour.network.ui.account.team.TeamAgentWay
import com.bringyour.network.ui.account.team.TeamAgentsActions
import com.bringyour.network.ui.account.team.TeamAgentsFrame
import com.bringyour.network.ui.account.team.TeamAgentsUi
import com.bringyour.network.ui.account.team.teamAgentAskTitle
import com.bringyour.network.ui.bot.agents.BotAgentAccessActions
import com.bringyour.network.ui.bot.agents.agentAccess
import com.bringyour.network.ui.bot.agents.agentAnswers
import com.bringyour.network.ui.bot.agents.agentEndTitle
import com.bringyour.network.ui.bot.agents.botAgentAccessWords
import com.bringyour.network.ui.bot.run.BotThreadLinks
import com.bringyour.network.ui.bot.run.BotThreadRow
import com.bringyour.network.ui.bot.run.BotThreadRowContent
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.approvals.ApprovalAgent
import com.bringyour.network.ui.settings.approvals.ApprovalAnswer
import com.bringyour.network.ui.settings.approvals.ApprovalDetail
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.ApprovalRow
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

private const val AT = 1_735_819_200_000L
private const val DAY = 86_400_000L
private const val SMALL = "w360dp-h640dp-port-xhdpi"
private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

/** A teammate's session, drawn from invented people: the Team's list, the sheet that asks, using one, an own session's page and the approval. */
class TeamAgentsScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content), AT)

    private fun session(key: String, name: String, stateId: String, group: String = "g1", harness: String = "Claude Code", device: String = "noor-desk", person: String = "noor@example.org") =
        TeamAgent(key, name, group, harness, person, device, stateId)

    // one of each state, under two harnesses and a phone without a name for its person
    private val sessions = listOf(
        session("a", "website", Sdk.SidecarTeamAgentNone).copy(canAsk = true),
        session("b", "billing", Sdk.SidecarTeamAgentWaiting).copy(answerUntilMillis = AT + DAY, canTakeBack = true),
        session("c", "infra", Sdk.SidecarTeamAgentApproved),
        session("d", "mobile", Sdk.SidecarTeamAgentAllowed, "g2", "Codex", "mara-laptop", "mara@example.org").copy(
            levelId = Sdk.SidecarAgentLevelPrompt, limitText = "$5", untilMillis = AT + 7 * DAY, workId = Sdk.SidecarAgentWorkWorks, canOpen = true,
        ),
        session("e", "research", Sdk.SidecarTeamAgentAllowed, "g2", "Codex", "mara-laptop", "mara@example.org").copy(
            levelId = Sdk.SidecarAgentLevelLook, untilMillis = AT + DAY, workId = Sdk.SidecarAgentWorkAway, canOpen = true,
        ),
        session("f", "archive", Sdk.SidecarTeamAgentDenied, "g3", device = "build-server", person = "").copy(canAsk = true),
        session("g", "prototypes", Sdk.SidecarTeamAgentExpired, "g3", device = "build-server", person = "").copy(canAsk = true),
        session("h", "old-site", Sdk.SidecarTeamAgentEnded, "g3", device = "build-server", person = "").copy(canAsk = true),
        session("i", "notes", Sdk.SidecarTeamAgentOwn, "g4", device = "studio", person = "sam@example.com"),
    )
    private val some = TeamAgentsUi(content, sessions)

    private val look = TeamAgentAsk(
        1, sessions[0], levelIds = listOf(Sdk.SidecarAgentLevelLook, Sdk.SidecarAgentLevelPrompt), levelId = Sdk.SidecarAgentLevelLook,
        hourChoices = listOf(1, 24, 168, 720), hours = 24, canSend = true,
    )
    private val prompt = look.copy(
        levelId = Sdk.SidecarAgentLevelPrompt, limitChoices = listOf(1, 5, 20, 50), limitUsd = 5, reason = "I fix the start page before the launch.",
    )

    private val used = TeamAgentUse(2, sessions[3].copy(name = "mobile"), Sdk.SidecarAgentUseWaits, canSend = true)
    private val longAnswer = List(40) { "${it + 1}. The start page loads its pictures after the text, and each has a size of its own now." }.joinToString("\n")

    private val people = listOf(
        TeamAgentAccess("1", "mara@example.org", "mara-laptop", Sdk.SidecarAgentLevelPrompt, AT + DAY, "$1.20", "$5", isWorking = true),
        TeamAgentAccess("2", "", "sam-phone", Sdk.SidecarAgentLevelLook, AT + 7 * DAY),
    )
    private val page = TeamAgentPage("s", "Claude Code", Sdk.SidecarReadContent, canManage = true, shown = true, canShow = true, access = people)
    private val waiting = TeamAgentWaitingAnswer(
        "w", "website", "mara@example.org", "Why is the start page slow?", "Its pictures had no size, so the page moved while they loaded. I gave each one its size.",
        AT + DAY, canSend = true,
    )

    private val wanted = ApprovalAgent(
        "mara@example.org", "mara-laptop", "website", Sdk.SidecarAgentLevelPrompt, "$5", AT + 7 * DAY, "I fix the start page before the launch.\nSee https://example.org/plan",
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun list() = draw("team-sessions-compact") { Sessions(some) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun listLight() = draw("team-sessions-light-expanded", light = true) { Sessions(some) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun listRightToLeft() = draw("team-sessions-rtl") { Sessions(some) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun listLargeFont() = draw("team-sessions-large-font-compact") { Sessions(some) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun none() = draw("team-sessions-none-compact") { Sessions(TeamAgentsUi(PageRead(KitShown(KitBody.Empty)))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun one() = draw("team-sessions-one-compact") {
        Sessions(TeamAgentsUi(content, sessions.take(1), notice = TeamAgentNotice(Sdk.SidecarTeamAgentActAsk, answeredOnName = "noor-desk")))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun rulesClosed() = draw("team-sessions-rules-compact") { Sessions(TeamAgentsUi(content, sessions.take(1).map { it.copy(canAsk = false) }, rulesClosed = true)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun rulesClosedAdmin() = draw("team-sessions-rules-admin-light-compact", light = true) {
        Sessions(TeamAgentsUi(PageRead(KitShown(KitBody.Empty)), rulesClosed = true, canChangeRules = true))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun offline() = draw("team-sessions-offline-compact") { Sessions(some.copy(read = PageRead(KitShown(KitBody.Content, KitStale.Offline), AT))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun askingToLook() = draw("team-session-ask-look-compact") { Ask(look) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun askingToPrompt() = draw("team-session-ask-prompt-compact") { Ask(prompt) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun askingInPlaceLight() = draw("team-session-ask-replaces-light-expanded", light = true) { Ask(prompt.copy(replaces = true, replacesUntilMillis = AT + DAY)) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun askingFailed() = draw("team-session-ask-failed-rtl") { Ask(prompt.copy(stateId = Sdk.SidecarTeamStepFailed, errorId = Sdk.SidecarTeamAgentErrorRules)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun askingLargeFont() = draw("team-session-ask-large-font-compact") { Ask(prompt) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun works() = draw("team-session-use-works-compact") {
        Use(used.copy(stateId = Sdk.SidecarAgentUseWorks, canStop = true, sentCount = 1, answer = TeamAgentAnswer(Sdk.SidecarAgentAnswerWorking)))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun waits() = draw("team-session-use-waits-compact") { Use(used) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun away() = draw("team-session-use-away-compact") { Use(used.copy(stateId = Sdk.SidecarAgentUseAway, canSend = false)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun held() = draw("team-session-use-held-compact") { Use(used.copy(heldId = Sdk.SidecarAgentHeldModel, canSend = false)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun ended() = draw("team-session-use-ended-compact") { Use(used.copy(stateId = Sdk.SidecarAgentUseEnded, canSend = false, agent = used.agent.copy(canAsk = true))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun looks() = draw("team-session-use-look-compact") { Use(TeamAgentUse(2, sessions[4], Sdk.SidecarAgentUseWorks)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun answerWaits() = draw("team-session-use-answer-waiting-compact") { Use(used.copy(answer = TeamAgentAnswer(Sdk.SidecarAgentAnswerWaiting))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun answerNotSent() = draw("team-session-use-answer-not-sent-compact") { Use(used.copy(answer = TeamAgentAnswer(Sdk.SidecarAgentAnswerNotSent))) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun answerSentLight() = draw("team-session-use-answer-light-expanded", light = true) { Use(used.copy(answer = TeamAgentAnswer(Sdk.SidecarAgentAnswerSent, waiting.text))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun answerLong() = draw("team-session-use-answer-long-compact") { Use(used.copy(answer = TeamAgentAnswer(Sdk.SidecarAgentAnswerSent, longAnswer))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun hidden() = draw("bot-session-access-off-compact") { Own(page.copy(shown = false, access = emptyList())) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun shown() = draw("bot-session-access-compact") { Own(page) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun shownRightToLeft() = draw("bot-session-access-rtl") { Own(page) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun anotherMakers() = draw("bot-session-access-harness-compact") {
        val counted = people[0].copy(boundId = Sdk.SidecarAgentBoundProgram, taskUsedCount = 3, taskCount = 12)
        Own(page.copy(access = listOf(counted, counted.copy(key = "3", personName = "sam@example.org", boundId = Sdk.SidecarAgentBoundTime, isWorking = false))))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun elsewhere() = draw("bot-session-access-elsewhere-compact") { Own(TeamAgentPage("s", readId = Sdk.SidecarReadContent, answeredOnName = "studio")) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun ending() = draw("bot-session-access-end-compact") {
        DialogOver(page = { Own(page) }) {
            KitConfirmContent(
                title = agentEndTitle(TeamAgentEnd(1, "mara@example.org")),
                body = stringResource(R.string.agent_access_end_line),
                confirm = KitAction(stringResource(R.string.repo_access_end), danger = true) {},
                onDismiss = {},
            )
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun answerOut() = draw("bot-session-answer-compact") { Own(page.copy(answers = listOf(waiting))) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun answerOutLongLight() = draw("bot-session-answer-long-light-expanded", light = true) { Own(page.copy(answers = listOf(waiting.copy(text = longAnswer)))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun answerOutTooLong() = draw("bot-session-answer-too-long-compact") {
        Own(page.copy(answers = listOf(waiting.copy(canSend = false, blockedId = Sdk.SidecarAgentBlockedLong))))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun answerOutEnded() = draw("bot-session-answer-ended-compact") {
        Own(page.copy(access = emptyList(), answers = listOf(waiting.copy(canSend = false, blockedId = Sdk.SidecarAgentBlockedEnded))))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun answerOutSending() = draw("bot-session-answer-sending-compact") { Own(page.copy(answers = listOf(waiting.copy(isSending = true)))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun guest() = draw("bot-session-guest-compact") {
        KitScreen(title = "website", onBack = {}) {
            KitColumn {
                val rows = listOf(
                    BotThreadRow("1", 1, Sdk.SidecarThreadUser, person = true) to "Give each picture its size.",
                    BotThreadRow("2", 2, Sdk.SidecarThreadUser, guest = true, guestName = "mara@example.org") to waiting.taskText,
                    BotThreadRow("3", 3, Sdk.SidecarThreadUser, guest = true) to "And the pages under it?",
                )
                for ((row, text) in rows) block(row.key) { BotThreadRowContent(row, text, object : BotThreadLinks {}) { null } }
            }
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalToLook() = draw("settings-approval-session-look-compact") { Approval(wanted.copy(levelId = Sdk.SidecarAgentLevelLook, limitText = "")) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalToPrompt() = draw("settings-approval-session-compact") { Approval(wanted) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun approvalReplacesLight() = draw("settings-approval-session-replaces-light-expanded", light = true) { Approval(wanted.copy(replaces = true, replacesUntilMillis = AT + DAY)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalAnotherMakers() = draw("settings-approval-session-harness-compact") {
        Approval(wanted.copy(way = TeamAgentWay(Sdk.SidecarAgentWayProgram, Sdk.SidecarAgentBoundProgram, 12, 30, "Codex")))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalUnknown() = draw("settings-approval-session-unknown-compact") { Approval(wanted.copy(agentName = "")) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun approvalLargeFont() = draw("settings-approval-session-large-font-compact") { Approval(wanted) }

    // a small phone, upright and on its side: what a yes gives is the request's end there, and the answers stay in view
    @Test @Config(qualifiers = SMALL, fontScale = 2f)
    fun approvalLargeFontSmall() = draw("settings-approval-session-large-font-small") { Approval(wanted) }

    @Test @Config(qualifiers = "de-rDE-$SMALL", fontScale = 2f)
    fun approvalLargeFontSmallGerman() = draw("settings-approval-session-large-font-small-de") { Approval(wanted) }

    @Test @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun approvalLargeFontCompactHeight() = draw("settings-approval-session-large-font-compact-height") { Approval(wanted) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun approvalRightToLeft() = draw("settings-approval-session-rtl") { Approval(wanted) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalsAnswers() = draw("settings-approvals-answers-compact") {
        ApprovalsFrame(
            ApprovalsUi(content, KitWindow(listOf(request), KitNewest.First), answers = listOf(ApprovalAnswer("w", "website", "mara@example.org"))),
            SidecarHostState.Online, object : ApprovalsActions {}, onBack = {},
        )
    }

    private val request = ApprovalRow("k", Sdk.SidecarApprovalKindAgentRequest, "", "mara-laptop", AT, subject = "website")

    @Composable
    private fun Sessions(ui: TeamAgentsUi) = TeamAgentsFrame(ui, SidecarHostState.Online, object : TeamAgentsActions {}, onBack = {})

    @Composable
    private fun Ask(ask: TeamAgentAsk) = SheetOver(page = { Sessions(some) }) {
        val actions = object : TeamAgentsActions {}
        KitSheetContent(teamAgentAskTitle(ask), foot = { TeamAgentAskFoot(ask, actions) }) { TeamAgentAskContent(ask, actions) }
    }

    @Composable
    private fun Use(use: TeamAgentUse) = TeamAgentUseFrame(TeamAgentsUi(content, use = use), SidecarHostState.Online, object : TeamAgentsActions {}, onBack = {})

    // the parts of an own session's page that are about the Team, under its name
    @Composable
    private fun Own(page: TeamAgentPage) {
        val ui = TeamAgentsUi(content, page = page)
        val words = botAgentAccessWords(ui)
        val actions = object : BotAgentAccessActions {}
        KitScreen(title = "website", onBack = {}) {
            KitColumn {
                agentAnswers(ui, words, actions)
                agentAccess(page, words, actions)
            }
        }
    }

    @Composable
    private fun Approval(agent: ApprovalAgent) = ApprovalsFrame(
        ApprovalsUi(
            content,
            KitWindow(listOf(request), KitNewest.First),
            ApprovalDetail(
                1, "k", Sdk.SidecarApprovalKindAgentRequest, deviceName = "mara-laptop", atMillis = AT, page = ApprovalPage(worded = true),
                agent = agent, asksPresence = true, offersApprove = true, canApprove = true, canDeny = true,
            ),
        ),
        SidecarHostState.Online, object : ApprovalsActions {}, onBack = {},
    )

    private fun draw(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }
}
