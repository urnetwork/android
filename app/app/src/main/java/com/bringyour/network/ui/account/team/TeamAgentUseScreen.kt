package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotComposer
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.sdk.Sdk

/**
 * A teammate's agent that this person may use: what it does, a task for it, and
 * the newest task's answer once the teammate sent it. What is left of the limit
 * is the teammate's to know, and there is no list of what was sent before.
 */
@Composable
internal fun TeamAgentUseFrame(ui: TeamAgentsUi?, host: SidecarHostState, actions: TeamAgentsActions, onBack: () -> Unit) {
    val use = ui?.use
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = "", failed = stringResource(R.string.something_went_wrong))
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    // of this opening: a new controller counts from the start
    var taken by remember(use?.id) { mutableLongStateOf(use?.sentCount ?: 0) }
    LaunchedEffect(use?.id, use?.sentCount) {
        val count = use?.sentCount ?: return@LaunchedEffect
        // only a task that was taken is gone from the field
        if (taken < count) draft = TextFieldValue()
        taken = count
    }
    val notice = ui?.notice?.let { agentAccessNotice(it) }
    val whose = use?.agent?.let { kitFacts(agentPlace(it.harnessName, it.deviceName), it.personName.ifEmpty { null }?.let { name -> pageAddress(name) }) }
    val answer = stringResource(R.string.agent_access_answer)
    val ask = stringResource(R.string.agent_access_ask)
    val answerWords = use?.let { answerLine(it) }
    val answerText = use?.answer?.takeIf { it.stateId == Sdk.SidecarAgentAnswerSent }?.text
    KitScreen(title = if (use == null) stringResource(R.string.agent_access_title) else pageName(use.agent.name), onBack = onBack) {
        KitColumn {
            if (notice != null) {
                block("notice") { KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true) }
            }
            if (whose != null) note(whose, key = "whose")
            read(read.shown, words, onRetry = actions::refresh) {
                if (use == null || use.stateId == Sdk.SidecarAgentUseLoading) {
                    block("loading") { KitSkeleton(1) }
                    return@read
                }
                group("state") {
                    UseStateRow(use, actions)
                    UseBoundRows(use)
                }
                // for more than was given, or for a new limit: the list opens this page instead of asking
                if (use.agent.canAsk) {
                    block("ask") { KitButton(KitAction(ask) { actions.startAsk(use.agent.key) }, KitWeight.Secondary) }
                }
                if (answerText != null) {
                    title(answer, key = "answer-title")
                    block("answer") { AnswerText(answerText) }
                } else if (answerWords != null) {
                    note(answerWords, key = "answer-line")
                }
                if (use.heldId.isNotEmpty()) block("held") { KitNote(agentHeld(use.heldId, use.way?.harnessName.orEmpty()), tone = KitTone.Caution) }
                if (use.agent.levelId == Sdk.SidecarAgentLevelPrompt) task(use, draft, { draft = it }, actions)
                if (use.stateId != Sdk.SidecarAgentUseEnded) {
                    group("give-up") {
                        KitRow(stringResource(R.string.agent_access_give_up), titleLines = KIT_WHOLE, danger = true, onClick = { actions.askGiveUp(use.agent.key) })
                    }
                }
            }
        }
    }
    ui?.end?.takeIf { it.isOwnAccess }?.let { AgentGiveUpQuestion(it, actions) }
}

/** What the agent does now, and what the person may do with it. */
@Composable
private fun UseStateRow(use: TeamAgentUse, actions: TeamAgentsActions) {
    val stop = stringResource(R.string.bot_run_stop)
    KitRow(
        title = when (use.stateId) {
            Sdk.SidecarAgentUseWorks -> stringResource(R.string.agent_access_works)
            Sdk.SidecarAgentUseWaits -> stringResource(R.string.agent_access_waits)
            Sdk.SidecarAgentUseAway -> stringResource(R.string.agent_access_away_line)
            else -> stringResource(R.string.agent_access_ended_line)
        },
        titleLines = KIT_WHOLE,
        supporting = if (use.stateId == Sdk.SidecarAgentUseEnded) null else teamAgentAllowed(use.agent),
        end = when {
            use.isStopping -> KitEnd.Busy(stop)
            use.stateId == Sdk.SidecarAgentUseWorks && use.canStop -> KitEnd.Act(KitAction(stop) { actions.stopTask(use.id) })
            else -> KitEnd.None
        },
    )
}

