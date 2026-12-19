package com.bringyour.network.ui.burner.tools

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.account.cloud.CloudSetupEntry
import com.bringyour.network.ui.burner.BurnerComingScreen
import com.bringyour.network.ui.burner.BurnerIndexerState
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.PageBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BurnerIndexerStatusScreen(
    viewModel: BurnerIndexerStatusViewModel,
    onBack: () -> Unit,
    // B10's In your own cloud, which opens the cloud setup wizard (CL1)
    onOwnCloud: (() -> Unit)? = null,
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.show()
        onPauseOrDispose { viewModel.hide() }
    }

    val current = status
    if (current == BurnerIndexerStatus.Setup) {
        if (burnerStoreAction() != null) {
            StoreSetupScreen(onBack = onBack)
            return
        }
        BurnerComingScreen(route = BurnerRoute.Indexer, onBack = onBack) {
            com.bringyour.network.ui.bot.balance.ComputeEnclaveOffer(indexer = true)
            if (onOwnCloud != null) {
                Spacer(modifier = Modifier.height(24.dp))
                CloudSetupEntry(onOpen = onOwnCloud)
            }
        }
        return
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(id = R.string.burner_indexer), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (current) {
                BurnerIndexerStatus.Idle -> Unit
                is BurnerIndexerStatus.Host -> item {
                    Text(stringResource(id = sidecarStateWords(current.state).lineId))
                }
                BurnerIndexerStatus.Loading -> item {
                    IndexerStatusCard {
                        IndexerStatusLoading(
                            name = stringResource(id = R.string.burner_indexer),
                            sample = stringResource(id = R.string.burner_indexer_standing),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                BurnerIndexerStatus.Unavailable -> item {
                    IndexerStatusUnavailable(R.string.burner_indexer_unknown, viewModel::retry)
                }
                is BurnerIndexerStatus.Standing -> {
                    item { com.bringyour.network.ui.bot.balance.ComputeEnclaveOffer(indexer = true) }
                    item {
                        IndexerStatusCard {
                            Text(
                                stringResource(id = R.string.burner_indexer_standing),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                    item {
                        Text(
                            stringResource(id = R.string.burner_search_indexers),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    when (val search = current.search) {
                        is BurnerIndexerSearchStatus.Available -> items(search.rows, key = { it.id }) { row ->
                            IndexerStatusCard {
                                Text(row.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(id = searchIndexerStateId(row.state)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        BurnerIndexerSearchStatus.Unavailable, BurnerIndexerSearchStatus.Loading -> item {
                            SearchIndexerRetrySlot(
                                loading = search == BurnerIndexerSearchStatus.Loading,
                                retry = viewModel::retry,
                            )
                        }
                    }
                }
                BurnerIndexerStatus.Setup -> Unit // Drawn above with the existing setup screen.
            }
        }
    }
}

@Composable
private fun IndexerStatusCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun IndexerStatusUnavailable(@StringRes messageId: Int, retry: () -> Unit) {
    Column {
        Text(
            stringResource(id = messageId),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IndexerRetryButton(retry = retry)
    }
}

@Composable
private fun SearchIndexerRetrySlot(loading: Boolean, retry: () -> Unit) {
    val message = stringResource(id = R.string.sidecar_state_unavailable)
    val style = MaterialTheme.typography.bodyLarge
    Column {
        if (loading) {
            IndexerStatusLoading(
                name = stringResource(id = R.string.burner_search_indexers),
                sample = message,
                style = style,
            )
        } else {
            Text(message, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IndexerRetryButton(retry = retry, enabled = !loading)
    }
}

@Composable
private fun IndexerStatusLoading(name: String, sample: String, style: TextStyle) {
    Box(
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = name
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        Text(sample, modifier = Modifier.alpha(0f), style = style)
        SkeletonText(sample = sample, style = style)
    }
}

@Composable
private fun IndexerRetryButton(retry: () -> Unit, enabled: Boolean = true) {
    TextButton(onClick = retry, enabled = enabled, modifier = Modifier.focusRing(shape = CircleShape)) {
        Text(stringResource(id = R.string.retry))
    }
}

@StringRes
private fun searchIndexerStateId(state: BurnerIndexerState): Int = when (state) {
    BurnerIndexerState.ONLINE -> R.string.burner_indexer_online
    BurnerIndexerState.BUSY -> R.string.burner_indexer_busy
    BurnerIndexerState.UNREACHABLE -> R.string.burner_indexer_unreachable
    BurnerIndexerState.UNKNOWN -> R.string.unknown
}
