package com.bringyour.network.ui.bot.agents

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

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
    Scaffold(
        containerColor = Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title, style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        val content = Modifier.padding(padding).fillMaxSize().tabletReadableColumn()
        when (ui) {
            is BotAgentsUi.Feed -> BotAgentList(ui.value, { name -> onAgent(ui, name) }, content)
            is BotAgentsUi.Agent -> BotAgentDetails(ui.card, content)
            is BotAgentsUi.Host -> BotAgentsMessage(stringResource(sidecarStateWords(ui.state).lineId), content)
            BotAgentsUi.Loading -> BotAgentsMessage(stringResource(R.string.loading), content)
            BotAgentsUi.Unavailable -> BotAgentsMessage(stringResource(R.string.sidecar_state_unavailable), content)
            BotAgentsUi.Failed -> BotAgentsMessage(
                stringResource(R.string.something_went_wrong), content, viewModel::retry,
            )
        }
    }
}

@Composable
private fun BotAgentList(value: BotAgentsList, onAgent: (String) -> Unit, modifier: Modifier) {
    if (value.rows.isEmpty()) {
        val words = if (value.hasMore) R.string.sidecar_state_unavailable else R.string.burner_category_secret_unavailable
        BotAgentsMessage(stringResource(words), modifier)
        return
    }
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(vertical = 8.dp)) {
        items(value.rows, key = { it.name }) { row ->
            val detail = listOfNotNull(row.host, row.harness, row.activity ?: row.task).filter { it.isNotBlank() }
            ListItem(
                headlineContent = { Text(row.name) },
                supportingContent = if (detail.isEmpty()) null else {
                    { Text(detail.joinToString(" · ")) }
                },
                modifier = Modifier.clickable { onAgent(row.name) },
            )
        }
    }
}

@Composable
private fun BotAgentDetails(card: BotAgentCard, modifier: Modifier) {
    val row = card.row
    val facts = listOfNotNull(row.host, row.harness, row.model, row.activity, row.task, card.summary)
        .filter { it.isNotBlank() }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(facts) { fact -> Text(fact, style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
private fun BotAgentsMessage(message: String, modifier: Modifier, onRetry: (() -> Unit)? = null) {
    Column(modifier = modifier.fillMaxWidth().padding(16.dp)) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        if (onRetry != null) TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}
