package com.bringyour.network.ui.burner.search

import android.os.Build
import android.text.InputFilter
import android.text.InputType
import android.text.format.Formatter
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.burner.BurnerCentered
import com.bringyour.network.ui.burner.BurnerHostLines
import com.bringyour.network.ui.burner.BurnerNoteLine
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.BurnerSenderCircle
import com.bringyour.network.ui.burner.burnerDay
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.burner.burnerSender
import com.bringyour.network.ui.burner.burnerTimeText
import com.bringyour.network.ui.burner.contentDirection
import com.bringyour.network.ui.burner.leftToRight
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import java.time.ZoneId

@Composable
internal fun BurnerSearchScreen(
    address: String,
    viewModel: BurnerSearchViewModel,
    onCancel: () -> Unit,
    open: (BurnerRoute) -> Unit,
    category: String = "",
    groupRepoId: String = "",
) {
    val model = viewModel.model
    LifecycleStartEffect(viewModel, address, category to groupRepoId) {
        model.show(address, category, groupRepoId)
        onStopOrDispose { model.hide() }
    }
    BurnerSearchContent(
        ui = model.ui,
        settings = model.settings,
        onText = model::setText,
        onCancel = {
            model.hide()
            onCancel()
        },
        onScope = model::setScope,
        onTime = model::setTime,
        onOlder = model::searchOlder,
        onMore = model::more,
        onRetry = model::retry,
        onMetered = model::permitMetered,
        onNotice = model::answerNotice,
        open = open,
    )
}

