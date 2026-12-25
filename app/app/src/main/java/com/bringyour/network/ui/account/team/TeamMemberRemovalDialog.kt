package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog

/** What a removal does, before the admin's yes. Keys that would be lost need a yes of their own. */
@Composable
internal fun TeamMemberRemovalDialog(removal: TeamMemberRemoval) {
    val request = removal.prompt ?: return
    var read by remember(request) { mutableStateOf(false) }
    FoldSafeBasicAlertDialog(onDismissRequest = removal::cancel) {
        CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp).semantics { isSensitiveData = true },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.team_remove_person, request.person.identifier()), style = MaterialTheme.typography.headlineSmall)
                request.plan?.let { plan ->
                    Text(stringResource(R.string.team_remove_devices, plan.deviceCount.toString()))
                    if (plan.agentCount > 0) Text(stringResource(R.string.team_remove_agents, plan.agentCount.toString()))
                    if (plan.signatures > 1) Text(stringResource(R.string.team_remove_signatures, plan.signatures.toString()))
                }
                Text(stringResource(R.string.team_remove_keeps))
                Text(stringResource(R.string.team_remove_services))
                for (inbox in request.plan?.inboxes.orEmpty()) {
                    Text(inbox.notice, color = if (inbox.holds) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
                request.held?.takeIf(String::isNotBlank)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (request.holds) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(value = read, enabled = !removal.busy, role = Role.Checkbox) { read = it },
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = read, onCheckedChange = null, enabled = !removal.busy)
                        Text(stringResource(R.string.team_remove_anyway))
                    }
                }
                OutlinedButton(onClick = removal::cancel, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = { removal.confirm(request, read) },
                    enabled = !removal.busy && (!request.holds || read),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.remove)) }
            }
        }
    }
}

/** What came of the last removal, above the page it was made from. */
@Composable
internal fun TeamMemberRemovalOutcome(removal: TeamMemberRemoval) {
    val outcome = removal.outcome ?: return
    val answer = outcome.answer
    val (line, message) = when (answer) {
        is TeamRemovalAnswer.Removed -> (if (answer.waits) R.string.team_remove_waits else return) to ""
        is TeamRemovalAnswer.Owed -> R.string.team_remove_owed to answer.message
        is TeamRemovalAnswer.Refused -> R.string.team_remove_failed to answer.message
        is TeamRemovalAnswer.Held, is TeamRemovalAnswer.Planned -> return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            listOf(outcome.person.identifier(), stringResource(line), message).filter(String::isNotBlank).joinToString("\n"),
            modifier = Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
                isSensitiveData = true
            },
        )
        if (answer is TeamRemovalAnswer.Owed) {
            // the server lists them no more, so the signature is asked for from here
            OutlinedButton(onClick = { removal.open(outcome.person) }, enabled = !removal.busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.try_again))
            }
        }
    }
}
