package com.bringyour.network.ui.burner.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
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
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.burner.BurnerSdkMessage
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalendarLinksScreen(
    viewModel: CalendarLinksViewModel,
    onBack: () -> Unit,
    launch: BurnerMailToolsLaunch? = null,
) {
    val model = viewModel.model
    val ui = model.ui
    val listScroll = key(viewModel, ui.scrollVersion) { rememberLazyListState() }
    val statusScroll = rememberLazyListState()
    val loading = stringResource(id = R.string.calendar_links_loading)
    LifecycleResumeEffect(viewModel, launch) {
        viewModel.show(launch)
        onPauseOrDispose { model.hide() }
    }
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(id = R.string.calendar_links_title), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        val showingRows = ui.rows.isNotEmpty()
        val status = ui.status
        Column(Modifier.padding(padding).tabletReadableColumn().fillMaxSize()) {
            if (showingRows && (status == CalendarLinksStatus.Loading || status == CalendarLinksStatus.Failed)) {
                CalendarLinksRefreshStatus(
                    loading = status == CalendarLinksStatus.Loading,
                    onRetry = model::retry,
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = if (showingRows) listScroll else statusScroll,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(ui.rows, key = { _, row -> row.repoId }) { index, row ->
                    CalendarLinkCard(reserveStatusSpace = index == 0) {
                        CalendarLinkValue(row.label, MaterialTheme.typography.titleMedium)
                        row.calendar?.let { CalendarLinkValue(it, MaterialTheme.typography.bodyMedium) }
                        row.host?.let {
                            CalendarLinkValue(it, MaterialTheme.typography.bodySmall, MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        CalendarLinkDetail(calendarLinkCapability(row.writable))
                        if (row.isDefault) CalendarLinkDetail(stringResource(id = R.string.calendar_links_default))
                    }
                }
                when (status) {
                    is CalendarLinksStatus.Host -> item {
                        val words = sidecarStateWords(status.state)
                        CalendarLinksMessage(stringResource(id = words.lineId), detail = words.message)
                    }
                    CalendarLinksStatus.Loading -> {
                        if (!showingRows) item {
                            CalendarLinkCard(
                                modifier = Modifier.clearAndSetSemantics {
                                    contentDescription = loading
                                    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                                    liveRegion = LiveRegionMode.Polite
                                },
                                reserveStatusSpace = true,
                            ) {
                                val label = stringResource(id = R.string.calendar_links_title)
                                SkeletonText(label, MaterialTheme.typography.titleMedium)
                                SkeletonText(label, MaterialTheme.typography.bodyMedium)
                                SkeletonText(label, MaterialTheme.typography.bodySmall)
                                SkeletonText(calendarLinkCapability(writable = false), MaterialTheme.typography.bodySmall)
                                SkeletonText(stringResource(id = R.string.calendar_links_default), MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    CalendarLinksStatus.Loaded -> {
                        if (!showingRows) item { CalendarLinksMessage(stringResource(id = R.string.calendar_links_empty)) }
                    }
                    CalendarLinksStatus.Refused -> item {
                        CalendarLinksMessage(stringResource(id = R.string.calendar_links_refused))
                    }
                    CalendarLinksStatus.Failed -> {
                        if (!showingRows) item {
                            CalendarLinksMessage(
                                stringResource(id = R.string.calendar_links_failed),
                                retry = model::retry,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarLinksRefreshStatus(loading: Boolean, onRetry: () -> Unit) {
    val loadingDescription = stringResource(id = R.string.calendar_links_loading)
    val statusModifier = if (loading) {
        Modifier.clearAndSetSemantics {
            contentDescription = loadingDescription
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            liveRegion = LiveRegionMode.Polite
        }
    } else Modifier
    val shape = MaterialTheme.shapes.medium
    Box(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp).then(statusModifier)) {
        Row(
            modifier = Modifier.fillMaxWidth().alpha(if (loading) 0f else 1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(id = R.string.calendar_links_failed),
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onRetry, enabled = !loading, modifier = Modifier.focusRing(shape = shape)) {
                Text(stringResource(id = R.string.retry))
            }
        }
        if (loading) {
            Box(Modifier.matchParentSize().clip(shape).background(MainBorderBase).skeletonShimmer())
        }
    }
}

@Composable
private fun CalendarLinkCard(
    modifier: Modifier = Modifier,
    reserveStatusSpace: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            if (reserveStatusSpace) CalendarLinkFirstSlotSize()
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun CalendarLinksMessage(
    label: String,
    detail: String = "",
    retry: (() -> Unit)? = null,
) {
    CalendarLinkCard(reserveStatusSpace = true) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        BurnerSdkMessage(detail)
        if (retry != null) {
            val modifier = Modifier.fillMaxWidth().focusRing(shape = MaterialTheme.shapes.medium)
            Button(onClick = retry, modifier = modifier) { Text(stringResource(id = R.string.retry)) }
        }
    }
}

/** The first slot shares the full link and message measurements at the current width and font scale. */
@Composable
private fun CalendarLinkFirstSlotSize() {
    Box(Modifier.fillMaxWidth().alpha(0f).clearAndSetSemantics {}) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CalendarLinkValue("", MaterialTheme.typography.titleMedium, reserve = true)
            CalendarLinkValue("", MaterialTheme.typography.bodyMedium, reserve = true)
            CalendarLinkValue("", MaterialTheme.typography.bodySmall, reserve = true)
            Box {
                CalendarLinkDetail(calendarLinkCapability(writable = false))
                CalendarLinkDetail(calendarLinkCapability(writable = true))
            }
            CalendarLinkDetail(stringResource(id = R.string.calendar_links_default))
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box {
                val title = MaterialTheme.typography.titleMedium
                Text(stringResource(id = R.string.calendar_links_empty), style = title)
                Text(stringResource(id = R.string.calendar_links_refused), style = title)
                Text(stringResource(id = R.string.calendar_links_failed), style = title)
            }
            Button(onClick = {}, modifier = Modifier.fillMaxWidth(), enabled = false) {
                Text(stringResource(id = R.string.retry))
            }
        }
    }
}

@Composable
private fun CalendarLinkValue(
    text: String,
    style: TextStyle,
    color: Color = Color.Unspecified,
    reserve: Boolean = false,
) {
    Text(
        text,
        style = style,
        color = color,
        minLines = if (reserve) 2 else 1,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun calendarLinkCapability(writable: Boolean): String =
    stringResource(id = if (writable) R.string.calendar_links_writable else R.string.calendar_links_read_only)

@Composable
private fun CalendarLinkDetail(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
