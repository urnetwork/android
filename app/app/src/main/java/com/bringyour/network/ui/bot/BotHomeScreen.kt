package com.bringyour.network.ui.bot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.shell.SidecarAreaViewModel
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.TextMuted

@Composable
fun BotHomeScreen(
    onOpenAgents: () -> Unit,
    viewModel: SidecarAreaViewModel = hiltViewModel(),
) {
    val hostState by viewModel.hostState.collectAsState()
    Scaffold(containerColor = Black, contentWindowInsets = WindowInsets.safeDrawing) { insets ->
        Column(
            modifier = Modifier
                .padding(insets)
                .consumeWindowInsets(insets)
                .tabletReadableColumn()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.tab_bot), style = MaterialTheme.typography.headlineSmall)
            if (sidecarSurfaceRuns(hostState)) {
                AssistChip(
                    onClick = onOpenAgents,
                    label = { Text(stringResource(R.string.support_agents)) },
                    leadingIcon = { Icon(Icons.Filled.People, contentDescription = null) },
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.bot_runs), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.coming_soon), color = TextMuted)
            }
        }
    }
}
