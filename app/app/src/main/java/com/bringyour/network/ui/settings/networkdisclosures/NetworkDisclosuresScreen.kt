package com.bringyour.network.ui.settings.networkdisclosures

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
import com.bringyour.network.ui.components.FoldSafeAlertDialog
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bringyour.network.R
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun NetworkDisclosuresScreen(route: NetworkDisclosureRoute?, onBack: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val phase by lifecycle.currentStateFlow.collectAsState()
    val locale = LocalConfiguration.current.locales[0].toLanguageTag()
    val settings = remember { NetworkDisclosureSettings() }
    val context = LocalContext.current
    key(route, lifecycle, locale) {
        val scope = rememberCoroutineScope()
        var active by remember { mutableStateOf<NetworkDisclosuresModel?>(null) }
        LifecycleResumeEffect(route, lifecycle, locale) {
            val model = route?.takeIf { it.source.current() }?.let {
                NetworkDisclosuresModel(scope, Dispatchers.IO, it.source, locale) {
                    lifecycle.currentStateFlow.value == Lifecycle.State.RESUMED &&
                        context.resources.configuration.locales[0].toLanguageTag() == locale
                }
            }
            val subscription = if (route != null && model != null) runCatching {
                route.observe { scope.launch { model.revalidate() } }
            }.getOrNull() else null
            active = model?.takeIf { subscription != null }
            onPauseOrDispose {
                model?.retire()
                active = null
                runCatching { subscription?.close() }
            }
        }
        val model = active
        if (phase == Lifecycle.State.RESUMED && route?.source?.current() == true && model != null) {
            LaunchedEffect(model) {
                model.refresh()
                launch { route.changes.collect { model.revalidate() } }
                while (true) {
                    delay(settings.refreshMillis)
                    model.revalidate()
                }
            }
            key(model) { NetworkDisclosureContents(model, route.networkId, onBack) }
        } else {
            DisclosurePage(onBack) { pane ->
                if (phase == Lifecycle.State.RESUMED) Text(stringResource(R.string.network_disclosures_access), pane.padding(16.dp))
            }
        }
    }
}

@Composable
private fun NetworkDisclosureContents(model: NetworkDisclosuresModel, networkId: String, onBack: () -> Unit) {
    val observed by model.state.collectAsState()
    val state = observed.takeIf { it === model.state.value } ?: NetworkDisclosuresState.Loading
    val goBack = { if (!model.back()) onBack() }
    BackHandler(enabled = state is NetworkDisclosuresState.Detail) { model.back() }
    DisclosurePage(goBack, if (state is NetworkDisclosuresState.ListPage) model::refresh else null) { pane ->
        when (val page = state) {
            NetworkDisclosuresState.Loading, NetworkDisclosuresState.Saving ->
                Column(pane.padding(16.dp)) { CircularProgressIndicator() }
            NetworkDisclosuresState.Unavailable, is NetworkDisclosuresState.Result -> {
                val message = when ((page as? NetworkDisclosuresState.Result)?.outcome) {
                    NetworkDisclosureOutcome.Saved -> R.string.network_disclosures_saved
                    NetworkDisclosureOutcome.Refused -> R.string.network_disclosures_refused
                    NetworkDisclosureOutcome.Uncertain -> R.string.network_disclosures_uncertain
                    null -> R.string.network_disclosures_access
                }
                Column(pane.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(message))
                    TextButton(onClick = model::refresh) { Text(stringResource(R.string.bridge_reload_list)) }
                }
            }
            is NetworkDisclosuresState.ListPage -> LazyColumn(pane, contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (page.policy.disclosures.isEmpty()) item { Text(stringResource(R.string.network_disclosures_empty)) }
                items(page.policy.disclosures, key = { it.id }) { row ->
                    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRing().clickable(role = Role.Button) {
                        model.select(page, row)
                    }.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.support_notice_version, row.id, row.version.toString()),
                            style = MaterialTheme.typography.titleMedium)
                        Text(row.summary)
                        AcknowledgmentStatus(row)
                    }
                }
            }
            is NetworkDisclosuresState.Detail -> key(page.list, page.shown.id) {
                val row = page.shown
                val title = stringResource(R.string.support_notice_version, row.id, row.version.toString())
                val metadata = stringResource(R.string.network_disclosures_policy, page.list.policy.version.toString(),
                    row.revision.toString(), row.locale)
                Column(pane.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    Text(metadata, style = MaterialTheme.typography.labelMedium)
                    if (row.label.isNotBlank()) Text(row.label)
                    Text(row.asksText)
                    Text(row.summary)
                    DisclosureLines(R.string.bot_run_exposed, row.exposed)
                    DisclosureLines(R.string.bot_run_private, row.privateLines)
                    AcknowledgmentStatus(row)
                    if (!row.acknowledged) Button(onClick = { model.requestConfirmation(page) }) {
                        Text(stringResource(R.string.network_disclosures_ack))
                    }
                }
                if (page.confirming) FoldSafeAlertDialog(
                    onDismissRequest = { model.back() },
                    title = { Text(stringResource(R.string.settings_approvals_confirm)) },
                    text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title)
                        Text(metadata)
                        Text(stringResource(R.string.network))
                        Text(networkId)
                    } },
                    confirmButton = { TextButton(onClick = { model.confirm(page) }) { Text(stringResource(R.string.network_disclosures_ack)) } },
                    dismissButton = { TextButton(onClick = { model.back() }) { Text(stringResource(R.string.cancel)) } },
                )
            }
        }
    }
}

@Composable
private fun DisclosureLines(headingId: Int, lines: List<String>) {
    if (lines.isEmpty()) return
    Text(stringResource(headingId), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    lines.forEach { Text(it) }
}

@Composable
private fun AcknowledgmentStatus(row: NetworkDisclosure) {
    val statement = row.network
    if (statement?.taken == true) {
        Text(stringResource(R.string.settings_disclosure_acknowledged, statement.version.toString()))
        Text(stringResource(R.string.team_people_member_id))
        Text(statement.memberId)
    }
    if (statement?.inGrace == true) Text(stringResource(R.string.settings_disclosure_previous))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DisclosurePage(onBack: () -> Unit, reload: (() -> Unit)? = null, body: @Composable (Modifier) -> Unit) {
    Scaffold(topBar = { CenterAlignedTopAppBar(
        title = { Text(stringResource(R.string.network_disclosures_title)) },
        navigationIcon = { IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
        } },
        actions = { if (reload != null) IconButton(onClick = reload) {
            Icon(Icons.Filled.Refresh, stringResource(R.string.bridge_reload_list))
        } },
    ) }) { padding -> body(Modifier.padding(padding).tabletReadableColumn().fillMaxSize()) }
}
