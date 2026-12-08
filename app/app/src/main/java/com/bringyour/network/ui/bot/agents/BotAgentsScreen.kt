package com.bringyour.network.ui.bot.agents

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotAgentsScreen(
    viewModel: BotAgentsViewModel,
    page: BotAgentsPage,
    onBack: () -> Unit,
    onAgent: (BotAgentsUi.Feed, String) -> Unit = { _, _ -> },
) {
    val current by viewModel.ui.collectAsState()
    LifecycleResumeEffect(viewModel, page) {
        viewModel.show(page)
        onPauseOrDispose { viewModel.hide(page) }
    }
    val ui = when {
        current is BotAgentsUi.Agent && page != BotAgentsPage.Agent -> BotAgentsUi.Loading
        current is BotAgentsUi.Feed && page != BotAgentsPage.Feed -> BotAgentsUi.Loading
        else -> current
    }
    val title = (ui as? BotAgentsUi.Agent)?.card?.row?.name ?: stringResource(R.string.support_agents)
    val backFocus = remember { FocusRequester() }
    val feed = ui as? BotAgentsUi.Feed
    val returningTo = feed?.returnFocus
    val returnIndex = feed?.value?.rows?.indexOfFirst { it.name == returningTo } ?: -1
    LaunchedEffect(feed) {
        if (feed != null && returningTo != null && returnIndex < 0 && viewModel.takeReturnFocus(feed)) {
            backFocus.requestFocus()
        }
    }
    Scaffold(
        containerColor = Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title, style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRequester(backFocus)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                },
                actions = {
                    if (ui is BotAgentsUi.Feed || ui is BotAgentsUi.Agent) {
                        IconButton(onClick = viewModel::refresh) {
                            Icon(Icons.Filled.Refresh, stringResource(R.string.dev_refresh))
                        }
                    }
                },
            )
        },
    ) { padding ->
        val content = Modifier.padding(padding).tabletReadableColumn().fillMaxSize()
        when (ui) {
            is BotAgentsUi.Feed -> BotAgentList(
                ui, returnIndex, { viewModel.takeReturnFocus(ui) }, { name -> onAgent(ui, name) }, content,
            )
            is BotAgentsUi.Agent -> BotAgentDetails(ui.card, content)
            is BotAgentsUi.Host -> BotAgentsMessage(stringResource(sidecarStateWords(ui.state).lineId), content)
            BotAgentsUi.Loading -> BotAgentsMessage(stringResource(R.string.loading), content)
            BotAgentsUi.Unavailable -> BotAgentsMessage(stringResource(R.string.sidecar_state_unavailable), content)
            BotAgentsUi.Failed -> BotAgentsMessage(
                stringResource(R.string.something_went_wrong), content, viewModel::refresh,
            )
        }
    }
}

@Composable
private fun BotAgentList(
    feed: BotAgentsUi.Feed,
    returnIndex: Int,
    takeReturnFocus: () -> Boolean,
    onAgent: (String) -> Unit,
    modifier: Modifier,
) {
    val value = feed.value
    if (value.rows.isEmpty()) {
        val words = if (value.hasMore) R.string.sidecar_state_unavailable else R.string.burner_category_secret_unavailable
        BotAgentsMessage(stringResource(words), modifier)
        return
    }
    val scroll = feed.position.scroll
    val returningTo = feed.returnFocus
    LaunchedEffect(feed) {
        if (returningTo != null && returnIndex >= 0) {
            val layout = snapshotFlow { scroll.layoutInfo }.first { measured ->
                measured.totalItemsCount == value.rows.size && measured.visibleItemsInfo.isNotEmpty() &&
                    measured.visibleItemsInfo.all { value.rows.getOrNull(it.index)?.name == it.key }
            }
            if (layout.visibleItemsInfo.none { it.key == returningTo }) scroll.scrollToItem(returnIndex)
        }
    }
    LazyColumn(state = scroll, modifier = modifier, contentPadding = PaddingValues(vertical = 8.dp)) {
        items(value.rows, key = { it.name }) { row ->
            val detail = listOfNotNull(row.host, row.harness, row.activity ?: row.task).filter { it.isNotBlank() }
            val focus = if (row.name == returningTo) remember { FocusRequester() } else null
            if (focus != null) {
                LaunchedEffect(feed, focus) {
                    snapshotFlow {
                        scroll.layoutInfo.visibleItemsInfo.any { it.index == returnIndex && it.key == row.name }
                    }.first { it }
                    if (takeReturnFocus()) focus.requestFocus()
                }
            }
            ListItem(
                headlineContent = { Text(row.name) },
                supportingContent = {
                    Column {
                        Text(stringResource(row.status.words()))
                        if (detail.isNotEmpty()) Text(detail.joinToString(" · "))
                    }
                },
                modifier = (if (focus == null) Modifier else Modifier.focusRequester(focus))
                    .clickable { onAgent(row.name) },
            )
        }
    }
}

@Composable
private fun BotAgentDetails(card: BotAgentCard, modifier: Modifier) {
    val row = card.row
    val fields = listOf(
        R.string.bot_agent_host to row.host,
        R.string.bot_agent_harness to row.harness,
        R.string.bot_agent_model to row.model,
        R.string.activity to row.activity,
        R.string.bot_agent_task to row.task,
    )
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { BotAgentField(R.string.bot_agent_status, stringResource(row.status.words())) }
        fields.forEach { (label, value) ->
            if (!value.isNullOrBlank()) item { BotAgentField(label, value) }
        }
        item {
            val summary = when (val value = card.summary) {
                is BotAgentSummary.Text -> value.value
                BotAgentSummary.NoneAvailable -> stringResource(R.string.bot_agent_no_summaries)
                BotAgentSummary.Withheld -> stringResource(R.string.bot_agent_summary_withheld)
                BotAgentSummary.Unavailable -> stringResource(R.string.sidecar_state_unavailable)
            }
            BotAgentField(R.string.bot_agent_summary, summary)
        }
    }
}

@Composable
private fun BotAgentField(@StringRes label: Int, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = TextMuted)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@StringRes
private fun BotAgentStatus.words(): Int = when (this) {
    BotAgentStatus.Working -> R.string.bot_agent_status_working
    BotAgentStatus.Waiting -> R.string.bot_agent_status_waiting
    BotAgentStatus.Idle -> R.string.bot_agent_status_idle
    BotAgentStatus.Blocked -> R.string.bot_agent_status_blocked
    BotAgentStatus.Offline -> R.string.bot_agent_status_offline
    BotAgentStatus.Unknown -> R.string.bot_agent_status_unknown
}

@Composable
private fun BotAgentsMessage(message: String, modifier: Modifier, onRetry: (() -> Unit)? = null) {
    Column(modifier = modifier.fillMaxWidth().padding(16.dp)) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        if (onRetry != null) TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}
