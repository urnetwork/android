package com.bringyour.network.ui.bot.sessions

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import android.text.BidiFormatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URSearchInput
import com.bringyour.network.ui.components.WindowRegion
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.onEscape
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val LocalSessionFile = staticCompositionLocalOf<((String, String) -> Unit)?> { null }

internal const val BOT_SESSIONS_STATUS_CARD_TAG = "bot_sessions_status_card"

private val botSessionsNotices = mapOf(
    BotSessionsStatus.NoMatches to R.string.bot_sessions_no_matches,
    BotSessionsStatus.Partial to R.string.bot_sessions_partial,
    BotSessionsStatus.HistoryUnavailable to R.string.bot_sessions_history_unavailable,
    BotSessionsStatus.Refused to R.string.bot_sessions_refused,
    BotSessionsStatus.Failed to R.string.bot_sessions_failed,
)

/** A destination inside the Bot owner. It has no navigation arguments or global route. */
@Composable
internal fun BotSessionsRoute(
    owner: BotSessionsOwner,
    onBack: () -> Unit,
    viewModel: BotSessionsViewModel = hiltViewModel(),
    onFile: ((String, String) -> Unit)? = null,
) {
    val ownerKey = BotSessionsOwnerKey(owner)
    var visit by remember(ownerKey, viewModel) { mutableStateOf<BotSessionsVisit?>(null) }
    LifecycleResumeEffect(ownerKey, viewModel) {
        val bound = viewModel.bind(owner)
        visit = bound
        onPauseOrDispose {
            viewModel.unbind(bound)
            if (visit === bound) visit = null
        }
    }
    val presentation = viewModel.presentation(owner, visit, onBack)
    val close = presentation.onBack
    key(ownerKey, presentation.inputIdentity) {
        BackHandler(enabled = close != null) { close?.invoke() }
        // Back's lease check also rejects a stale file tap from the previous member.
        val open = onFile?.let { action ->
            { path: String, agent: String ->
                if (close?.invoke() == true) action(path, agent)
            }
        }
        CompositionLocalProvider(LocalSessionFile provides open) { BotSessionsScreen(presentation) }
    }
}

