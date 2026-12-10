package com.bringyour.network.ui.settings.automaticapprovals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.tabletReadableColumn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutomaticApprovalsScreen(
    viewModel: AutomaticApprovalsViewModel,
    onBack: () -> Unit,
    openDisclosures: () -> Unit,
) {
    LifecycleResumeEffect(viewModel) {
        viewModel.show()
        onPauseOrDispose { viewModel.hide() }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(topBar = {
        CenterAlignedTopAppBar(
            title = { Text(stringResource(R.string.settings_auto_approval_title)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                }
            },
            actions = {
                if (state is AutomaticApprovalsState.Ready) IconButton(onClick = viewModel::refresh) {
                    Icon(Icons.Filled.Refresh, stringResource(R.string.dev_refresh))
                }
            },
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).tabletReadableColumn().fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val current = state) {
                AutomaticApprovalsState.Loading -> CircularProgressIndicator()
                is AutomaticApprovalsState.Host -> Text(stringResource(sidecarStateWords(current.value).lineId))
                AutomaticApprovalsState.Unavailable -> {
                    Text(stringResource(R.string.sidecar_state_unavailable))
                    TextButton(onClick = viewModel::refresh) { Text(stringResource(R.string.retry)) }
                }
                is AutomaticApprovalsState.Ready -> {
                    val settings = current.settings
                    Text(stringResource(R.string.settings_auto_approval_preference),
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    val modeLabel = if (settings.mode == AutomaticApprovalMode.Auto) R.string.auto else R.string.settings_auto_approval_ask
                    Text(stringResource(modeLabel))
                    Text(stringResource(R.string.settings_auto_approval_read_only))
                    Text(stringResource(
                        if (settings.acknowledged) R.string.settings_auto_approval_acknowledged
                        else R.string.settings_auto_approval_unacknowledged,
                        settings.disclosureVersion.toString(),
                    ))
                    TextButton(onClick = openDisclosures) { Text(stringResource(R.string.settings_auto_approval_review)) }
                }
            }
        }
    }
}
