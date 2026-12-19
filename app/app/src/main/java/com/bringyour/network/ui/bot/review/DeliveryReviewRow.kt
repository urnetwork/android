package com.bringyour.network.ui.bot.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.components.FoldSafeAlertDialog

/** T69 keeps the decision separate from the tap that asks to see a price. */
@Composable
internal fun DeliveryReviewRow(
    model: DeliveryReviewModel,
    available: List<String>,
) {
    val ui = model.ui
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.delivery_review_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.delivery_review_scope), style = MaterialTheme.typography.bodySmall)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                ui.failed -> {
                    Text(stringResource(R.string.sidecar_state_unavailable), modifier = Modifier.weight(1f))
                    TextButton(onClick = model::refresh) { Text(stringResource(R.string.try_again)) }
                }
                ui.reading -> Text(stringResource(R.string.loading))
                else -> {
                    ui.current?.let { Text(deliveryKeyLabel(it.key), modifier = Modifier.weight(1f)) }
                    TextButton(onClick = model::choose) { Text(stringResource(R.string.change)) }
                }
            }
        }
    }
    if (ui.choosing) {
        FoldSafeAlertDialog(
            onDismissRequest = model::cancel,
            title = { Text(stringResource(R.string.delivery_review_title)) },
            text = {
                Column(modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    (listOf("auto", "none") + available).distinct().forEach { key ->
                        TextButton(onClick = { model.preview(key) }) { Text(deliveryKeyLabel(key)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = model::cancel) { Text(stringResource(R.string.cancel)) } },
        )
    }
    ui.pending?.let { shown ->
        FoldSafeAlertDialog(
            onDismissRequest = model::cancel,
            title = { Text(stringResource(R.string.delivery_review_title)) },
            text = {
                Text(
                    text = shown.summary,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { model.confirm(shown) },
                    enabled = shown.choice.key in listOf("auto", "none") || shown.choice.key in available,
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = model::cancel) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun deliveryKeyLabel(key: String): String = when (key) {
    "auto" -> stringResource(R.string.auto)
    "none" -> stringResource(R.string.off)
    else -> botSanitize(key)
}
