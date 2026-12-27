package com.bringyour.network.ui.bot.agents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.account.team.TeamAgentAccess
import com.bringyour.network.ui.account.team.TeamAgentEnd
import com.bringyour.network.ui.account.team.TeamAgentPage
import com.bringyour.network.ui.account.team.TeamAgentWaitingAnswer
import com.bringyour.network.ui.account.team.TeamAgentsUi
import com.bringyour.network.ui.account.team.agentAccessNotice
import com.bringyour.network.ui.account.team.agentLevelWord
import com.bringyour.network.ui.account.team.agentPersonName
import com.bringyour.network.ui.account.team.repoAccessName
import com.bringyour.network.ui.account.team.repoAccessUntil
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk

/** What the person does about who uses their agent: each a tap of their own on this page, never a notification's button. */
internal interface BotAgentAccessActions {
    fun setShown(shown: Boolean) = Unit
    fun askEnd(accessKey: String) = Unit
    fun cancelEnd() = Unit
    fun confirmEnd(id: Long) = Unit
    fun sendAnswer(id: String) = Unit
    fun keepAnswer(id: String) = Unit
    fun dismissNotice() = Unit
}

/** The words of an own agent's access that stand outside its rows. */
internal class BotAgentAccessWords(
    val notice: String?,
    val title: String,
    val who: String,
    val nobody: String,
    // where a waiting answer is sent, and where the session is shown to the Team; null where that device has no name
    val elsewhere: String,
    val shownElsewhere: String?,
    val cantShow: String?,
)

@Composable
internal fun botAgentAccessWords(ui: TeamAgentsUi?) = BotAgentAccessWords(
    notice = ui?.notice?.takeIf { ui.page != null }?.let { agentAccessNotice(it) },
    title = stringResource(R.string.approval_field_access),
    who = stringResource(R.string.repo_access_who),
    nobody = stringResource(R.string.repo_access_nobody),
    elsewhere = ui?.page?.answeredOnName.orEmpty().let { device ->
        if (device.isEmpty()) stringResource(R.string.bot_run_request_elsewhere) else stringResource(R.string.bot_run_answer_on_one, pageName(device))
    },
    shownElsewhere = ui?.page?.answeredOnName.orEmpty().ifEmpty { null }?.let { stringResource(R.string.repo_access_error_elsewhere, pageName(it)) },
    cantShow = when (ui?.page?.showReasonId) {
        Sdk.SidecarAgentShowClosed -> stringResource(R.string.agent_access_rules_closed)
        else -> null
    },
)

/** The answers that wait for the person, first on the page: nothing goes to a teammate before they read it and send it. */
internal fun KitColumnScope.agentAnswers(ui: TeamAgentsUi?, words: BotAgentAccessWords, actions: BotAgentAccessActions) {
    if (words.notice != null) {
        block("access-notice") { KitMessage(words.notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true) }
    }
    val page = ui?.page?.takeIf { it.readId == Sdk.SidecarReadContent } ?: return
    for (answer in page.answers) block("answer:" + answer.id) { AgentAnswerCard(answer, page.canManage, words.elsewhere, actions) }
}

/** The answer to the letter as it goes out, whole. Neither of its two buttons stands out: the person chooses. */
@Composable
internal fun AgentAnswerCard(answer: TeamAgentWaitingAnswer, canManage: Boolean, elsewhere: String, actions: BotAgentAccessActions) = KitGroup {
    val person = agentPersonName(answer.personName)
    Column(Modifier.fillMaxWidth().padding(KitSpace.edge), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        KitNote(stringResource(R.string.agent_access_answer_ready, pageName(answer.agentName), person), tone = KitTone.Caution)
        KitNote(stringResource(R.string.agent_access_task))
        KitText("“" + answer.taskText + "”", KitType.body.merge(writtenText), TextMuted)
        KitCode(answer.text, words = true)
        when {
            answer.blockedId == Sdk.SidecarAgentBlockedLong -> KitNote(stringResource(R.string.agent_access_answer_long), tone = KitTone.Caution)
            answer.blockedId.isNotEmpty() -> KitNote(stringResource(R.string.agent_access_answer_ended), tone = KitTone.Caution)
            answer.untilMillis != 0L -> KitNote(stringResource(R.string.agent_access_answer_until, pageDate(answer.untilMillis, time = true)))
        }
        if (!canManage) {
            KitNote(elsewhere)
            return@Column
        }
        val keep: @Composable () -> Unit = {
            KitButton(
                KitAction(stringResource(R.string.agent_access_answer_keep), enabled = !answer.isSending && !answer.isKeeping) { actions.keepAnswer(answer.id) },
                KitWeight.Secondary,
                fill = true,
                busy = answer.isKeeping,
            )
        }
        // only Don't send is left
        if (answer.blockedId.isNotEmpty()) keep() else KitButtonPair(
            secondary = keep,
            primary = {
                KitButton(
                    KitAction(stringResource(R.string.agent_access_answer_send, person), enabled = answer.canSend && !answer.isSending && !answer.isKeeping) { actions.sendAnswer(answer.id) },
                    KitWeight.Secondary,
                    fill = true,
                    busy = answer.isSending,
                )
            },
        )
    }
}

