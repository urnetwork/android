package com.bringyour.network.ui.bot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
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
import com.bringyour.network.ui.shell.SidecarArea
import com.bringyour.network.ui.shell.SidecarAreaScreen
import com.bringyour.network.ui.shell.SidecarAreaViewModel

/**
 * The Bot tab's first screen, T1 (DESIGN-UI.md Bot). Its coming state until
 * android-ui-bot-run builds T1 over the sdk's Harness: the pills, the run as
 * a terminal and the composer.
 */
@Composable
fun BotHomeScreen(
    onOpenAgents: () -> Unit,
    viewModel: SidecarAreaViewModel = hiltViewModel(),
) {
    val hostState by viewModel.hostState.collectAsState()
    Column(Modifier.fillMaxSize()) {
        if (sidecarSurfaceRuns(hostState)) {
            AssistChip(
                onClick = onOpenAgents,
                label = { Text(stringResource(R.string.support_agents)) },
                leadingIcon = { Icon(Icons.Filled.People, contentDescription = null) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        Box(Modifier.weight(1f)) {
            SidecarAreaScreen(area = SidecarArea.BOT, viewModel = viewModel)
        }
    }
}
