package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground

/** T14, between independent review and the schedule. The switch moves only after the owner confirms. */
@Composable
internal fun ProgramRefineCard(
    current: ProgramRefinement?,
    review: ProgramRefineReview?,
    busy: Boolean,
    pickModel: () -> Unit,
    previewOff: () -> Unit,
    dismiss: () -> Unit,
    confirm: (ProgramRefineReview) -> Unit,
) {
    val enabled = current?.enabled == true
    val title = stringResource(id = R.string.programs_refine_runs)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = TextOnBackground, style = MaterialTheme.typography.titleMedium)
            Switch(
                checked = enabled,
                enabled = !busy && review == null,
                onCheckedChange = { on -> if (on) pickModel() else previewOff() },
            )
        }
        Text(stringResource(id = R.string.programs_refine_copies), color = TextMuted)
        if (current != null && enabled) {
            TextButton(enabled = !busy, onClick = pickModel) {
                Text(botSanitize(current.model) + " · " + botSanitize(current.label))
            }
            ProgramRefineTerms(current)
        }
    }
    if (review != null) {
        FoldSafeAlertDialog(
            onDismissRequest = { if (!busy) dismiss() },
            title = { Text(if (review.choice.on) title else stringResource(id = R.string.programs_refine_off)) },
            text = {
                if (review.choice.on) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(review.shown.model + " · " + review.shown.label)
                        if (review.shown.disclosure.isNotBlank()) Text(review.shown.disclosure)
                        ProgramRefineTerms(review.shown)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { confirm(review) }) {
                    Text(stringResource(id = R.string.save))
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = dismiss) {
                    Text(stringResource(id = R.string.cancel))
                }
            },
        )
    }
}

/** A new or measured estimate keeps the provider's reviewed wording until it has a translation. */
@Composable
private fun ProgramRefineTerms(terms: ProgramRefinement) {
    if (terms.terms == "harness2_estimate_v1") {
        Text(stringResource(id = R.string.programs_refine_estimate), color = TextMuted)
        Text(stringResource(id = R.string.programs_refine_approval), color = TextMuted)
        Text(stringResource(id = R.string.programs_refine_scheduled), color = TextMuted)
    } else {
        if (terms.cost.isNotBlank()) Text(botSanitize(terms.cost), color = TextMuted)
        if (terms.approval.isNotBlank()) Text(botSanitize(terms.approval), color = TextMuted)
    }
}
