package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog

/** TM8 inside the Team screen, whose admin page [current] stands for. */
@Composable
internal fun TeamProvidersEntry(current: () -> Boolean, viewModel: TeamProvidersViewModel = hiltViewModel()) {
    val latest by rememberUpdatedState(current)
    // the admin standing may be proven only after the page is on screen
    LifecycleResumeEffect(viewModel, current()) {
        val page = { latest() }
        viewModel.show(page)
        onPauseOrDispose { viewModel.hide(page) }
    }
    TeamProvidersContent(viewModel.ui, viewModel::open, viewModel::reload)
    TeamProviderDialog(viewModel.ui, viewModel::confirm, viewModel::cancel)
}

@Composable
internal fun TeamProvidersContent(ui: TeamProvidersUi, open: (TeamProvider) -> Unit, reload: () -> Unit) {
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ui.outcome?.let { TeamProviderOutcomeText(it) }
            when (val read = ui.read) {
                TeamProvidersRead.Loading -> CircularProgressIndicator()
                is TeamProvidersRead.Unavailable -> {
                    TeamProviderLines(stringResource(R.string.team_idp_unread), read.message)
                    OutlinedButton(onClick = reload, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.try_again)) }
                }
                is TeamProvidersRead.Listed -> {
                    if (read.providers.isEmpty()) Text(stringResource(R.string.team_idp_none))
                    if (read.signInRequired) Text(stringResource(R.string.team_idp_required))
                    read.providers.forEach { TeamProviderRow(it, ui, open) }
                    if (read.more) Text(stringResource(R.string.team_idp_more))
                    if (read.providers.isNotEmpty() && !ui.owner) Text(stringResource(R.string.team_idp_owner_only))
                }
            }
            if (ui.busy) CircularProgressIndicator()
        }
    }
}

@Composable
private fun TeamProviderRow(provider: TeamProvider, ui: TeamProvidersUi, open: (TeamProvider) -> Unit) {
    val remove = stringResource(R.string.team_idp_remove, provider.issuer)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(provider.issuer, modifier = Modifier.semantics { isSensitiveData = true }, style = MaterialTheme.typography.titleMedium)
        if (ui.owner) {
            OutlinedButton(
                onClick = { open(provider) },
                enabled = !ui.busy,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = remove },
            ) { Text(stringResource(R.string.remove)) }
        }
    }
}

/** What taking the provider away does, before the Owner's yes. */
@Composable
internal fun TeamProviderDialog(ui: TeamProvidersUi, confirm: (TeamProviderPrompt) -> Unit, cancel: () -> Unit) {
    val prompt = ui.prompt ?: return
    FoldSafeBasicAlertDialog(onDismissRequest = cancel) {
        CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp).semantics { isSensitiveData = true },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.team_idp_remove, prompt.provider.issuer), style = MaterialTheme.typography.headlineSmall)
                TeamProviderEffectText(prompt.effect)
                OutlinedButton(onClick = cancel, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
                Button(onClick = { confirm(prompt) }, enabled = !ui.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.remove))
                }
            }
        }
    }
}

/** Whose access changes, those who keep one with no end first. */
@Composable
private fun TeamProviderEffectText(effect: TeamProviderEffect) {
    if (effect.openCount > 0) {
        Text(stringResource(R.string.team_idp_open, effect.openCount.toString()), color = MaterialTheme.colorScheme.error)
        effect.open.forEach { Text(it.email ?: it.id) }
        if (effect.moreOpen) Text(stringResource(R.string.team_idp_open_more))
    }
    if (effect.boundedCount > 0) Text(stringResource(R.string.team_idp_bounded, effect.boundedCount.toString()))
    if (effect.overCount > 0) Text(stringResource(R.string.team_idp_over, effect.overCount.toString()))
    if (effect.syncEnds) Text(stringResource(R.string.team_idp_sync_ends))
}

/** What came of the last removal. It keeps naming whose access stayed open, for the Owner to go through. */
@Composable
private fun TeamProviderOutcomeText(outcome: TeamProviderOutcome) {
    val answer = outcome.answer
    Column(
        Modifier.fillMaxWidth().semantics {
            liveRegion = LiveRegionMode.Polite
            isSensitiveData = true
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TeamProviderLines(outcome.provider.issuer, stringResource(teamProviderOutcomeLine(answer)), (answer as? TeamProviderAnswer.Refused)?.message.orEmpty())
        if (answer is TeamProviderAnswer.Done) TeamProviderEffectText(answer.effect)
    }
}

@StringRes
internal fun teamProviderOutcomeLine(answer: TeamProviderAnswer): Int = when (answer) {
    is TeamProviderAnswer.Done -> R.string.team_idp_removed
    is TeamProviderAnswer.Refused -> R.string.team_idp_failed
    TeamProviderAnswer.Unknown -> R.string.team_idp_unknown
    TeamProviderAnswer.NotOwner -> R.string.team_idp_owner_only
}

@Composable
private fun TeamProviderLines(vararg lines: String) {
    val shown = remember(*lines) { lines.filter(String::isNotBlank).joinToString("\n") }
    Text(shown)
}
