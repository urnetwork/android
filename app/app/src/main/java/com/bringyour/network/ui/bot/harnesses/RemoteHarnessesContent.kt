package com.bringyour.network.ui.bot.harnesses

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground

/**
 * T2's section for the member's other devices (and, once the sdk lists them,
 * enclaves): a heading, then each row with its name and state, or the read's
 * own words while it loads, fails, is refused or the sidecar doesn't run. No
 * row offers attach: the sdk reads every reach as unknown and builds no attach
 * yet, so the section ends with what is coming.
 */
@Composable
internal fun RemoteHarnessesSection(ui: RemoteHarnessesUi, actions: RemoteHarnessesActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(id = R.string.remote_harnesses_devices),
            style = MaterialTheme.typography.labelLarge,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
        )
        when (val status = ui.status) {
            is RemoteHarnessesStatus.Host -> RemoteHarnessesQuiet(stringResource(id = sidecarStateWords(status.state).lineId))
            RemoteHarnessesStatus.Loading -> if (ui.rows.isEmpty()) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(horizontal = 4.dp).size(18.dp),
                    strokeWidth = 2.dp,
                    color = TextMuted,
                )
            }
            RemoteHarnessesStatus.Refused -> RemoteHarnessesAgain(R.string.remote_harnesses_refused, actions)
            RemoteHarnessesStatus.Failed -> RemoteHarnessesAgain(R.string.remote_harnesses_failed, actions)
            RemoteHarnessesStatus.Loaded -> if (ui.rows.isEmpty()) {
                RemoteHarnessesQuiet(stringResource(id = R.string.remote_harnesses_none))
            }
        }
        for (row in ui.rows) RemoteHarnessRowView(row)
        if (ui.status == RemoteHarnessesStatus.Loaded) {
            RemoteHarnessesQuiet(stringResource(id = R.string.remote_harnesses_join_hint))
        }
    }
}

@Composable
private fun RemoteHarnessRowView(row: RemoteHarnessRow) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MainBorderBase, RoundedCornerShape(12.dp))
            .heightIn(min = 56.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (row.kind == RemoteHarnessKind.DEVICE) Icons.Outlined.Computer else Icons.Outlined.Memory,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                row.name.ifEmpty { stringResource(id = R.string.remote_harnesses_unnamed) },
                style = MaterialTheme.typography.bodyMedium,
                color = TextOnBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(id = if (row.reach == RemoteHarnessReach.DENIED) R.string.bot_run_denied else remoteHarnessStateWords(row.state)),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            row.agents.forEach { card ->
                val stateId = when (card.status) {
                    RemoteAgentStatus.WORKING -> R.string.bot_agent_status_working
                    RemoteAgentStatus.WAITING -> R.string.bot_agent_status_waiting
                    RemoteAgentStatus.IDLE -> R.string.bot_agent_status_idle
                    RemoteAgentStatus.BLOCKED -> R.string.bot_agent_status_blocked
                    RemoteAgentStatus.OFFLINE -> R.string.bot_agent_status_offline
                }
                Text(
                    listOf(card.name, card.model, stringResource(id = stateId)).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextOnBackground,
                )
            }
        }
    }
}

@Composable
private fun RemoteHarnessesQuiet(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = TextFaint, modifier = Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun RemoteHarnessesAgain(@StringRes textId: Int, actions: RemoteHarnessesActions) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(id = textId),
            style = MaterialTheme.typography.bodyMedium,
            color = TextOnBackground,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        TextButton(onClick = actions::retry) { Text(stringResource(id = R.string.retry)) }
    }
}

/** A row's state in words (QD-1416). */
@StringRes
internal fun remoteHarnessStateWords(state: RemoteHarnessState): Int = when (state) {
    RemoteHarnessState.UNAVAILABLE -> R.string.bot_harnesses_not_ready
    RemoteHarnessState.RUNNING -> R.string.remote_harnesses_state_reachable
    RemoteHarnessState.UNKNOWN -> R.string.remote_harnesses_state_unknown
    RemoteHarnessState.REACHABLE -> R.string.remote_harnesses_state_reachable
    RemoteHarnessState.NOT_ANSWERING -> R.string.remote_harnesses_state_not_answering
}
