package com.bringyour.network.autofill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.referral.rememberReducedMotion
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.theme.URNetworkTheme

/** Who the sheet fills for, as it names them. */
internal sealed interface AutofillAsking {
    // a verified page's host
    data class Site(val host: String) : AutofillAsking

    // a native app's package name, as Android names it (never its label, which the app writes itself)
    data class App(val packageName: String) : AutofillAsking
}

/**
 * The page Burner shows when the person picked Fill with Burner on a
 * sign-in form (B8's sign-in): opening, the site's logins to pick from (or,
 * for a native app, the vault's), asking the picked login's site about the
 * app, or why it fills nothing. A login shows its username, title and site,
 * never a secret. Back cancels.
 */
@Composable
internal fun AutofillFillScreen(
    asking: AutofillAsking,
    ui: AutofillFillUi,
    onChoose: (entryId: String) -> Unit,
    onSearch: (query: String) -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    val host = (asking as? AutofillAsking.Site)?.host.orEmpty()
    KitScreen(title = stringResource(R.string.burner_autofill_fill), onBack = onCancel) {
        when (ui) {
            AutofillFillUi.Waiting,
            AutofillFillUi.Reading,
            is AutofillFillUi.Filled,
            AutofillFillUi.Ended -> KitColumn { block("wait") { AutofillWait(stringResource(R.string.burner_autofill_opening)) } }
            is AutofillFillUi.Checking -> KitColumn { block("wait") { AutofillWait(stringResource(R.string.burner_autofill_checking, ui.site)) } }
            is AutofillFillUi.Choosing -> AutofillChooser(asking, ui.list, onChoose, onSearch, onMore, onRetry)
            is AutofillFillUi.AppNotLinked -> AutofillEnd(stringResource(R.string.burner_autofill_app_not_linked, ui.site), "", onCancel)
            AutofillFillUi.NoLogin -> AutofillEnd(stringResource(R.string.burner_autofill_no_login, host), "", onCancel)
            is AutofillFillUi.Unavailable -> AutofillEnd(stringResource(R.string.burner_autofill_unavailable), ui.message, onCancel)
            is AutofillFillUi.Refused -> AutofillEnd(stringResource(R.string.burner_category_login_unavailable), ui.failure.message, onCancel)
        }
    }
}

/** Why nothing fills: the page's words, and the sdk's or the host's own where they gave any. */
@Composable
private fun AutofillEnd(text: String, detail: String, onClose: () -> Unit) {
    KitColumn {
        block("end") { KitMessage(if (detail.isEmpty()) text else "$text\n$detail", action = KitAction(stringResource(R.string.close), onClick = onClose)) }
    }
}

@Composable
private fun AutofillChooser(
    asking: AutofillAsking,
    list: AutofillList<AutofillChoice>,
    onChoose: (entryId: String) -> Unit,
    onSearch: (query: String) -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
) {
    val words = AutofillListWords(
        search = stringResource(R.string.burner_autofill_search),
        none = stringResource(R.string.burner_autofill_search_none),
        failed = stringResource(R.string.burner_logins_failed),
    )
    KitColumn(Modifier.imePadding()) {
        block("asks") {
            Text(
                when (asking) {
                    is AutofillAsking.Site -> stringResource(R.string.burner_autofill_choose, asking.host)
                    is AutofillAsking.App -> stringResource(R.string.burner_autofill_choose_app)
                },
                style = KitType.body,
            )
        }
        if (asking is AutofillAsking.App) note(asking.packageName, key = "app")
        autofillList(list, words, onSearch, onMore, onRetry, key = { "login:${it.entryId}" }) { choice ->
            KitRow(
                title = choice.username.ifEmpty { choice.title },
                titleLines = KIT_WHOLE,
                supporting = kitFacts(choice.title.takeIf { choice.username.isNotEmpty() }, choice.site.takeIf { it != choice.title }),
                onClick = { onChoose(choice.entryId) },
            )
        }
    }
}

/** What a chooser says about its list. */
@Immutable
internal data class AutofillListWords(val search: String, val none: String, val failed: String)

/**
 * A chooser's search field, its rows and what stands after them, for
 * Burner's two system sheets. The next page comes as its end scrolls into
 * view, so no list ends before the vault does.
 */
internal fun <T> KitColumnScope.autofillList(
    list: AutofillList<T>,
    words: AutofillListWords,
    onSearch: (String) -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    key: (T) -> Any,
    row: @Composable (T) -> Unit,
) {
    if (list.search) block("search") { AutofillSearch(list.query, words.search, onSearch) }
    rows(list.rows, key, row)
    if (list.rows.isEmpty() && !list.busy && !list.failed) block("none") { KitMessage(words.none) }
    more(
        state = when {
            list.failed -> KitMore.Failed
            list.busy -> KitMore.Loading
            list.more -> KitMore.Ready
            else -> KitMore.End
        },
        failed = words.failed,
        onMore = { if (list.failed) onRetry() else onMore() },
    )
}

// the field shows what is asked: the pager may take less than was typed
@Composable
private fun AutofillSearch(query: String, label: String, onSearch: (String) -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(query)) }
    KitSearch(
        value = if (field.text == query) field else field.copy(text = query),
        onChange = {
            field = it
            onSearch(it.text)
        },
        label = label,
    )
}

/** Something on its way, and what for. */
@Composable
internal fun AutofillWait(text: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = KitSpace.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(KitSpace.l),
    ) {
        AutofillProgress()
        Text(text, style = KitType.body, textAlign = TextAlign.Center)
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
                AutofillList(
                    listOf(
                        AutofillChoice("1", "shop.example", "shop@otter-4821.net.example"),
                        AutofillChoice("2", "shop.example", "orders@heron-0937.net.example"),
                    ),
                ),
            ),
            onChoose = {},
            onSearch = {},
            onMore = {},
            onRetry = {},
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
            ui = AutofillFillUi.Choosing(
                AutofillList(
                    rows = listOf(AutofillChoice("1", "Shop", "shop@otter-4821.net.example", "shop.example")),
                    query = "shop",
                    search = true,
                ),
            ),
            onChoose = {},
            onSearch = {},
            onMore = {},
            onRetry = {},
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
            onMore = {},
            onRetry = {},
            onCancel = {},
        )
    }
}
