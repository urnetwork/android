package com.bringyour.network.autofill

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme

/**
 * The sheet Burner shows when the person picked Fill with Burner on a
 * sign-in form (B8's sign-in): opening, the site's logins to pick from,
 * or why it fills nothing. A login shows its username and title, never a
 * secret. One column, at most the readable width, so a wide window keeps it
 * on one side.
 */
@Composable
internal fun AutofillFillScreen(
    site: String,
    ui: AutofillFillUi,
    onChoose: (entryId: String) -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Black)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (ui) {
                AutofillFillUi.Waiting,
                AutofillFillUi.Reading,
                is AutofillFillUi.Filled,
                AutofillFillUi.Ended -> {
                    // only while the fill waits or reads; a static form under reduced motion is not
                    // built yet (the track's report)
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                    Text(
                        stringResource(id = R.string.burner_autofill_opening),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                is AutofillFillUi.Choosing -> {
                    Text(
                        stringResource(id = R.string.burner_autofill_choose, site),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Column {
                        ui.choices.forEach { choice ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) { onChoose(choice.entryId) }
                                    .padding(vertical = 12.dp),
                            ) {
                                Text(choice.username.ifEmpty { choice.title }, style = MaterialTheme.typography.bodyLarge)
                                if (choice.username.isNotEmpty() && choice.title.isNotEmpty()) {
                                    Text(choice.title, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
                AutofillFillUi.NoLogin -> Text(
                    stringResource(id = R.string.burner_autofill_no_login, site),
                    style = MaterialTheme.typography.bodyLarge,
                )
                is AutofillFillUi.Unavailable -> {
                    Text(stringResource(id = R.string.burner_autofill_unavailable), style = MaterialTheme.typography.bodyLarge)
                    if (ui.message.isNotEmpty()) {
                        Text(ui.message, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                    }
                }
                is AutofillFillUi.Refused -> {
                    Text(
                        stringResource(id = R.string.burner_category_login_unavailable),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (ui.failure.message.isNotEmpty()) {
                        Text(ui.failure.message, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            val ended = ui is AutofillFillUi.NoLogin || ui is AutofillFillUi.Unavailable || ui is AutofillFillUi.Refused
            TextButton(
                onClick = onCancel,
                modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = if (ended) R.string.close else R.string.cancel))
            }
        }
    }
}

@Preview
@Composable
private fun AutofillFillScreenChoosingPreview() {
    URNetworkTheme {
        AutofillFillScreen(
            site = "shop.example",
            ui = AutofillFillUi.Choosing(
                listOf(
                    AutofillChoice("1", "shop.example", "shop@otter-4821.net.example"),
                    AutofillChoice("2", "shop.example", "orders@heron-0937.net.example"),
                ),
            ),
            onChoose = {},
            onCancel = {},
        )
    }
}

@Preview
@Composable
private fun AutofillFillScreenNoLoginPreview() {
    URNetworkTheme {
        AutofillFillScreen(site = "shop.example", ui = AutofillFillUi.NoLogin, onChoose = {}, onCancel = {})
    }
}
