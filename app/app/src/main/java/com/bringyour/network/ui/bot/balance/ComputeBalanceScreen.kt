package com.bringyour.network.ui.bot.balance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComputeBalanceScreen(
    onBack: () -> Unit,
    viewModel: ComputeBalanceViewModel = hiltViewModel(),
) {
    LifecycleResumeEffect(viewModel) {
        viewModel.setVisible(true)
        onPauseOrDispose { viewModel.setVisible(false) }
    }
    Scaffold(
        containerColor = Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(id = R.string.account_compute_balance), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Black),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding)
                .tabletReadableColumn()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val state = viewModel.model.state) {
                is ComputeBalanceState.Host -> {
                    val words = sidecarStateWords(state.state)
                    Text(stringResource(id = words.lineId))
                    if (words.message.isNotBlank()) Text(words.message)
                }
                else -> ComputeBalanceCard(state, onRetry = viewModel::retry)
            }
        }
    }
}

@Composable
private fun ComputeBalanceCard(state: ComputeBalanceState, onRetry: () -> Unit) {
    val loading = state == ComputeBalanceState.Loading
    val failed = state == ComputeBalanceState.Failed
    val label = stringResource(id = R.string.account_compute_balance)
    val loadingSemantics = if (loading) {
        Modifier.clearAndSetSemantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            liveRegion = LiveRegionMode.Polite
        }
    } else Modifier
    Surface(
        modifier = Modifier.fillMaxWidth().then(loadingSemantics),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            // Both layouts are measured at the current width and font scale, including Retry.
            val hidden = Modifier.alpha(0f).clearAndSetSemantics {}
            ComputeBalanceUnavailable(
                onRetry = onRetry.takeIf { failed },
                modifier = if (failed) Modifier else hidden,
            )
            ComputeBalanceFigures(
                amounts = (state as? ComputeBalanceState.Ready)?.amounts,
                loading = loading,
                modifier = if (failed) hidden else Modifier,
            )
        }
    }
}

@Composable
private fun ComputeBalanceUnavailable(onRetry: (() -> Unit)?, modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(id = R.string.sidecar_state_unavailable),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
        URButton(onClick = { onRetry?.invoke() }, enabled = onRetry != null) { style ->
            Text(stringResource(id = R.string.try_again), style = style)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComputeBalanceFigures(amounts: ComputeBalanceAmounts?, loading: Boolean, modifier: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val sizingSamples = remember(locale) {
        listOf(Long.MIN_VALUE, Long.MAX_VALUE, -1L, 1L).map { computeBalanceMoney(it, locale) }
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(id = R.string.balance), style = MaterialTheme.typography.titleSmall)
            ComputeBalanceValue(
                amounts?.balanceNanoUsd?.let { computeBalanceMoney(it, locale) },
                MaterialTheme.typography.headlineMedium,
                sizingSamples,
                loading,
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(id = R.string.available),
                modifier = Modifier.padding(end = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            ComputeBalanceValue(
                amounts?.availableNanoUsd?.let { computeBalanceMoney(it, locale) },
                MaterialTheme.typography.bodyMedium,
                sizingSamples,
                loading,
            )
        }
    }
}

@Composable
private fun ComputeBalanceValue(value: String?, style: TextStyle, sizingSamples: List<String>, loading: Boolean) {
    Box {
        Box(Modifier.alpha(0f).clearAndSetSemantics {}) {
            sizingSamples.forEach { Text(it, style = style) }
        }
        if (loading) {
            Box(
                Modifier.matchParentSize()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MainBorderBase)
                    .skeletonShimmer(),
            )
        } else if (value != null) {
            Text(value, style = style)
        }
    }
}
