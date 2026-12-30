package com.bringyour.network.ui.bot.agents

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.account.team.TeamAgentsUi
import com.bringyour.network.ui.bot.programs.workCountWords
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageHostAction
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageStale
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.settings.skills.SkillSwitchRow
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/**
 * T8 (DESIGN-UI T8) over [viewModel]: what the agent is and does, and a row
 * for its summaries, its threads, the agents it started and its runs on this
 * device, each of which opens on a page of its own.
 */
@Composable
internal fun BotAgentPage(
    viewModel: BotAgentViewModel,
    onBack: () -> Unit,
    onAgent: (name: String) -> Unit,
    onMessage: () -> Unit,
    onRun: (runId: String) -> Unit,
    onReviewer: () -> Unit,
    onAmplifiers: (agentId: String) -> Unit,
) {
    val ui = viewModel.sidecar.shown()
    val host by viewModel.host.collectAsStateWithLifecycle()
    val access = viewModel.access.shown()
    // the controller that opens after a background holds no page
    LaunchedEffect(viewModel.access.holder) { viewModel.access.controller?.openPage(viewModel.name) }
    val now = rememberMinute()
    var part by rememberSaveable { mutableStateOf<BotAgentPart?>(null) }
    BotAgentFrame(
        name = viewModel.name,
        ui = ui,
        host = host.takeIf { ui == null },
        nowMillis = now,
        actions = viewModel.actions,
        onBack = onBack,
        onAgent = onAgent,
        onMessage = onMessage,
        onRun = onRun,
        onReviewer = onReviewer,
        onAmplifiers = onAmplifiers,
        part = part,
        onPart = { part = it },
        access = access,
        accessActions = viewModel.accessActions,
        address = viewModel.address.shown(),
        addressActions = viewModel.addressActions,
    )
    ui?.threadShown?.let { BotThreadSheet(ui.thread, it, now, viewModel.actions::closeThread, viewModel.actions::retry) }
}

/** What of an agent opens on a page of its own from T8. */
internal enum class BotAgentPart { Summaries, Threads, Children, Runs }

