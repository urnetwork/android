package com.bringyour.network.ui.account.connected

import android.text.format.DateFormat
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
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
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectedAppsScreen(viewModel: ConnectedAppsViewModel, onBack: () -> Unit) {
    val state = viewModel.state
    val listScroll = key(viewModel, viewModel.scrollVersion) { rememberLazyListState() }
    val statusScroll = rememberLazyListState()
    LifecycleResumeEffect(viewModel) {
        viewModel.show()
        onPauseOrDispose { viewModel.hide() }
    }
    Scaffold(
        containerColor = Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(stringResource(R.string.account_connected_apps), style = TopBarTitleTextStyle)
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                },
                actions = {
                    if (state is ConnectedAppsState.Loaded) {
                        IconButton(onClick = viewModel::refresh, modifier = Modifier.focusRing(shape = CircleShape)) {
                            Icon(Icons.Filled.Refresh, stringResource(R.string.dev_refresh))
                        }
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Black),
            )
        },
    ) { padding ->
        val sites = (state as? ConnectedAppsState.Loaded)?.sites.orEmpty()
        LazyColumn(
            modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize(),
            state = if (sites.isNotEmpty()) listScroll else statusScroll,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sites.isNotEmpty()) {
                itemsIndexed(sites, key = { _, site -> site.origin }) { index, site ->
                    ConnectedAppCard(first = index == 0) { ConnectedAppDetails(site) }
                }
            } else {
                item {
                    when (state) {
                        ConnectedAppsState.Loading -> ConnectedAppsLoading()
                        is ConnectedAppsState.Loaded -> ConnectedAppsMessage(R.string.connected_apps_empty)
                        ConnectedAppsState.Failed -> ConnectedAppsMessage(R.string.connected_apps_failed, viewModel::refresh)
                        ConnectedAppsState.WrongNetwork -> ConnectedAppsMessage(R.string.connected_apps_wrong_network)
                        is ConnectedAppsState.Host -> ConnectedAppsMessage(sidecarStateWords(state.state).lineId)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectedAppDetails(site: ConnectedAppSite) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    Text(
        site.authority,
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
    )
    site.signInMillis?.let { millis ->
        val date = DateUtils.formatDateTime(
            context,
            millis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
        )
        Text(stringResource(R.string.sessions_signed_in, date), style = MaterialTheme.typography.bodyMedium)
    }
    site.clientId?.takeIf { it.isNotBlank() }?.let { client ->
        Column {
            ConnectedAppDetail(stringResource(R.string.client_id))
            Text(
                client,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
            )
        }
    }
    if (site.chargeRefreshing) {
        ConnectedAppDetail(stringResource(R.string.connected_apps_charge_refreshing))
    } else {
        if (site.acceptsCharge) ConnectedAppDetail(stringResource(R.string.connected_apps_charge_choice))
        val charge = site.charge
        val month = charge?.month
        if (charge != null && month != null) {
            val pattern = DateFormat.getBestDateTimePattern(locale, "yMMMM")
            val monthLabel = month.atDay(1).format(DateTimeFormatter.ofPattern(pattern, locale))
            val bytes = Formatter.formatShortFileSize(context, charge.bytes)
            ConnectedAppDetail(stringResource(R.string.connected_apps_month_usage, bytes, monthLabel))
        }
    }
}

@Composable
private fun ConnectedAppDetail(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ConnectedAppCard(
    first: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            if (first) ConnectedAppsFirstSlot()
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun ConnectedAppsLoading() {
    val loading = stringResource(R.string.connected_apps_loading)
    ConnectedAppCard(
        first = true,
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = loading
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        ConnectedAppPlaceholder(loading = true)
    }
}

@Composable
private fun ConnectedAppsMessage(@StringRes label: Int, onRetry: (() -> Unit)? = null) {
    ConnectedAppCard(first = true) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (onRetry != null) ConnectedAppsRetry(onRetry)
    }
}

@Composable
private fun ConnectedAppsRetry(onClick: () -> Unit, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().then(if (enabled) Modifier.focusRing(shape = CircleShape) else Modifier),
    ) {
        Text(stringResource(R.string.retry))
    }
}

/** Measure the first row, empty message and retry state using the same fonts and padding as the content. */
@Composable
private fun ConnectedAppsFirstSlot() {
    Box(Modifier.fillMaxWidth().alpha(0f).clearAndSetSemantics {}) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ConnectedAppPlaceholder(loading = false)
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box {
                Text(stringResource(R.string.connected_apps_empty), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.connected_apps_failed), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.connected_apps_wrong_network), style = MaterialTheme.typography.titleMedium)
            }
            ConnectedAppsRetry(onClick = {}, enabled = false)
        }
    }
}

@Composable
private fun ConnectedAppPlaceholder(loading: Boolean) {
    val title = stringResource(R.string.account_connected_apps)
    val client = stringResource(R.string.client_id)
    val charge = stringResource(R.string.connected_apps_charge_choice)
    if (loading) {
        SkeletonText(title, MaterialTheme.typography.titleMedium)
        SkeletonText(title, MaterialTheme.typography.bodyMedium)
        SkeletonText(client, MaterialTheme.typography.bodySmall)
        SkeletonText(charge, MaterialTheme.typography.bodySmall)
    } else {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(title, style = MaterialTheme.typography.bodyMedium)
        ConnectedAppDetail(client)
        ConnectedAppDetail(charge)
    }
}
