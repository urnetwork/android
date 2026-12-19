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
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectedAppsScreen(viewModel: ConnectedAppsViewModel, onBack: () -> Unit) {
    val model = viewModel.model
    val state = model.state
    val listScroll = key(viewModel, model.scrollVersion) { rememberLazyListState() }
    val statusScroll = rememberLazyListState()
    LifecycleResumeEffect(viewModel) {
        viewModel.show()
        onPauseOrDispose { viewModel.hide() }
    }
    Scaffold(
        containerColor = PageBackground,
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
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        val sites = (state as? ConnectedAppsState.Loaded)?.sites.orEmpty()
        val nowMillis by produceState(System.currentTimeMillis(), sites) {
            value = System.currentTimeMillis()
            val expiries = sites.mapNotNull { site ->
                site.charge?.takeIf { it.activeAt(value) }
                    ?.expiresAtMillis
            }.distinct().sorted()
            for (expiry in expiries) {
                delay((expiry - System.currentTimeMillis()).coerceAtLeast(0L))
                value = System.currentTimeMillis()
            }
        }
        LaunchedEffect(nowMillis) { model.changes.observe() }
        ConnectedAppConfirmation(model.changes, viewModel::confirm)
        LazyColumn(
            modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize(),
            state = if (sites.isNotEmpty()) listScroll else statusScroll,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sites.isNotEmpty()) {
                if (model.changes.failed) {
                    item { ConnectedAppsMessage(R.string.connected_apps_unconfirmed, viewModel::refresh) }
                }
                itemsIndexed(sites, key = { _, site -> site.origin }) { index, site ->
                    ConnectedAppCard(first = index == 0) {
                        ConnectedAppDetails(site, nowMillis)
                        if ((state as? ConnectedAppsState.Loaded)?.confirmationScope != null) {
                            ConnectedAppControls(site, nowMillis, model.changes)
                        }
                    }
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
private fun ConnectedAppDetails(site: ConnectedAppSite?, nowMillis: Long = 0L, loading: Boolean = false) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val measuring = site == null
    val host = site?.host ?: "shop.example"
    val port = if (measuring) ":8443" else site?.port?.takeUnless { it == 443 }?.let { ":$it" }
    val title = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr)
    val headingModifier = if (site == null) Modifier else Modifier.clearAndSetSemantics {
        heading()
        text = AnnotatedString(site.authority)
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier = headingModifier) {
            ConnectedAppText(host, title, loading, measuring, lines = 2, modifier = Modifier.weight(1f, fill = false))
            port?.let { ConnectedAppText(it, title, loading) }
        }
    }

    val signIn = if (measuring) 0L else site?.signInMillis
    signIn?.let { millis ->
        val date = DateUtils.formatDateTime(
            context,
            millis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
        )
        ConnectedAppText(
            stringResource(R.string.sessions_signed_in, date),
            MaterialTheme.typography.bodyMedium,
            loading,
            measuring,
            lines = 2,
        )
    }

    val detail = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val client = if (measuring) "00000000-0000-0000-0000-000000000000" else site?.clientId?.toString()
    client?.let {
        Column {
            ConnectedAppText(stringResource(R.string.client_id), detail, loading)
            ConnectedAppText(
                it,
                detail.copy(textDirection = TextDirection.Ltr),
                loading,
                measuring,
                lines = 2,
            )
        }
    }

    val usageMonth = if (measuring) YearMonth.of(2000, 12) else site?.charge?.month
    val usageBytes = if (measuring) 0L else site?.charge?.bytes
    val showPayment = measuring || site?.showsPaymentDisclosure(nowMillis) == true
    val refreshing = site?.chargeRefreshing == true
    if (refreshing || showPayment || usageMonth != null) Box {
        if (refreshing || (measuring && !loading)) {
            ConnectedAppText(stringResource(R.string.connected_apps_charge_refreshing), detail, loading)
        }
        if (!refreshing) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showPayment) ConnectedAppText(stringResource(R.string.connected_apps_charge_choice), detail, loading)
                if (usageMonth != null && usageBytes != null) {
                    val formatter = remember(locale) {
                        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yMMMM"), locale)
                    }
                    val month = usageMonth.atDay(1).format(formatter)
                    val bytes = Formatter.formatShortFileSize(context, usageBytes)
                    ConnectedAppText(
                        stringResource(R.string.connected_apps_month_usage, bytes, month),
                        detail,
                        loading,
                        measuring,
                        lines = 2,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectedAppText(
    text: String,
    style: TextStyle,
    loading: Boolean,
    reserveLines: Boolean = false,
    lines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
) {
    if (loading) {
        SkeletonText(text, style, modifier)
    } else {
        Text(
            text = text,
            style = style,
            modifier = modifier,
            minLines = if (reserveLines) lines else 1,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
    }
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
        ConnectedAppDetails(site = null, loading = true)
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
            ConnectedAppDetails(site = null)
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