@Composable
private fun BurnerSearchContent(
    ui: BurnerSearchUi,
    settings: BurnerSearchSettings,
    onText: (String) -> Unit,
    onCancel: () -> Unit,
    onScope: (BurnerSearchScope) -> Unit,
    onTime: (BurnerSearchTime) -> Unit,
    onOlder: () -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    onMetered: (BurnerSearchDownload) -> Unit,
    onNotice: (BurnerSearchNotice, Boolean) -> Unit,
    open: (BurnerRoute) -> Unit,
) {
    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.tabletReadableColumn().fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val hint = when (val scope = ui.scope) {
                    BurnerSearchScope.All -> stringResource(R.string.burner_search_hint)
                    else -> stringResource(R.string.burner_search_one, scopeText(scope))
                }
                Row(
                    Modifier.weight(1f).background(MainTintedBackgroundBase, RoundedCornerShape(14.dp)).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = TextMuted)
                    BurnerSearchField(
                        value = ui.text,
                        hint = hint,
                        enabled = sidecarSurfaceShows(ui.host),
                        maxChars = settings.textMaxCharCount,
                        onText = onText,
                        modifier = Modifier.weight(1f),
                    )
                    if (ui.text.isNotEmpty()) {
                        IconButton(onClick = { onText("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.clear))
                        }
                    }
                }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            }
            if (!sidecarSurfaceShows(ui.host)) {
                BurnerCentered { BurnerHostLines(sidecarStateWords(ui.host)) }
                return@Column
            }
            BurnerSearchFilters(ui, onScope, onTime)
            val matches = ui.rows.filter { it.hit.state != BurnerHitState.UNMATCHED }
            val unmatchedBy = ui.rows.filter { it.hit.state == BurnerHitState.UNMATCHED }
                .mapNotNull { it.hit.by.takeIf(String::isNotBlank) }
                .distinct()
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (ui.text.isNotBlank() && (ui.done || ui.searching || ui.rows.isNotEmpty())) {
                    item("status") { BurnerSearchStatus(ui, matches.size) }
                }
                if (ui.searching) {
                    item("loading") { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                }
                if (ui.sourcesUnavailable || ui.progress.code != BurnerSearchCode.NONE) {
                    item("unavailable") {
                        BurnerSearchAction(
                            stringResource(R.string.burner_search_unavailable),
                            stringResource(R.string.retry),
                            onRetry,
                        )
                    }
                }
                if (ui.groupUnavailable) {
                    item("group-unavailable") {
                        BurnerNoteLine(stringResource(R.string.burner_group_unavailable), color = TextMuted)
                    }
                }
                if (ui.offlineIndexer != null && ui.text.isNotBlank()) {
                    item("indexer") {
                        val name = burnerLine(ui.offlineIndexer)
                        val text = if (name.isBlank()) {
                            stringResource(R.string.burner_search_indexer_offline)
                        } else {
                            stringResource(R.string.burner_search_device_offline, name)
                        }
                        BurnerNoteLine(text, color = TextMuted)
                    }
                }
                if (ui.notice != null) {
                    item("notice") {
                        BurnerIndexerNotice(ui.notice, ui.answeringNotice, ui.noticeFailed) { allow ->
                            onNotice(ui.notice, allow)
                        }
                    }
                } else if (ui.progress.remote == BurnerRemoteState.NOTICE) {
                    item("notice") {
                        BurnerNoteLine(stringResource(R.string.burner_search_notice_unavailable), color = Amber)
                    }
                }
                if (ui.progress.waiting != BurnerSearchWaiting.NONE) {
                    item("waiting") { BurnerSearchWait(ui.progress.waiting, ui.pendingDownload, onMetered, onRetry) }
                }
                items(ui.categories, key = { "category:$it" }) { label ->
                    DropdownMenuItem(
                        text = { Text(burnerLine(label), style = MaterialTheme.typography.titleSmall) },
                        onClick = { open(BurnerRoute.Category(label)) },
                    )
                }
                items(matches, key = { "mail:${it.hit.repoId}:${it.id}" }) { row ->
                    BurnerSearchResult(row, settings) { open(BurnerRoute.Message(row.id)) }
                    HorizontalDivider()
                }
                items(unmatchedBy, key = { "unmatched:$it" }) { name ->
                    BurnerNoteLine(stringResource(R.string.burner_search_unmatched_by, burnerLine(name)), color = TextMuted)
                }
                if (ui.scopeLimited && !ui.groupUnavailable) {
                    item("limit") { BurnerNoteLine(stringResource(R.string.burner_search_scope_limited), color = TextMuted) }
                }
                if (ui.done && matches.isEmpty() && ui.categories.isEmpty() && ui.progress.code == BurnerSearchCode.NONE &&
                    ui.progress.waiting == BurnerSearchWaiting.NONE && !ui.scopeLimited && !ui.sourcesUnavailable
                ) {
                    item("empty") { BurnerNoteLine(stringResource(R.string.burner_search_no_matches), color = TextMuted) }
                }
                if (ui.more) {
                    item("more") {
                        TextButton(onClick = onMore) { Text(stringResource(R.string.sessions_show_more)) }
                    }
                }
                if (ui.canSearchOlder) {
                    item("older") {
                        OutlinedButton(onClick = onOlder) { Text(stringResource(R.string.burner_search_older)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BurnerSearchStatus(ui: BurnerSearchUi, count: Int) {
    val coverage = if (ui.older) R.string.burner_search_older_status else R.string.burner_search_recent
    val provider = when (ui.progress.remote) {
        BurnerRemoteState.ANSWERED, BurnerRemoteState.PARTIAL -> R.string.burner_search_indexer_answered
        BurnerRemoteState.FALLBACK, BurnerRemoteState.OFF -> R.string.burner_search_fallback_local
        else -> null
    }
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        BurnerNoteLine(stringResource(coverage), color = TextMuted)
        if (provider != null) {
            BurnerNoteLine(stringResource(provider), color = TextMuted)
        }
        if (count > 0) {
            BurnerNoteLine(stringResource(R.string.burner_search_matches, count), color = TextMuted)
        }
    }
}

@Composable
private fun scopeText(scope: BurnerSearchScope): String = when (scope) {
    BurnerSearchScope.All -> stringResource(R.string.burner_search_inboxes_categories)
    is BurnerSearchScope.Inbox -> leftToRight(burnerLine(scope.address))
    is BurnerSearchScope.Category -> burnerLine(scope.label)
}

@Composable
private fun timeText(time: BurnerSearchTime): String = when (time) {
    BurnerSearchTime.ANY -> stringResource(R.string.burner_search_any_time)
    BurnerSearchTime.WEEK -> stringResource(R.string.burner_search_past_week)
    BurnerSearchTime.MONTH -> stringResource(R.string.burner_search_past_month)
    BurnerSearchTime.YEAR -> stringResource(R.string.burner_search_past_year)
}

@Composable
private fun BurnerSearchFilters(
    ui: BurnerSearchUi,
    onScope: (BurnerSearchScope) -> Unit,
    onTime: (BurnerSearchTime) -> Unit,
) {
    var scopeMenu by remember { mutableStateOf(false) }
    var timeMenu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            FilterChip(
                selected = ui.scope != BurnerSearchScope.All,
                onClick = { scopeMenu = true },
                label = { Text(scopeText(ui.scope)) },
            )
            DropdownMenu(
                expanded = scopeMenu,
                onDismissRequest = { scopeMenu = false },
                containerColor = MainTintedBackgroundBase,
                // the light theme's floating hairline
                border = FloatingEdgeBorder,
            ) {
                ui.scopes.forEach { choice ->
                    DropdownMenuItem(text = { Text(scopeText(choice)) }, onClick = {
                        onScope(choice)
                        scopeMenu = false
                    })
                }
            }
        }
        Box {
            FilterChip(
                selected = ui.time != BurnerSearchTime.ANY,
                onClick = { timeMenu = true },
                label = { Text(timeText(ui.time)) },
            )
            DropdownMenu(
                expanded = timeMenu,
                onDismissRequest = { timeMenu = false },
                containerColor = MainTintedBackgroundBase,
                // the light theme's floating hairline
                border = FloatingEdgeBorder,
            ) {
                BurnerSearchTime.entries.forEach { choice ->
                    DropdownMenuItem(text = { Text(timeText(choice)) }, onClick = {
                        onTime(choice)
                        timeMenu = false
                    })
                }
            }
        }
    }
}

/** The native field disables editor learning, autofill, content capture and saved state. */
@Composable
private fun BurnerSearchField(
    value: String,
    hint: String,
    enabled: Boolean,
    maxChars: Int,
    onText: (String) -> Unit,
    modifier: Modifier,
) {
    val change by rememberUpdatedState(onText)
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    AndroidView(
        modifier = modifier,
        factory = { context ->
            EditText(context).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
                    EditorInfo.IME_FLAG_NO_EXTRACT_UI
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
                }
                isSaveEnabled = false
                setSingleLine()
                filters = arrayOf(InputFilter.LengthFilter(maxChars))
                background = null
                setSelectAllOnFocus(false)
                setOnEditorActionListener { _, action, _ ->
                    if (action == EditorInfo.IME_ACTION_SEARCH) {
                        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
                        true
                    } else {
                        false
                    }
                }
                doAfterTextChanged { change(it?.toString().orEmpty()) }
            }
        },
        update = { field ->
            if (field.text.toString() != value) {
                field.setText(value)
                field.setSelection(field.text.length)
            }
            field.hint = hint
            field.isEnabled = enabled
            // the theme's colors, set here so a change of theme reaches them
            field.setTextColor(color)
            field.setHintTextColor(TextMuted.toArgb())
        },
    )
}

@Composable
private fun BurnerSearchResult(row: BurnerSearchRow, settings: BurnerSearchSettings, open: () -> Unit) {
    val hit = row.hit
    val sender = burnerSender(hit.from, settings.mail)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BurnerSenderCircle(sender)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = sender.shown.ifBlank { stringResource(R.string.burner_no_sender) },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge.merge(contentDirection),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hit.timeMillis > 0) {
                    val zone = ZoneId.systemDefault()
                    val day = burnerDay(hit.timeMillis, System.currentTimeMillis(), zone, settings.mail)
                    Text(burnerTimeText(LocalContext.current, hit.timeMillis, day), color = TextMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(
                burnerLine(hit.title).ifBlank { stringResource(R.string.burner_no_subject) },
                style = MaterialTheme.typography.bodyMedium.merge(contentDirection),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (hit.snippet.isNotBlank()) {
                Text(
                    burnerLine(hit.snippet),
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall.merge(contentDirection),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val landing = row.landing
            if (landing != null) {
                val landed = burnerLine(landing.burnerLabel.ifBlank { landing.address })
                Text(landed, color = TextMuted, style = MaterialTheme.typography.labelMedium.merge(contentDirection))
            }
            val label = when (hit.state) {
                BurnerHitState.NEAR -> stringResource(R.string.burner_search_close_match)
                BurnerHitState.POSSIBLE, BurnerHitState.UNKNOWN -> stringResource(R.string.burner_search_possible_match)
                BurnerHitState.VERIFIED -> if (hit.by.isNotBlank()) {
                    stringResource(R.string.burner_search_verified_by, burnerLine(hit.by))
                } else {
                    ""
                }
                else -> ""
            }
            if (label.isNotEmpty()) {
                Text(label, color = TextMuted, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun BurnerSearchWait(
    waiting: BurnerSearchWaiting,
    download: BurnerSearchDownload?,
    onMetered: (BurnerSearchDownload) -> Unit,
    onRetry: () -> Unit,
) {
    when (waiting) {
        BurnerSearchWaiting.METERED -> BurnerSearchAction(
            stringResource(R.string.burner_search_metered),
            stringResource(if (download == null) R.string.retry else R.string.burner_search_download),
            act = if (download == null) onRetry else { { onMetered(download) } },
            detail = download?.let { Formatter.formatShortFileSize(LocalContext.current, it.fetchByteCount) }.orEmpty(),
        )
        BurnerSearchWaiting.OFFLINE -> BurnerSearchAction(
            stringResource(R.string.sidecar_state_offline),
            stringResource(R.string.retry),
            onRetry,
        )
        BurnerSearchWaiting.UPDATE -> BurnerNoteLine(stringResource(R.string.burner_search_update), color = Amber)
        BurnerSearchWaiting.NONE -> Unit
    }
}

@Composable
private fun BurnerSearchAction(line: String, button: String, act: () -> Unit, detail: String = "") {
    Column {
        BurnerNoteLine(line, color = Amber)
        if (detail.isNotEmpty()) {
            BurnerNoteLine(detail, color = TextMuted)
        }
        TextButton(onClick = act) { Text(button) }
    }
}

@Composable
private fun BurnerIndexerNotice(
    notice: BurnerSearchNotice,
    answering: Boolean,
    failed: Boolean,
    answer: (Boolean) -> Unit,
) {
    Column {
        if (notice.group == null) {
            BurnerNoteLine(stringResource(R.string.burner_search_notice_unavailable), color = Amber)
        } else {
            val copy = stringResource(
                R.string.burner_search_notice,
                burnerLine(notice.indexer.name),
                burnerLine(notice.indexer.member),
                leftToRight(burnerLine(notice.group)),
            )
            BurnerNoteLine(copy, color = TextMuted)
            TextButton(enabled = !answering, onClick = { answer(true) }) {
                Text(stringResource(R.string.burner_search_title))
            }
        }
        TextButton(enabled = !answering, onClick = { answer(false) }) {
            Text(stringResource(R.string.burner_search_own_devices))
        }
        if (failed) {
            BurnerNoteLine(stringResource(R.string.please_try_again), color = Amber)
        }
    }
}

@Preview
@Composable
private fun BurnerSearchPreview() {
    URNetworkTheme {
        BurnerSearchContent(
            ui = BurnerSearchUi(
                host = SidecarHostState.Online,
                text = "invoice",
                rows = listOf(
                    BurnerSearchRow(
                        id = "example",
                        hit = BurnerHit("example", "", 0, "November invoice", "Print studio", "Your receipt is attached.",
                            BurnerHitState.CONFIRMED, "", ""),
                        landing = BurnerLanded("receipts@example.net", ""),
                    ),
                ),
                more = true,
                canSearchOlder = true,
            ),
            settings = BurnerSearchSettings.default(),
            onText = {},
            onCancel = {},
            onScope = {},
            onTime = {},
            onOlder = {},
            onMore = {},
            onRetry = {},
            onMetered = {},
            onNotice = { _, _ -> },
            open = {},
        )
    }
}
