package com.bringyour.network.ui.bot.intent

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotDeadlineAction
import com.bringyour.network.ui.bot.BotDeadlineCard
import com.bringyour.network.ui.bot.BotDeadlineChanges
import com.bringyour.network.ui.bot.botClockTime
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.bot.botWaitDuration
import com.bringyour.network.ui.components.FoldSafeAlertDialog

/** A private read. Only the native select request can offer Go for a plan-first run. */
@Composable
internal fun WhatIUnderstood(
    intent: PlanIntent,
    card: BotDeadlineCard,
    pending: Boolean,
    steer: (() -> Unit)?,
    send: (BotDeadlineAction) -> Unit,
) {
    var expanded by remember(card.pair, card.workRevision) { mutableStateOf(false) }
    var change by remember(card.pair, card.revision) { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.plan_understood), style = MaterialTheme.typography.labelLarge)
            Text(botSanitize(intent.goal), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.bot_run_show_less else R.string.bot_run_show_more))
            }
            if (!expanded) return@Column
            if (intent.ask.isNotBlank()) {
                Text(stringResource(R.string.plan_request), style = MaterialTheme.typography.labelLarge)
                Text(botSanitize(intent.ask))
            }
            if (intent.done.isNotBlank()) {
                Text(stringResource(R.string.plan_done_when), style = MaterialTheme.typography.labelLarge)
                Text(botSanitize(intent.done))
            }
            val source = when (card.source) {
                "proposal" -> R.string.plan_agent_proposal
                "person" -> R.string.bot_agents_you
                "default" -> R.string.bot_deadline_default
                "program" -> R.string.bot_agent_program
                else -> null
            }
            if (source != null) Text(stringResource(source), style = MaterialTheme.typography.labelLarge)
            Row {
                if (card.due == null) {
                    Text(stringResource(R.string.bot_deadline_none))
                } else {
                    Text(stringResource(R.string.bot_deadline_due, botClockTime(card.due, card.observed)))
                }
                TextButton(onClick = { change = true }, enabled = !pending) { Text(stringResource(R.string.change)) }
            }
            if (change) {
                FoldSafeAlertDialog(
                    onDismissRequest = { change = false },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            BotDeadlineChanges(card, pending) {
                                change = false
                                send(it)
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { change = false }) { Text(stringResource(R.string.close)) }
                    },
                )
            }
            if (intent.first.isNotEmpty()) {
                Text(stringResource(R.string.bot_deadline_first), style = MaterialTheme.typography.labelLarge)
                intent.first.forEach { Text(botSanitize(it)) }
            }
            if (intent.estimate > 0) {
                Text(stringResource(R.string.bot_deadline_estimate, botWaitDuration(intent.estimate * 60_000)))
            }
            for (next in intent.later + intent.also) {
                Text(stringResource(if (next.kind == "offer") R.string.plan_offer else R.string.bot_deadline_later),
                    style = MaterialTheme.typography.labelLarge)
                Text(botSanitize(next.text))
                if (next.why.isNotBlank()) Text(botSanitize(next.why))
            }
            if (intent.asks.isNotEmpty()) Text(stringResource(R.string.bot_work_reported), style = MaterialTheme.typography.labelLarge)
            for (ask in intent.asks) {
                Text(botSanitize(ask.text))
                val answer = if (ask.answered.isBlank()) stringResource(R.string.plan_unanswered) else
                    stringResource(R.string.bot_run_request_answered) + " · " + botSanitize(ask.answered)
                Text(answer, style = MaterialTheme.typography.bodySmall)
            }
            for (issue in intent.unclear) {
                Text(botSanitize(issue.text))
                if (issue.question.isBlank()) {
                    Text(stringResource(R.string.plan_assumption) + " · " + botSanitize(issue.default))
                } else {
                    Text(botSanitize(issue.question))
                }
            }
            if (steer != null) TextButton(onClick = steer) { Text(stringResource(R.string.plan_steer)) }
        }
    }
}