/** Whether the Team sees the agent, and who may use it, as on a repository's page. */
internal fun KitColumnScope.agentAccess(page: TeamAgentPage?, words: BotAgentAccessWords, actions: BotAgentAccessActions) {
    when {
        page == null -> Unit
        page.readId == Sdk.SidecarReadLoading -> block("access-loading") { KitSkeleton(1) }
        page.readId != Sdk.SidecarReadContent -> Unit
        !page.canManage -> if (words.shownElsewhere != null) {
            title(words.title, key = "access-title")
            group("access-shown") { KitRow(stringResource(R.string.agent_access_for_team), titleLines = KIT_WHOLE, supporting = words.shownElsewhere) }
        }
        else -> {
            if (page.canShow || words.cantShow != null) title(words.title, key = "access-title")
            if (page.canShow) group("access-shown") { AgentShownRow(page, actions) } else if (words.cantShow != null) note(words.cantShow, key = "access-cant-show")
            title(words.who, key = "access-who")
            if (page.access.isEmpty()) note(words.nobody, key = "access-nobody")
            rows(page.access, { "access:" + it.key }) { AgentAccessRow(it, actions) }
        }
    }
}

@Composable
private fun AgentShownRow(page: TeamAgentPage, actions: BotAgentAccessActions) {
    val words = stringResource(R.string.agent_access_for_team)
    KitRow(
        title = words,
        titleLines = KIT_WHOLE,
        supporting = stringResource(if (page.shown) R.string.agent_access_for_team_on else R.string.agent_access_for_team_off),
        end = if (page.isChanging) KitEnd.Busy(words) else KitEnd.Switch(page.shown, actions::setShown),
    )
}

// what bounds a teammate's tasks where another maker's harness works on them: their number too
private val COUNTED_BOUNDS = setOf(Sdk.SidecarAgentBoundProgram, Sdk.SidecarAgentBoundTime)

@Composable
private fun AgentAccessRow(access: TeamAgentAccess, actions: BotAgentAccessActions) {
    val end = stringResource(R.string.repo_access_end)
    KitRow(
        title = repoAccessName(access.personName, access.deviceName),
        supporting = listOfNotNull(
            kitFacts(agentLevelWord(access.levelId)?.let { stringResource(it) }, repoAccessUntil(access.untilMillis, open = null)),
            // tasks whose cost nobody measures have no amount
            if (access.levelId != Sdk.SidecarAgentLevelPrompt || access.boundId == Sdk.SidecarAgentBoundTime) {
                null
            } else {
                stringResource(R.string.agent_access_spent_of, access.spentText, access.limitText)
            },
            if (access.levelId == Sdk.SidecarAgentLevelPrompt && access.boundId in COUNTED_BOUNDS) {
                stringResource(R.string.agent_access_tasks_used, access.taskUsedCount, access.taskCount)
            } else {
                null
            },
            if (access.isWorking) stringResource(R.string.agent_access_works_for_them) else null,
        ).joinToString("\n"),
        end = if (access.isEnding) KitEnd.Busy(end) else KitEnd.Act(KitAction(end, danger = true) { actions.askEnd(access.key) }),
    )
}

@Composable
internal fun AgentEndQuestion(end: TeamAgentEnd, actions: BotAgentAccessActions) = KitConfirm(
    title = agentEndTitle(end),
    body = stringResource(R.string.agent_access_end_line),
    confirm = KitAction(stringResource(R.string.repo_access_end), danger = true) { actions.confirmEnd(end.id) },
    onDismiss = actions::cancelEnd,
)

@Composable
internal fun agentEndTitle(end: TeamAgentEnd): String = stringResource(R.string.agent_access_end_title, agentPersonName(end.personName, end.deviceName))