/** T8 drawn from state alone: what the agent is, then a row for each thing it has, which opens it. [part] is the one that is open. */
@Composable
internal fun BotAgentFrame(
    name: String,
    ui: BotAgentUi?,
    host: SidecarHostState?,
    nowMillis: Long,
    actions: BotAgentActions,
    onBack: () -> Unit,
    onAgent: (String) -> Unit,
    onMessage: () -> Unit,
    onRun: (String) -> Unit,
    onReviewer: (() -> Unit)? = null,
    onAmplifiers: ((agentId: String) -> Unit)? = null,
    part: BotAgentPart? = null,
    onPart: (BotAgentPart?) -> Unit = {},
    // who of the Team may use it, null where there is no Team or this isn't known yet
    access: TeamAgentsUi? = null,
    accessActions: BotAgentAccessActions = object : BotAgentAccessActions {},
    // its email address, null while nothing of it is known
    address: BotAgentAddressUi? = null,
    addressActions: BotAgentAddressActions = object : BotAgentAddressActions {},
) {
    val unavailable = stringResource(R.string.sidecar_state_unavailable)
    val words = KitReadWords(
        empty = stringResource(R.string.bot_agent_gone),
        failed = stringResource(R.string.something_went_wrong),
        unavailable = if (host != null) stringResource(sidecarStateWords(host).lineId) else unavailable,
        notAllowed = unavailable,
        stale = ui?.let { pageStale(it.shown, it.updatedAtMillis) },
        unavailableAction = host?.let { pageHostAction(it) },
    )
    val shown = if (host != null) pageReadOf(host).shown else ui?.shown ?: KitShown(KitBody.Skeleton)
    val facts = ui?.facts
    val endWords = ui?.let { agentEndWords(it.end, name) }.orEmpty()
    // also of a session that no longer runs: an answer may wait still, and an access can be ended
    val shared = access.takeIf { host == null && shown.body != KitBody.Skeleton }
    val accessWords = botAgentAccessWords(shared)
    if (part != null && facts != null) {
        BackHandler { onPart(null) }
        KitScreen(title = partTitle(part, name, ui), onBack = { onPart(null) }) {
            KitColumn {
                read(shown, words, onRetry = actions::retry, skeletonRows = 4) {}
                when (part) {
                    BotAgentPart.Summaries -> group("summaries") { ui.summaries.forEach { BotAgentSummaryText(it, nowMillis) } }
                    BotAgentPart.Threads -> rows(ui.threads, key = { it.key }) { BotAgentThreadRow(it, nowMillis, actions) }
                    BotAgentPart.Children -> rows(ui.children, key = { it.key }) { BotAgentChildRow(it, onAgent) }
                    BotAgentPart.Runs -> rows(ui.runs, key = { it.key }) { BotAgentRunRow(it, nowMillis, onRun) }
                }
            }
        }
        return
    }
    val ownAddress = address.takeIf { host == null && facts != null }
    val addressSaid = agentAddressSaid(ownAddress)
    var addressAsked by rememberSaveable { mutableStateOf("") }
    var asksEnd by remember { mutableStateOf(false) }
    // it ended meanwhile, or can't be ended here any more: nothing is left to confirm, also for a new agent of its name
    LaunchedEffect(ui?.end?.canEnd) { if (ui?.end?.canEnd != true) asksEnd = false }
    KitScreen(
        title = name,
        onBack = onBack,
        primary = if (host != null || ui?.canMessage != true) null else KitAction(stringResource(R.string.bot_agent_message, name), onClick = onMessage),
    ) {
        KitColumn {
            agentAnswers(shared, accessWords, accessActions)
            read(shown, words, onRetry = actions::retry, skeletonRows = 4) {
                if (facts == null) return@read
                group("facts") {
                    KitFacts(agentFacts(facts))
                    ui.library?.let { SkillSwitchRow(stringResource(R.string.skill_library_title), it.on, it.errorId, it.errorText, onChange = actions::setLibraryOn) }
                }
                group("parts") {
                    BotAgentStartedRow(facts, nowMillis, onAgent)
                    val latest = ui.summaries.firstOrNull()
                    KitRow(
                        title = stringResource(R.string.bot_agent_summary),
                        supporting = when {
                            latest == null -> stringResource(R.string.bot_agent_no_summaries)
                            latest.withheld -> stringResource(R.string.bot_agent_summary_withheld)
                            else -> latest.text
                        },
                        supportingLines = 2,
                        end = if (latest == null) KitEnd.None else KitEnd.Go(),
                        onClick = if (latest == null) null else ({ onPart(BotAgentPart.Summaries) }),
                    )
                    PartRow(stringResource(R.string.bot_agent_threads), ui.threadCount, stringResource(R.string.bot_agent_no_threads)) { onPart(BotAgentPart.Threads) }
                    if (0 < ui.childCount) PartRow(stringResource(R.string.bot_agents_started_by, name), ui.childCount, "") { onPart(BotAgentPart.Children) }
                    if (ui.runsShown.body == KitBody.Failed) {
                        val retry = KitAction(stringResource(R.string.retry), onClick = actions::retry)
                        KitRow(title = stringResource(R.string.bot_sessions_title), supporting = stringResource(R.string.something_went_wrong), end = KitEnd.Act(retry))
                    } else {
                        val none = when (ui.runsShown.body) {
                            KitBody.Skeleton -> stringResource(R.string.loading)
                            KitBody.Content, KitBody.Empty -> stringResource(R.string.bot_agent_no_runs)
                            // no harness runs on this device, so there is nothing its runs could be read through
                            else -> unavailable
                        }
                        PartRow(stringResource(R.string.bot_sessions_title), ui.runCount, none) { onPart(BotAgentPart.Runs) }
                    }
                    if (!facts.retired) {
                        onReviewer?.let { KitRow(title = stringResource(R.string.delivery_review_title), end = KitEnd.Go(), onClick = it) }
                        // its mentor and its memory are chosen on the session that is open here
                        if (onAmplifiers != null && facts.openAgentId.isNotEmpty()) {
                            KitRow(title = stringResource(R.string.amp_title), end = KitEnd.Go(), onClick = { onAmplifiers(facts.openAgentId) })
                        }
                    }
                }
            }
            agentAddress(ownAddress, addressSaid, ended = facts?.retired == true) { addressAsked = it }
            agentAccess(shared?.page, accessWords, accessActions)
            // apart from the rest, and what came of it stands also once the agent has left the lists
            ui?.let { agentEnd(it.end) { asksEnd = true } }
            endWords.forEachIndexed { at, line -> note(line, key = "end:$at") }
        }
    }
    access?.end?.takeUnless { it.isOwnAccess }?.let { AgentEndQuestion(it, accessActions) }
    ownAddress?.let { BotAgentAddressQuestion(addressAsked, it, addressActions) { addressAsked = "" } }
    if (asksEnd && ui?.end?.canEnd == true) {
        KitConfirm(
            title = stringResource(R.string.bot_agent_end_title, pageName(name)),
            body = stringResource(R.string.bot_agent_end_body),
            confirm = KitAction(stringResource(R.string.bot_agent_end), danger = true) {
                asksEnd = false
                actions.end()
            },
            onDismiss = { asksEnd = false },
        )
    }
}

