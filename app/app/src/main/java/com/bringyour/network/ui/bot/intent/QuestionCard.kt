package com.bringyour.network.ui.bot.intent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.botSanitize

@Composable
private fun QuestionOutcome(row: QuestionRow, result: QuestionResolution) {
    val answers = result.words(row.card)
    val label = when (result.source) {
        "withdrawn" -> R.string.plan_withdrawn
        "person" -> R.string.bot_run_request_answered
        else -> if (answers.isEmpty()) R.string.plan_unanswered else R.string.plan_decided
    }
    Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
    if (result.why.isNotBlank()) Text(botSanitize(result.why))
    answers.forEach { Text(it) }
}

/** A suggested choice always keeps its original index, even where the recommendation is shown first. */
@Composable
internal fun QuestionCard(row: QuestionRow, send: (QuestionRow, List<Answer>) -> Unit) {
    key(row.opening) {
        CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
            QuestionBody(row, send)
        }
    }
}

@Composable
private fun QuestionBody(row: QuestionRow, send: (QuestionRow, List<Answer>) -> Unit) {
    val card = row.card
    val chosen = remember(card) { mutableStateMapOf<Int, Answer>() }
    val enabled = row.pending && !row.sending
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { isSensitiveData = true },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            row.enclave?.let { Text(botSanitize(it), style = MaterialTheme.typography.titleMedium) }
            if (card.tainted) Text(stringResource(R.string.bot_run_untrusted_text))
            if (row.resolution != null) {
                QuestionOutcome(row, row.resolution)
                return@Column
            }
            Text(stringResource(if (card.working) R.string.plan_work_continues else R.string.bot_work_waiting))
            if (row.failed) Text(stringResource(R.string.bot_run_answer_failed), color = MaterialTheme.colorScheme.error)
            for ((index, question) in card.questions.withIndex()) {
                Text(botSanitize(question.header), style = MaterialTheme.typography.titleMedium)
                Text(botSanitize(question.question))
                for (choice in question.order) {
                    val option = question.options[choice]
                    val answer = Answer(index, choices = listOf(choice))
                    val selected = chosen[index]?.choices.orEmpty()
                    val choose: () -> Unit = {
                        if (card.direct) {
                            send(row, listOf(answer))
                        } else if (question.multiple) {
                            val all = if (choice in selected) selected - choice else selected + choice
                            chosen[index] = Answer(index, choices = all)
                        } else {
                            chosen[index] = answer
                        }
                    }
                    Row {
                        if (question.multiple) {
                            Checkbox(checked = choice in selected, enabled = enabled, onCheckedChange = { choose() })
                        } else if (!card.direct) {
                            RadioButton(selected = choice in selected, enabled = enabled, onClick = choose)
                        }
                        Column(Modifier.weight(1f)) {
                            if (choice == question.recommended) {
                                Text(stringResource(R.string.plan_recommended), style = MaterialTheme.typography.labelLarge)
                            }
                            Text(botSanitize(option.description))
                            if (option.preview.isNotEmpty()) {
                                Text(botSanitize(option.preview), style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(enabled = enabled, onClick = choose) { Text(botSanitize(option.label)) }
                        }
                    }
                }
                OutlinedTextField(
                    value = chosen[index]?.other.orEmpty(),
                    enabled = enabled,
                    label = { Text(stringResource(R.string.plan_other)) },
                    onValueChange = { chosen[index] = Answer(index, other = it) },
                )
            }
            val answers = card.questions.indices.mapNotNull { chosen[it] }
            var review by remember(card) { mutableStateOf(false) }
            if (!review && (!card.direct || answers.any { it.other != null })) {
                TextButton(onClick = { send(row, answers) }, enabled = enabled && card.response(answers) != null) {
                    Text(stringResource(R.string.send))
                }
            }
            val suggestions = card.questions.mapIndexedNotNull { index, question ->
                question.recommended?.let { Answer(index, listOf(it)) }
            }
            if (card.response(suggestions) != null) {
                if (!review) {
                    TextButton(enabled = enabled, onClick = { review = true }) {
                        Text(stringResource(R.string.plan_use_recommendation))
                    }
                } else {
                    for (answer in suggestions) {
                        val question = card.questions[answer.question]
                        val option = question.options[answer.choices.single()]
                        Text(botSanitize(question.question), style = MaterialTheme.typography.titleSmall)
                        Text(botSanitize(option.label))
                        Text(botSanitize(option.description))
                        if (option.preview.isNotEmpty()) Text(botSanitize(option.preview))
                    }
                    TextButton(enabled = enabled, onClick = { send(row, suggestions) }) { Text(stringResource(R.string.send)) }
                    TextButton(onClick = { review = false }) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
    }
}