@Composable
internal fun BotSessionsScreen(presentation: BotSessionsPresentation) {
    // Replacing the lease also disposes the old BasicTextField and its IME input session.
    key(presentation.inputIdentity) {
        BotSessionsScreenContent(
            ui = presentation.ui,
            onEdit = presentation.onEdit,
            onSearch = presentation.onSearch,
            onRetry = presentation.onRetry,
            onBack = presentation.onBack,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotSessionsScreenContent(
    ui: BotSessionsUi,
    onEdit: (TextFieldValue) -> Unit,
    onSearch: () -> Unit,
    onRetry: () -> Unit,
    onBack: (() -> Boolean)?,
) {
    val window = LocalWindowLayout.current
    val density = LocalDensity.current.density
    val startOnLeft = LocalLayoutDirection.current == LayoutDirection.Ltr
    var viewport by remember { mutableStateOf<WindowRegion?>(null) }
    val bounds = viewport
    val pane = bounds?.let { botSessionsPane(it, window.fold, startOnLeft) }
    val panePadding = if (bounds != null && pane != null) {
        Modifier.absolutePadding(
            left = (pane.left - bounds.left).dp,
            top = (pane.top - bounds.top).dp,
            right = (bounds.right - pane.right).dp,
            bottom = (bounds.bottom - pane.bottom).dp,
        )
    } else Modifier

    Box(
        Modifier
            .fillMaxSize()
            .imePadding()
            .onGloballyPositioned { coordinates ->
                val position = coordinates.positionInWindow()
                viewport = WindowRegion(
                    left = position.x / density,
                    top = position.y / density,
                    right = (position.x + coordinates.size.width) / density,
                    bottom = (position.y + coordinates.size.height) / density,
                )
            },
    ) {
        Scaffold(
            modifier = panePadding.fillMaxSize().onEscape { onBack?.invoke() == true },
            containerColor = PageBackground,
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(R.string.bot_sessions_title), style = TopBarTitleTextStyle) },
                    navigationIcon = {
                        IconButton(
                            onClick = { onBack?.invoke() },
                            enabled = onBack != null,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .focusRing(CircleShape).pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
                )
            },
        ) { padding ->
            BotSessionsList(
                ui = ui,
                compact = !window.isMediumWidthOrWider,
                onEdit = onEdit,
                onSearch = onSearch,
                onRetry = onRetry,
                modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize(),
            )
        }
    }
}

@Composable
private fun BotSessionsList(
    ui: BotSessionsUi,
    compact: Boolean,
    onEdit: (TextFieldValue) -> Unit,
    onSearch: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val settings = remember { BotSessionsPresentationSettings() }
    val groups = remember(ui.rows, today, zone) { botSessionsGroups(ui.rows, today, zone, settings) }
    val dates = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val activity = remember(locale, zone) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale).withZone(zone)
    }
    val listState = remember { LazyListState() }
    val expanded = remember(ui.listVersion) { mutableStateMapOf<String, Boolean>() }
    // Read the previous layout's first visible item before Compose applies the width change.
    // The lazy list keeps its position by key once the containing group stays visible.
    var anchorGroup by remember(compact, groups, ui.listVersion) {
        val anchor = if (compact) {
            val firstIndex = listState.firstVisibleItemIndex
            val firstKey = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstIndex }?.key
            groups.firstOrNull { group -> group.rows.any { "run:${it.runId}" == firstKey } }?.key
        } else null
        mutableStateOf(anchor)
    }
    var focusedGroup by remember(ui.listVersion) { mutableStateOf<String?>(null) }
    val restoringGroup = remember(compact, ui.listVersion) { mutableStateOf(focusedGroup) }
    LaunchedEffect(ui.listVersion) { listState.scrollToItem(0) }
    val status = ui.status
    val firstPlainMatch = ui.rows.firstOrNull().takeIf {
        status == BotSessionsStatus.Matches && ui.rows.size <= settings.plainResultLimit
    }

    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (status is BotSessionsStatus.Host) {
            item("host") { BotSessionsMessage(stringResource(sidecarStateWords(status.state).lineId)) }
            return@LazyColumn
        }
        item("search") { BotSessionsSearchControls(ui, onEdit, onSearch) }
        if (status == BotSessionsStatus.Searching || status in botSessionsNotices) {
            item("status") { BotSessionsStatusCard(status, onRetry) }
        }
        if (ui.rows.size > settings.recencyResultLimit) {
            item("count") {
                BotSessionsMessage(stringResource(R.string.bot_sessions_returned_matches, ui.rows.size))
            }
        }
        groups.forEach { group ->
            val period = group.period
            val showRows = group.showsRows(compact, expanded[group.key] == true, anchorGroup)
            if (period != null) {
                item(group.key) {
                    val title = when (period) {
                        BotSessionsPeriod.Today -> stringResource(R.string.burner_today)
                        BotSessionsPeriod.Yesterday -> stringResource(R.string.burner_yesterday)
                        BotSessionsPeriod.PastWeek -> stringResource(R.string.burner_search_past_week)
                        BotSessionsPeriod.Earlier -> stringResource(R.string.bot_sessions_earlier)
                        is BotSessionsPeriod.Date -> dates.format(period.date)
                    }
                    val label = stringResource(R.string.bot_sessions_group_count, title, group.rows.size)
                    BotSessionsGroupHeading(
                        label = label,
                        collapsible = compact && group.canCollapse,
                        expanded = showRows,
                        restoreFocus = restoringGroup.value == group.key,
                        onToggle = {
                            expanded[group.key] = !showRows
                            if (anchorGroup == group.key) anchorGroup = null
                        },
                        onFocus = { focused ->
                            if (focused) focusedGroup = group.key
                            else if (focusedGroup == group.key) focusedGroup = null
                        },
                        onRestoredFocusLost = {
                            if (restoringGroup.value == group.key) restoringGroup.value = null
                        },
                    )
                }
            }
            if (showRows) {
                items(group.rows, key = { "run:${it.runId}" }) { match ->
                    BotSessionsMatchRow(
                        match,
                        activity.format(Instant.ofEpochMilli(match.lastMillis)),
                        match.isSelected(ui.selected),
                        fixedStatusSpace = match == firstPlainMatch,
                    )
                    LocalSessionFile.current?.let { open ->
                        match.filePaths.forEach { path ->
                            TextButton(onClick = { open(path, match.agentId.orEmpty()) }) { Text(path) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotSessionsGroupHeading(
    label: String,
    collapsible: Boolean,
    expanded: Boolean,
    restoreFocus: Boolean,
    onToggle: () -> Unit,
    onFocus: (Boolean) -> Unit,
    onRestoredFocusLost: () -> Unit,
) {
    val requester = remember { FocusRequester() }
    var tookRestoredFocus by remember(collapsible, restoreFocus) { mutableStateOf(false) }
    val focus = Modifier.focusRequester(requester).onFocusChanged {
        onFocus(it.isFocused)
        if (restoreFocus && it.isFocused) tookRestoredFocus = true
        else if (tookRestoredFocus) onRestoredFocusLost()
    }.focusRing(MaterialTheme.shapes.medium)
    LaunchedEffect(collapsible, restoreFocus) {
        if (restoreFocus) requester.requestFocus()
    }

    if (collapsible) {
        val expansion = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
        TextButton(
            onClick = onToggle,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).then(focus)
                .pointerHoverIcon(PointerIcon.Hand)
                .semantics {
                    heading()
                    stateDescription = expansion
                },
        ) {
            // the button's own row, which carries the state TalkBack reads
            Text(label, Modifier.weight(1f))
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = TextFaint,
            )
        }
    } else {
        // Keep the person's place when a focused compact disclosure becomes a static heading.
        val transferTarget = if (restoreFocus) focus.focusable() else Modifier
        Text(
            label,
            Modifier.fillMaxWidth().then(transferTarget).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
private fun BotSessionsSearchControls(
    ui: BotSessionsUi,
    onEdit: (TextFieldValue) -> Unit,
    onSearch: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val fieldLabel = stringResource(R.string.bot_sessions_search_field)
    val submit: () -> Unit = {
        onSearch()
        keyboard?.hide()
    }
    val clear = { onEdit(TextFieldValue()) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.bot_sessions_search_prompt), style = MaterialTheme.typography.bodyMedium)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                URSearchInput(
                    value = ui.query,
                    onValueChange = onEdit,
                    placeholder = fieldLabel,
                    keyboardController = keyboard,
                    onSearch = onSearch,
                    onClear = clear,
                    focusRequester = focus,
                    showClearButton = false,
                    fieldModifier = Modifier.heightIn(min = 48.dp)
                        .focusRing(MaterialTheme.shapes.small)
                        .semantics { contentDescription = fieldLabel }
                        .onPreviewKeyEvent { event ->
                            if (event.key != Key.Enter && event.key != Key.NumPadEnter) return@onPreviewKeyEvent false
                            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) submit()
                            true
                        },
                )
            }
            if (ui.query.text.isNotEmpty()) {
                IconButton(
                    onClick = {
                        clear()
                        focus.requestFocus()
                    },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .focusRing(CircleShape).pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(Icons.Default.Clear, stringResource(R.string.clear))
                }
            }
        }
        URButton(onClick = submit, enabled = ui.canSearch, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)) {
            Text(stringResource(R.string.bot_sessions_search_action), style = it)
        }
    }
}

@Composable
private fun BotSessionsMessage(text: String) {
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun BotSessionsMatchRow(
    match: BotSessionMatch,
    lastActive: String,
    current: Boolean,
    fixedStatusSpace: Boolean,
) {
    val bidi = BidiFormatter.getInstance(LocalLayoutDirection.current == LayoutDirection.Rtl)
    val session = stringResource(R.string.bot_sessions_run_id, bidi.unicodeWrap(match.runId))
    val agent = match.agentLabel ?: match.agentId
    BotSessionsRow(Modifier.semantics(mergeDescendants = true) { }, fixedStatusSpace = fixedStatusSpace) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BotSessionsRowLine(session, MaterialTheme.typography.titleMedium, Modifier.weight(1f))
            if (current) {
                BotSessionsRowLine(
                    stringResource(R.string.bot_sessions_current),
                    MaterialTheme.typography.labelMedium,
                    Modifier.padding(start = 8.dp),
                )
            }
        }
        if (agent == null) {
            // Keep the same line box as a named agent without exposing an empty accessibility node.
            Text("", Modifier.clearAndSetSemantics { }, color = Color.Transparent, style = MaterialTheme.typography.bodyMedium)
        } else {
            BotSessionsRowLine(
                stringResource(R.string.bot_sessions_agent, bidi.unicodeWrap(agent)),
                MaterialTheme.typography.bodyMedium,
            )
        }
        BotSessionsRowLine(
            stringResource(R.string.bot_sessions_last_active, bidi.unicodeWrap(lastActive)),
            MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun BotSessionsStatusCard(status: BotSessionsStatus, onRetry: () -> Unit) {
    val loading = stringResource(R.string.bot_sessions_loading)
    val modifier = if (status == BotSessionsStatus.Searching) {
        Modifier.clearAndSetSemantics {
            contentDescription = loading
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            liveRegion = LiveRegionMode.Polite
        }
    } else Modifier
    BotSessionsRow(modifier, fixedStatusSpace = true) {
        if (status == BotSessionsStatus.Searching) {
            SkeletonText(loading, MaterialTheme.typography.titleMedium)
            SkeletonText(loading, MaterialTheme.typography.bodyMedium)
            SkeletonText(loading, MaterialTheme.typography.bodySmall)
        } else {
            BotSessionsNotice(
                text = stringResource(botSessionsNotices.getValue(status)),
                showsRetry = status.canRetry,
                onRetry = onRetry,
            )
        }
    }
}

@Composable
private fun BotSessionsNotice(text: String, showsRetry: Boolean, onRetry: (() -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BotSessionsMessage(text)
        if (showsRetry) {
            TextButton(
                onClick = { onRetry?.invoke() },
                enabled = onRetry != null,
                modifier = Modifier.heightIn(min = 48.dp)
                    .focusRing(MaterialTheme.shapes.medium).pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Text(stringResource(R.string.retry), Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Measure the results row and notice variants in their actual styles and place only the visible content. */
@Composable
private fun BotSessionsStatusFootprint(content: @Composable () -> Unit) {
    val loading = stringResource(R.string.bot_sessions_loading)
    Layout(
        content = {
            Box(Modifier.fillMaxWidth()) { content() }
            Column(Modifier.clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BotSessionsRowLine(loading, MaterialTheme.typography.titleMedium)
                BotSessionsRowLine(loading, MaterialTheme.typography.bodyMedium)
                BotSessionsRowLine(loading, MaterialTheme.typography.bodySmall)
            }
            for ((status, label) in botSessionsNotices) {
                Box(Modifier.clearAndSetSemantics { }) {
                    BotSessionsNotice(stringResource(label), status.canRetry, onRetry = null)
                }
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val visible = measurables.first().measure(loose)
        val reserved = measurables.drop(1).maxOf { it.measure(loose).height }
        val height = constraints.constrainHeight(maxOf(visible.height, reserved))
        layout(visible.width, height) { visible.placeRelative(0, 0) }
    }
}

@Composable
private fun BotSessionsRow(
    modifier: Modifier,
    fixedStatusSpace: Boolean,
    content: @Composable () -> Unit,
) {
    val tag = if (fixedStatusSpace) Modifier.testTag(BOT_SESSIONS_STATUS_CARD_TAG) else Modifier
    Surface(
        modifier = tag.then(modifier).fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
    ) {
        Box(Modifier.padding(12.dp)) {
            if (fixedStatusSpace) {
                BotSessionsStatusFootprint {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
            }
        }
    }
}

@Composable
private fun BotSessionsRowLine(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(text, modifier, style = style, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
}
