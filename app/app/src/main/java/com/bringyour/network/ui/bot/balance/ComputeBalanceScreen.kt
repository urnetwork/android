package com.bringyour.network.ui.bot.balance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Black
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
                ComputeBalanceState.Loading -> ComputeBalanceCard(amounts = null)
                is ComputeBalanceState.Ready -> ComputeBalanceCard(state.amounts)
                ComputeBalanceState.Failed -> {
                    Text(stringResource(id = R.string.load_failed))
                    URButton(onClick = viewModel::retry) { style ->
                        Text(stringResource(id = R.string.try_again), style = style)
                    }
                }
            }
        }
    }
}

@Composable
private fun ComputeBalanceCard(amounts: ComputeBalanceAmounts?) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        if (amounts == null) {
            SkeletonGroup { ComputeBalanceFigures(amounts = null) }
        } else {
            ComputeBalanceFigures(amounts)
        }
    }
}

@Composable
private fun ComputeBalanceFigures(amounts: ComputeBalanceAmounts?) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(id = R.string.balance), style = MaterialTheme.typography.titleSmall)
        ComputeBalanceValue(amounts?.balanceNanoUsd, MaterialTheme.typography.headlineMedium)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(id = R.string.available),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            ComputeBalanceValue(amounts?.availableNanoUsd, MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ComputeBalanceValue(amount: Long?, style: TextStyle) {
    val locale = LocalConfiguration.current.locales[0]
    if (amount == null) {
        SkeletonText(sample = computeBalanceMoney(0, locale), style = style)
    } else {
        Text(computeBalanceMoney(amount, locale), style = style)
    }
}
