package com.bringyour.network.ui.burner.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.burner.BurnerSdkMessage
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalendarLinksScreen(viewModel: CalendarLinksViewModel, onBack: () -> Unit) {
    val model = viewModel.model
    val ui = model.ui
    val listScroll = key(viewModel, ui.scrollVersion) { rememberLazyListState() }
    val statusScroll = rememberLazyListState()
    val loading = stringResource(id = R.string.calendar_links_loading)
    LifecycleResumeEffect(viewModel) {
        model.show()
        onPauseOrDispose { model.hide() }
    }
    Scaffold(
        containerColor = Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(id = R.string.calendar_links_title), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Black),
            )
        },
    ) { padding ->
        val showingRows = ui.rows.isNotEmpty()
        val status = ui.status
        LazyColumn(
            modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize()
                .then(if (showingRows && status == CalendarLinksStatus.Loading) {
                    Modifier.semantics {
                        stateDescription = loading
                        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                        liveRegion = LiveRegionMode.Polite
                    }
                } else Modifier),
            state = if (showingRows) listScroll else statusScroll,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(ui.rows, key = { _, row -> row.repoId }) { index, row ->
                CalendarLinkCard(reserveStatusSpace = index == 0) {
                    Text(row.label, style = MaterialTheme.typography.titleMedium)
                    row.calendar?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    row.host?.let { CalendarLinkDetail(it) }
                    CalendarLinkDetail(
                        stringResource(id = if (row.writable) R.string.calendar_links_writable else R.string.calendar_links_read_only),
                    )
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
                            SkeletonText(stringResource(id = R.string.calendar_links_title), MaterialTheme.typography.titleMedium)
                            SkeletonText(stringResource(id = R.string.calendar_links_read_only), MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                CalendarLinksStatus.Loaded -> {
                    if (!showingRows) item { CalendarLinksMessage(stringResource(id = R.string.calendar_links_empty)) }
                }
                CalendarLinksStatus.Refused -> item {
                    CalendarLinksMessage(stringResource(id = R.string.calendar_links_refused))
                }
                CalendarLinksStatus.Failed -> item {
                    CalendarLinksMessage(
                        stringResource(id = R.string.calendar_links_failed),
                        retry = model::retry,
                        primaryRetry = !showingRows,
                    )
                }
            }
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
            // The first slot holds either the first link or the retry, at the current locale and font scale.
            if (reserveStatusSpace) {
                Column(
                    Modifier.fillMaxWidth().alpha(0f).clearAndSetSemantics {},
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(stringResource(id = R.string.calendar_links_failed), style = MaterialTheme.typography.titleMedium)
                    Button(onClick = {}, modifier = Modifier.fillMaxWidth(), enabled = false) {
                        Text(stringResource(id = R.string.retry))
                    }
                }
            }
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
    primaryRetry: Boolean = false,
) {
    CalendarLinkCard(reserveStatusSpace = retry == null || primaryRetry) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        BurnerSdkMessage(detail)
        if (retry != null) {
            val modifier = Modifier.fillMaxWidth().focusRing(shape = MaterialTheme.shapes.medium)
            if (primaryRetry) {
                Button(onClick = retry, modifier = modifier) { Text(stringResource(id = R.string.retry)) }
            } else {
                TextButton(onClick = retry, modifier = modifier) {
                    Text(stringResource(id = R.string.retry))
                }
            }
        }
    }
}

@Composable
private fun CalendarLinkDetail(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