/** The words where there is no answer to read; null where the state says it, or no task was given yet. */
@Composable
private fun answerLine(use: TeamAgentUse): String? = when (use.answer?.stateId) {
    Sdk.SidecarAgentAnswerWaiting -> stringResource(R.string.agent_access_answer_waiting, agentPersonName(use.agent.personName, use.agent.deviceName))
    Sdk.SidecarAgentAnswerNotSent -> stringResource(R.string.agent_access_answer_not_sent, agentPersonName(use.agent.personName, use.agent.deviceName))
    Sdk.SidecarAgentAnswerNone -> stringResource(R.string.agent_access_answer_none)
    else -> null
}

/** The answer, whole, as text alone. */
@Composable
private fun AnswerText(text: String) {
    val copy = rememberKitCopy()
    val label = stringResource(R.string.agent_access_answer)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        KitCode(text, words = true)
        KitButton(KitAction(stringResource(R.string.copy)) { copy(label, text, sensitive = false) }, KitWeight.Text)
    }
}

/** The field for a task, and what the agent never does for this person. */
private fun KitColumnScope.task(use: TeamAgentUse, draft: TextFieldValue, onDraft: (TextFieldValue) -> Unit, actions: TeamAgentsActions) {
    if (use.stateId != Sdk.SidecarAgentUseWorks && use.stateId != Sdk.SidecarAgentUseWaits) return
    block("task") {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            BotComposer(
                value = draft,
                onChange = onDraft,
                placeholder = stringResource(R.string.bot_agent_message, pageName(use.agent.name)),
                canSend = use.canSend && draft.text.isNotBlank(),
                sending = use.isSending,
                onSend = { actions.sendTask(use.id, draft.text) },
                enabled = use.canSend || use.isSending,
            )
            KitNote(agentCant(use.agent.personName, use.agent.deviceName))
        }
    }
}

/** Why the agent did nothing more. One that this build doesn't know is said all the same. */
@Composable
internal fun agentHeld(heldId: String, harnessName: String): String = if (heldId == Sdk.SidecarAgentHeldProgram) {
    stringResource(R.string.agent_access_held_program, pageName(harnessName))
} else {
    stringResource(agentHeldWords(heldId))
}

@StringRes
private fun agentHeldWords(heldId: String): Int =
    when (heldId) {
        Sdk.SidecarAgentHeldLimit -> R.string.agent_access_held_limit
        Sdk.SidecarAgentHeldEnded -> R.string.agent_access_held_ended
        Sdk.SidecarAgentHeldModel -> R.string.agent_access_held_model
        Sdk.SidecarAgentHeldTool -> R.string.agent_access_held_tool
        Sdk.SidecarAgentHeldTasks -> R.string.agent_access_held_tasks
        Sdk.SidecarAgentHeldTime -> R.string.agent_access_held_time
        Sdk.SidecarAgentHeldTerms -> R.string.agent_access_held_terms
        else -> R.string.agent_access_held
    }

/** What bounds the person's tasks where another maker's harness works on them. How many are left only the one it belongs to sees. */
@Composable
private fun UseBoundRows(use: TeamAgentUse) {
    val way = use.way ?: return
    if (way.boundId == Sdk.SidecarAgentBoundProgram) {
        KitRow(stringResource(R.string.agent_access_limit), end = KitEnd.Value(use.agent.limitText))
    }
    if (way.boundId == Sdk.SidecarAgentBoundProgram || way.boundId == Sdk.SidecarAgentBoundTime) {
        KitRow(stringResource(R.string.agent_access_tasks_yours, way.taskCount, way.taskMinutes), titleLines = KIT_WHOLE)
    }
}

@Composable
private fun AgentGiveUpQuestion(end: TeamAgentEnd, actions: TeamAgentsActions) = KitConfirm(
    title = stringResource(R.string.agent_access_give_up_title),
    body = stringResource(R.string.agent_access_give_up_line),
    confirm = KitAction(stringResource(R.string.agent_access_give_up), danger = true) { actions.confirmEnd(end.id) },
    onDismiss = actions::cancelEnd,
)
