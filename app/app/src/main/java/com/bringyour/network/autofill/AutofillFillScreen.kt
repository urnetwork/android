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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.referral.rememberReducedMotion
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme

/** Who the sheet fills for, as it names them. */
internal sealed interface AutofillAsking {
    // a verified page's host
    data class Site(val host: String) : AutofillAsking

    // a native app's package name, as Android names it (never its label, which the app writes itself)
    data class App(val packageName: String) : AutofillAsking
}

/**
 * The sheet Burner shows when the person picked Fill with Burner on a
 * sign-in form (B8's sign-in): opening, the site's logins to pick from (or,
 * for a native app, a search of the vault's logins), asking the picked
 * login's site about the app, or why it fills nothing. A login shows its
 * username, title and site, never a secret. One column, at most the readable
 * width, so a wide window keeps it on one side.
 */
@Composable
internal fun AutofillFillScreen(
    asking: AutofillAsking,
    ui: AutofillFillUi,
    onChoose: (entryId: String) -> Unit,
    onSearch: (query: String) -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBackground)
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
                    AutofillProgress(modifier = Modifier.align(Alignment.CenterHorizontally))
                    Text(
                        stringResource(id = R.string.burner_autofill_opening),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                is AutofillFillUi.Choosing -> {
                    Text(
                        stringResource(id = R.string.burner_autofill_choose, (asking as? AutofillAsking.Site)?.host.orEmpty()),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    AutofillChoices(ui.choices, onChoose)
                }
                is AutofillFillUi.Searching -> {
                    Text(stringResource(id = R.string.burner_autofill_choose_app), style = MaterialTheme.typography.titleLarge)
                    (asking as? AutofillAsking.App)?.let {
                        Text(it.packageName, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                    }
                    OutlinedTextField(
                        value = ui.query,
                        onValueChange = onSearch,
                        singleLine = true,
                        label = { Text(stringResource(id = R.string.burner_autofill_search)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (ui.choices.isEmpty()) {
                        Text(
                            stringResource(id = R.string.burner_autofill_search_none),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    } else {
                        AutofillChoices(ui.choices, onChoose)
                    }
                    if (ui.more) {
                        Text(
                            stringResource(id = R.string.burner_autofill_search_more),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                        )
                    }
                }
                is AutofillFillUi.Checking -> {
                    AutofillProgress(modifier = Modifier.align(Alignment.CenterHorizontally))
                    Text(
                        stringResource(id = R.string.burner_autofill_checking, ui.site),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                is AutofillFillUi.AppNotLinked -> Text(
                    stringResource(id = R.string.burner_autofill_app_not_linked, ui.site),
                    style = MaterialTheme.typography.bodyLarge,
                )
                AutofillFillUi.NoLogin -> Text(
                    stringResource(id = R.string.burner_autofill_no_login, (asking as? AutofillAsking.Site)?.host.orEmpty()),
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
            val ended = ui is AutofillFillUi.NoLogin || ui is AutofillFillUi.Unavailable ||
                ui is AutofillFillUi.Refused || ui is AutofillFillUi.AppNotLinked
            TextButton(
                onClick = onCancel,
                modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = if (ended) R.string.close else R.string.cancel))
            }
        }
    }
}

/** The logins to pick from: each its username (or title), its title, and the site a search found it for. */
@Composable
private fun AutofillChoices(choices: List<AutofillChoice>, onChoose: (entryId: String) -> Unit) {
    Column {
        choices.forEach { choice ->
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
                if (choice.site.isNotEmpty() && choice.site != choice.title) {
                    Text(choice.site, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                }
            }
            HorizontalDivider()
        }
    }
}

/**
 * The sheet's loading slot, only while the fill waits, reads or asks a site:
 * a spinner, or under reduced motion a still hourglass of the same size.
 * Both read as in progress to TalkBack; the line beside says what for.
 */
@Composable
private fun AutofillProgress(modifier: Modifier = Modifier) {
    if (rememberReducedMotion()) {
        Icon(
            Icons.Outlined.HourglassEmpty,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = modifier
                .size(40.dp)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        )
    } else {
        CircularProgressIndicator(modifier = modifier.size(40.dp))
    }
}

@Preview
@Composable
private fun AutofillFillScreenChoosingPreview() {
    URNetworkTheme {
        AutofillFillScreen(
            asking = AutofillAsking.Site("shop.example"),
            ui = AutofillFillUi.Choosing(
                listOf(
                    AutofillChoice("1", "shop.example", "shop@otter-4821.net.example"),
                    AutofillChoice("2", "shop.example", "orders@heron-0937.net.example"),
                ),
            ),
            onChoose = {},
            onSearch = {},
            onCancel = {},
        )
    }
}

@Preview
@Composable
private fun AutofillFillScreenSearchingPreview() {
    URNetworkTheme {
        AutofillFillScreen(
            asking = AutofillAsking.App("org.example.shop"),
            ui = AutofillFillUi.Searching(
                query = "shop",
                choices = listOf(AutofillChoice("1", "Shop", "shop@otter-4821.net.example", "shop.example")),
                more = false,
            ),
            onChoose = {},
            onSearch = {},
            onCancel = {},
        )
    }
}

@Preview
@Composable
private fun AutofillFillScreenNoLoginPreview() {
    URNetworkTheme {
        AutofillFillScreen(
            asking = AutofillAsking.Site("shop.example"),
            ui = AutofillFillUi.NoLogin,
            onChoose = {},
            onSearch = {},
            onCancel = {},
        )
    }
}