/** End agent, the last row: only where the sdk offers it, and off while it is at work. */
private fun KitColumnScope.agentEnd(end: BotAgentEnd, onEnd: () -> Unit) {
    if (!end.canEnd && !end.ending) return
    group("end") {
        val words = stringResource(R.string.bot_agent_end)
        KitRow(
            title = words,
            end = if (end.ending) KitEnd.Busy(words) else KitEnd.None,
            danger = true,
            onClick = if (end.ending) null else onEnd,
        )
    }
}

/** What came of ending it. An answer that was lost is never told as a failure. */
@Composable
private fun agentEndWords(end: BotAgentEnd, name: String): List<String> = when (end.outcome) {
    Sdk.SidecarAgentEndDone -> listOfNotNull(
        stringResource(R.string.bot_agent_end_done, pageName(name)),
        if (end.retired) null else stringResource(R.string.bot_agent_end_later),
    )
    Sdk.SidecarAgentEndNotHere -> listOf(stringResource(R.string.bot_agent_end_not_here, pageName(name)))
    Sdk.SidecarAgentEndFailed -> listOf(stringResource(R.string.bot_agent_end_failed, pageName(name)))
    Sdk.SidecarAgentEndUnsure -> listOf(stringResource(R.string.bot_agent_end_unsure, pageName(name)))
    else -> emptyList()
}

/** A thing the agent has: how many, and a way to them; or that there are none. */
@Composable
private fun PartRow(title: String, count: Int, none: String, onOpen: () -> Unit) {
    if (count == 0) KitRow(title = title, supporting = none) else KitRow(title = title, end = KitEnd.Go(kitCount(count)), onClick = onOpen)
}

@Composable
private fun partTitle(part: BotAgentPart, name: String, ui: BotAgentUi): String = when (part) {
    BotAgentPart.Summaries -> stringResource(R.string.bot_agent_summary)
    BotAgentPart.Threads -> counted(stringResource(R.string.bot_agent_threads), ui.threadCount, ui.threads.size)
    BotAgentPart.Children -> counted(stringResource(R.string.bot_agents_started_by, name), ui.childCount, ui.children.size)
    BotAgentPart.Runs -> counted(stringResource(R.string.bot_sessions_title), ui.runCount, ui.runs.size)
}

@Composable
private fun BotAgentStartedRow(facts: BotAgentFacts, nowMillis: Long, onAgent: (String) -> Unit) {
    val started = facts.startedAtMillis.takeIf { 0 < it }?.let { pageTime(it, nowMillis) }
    if (facts.parentName.isNotEmpty()) {
        KitRow(
            title = if (started == null) {
                stringResource(R.string.bot_agents_started_by, facts.parentName)
            } else {
                stringResource(R.string.bot_agent_started_by_at, facts.parentName, started)
            },
            end = KitEnd.Go(),
            onClick = { onAgent(facts.parentName) },
        )
    } else if (started != null) {
        KitRow(title = stringResource(R.string.bot_agent_started_by_you_at, started))
    }
}

