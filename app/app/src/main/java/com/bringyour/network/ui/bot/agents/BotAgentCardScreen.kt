package com.bringyour.network.ui.bot.agents

import com.bringyour.network.ui.bot.amplifiers.AmplifierEntry
import com.bringyour.network.ui.bot.amplifiers.AmplifierScope

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotHarnessStrength
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.bot.models.ModelsPart
import com.bringyour.network.ui.bot.models.ModelsViewModel
import com.bringyour.network.ui.bot.review.DeliveryReviewRow
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

/** What T8 lets the person do. */
internal interface BotAgentCardActions {
    fun retry()

    // another agent's card: one this agent started
    fun openAgent(name: String)

    // T5's chat, addressed to this agent
    fun message(name: String)

    // the run's session in the run screen (T1): taken where this device's Harness holds it, else Switch (T10) for it
    fun openRun(run: String)
}

/**
 * T8 (DESIGN-UI T8) for the agent [name], over [viewModel]: its card while
 * it shows, read again at each change of the agents.
 */
@Composable
internal fun BotAgentCardPage(
    viewModel: BotAgentsViewModel,
    name: String,
    onBack: () -> Unit,
    actions: BotAgentCardActions,
    reviewModels: ModelsViewModel = hiltViewModel(),
) {
    val reviewer = remember(reviewModels, name) { reviewModels.reviewer(name) }
    LifecycleResumeEffect(reviewer) {
        reviewModels.showAgentReview(reviewer)
        onPauseOrDispose { reviewModels.showAgentReview(null) }
    }
    LifecycleResumeEffect(viewModel, name) {
        viewModel.show(BotAgentsPages.CARD)
        viewModel.openAgent(name)
        onPauseOrDispose {
            viewModel.closeAgent(name)
            viewModel.hide(BotAgentsPages.CARD)
        }
    }
    BotAgentCardFrame(
        name = name,
        card = viewModel.model.card,
        host = viewModel.model.ui.host,
        nowMillis = rememberBotAgentsNow(viewModel.settings),
        onBack = onBack,
        actions = actions,
        review = {
            val ui = reviewModels.model.ui
            val catalog = (ui.catalog as? ModelsPart.Ready)?.value
            val settings = (ui.settings as? ModelsPart.Ready)?.value
            if (ui.host == null && catalog != null && settings?.unreadable == false) {
                val allowed = catalog.entries.filter { it.signed && reviewModels.model.choosable(it) }.flatMap { it.names }
                DeliveryReviewRow(reviewer, allowed)
            }
        },
    )
}

