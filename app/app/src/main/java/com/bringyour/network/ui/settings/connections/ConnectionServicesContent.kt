package com.bringyour.network.ui.settings.connections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn

/** The chooser body uses the route's localized title and hoisted catalogue scroll state. */
@Composable
internal fun ConnectionServicesContent(
    state: ConnectionServicesState,
    paneTitle: String,
    catalogueScroll: LazyListState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusScroll = rememberLazyListState()
    LazyColumn(
        modifier = modifier.tabletReadableColumn().fillMaxSize(),
        state = if (state is ConnectionServicesState.Loaded) catalogueScroll else statusScroll,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (state) {
            ConnectionServicesState.Hidden -> Unit
            is ConnectionServicesState.Host -> item {
                val words = sidecarStateWords(state.state)
                ConnectionServicesMessage(stringResource(words.lineId), detail = words.message)
            }
            ConnectionServicesState.Loading -> item {
                ConnectionServiceSkeleton(paneTitle)
            }
            ConnectionServicesState.Empty -> item {
                ConnectionServicesMessage(stringResource(R.string.none))
            }
            is ConnectionServicesState.Loaded -> items(state.rows, key = { it.id }) { row ->
                ConnectionServiceCard(Modifier.semantics { isTraversalGroup = true }) {
                    Text(
                        row.name,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    for (feature in row.features) {
                        key(feature.name) {
                            Text(feature.words, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text(
                        row.disclosureSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            is ConnectionServicesState.Unavailable -> item {
                ConnectionServicesMessage(stringResource(R.string.sidecar_state_unavailable), onRetry = onRetry)
            }
        }
    }
}

@Composable
private fun ConnectionServiceSkeleton(paneTitle: String) {
    val loading = stringResource(R.string.loading)
    ConnectionServiceCard(
        Modifier.clearAndSetSemantics {
            contentDescription = paneTitle
            stateDescription = loading
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        SkeletonText(paneTitle, MaterialTheme.typography.titleMedium)
        SkeletonText(paneTitle, MaterialTheme.typography.bodyMedium)
        SkeletonText(paneTitle, MaterialTheme.typography.bodyMedium)
        SkeletonText(paneTitle, MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ConnectionServiceCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

@Composable
private fun ConnectionServicesMessage(
    label: String,
    detail: String = "",
    onRetry: (() -> Unit)? = null,
) {
    ConnectionServiceCard {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (detail.isNotBlank()) {
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
        if (onRetry != null) {
            TextButton(
                onClick = onRetry,
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .focusRing(shape = MaterialTheme.shapes.medium),
            ) {
                Text(stringResource(R.string.retry))
            }
        }
    }
}