@Composable
private fun BotAgentChildRow(child: BotAgent, onAgent: (String) -> Unit) {
    KitRow(
        title = child.key,
        supporting = kitFacts(child.hostName, child.task),
        supportingLines = 1,
        end = KitEnd.Status(botAgentDot(child.state, child.retired, child.stopped), stringResource(botAgentStateWords(child.state, child.retired, child.stopped))),
        onClick = { onAgent(child.key) },
    )
}

@Composable
private fun BotAgentRunRow(run: BotAgentRun, nowMillis: Long, onRun: (String) -> Unit) {
    KitRow(
        title = pageTime(run.lastMillis, nowMillis),
        supporting = kitFacts(run.model, pluralStringResource(R.plurals.bot_agent_run_entries, run.entryCount, run.entryCount)),
        end = if (run.open) KitEnd.Chip(stringResource(R.string.bot_agent_run_open), KitTone.Info) else KitEnd.Go(),
        onClick = { onRun(run.key) },
    )
}

// how many there are, where not all of them are here
@Composable
private fun counted(title: String, count: Int, shown: Int): String =
    if (shown < count) stringResource(R.string.bot_sessions_group_count, title, count) else title

@Composable
private fun agentFacts(facts: BotAgentFacts): List<KitFact> = buildList {
    val state = kitFacts(listOf(stringResource(botAgentStateWords(facts.state, facts.retired, facts.stopped))) + workCountWords(facts.counts)).orEmpty()
    if (facts.trusted) {
        add(KitFact(stringResource(R.string.bot_agent_status), state))
    } else {
        add(KitFact(stringResource(R.string.bot_agent_status), kitFacts(state, stringResource(R.string.bot_agents_unverified)).orEmpty(), KitTone.Caution))
    }
    fun add(label: String, value: String) {
        if (value.isNotBlank()) add(KitFact(label, value))
    }
    add(stringResource(R.string.bot_agent_task), kitFacts(facts.task, facts.activity).orEmpty())
    add(stringResource(R.string.bot_agent_runs_on), facts.hostName)
    add(stringResource(R.string.bot_agent_model), facts.model)
    add(
        stringResource(R.string.bot_agent_harness),
        kitFacts(
            facts.harness,
            when (facts.strength) {
                "strong" -> stringResource(R.string.bot_harness_strong)
                "weak" -> stringResource(R.string.bot_harness_weak)
                else -> null
            },
        ).orEmpty(),
    )
}

@Composable
private fun BotAgentSummaryText(summary: BotAgentSummary, nowMillis: Long) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
        verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
    ) {
        if (0 < summary.atMillis) Text(pageTime(summary.atMillis, nowMillis), style = KitType.detail, color = TextMuted)
        SelectionContainer {
            Text(
                if (summary.withheld) stringResource(R.string.bot_agent_summary_withheld) else summary.text,
                style = if (summary.withheld) KitType.body else KitType.body.merge(writtenText),
                color = if (summary.withheld) TextMuted else TextPrimary,
            )
        }
    }
}

@Composable
private fun BotAgentThreadRow(thread: BotAgentThread, nowMillis: Long, actions: BotAgentActions) {
    val you = stringResource(R.string.bot_agents_you)
    KitRow(
        title = (listOfNotNull(you.takeIf { thread.person }) + thread.names).joinToString(", "),
        supporting = kitFacts(
            pluralStringResource(R.plurals.bot_agent_thread_messages, thread.messageCount, thread.messageCount),
            stringResource(R.string.bot_agents_closed).takeIf { thread.closed },
        ),
        end = KitEnd.Value(pageTime(thread.lastMillis, nowMillis)),
        onClick = { actions.openThread(thread.key) },
    )
}