/** T8 in its frame, the top bar with Back over the card and Message under it, drawn from state alone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotAgentCardFrame(
    name: String,
    card: BotAgentCardUi,
    host: SidecarHostState?,
    nowMillis: Long,
    onBack: () -> Unit,
    actions: BotAgentCardActions,
    review: (@Composable () -> Unit)? = null,
) {
    val hidden = host != null && !sidecarSurfaceShows(host)
    val ready = (card as? BotAgentCardUi.Ready)?.takeIf { !hidden && it.graph.agent.name == name }
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                // an agent's name is the core's: lowercase letters, digits and dashes
                title = { Text(name, style = TopBarTitleTextStyle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
        bottomBar = {
            if (ready != null && host == null && !ready.graph.agent.retired) {
                URButton(
                    onClick = { actions.message(name) },
                    modifier = Modifier.tabletReadableColumn().padding(horizontal = 16.dp, vertical = 12.dp),
                ) { buttonTextStyle ->
                    Text(stringResource(id = R.string.bot_agent_message, name), style = buttonTextStyle)
                }
            }
        },
    ) { padding ->
        val body = Modifier.padding(padding).fillMaxSize()
        when {
            host != null && hidden -> BotCardMessage(body) {
                val words = sidecarStateWords(host)
                Text(stringResource(id = words.lineId), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
            }
            ready != null -> BotAgentCardBody(ready, nowMillis, actions, body, if (host == null && !ready.graph.agent.retired) review else null)
            card is BotAgentCardUi.Failed && card.name == name -> BotCardMessage(body) {
                Text(stringResource(id = R.string.something_went_wrong), style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
                OutlinedButton(onClick = actions::retry) { Text(stringResource(id = R.string.retry)) }
            }
            card is BotAgentCardUi.Gone && card.name == name -> BotCardMessage(body) {
                Text(stringResource(id = R.string.bot_agent_gone), style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
                OutlinedButton(onClick = onBack) { Text(stringResource(id = R.string.back)) }
            }
            else -> BotCardMessage(body) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp, color = TextMuted)
            }
        }
    }
}

@Composable
private fun BotCardMessage(modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        content()
    }
}

@Composable
private fun BotAgentCardBody(card: BotAgentCardUi.Ready, nowMillis: Long, actions: BotAgentCardActions, modifier: Modifier, review: (@Composable () -> Unit)?) {
    val graph = card.graph
    val agent = graph.agent
    LazyColumn(
        modifier = modifier.tabletReadableColumn(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") { BotCardHeader(agent, card.me, nowMillis) }
        item(key = "runs-on") {
            BotCardSection(R.string.bot_agent_runs_on) {
                BotCardField(R.string.bot_agent_host, agent.host)
                BotCardField(R.string.bot_agent_harness, agent.harness)
                BotCardField(R.string.bot_agent_model, agent.model)
                val recent = card.runs
                if (recent is BotAgentsPart.Ready) {
                    recent.value?.firstOrNull { it.open && it.strength.isNotEmpty() }?.let {
                        BotHarnessStrength(it.strength, settings = it.harnessSettings)
                    }
                }
            }
        }
        // its IP, email address and public TLS names, and the program it belongs to: not the sdk's yet (AN-14)
        if (agent.trusted && !agent.retired && agent.name.isNotBlank()) {
            item(key = "amplifiers") {
                AmplifierEntry(AmplifierScope(agent.name, agent.model))
            }
        }
        if (review != null) item(key = "independent-review") { review() }
        item(key = "addresses") {
            BotCardSection(R.string.bot_agent_addresses) { BotCardComing() }
        }
        item(key = "program") {
            BotCardSection(R.string.bot_agent_program) { BotCardComing() }
        }
        item(key = "summary") {
            val summary = graph.summary
            BotCardSection(
                R.string.bot_agent_summary,
                trailing = (summary as? BotAgentSummary.Text)?.atMillis?.let { botAgentsAgo(it, nowMillis) },
            ) {
                when (summary) {
                    is BotAgentSummary.Text -> Text(summary.text, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
                    BotAgentSummary.NoneAvailable -> BotCardQuiet(stringResource(id = R.string.bot_agent_no_summaries))
                    BotAgentSummary.Withheld -> BotCardQuiet(stringResource(id = R.string.bot_agent_summary_withheld))
                    BotAgentSummary.Unavailable -> BotCardQuiet(stringResource(id = R.string.sidecar_state_unavailable))
                }
            }
        }
        item(key = "threads") {
            BotCardSection(R.string.bot_agent_threads) {
                if (graph.threads.isEmpty()) BotCardQuiet(stringResource(id = R.string.bot_agent_no_threads))
                for (thread in graph.threads) BotCardThread(thread, nowMillis)
            }
        }
        if (graph.started.isNotEmpty()) {
            item(key = "started") {
                BotCardSection(title = stringResource(id = R.string.bot_agents_started_by, agent.name)) {
                    for (started in graph.started) BotCardStarted(started, actions)
                }
            }
        }
        item(key = "runs") {
            BotCardSection(R.string.bot_runs) {
                when (val runs = card.runs) {
                    BotAgentsPart.Loading -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TextMuted)
                    BotAgentsPart.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                        BotCardQuiet(stringResource(id = R.string.something_went_wrong), Modifier.weight(1f))
                        TextButton(onClick = actions::retry) { Text(stringResource(id = R.string.retry)) }
                    }
                    is BotAgentsPart.Ready -> {
                        val listed = runs.value
                        when {
                            // no Harness open on this device (T1 opens it): nothing to read runs through
                            listed == null -> BotCardQuiet(stringResource(id = R.string.sidecar_state_unavailable))
                            listed.isEmpty() -> BotCardQuiet(stringResource(id = R.string.bot_agent_no_runs))
                            else -> for (run in listed) BotCardRun(run, nowMillis, actions)
                        }
                    }
                }
            }
        }
    }
}

// the agent tagged with its host (the device or client name), its state and what it does, its task, and who started it when
@Composable
private fun BotCardHeader(agent: BotAgent, me: String, nowMillis: Long) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BotAgentAvatar(agent.name, botAgentStateColor(agent), size = 48)
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (agent.host.isNotEmpty()) BotHostTag(agent.host)
                    BotCardChip(stringResource(id = botAgentStateWords(agent)))
                    if (!agent.trusted) BotCardChip(stringResource(id = R.string.bot_agents_unverified), warn = true)
                }
                val started = agent.startedMillis
                if (started != null) {
                    val ago = botAgentsAgo(started, nowMillis)
                    val line = when {
                        agent.parent.isEmpty() -> stringResource(id = R.string.bot_agent_started_at, ago)
                        agent.parent == me -> stringResource(id = R.string.bot_agent_started_by_you_at, ago)
                        else -> stringResource(id = R.string.bot_agent_started_by_at, agent.parent, ago)
                    }
                    Text(line, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
        }
        if (agent.activity.isNotEmpty() && !agent.retired) BotCardField(R.string.bot_agent_status, agent.activity, maxLines = 3)
        BotCardField(R.string.bot_agent_task, agent.task, maxLines = 6)
    }
}

@Composable
private fun BotCardChip(text: String, warn: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = if (warn) Amber else TextOnBackground,
        maxLines = 1,
        modifier = Modifier
            .border(1.dp, if (warn) Amber else MainBorderBase, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun BotCardSection(@StringRes titleId: Int, trailing: String? = null, content: @Composable () -> Unit) =
    BotCardSection(stringResource(id = titleId), trailing, content)

@Composable
private fun BotCardSection(title: String, trailing: String? = null, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MainBorderBase, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = TextOnBackground,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelSmall, color = TextFaint)
        }
        content()
    }
}

@Composable
private fun BotCardField(@StringRes label: Int, value: String, maxLines: Int = 2) {
    if (value.isEmpty()) return
    Row {
        Text(stringResource(id = label), style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.width(96.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BotCardComing() = BotCardQuiet(stringResource(id = R.string.coming_soon))

@Composable
private fun BotCardQuiet(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = modifier)
}

@Composable
private fun BotCardThread(thread: BotAgentThreadRow, nowMillis: Long) {
    val with = when {
        thread.withAll -> stringResource(id = R.string.bot_agents_all_agents)
        thread.with.isNotEmpty() -> thread.with
        else -> stringResource(id = R.string.bot_agent_thread)
    }
    val about = listOfNotNull(
        pluralStringResource(id = R.plurals.bot_agent_thread_messages, count = thread.messages, thread.messages),
        stringResource(id = R.string.bot_agents_closed).takeIf { thread.closed },
        thread.latestMillis?.let { botAgentsAgo(it, nowMillis) },
    )
    Column {
        Text(with, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(about.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = TextMuted)
    }
}

@Composable
private fun BotCardStarted(agent: BotAgent, actions: BotAgentCardActions) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .focusRing(shape = RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button) { actions.openAgent(agent.name) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BotAgentAvatar(agent.name, botAgentStateColor(agent), size = 32)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(agent.name, style = MaterialTheme.typography.labelLarge, color = TextOnBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                if (agent.host.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    BotHostTag(agent.host)
                }
            }
            val about = listOf(stringResource(id = botAgentStateWords(agent)), agent.activity.ifEmpty { agent.task })
                .filter { it.isNotEmpty() }
            Text(about.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// a run, with Switch, which opens its session in the run screen (T1), through T10 where this device's Harness doesn't hold it
@Composable
private fun BotCardRun(run: BotAgentRun, nowMillis: Long, actions: BotAgentCardActions) {
    val about = listOfNotNull(
        stringResource(id = R.string.bot_agent_run_open).takeIf { run.open },
        pluralStringResource(id = R.plurals.bot_agent_run_entries, count = run.nodeCount, run.nodeCount),
        run.model.takeIf { it.isNotEmpty() },
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(botAgentsAgo(run.firstMillis, nowMillis), style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
            Text(about.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = { actions.openRun(run.run) }) { Text(stringResource(id = R.string.bot_sessions_switch)) }
    }
}
