package com.bringyour.network.ui.settings.disclosures

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonalDisclosuresScreen(viewModel: PersonalDisclosuresViewModel, onBack: () -> Unit) {
    val tag = LocalConfiguration.current.locales[0].toLanguageTag()
    val context = LocalContext.current
    LifecycleResumeEffect(viewModel, tag) {
        viewModel.show(tag) { context.resources.configuration.locales[0].toLanguageTag() }
        onPauseOrDispose { viewModel.hide() }
    }
    val model = viewModel.model
    val state = model.state
    BackHandler(enabled = state is PersonalDisclosuresState.Detail) { model.back() }
    Scaffold(topBar = {
        CenterAlignedTopAppBar(
            title = { Text(stringResource(R.string.settings_personal_disclosures)) },
            navigationIcon = {
                IconButton(onClick = { if (!model.back()) onBack() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                }
            },
            actions = {
                if (state is PersonalDisclosuresState.List) IconButton(onClick = viewModel::refresh) {
                    Icon(Icons.Filled.Refresh, stringResource(R.string.bridge_reload_list))
                }
            },
        )
    }) { padding ->
        val pane = Modifier.padding(padding).tabletReadableColumn().fillMaxSize()
        when (state) {
            is PersonalDisclosuresState.List -> {
                LazyColumn(pane, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.catalogue.scopeUnavailable) item {
                        Text(stringResource(R.string.settings_disclosures_partial), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (state.catalogue.rows.isEmpty() && !state.catalogue.scopeUnavailable) item {
                        Text(stringResource(R.string.settings_no_personal_disclosures))
                    }
                    items(state.catalogue.rows, key = { it.id }) { row ->
                        Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRing().clickable(role = Role.Button) {
                            model.select(row)
                        }.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.support_notice_version, row.id, row.version.toString()),
                                style = MaterialTheme.typography.titleMedium)
                            Text(row.summary)
                            Text(row.asksText, style = MaterialTheme.typography.bodySmall)
                            DisclosureStatus(row)
                        }
                    }
                }
            }
            is PersonalDisclosuresState.Detail -> key(state.shown.id, state.shown.version, state.shown.revision, state.shown.locale) {
                val shown = state.shown
                LaunchedEffect(shown) { if (!state.opened) model.presented(shown) }
                Column(pane.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.support_notice_version, shown.id, shown.version.toString()),
                        style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    if (shown.signedLabel.isNotBlank()) Text(shown.signedLabel)
                    Text(shown.asksText)
                    Text(shown.summary)
                    if (shown.exposed.isNotEmpty()) Text(stringResource(R.string.bot_run_exposed),
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    shown.exposed.forEach { Text(it) }
                    if (shown.privateLines.isNotEmpty()) Text(stringResource(R.string.bot_run_private),
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    shown.privateLines.forEach { Text(it) }
                    DisclosureStatus(shown)
                    if (shown.canAcknowledge) Button(onClick = { model.acknowledge(shown) }, enabled = state.opened && !model.busy) {
                        Text(stringResource(R.string.bot_run_understand))
                    }
                }
            }
            PersonalDisclosuresState.Unavailable -> Column(pane.padding(16.dp)) {
                Text(stringResource(R.string.sidecar_state_unavailable))
                TextButton(onClick = viewModel::refresh) { Text(stringResource(R.string.retry)) }
            }
            is PersonalDisclosuresState.Host -> Text(stringResource(sidecarStateWords(state.value).lineId), pane.padding(16.dp))
            PersonalDisclosuresState.Loading -> Column(pane.padding(16.dp)) { CircularProgressIndicator() }
        }
    }
}

@Composable
private fun DisclosureStatus(row: PersonalDisclosure) {
    if (row.changed) Text(stringResource(R.string.settings_disclosure_changed), style = MaterialTheme.typography.labelMedium)
    if (row.acknowledged > 0) {
        Text(stringResource(R.string.settings_disclosure_acknowledged, row.acknowledged.toString()),
            style = MaterialTheme.typography.labelMedium)
    }
    val status = when (row.coverage) {
        PersonalDisclosure.Coverage.NoAcknowledgmentNeeded, PersonalDisclosure.Coverage.Current -> return
        PersonalDisclosure.Coverage.EarlierInGrace -> R.string.settings_disclosure_previous
        PersonalDisclosure.Coverage.CurrentRequired -> R.string.settings_disclosure_unacknowledged
    }
    Text(stringResource(status), style = MaterialTheme.typography.labelMedium)
}
