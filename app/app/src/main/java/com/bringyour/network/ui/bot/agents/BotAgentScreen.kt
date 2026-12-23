package com.bringyour.network.ui.bot.agents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.bot.models.ModelsPart
import com.bringyour.network.ui.bot.models.ModelsViewModel
import com.bringyour.network.ui.bot.review.DeliveryReviewRow
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageStale
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary

/**
 * T8 (DESIGN-UI T8) over [viewModel]: what the agent is and does, its latest
 * summaries, its threads, the agents it started and its runs on this device.
 */
@Composable
internal fun BotAgentPage(
    viewModel: BotAgentViewModel,
    onBack: () -> Unit,
    onAgent: (name: String) -> Unit,
    onMessage: () -> Unit,
    onRun: (runId: String) -> Unit,
    reviewModels: ModelsViewModel = hiltViewModel(),
) {
    val ui = viewModel.sidecar.shown()
    val host by viewModel.host.collectAsStateWithLifecycle()
    val now = rememberMinute()
    val reviewer = remember(reviewModels, viewModel.name) { reviewModels.reviewer(viewModel.name) }
    LifecycleResumeEffect(reviewer) {
        reviewModels.showAgentReview(reviewer)
        onPauseOrDispose { reviewModels.showAgentReview(null) }
    }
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
        review = {
            val models = reviewModels.model.ui
            val catalog = (models.catalog as? ModelsPart.Ready)?.value
            val settings = (models.settings as? ModelsPart.Ready)?.value
            if (models.host == null && catalog != null && settings?.unreadable == false) {
                DeliveryReviewRow(reviewer, catalog.entries.filter { it.signed && reviewModels.model.choosable(it) }.flatMap { it.names })
            }
        },
    )
    ui?.threadShown?.let { BotThreadSheet(ui.thread, it, now, viewModel.actions::closeThread, viewModel.actions::retry) }
}

/** T8 drawn from state alone. */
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
    review: (@Composable () -> Unit)? = null,
) {
    val failed = stringResource(R.string.something_went_wrong)
    val unavailable = stringResource(R.string.sidecar_state_unavailable)
    val words = KitReadWords(
        empty = stringResource(R.string.bot_agent_gone),
        failed = failed,
        unavailable = if (host != null) stringResource(sidecarStateWords(host).lineId) else unavailable,
        notAllowed = unavailable,
        stale = ui?.let { pageStale(it.shown, it.updatedAtMillis) },
    )
    // no harness runs on this device, so there is nothing its runs could be read through
    val runWords = KitReadWords(
        empty = stringResource(R.string.bot_agent_no_runs),
        failed = failed,
        unavailable = unavailable,
        notAllowed = unavailable,
    )
    val shown = if (host != null) pageReadOf(host).shown else ui?.shown ?: KitShown(KitBody.Skeleton)
    val summaryTitle = stringResource(R.string.bot_agent_summary)
    val threadsTitle = counted(stringResource(R.string.bot_agent_threads), ui?.threadCount ?: 0, ui?.threads?.size ?: 0)
    val childrenTitle = counted(stringResource(R.string.bot_agents_started_by, name), ui?.childCount ?: 0, ui?.children?.size ?: 0)
    val runsTitle = counted(stringResource(R.string.bot_runs), ui?.runCount ?: 0, ui?.runs?.size ?: 0)
    KitScreen(
        title = name,
        onBack = onBack,
        foot = if (host != null || ui?.canMessage != true) null else {
            { KitButton(KitAction(stringResource(R.string.bot_agent_message, name), onClick = onMessage), KitWeight.Primary, fill = true) }
        },
    ) {
        KitColumn {
            read(shown, words, onRetry = actions::retry, skeletonRows = 4) {
                val facts = ui?.facts ?: return@read
                group("facts") {
                    KitFacts(agentFacts(facts))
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
                title(summaryTitle, key = "summaries:title")
                if (ui.summaries.isEmpty()) {
                    block("summaries:empty") { KitMessage(stringResource(R.string.bot_agent_no_summaries), inCard = true) }
                } else {
                    group("summaries") { ui.summaries.forEach { BotAgentSummaryText(it, nowMillis) } }
                }
                title(threadsTitle, key = "threads:title")
                if (ui.threads.isEmpty()) {
                    block("threads:empty") { KitMessage(stringResource(R.string.bot_agent_no_threads), inCard = true) }
                }
                rows(ui.threads, key = { "thread:${it.key}" }) { BotAgentThreadRow(it, nowMillis, actions) }
                if (ui.children.isNotEmpty()) {
                    title(childrenTitle, key = "children:title")
                    rows(ui.children, key = { "child:${it.key}" }) { child ->
                        KitRow(
                            title = child.key,
                            supporting = kitFacts(child.hostName, child.task),
                            supportingLines = 1,
                            end = KitEnd.Status(botAgentDot(child.state, child.retired), stringResource(botAgentStateWords(child.state, child.retired))),
                            onClick = { onAgent(child.key) },
                        )
                    }
                }
                title(runsTitle, key = "runs:title")
                read(ui.runsShown, runWords, onRetry = actions::retry, key = "runs", skeletonRows = 1, inCard = true) {
                    rows(ui.runs, key = { "run:${it.key}" }) { run ->
                        KitRow(
                            title = pageTime(run.lastMillis, nowMillis),
                            supporting = kitFacts(run.model, pluralStringResource(R.plurals.bot_agent_run_entries, run.entryCount, run.entryCount)),
                            end = if (run.open) KitEnd.Chip(stringResource(R.string.bot_agent_run_open), KitTone.Info) else KitEnd.Go(),
                            onClick = { onRun(run.key) },
                        )
                    }
                }
                if (review != null && !facts.retired) block("review") { review() }
            }
        }
    }
}

// how many there are, where not all of them are here
@Composable
private fun counted(title: String, count: Int, shown: Int): String =
    if (shown < count) stringResource(R.string.bot_sessions_group_count, title, count) else title

@Composable
private fun agentFacts(facts: BotAgentFacts): List<KitFact> = buildList {
    val state = stringResource(botAgentStateWords(facts.state, facts.retired))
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
                style = KitType.body,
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
