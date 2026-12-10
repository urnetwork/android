package com.bringyour.network.ui.account.bridge

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.SectionLoadError
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.utils.relativeTime
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BridgeScreen(viewModel: BridgeViewModel, onBack: () -> Unit) {
    val model = viewModel.model
    val state = model.state
    val deviceScroll = key(viewModel, model.scrollVersion) { rememberLazyListState() }
    val statusScroll = rememberLazyListState()
    val showAges = (state as? BridgeState.Loaded)?.overview?.devices?.any { it.updatedAtMillis != null } == true
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val nowMillis by produceState(System.currentTimeMillis(), showAges, lifecycle) {
        if (!showAges) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = System.currentTimeMillis()
                value = now
                delay(DateUtils.MINUTE_IN_MILLIS - now % DateUtils.MINUTE_IN_MILLIS)
            }
        }
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.show()
        onPauseOrDispose { viewModel.hide() }
    }
    Scaffold(
        containerColor = Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.account_bridge), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                },
                actions = {
                    if (state is BridgeState.Loaded && !state.reloadFailed) {
                        IconButton(onClick = viewModel::reload, modifier = Modifier.focusRing(shape = CircleShape)) {
                            Icon(Icons.Filled.Refresh, stringResource(R.string.bridge_reload_list))
                        }
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Black),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize(),
            state = if (state is BridgeState.Loaded) deviceScroll else statusScroll,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state) {
                is BridgeState.Loaded -> {
                    state.overview.network?.let { network ->
                        item(key = "network") { BridgeNetworkHeading(network) }
                    }
                    if (state.reloadFailed) item(key = "reload") { BridgeLoadError(viewModel::reload) }
                    if (state.overview.devices.isEmpty()) {
                        item(key = "empty") { BridgeStatusLine(R.string.bridge_no_devices) }
                    }
                    state.overview.devices.forEachIndexed { index, device -> bridgeDevice(index, device, nowMillis) }
                }
                BridgeState.Loading -> item { BridgeLoading() }
                BridgeState.Failed -> item { BridgeLoadError(viewModel::reload) }
                is BridgeState.Host -> item {
                    if (state.retryable) BridgeLoadError(viewModel::reload)
                    else BridgeStatusLine(sidecarStateWords(state.state).lineId)
                }
            }
        }
    }
}

@Composable
private fun BridgeNetworkHeading(network: BridgeNetwork) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = network.name.ifBlank { stringResource(R.string.network) },
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (network.block.isNotBlank()) {
            BridgeIdentifier(network.block, MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun LazyListScope.bridgeDevice(index: Int, device: BridgeDevice, nowMillis: Long) {
    item(key = "device:${device.sidecar}") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (index > 0) HorizontalDivider(Modifier.padding(bottom = 8.dp))
            BridgeDeviceHeading(device, nowMillis)
        }
    }
    itemsIndexed(device.entries, key = { entryIndex, _ -> "endpoint:${device.sidecar}:$entryIndex" }) { _, entry ->
        BridgeEndpointRow(entry)
    }
    if (device.truncated) {
        item(key = "truncated:${device.sidecar}") {
            BridgeStatusLine(R.string.bridge_list_truncated, Modifier.padding(start = 16.dp))
        }
    }
}

@Composable
private fun BridgeDeviceHeading(device: BridgeDevice, nowMillis: Long) {
    val owner = when (device.whose) {
        "this_device" -> stringResource(R.string.manage_devices_this_device)
        "own" -> stringResource(R.string.bridge_own_device)
        "member" -> stringResource(R.string.bridge_member_device)
        "tagged" -> stringResource(R.string.bridge_tagged_device)
        else -> null
    }
    val title = device.name.ifBlank {
        owner?.takeIf { device.thisDevice }
            ?: device.privateName.ifBlank { stringResource(R.string.sessions_device_unknown) }
    }
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    if (owner != null && title != owner) BridgeStatusLine(owner)
    val detail = MaterialTheme.typography.bodyMedium
    if (device.privateName.isNotBlank() && device.privateName != title) BridgeIdentifier(device.privateName, detail)
    if (device.address.isNotBlank()) BridgeIdentifier(device.address, detail)
    device.updatedAtMillis?.let { updatedAt ->
        val currentMinute = nowMillis - nowMillis % DateUtils.MINUTE_IN_MILLIS
        val age = relativeTime(updatedAt, currentMinute, DateUtils.FORMAT_ABBREV_MONTH)
        BridgeStatusLine(stringResource(R.string.widget_updated_ago, age))
    }
    val status = when (device.status) {
        BridgeDeviceStatus.None -> null
        BridgeDeviceStatus.Waiting -> R.string.network_menu_badge_waiting
        BridgeDeviceStatus.Unavailable -> R.string.bridge_list_unavailable
        BridgeDeviceStatus.Suspended -> R.string.bridge_device_suspended
        BridgeDeviceStatus.Offline -> R.string.network_menu_offline
        BridgeDeviceStatus.NoAddress -> R.string.network_menu_badge_no_address
        BridgeDeviceStatus.NotFromHere -> R.string.network_menu_badge_not_from_here
    }
    if (status != null) BridgeStatusLine(status)
    if (device.hasCurrentEmptyList) {
        BridgeStatusLine(R.string.bridge_no_endpoints)
    }
}

@Composable
private fun BridgeEndpointRow(entry: BridgeEndpoint) {
    val address = entry.address.ifBlank {
        entry.privateName.ifBlank {
            when {
                entry.kind == "tls" && entry.name.isNotBlank() && entry.port in 1..65535 -> "${entry.name}:${entry.port}"
                entry.name.isNotBlank() -> entry.name
                entry.port in 1..65535 -> entry.port.toString()
                else -> ""
            }
        }
    }
    val kind = when (entry.kind) {
        "forward" -> stringResource(R.string.bridge_forward)
        "map" -> stringResource(R.string.bridge_port_map)
        "tls", "ssh" -> entry.kind.uppercase()
        else -> ""
    }
    val protocol = entry.proto.takeIf { it == "tcp" || it == "udp" }?.uppercase().orEmpty()
    val detail = listOf(kind, protocol, entry.description).filter { it.isNotBlank() }.joinToString(" · ")
    val badge = when (entry.badge) {
        "listed" -> R.string.bridge_listed
        "reachable" -> R.string.bridge_reachable
        "blocked" -> R.string.blocked
        "shared_port" -> R.string.network_menu_badge_shared_port
        "not_from_here" -> R.string.network_menu_badge_not_from_here
        "no_address" -> R.string.network_menu_badge_no_address
        "offline" -> R.string.network_menu_offline
        else -> null
    }
    Column(modifier = Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (address.isNotEmpty()) BridgeIdentifier(address, MaterialTheme.typography.bodyMedium)
        if (detail.isNotEmpty()) {
            Text(detail, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        if (badge != null) BridgeStatusLine(badge)
    }
}

@Composable
private fun BridgeIdentifier(text: String, style: TextStyle) {
    Text(text, style = style.copy(textDirection = TextDirection.Ltr))
}

@Composable
private fun BridgeStatusLine(@StringRes textId: Int, modifier: Modifier = Modifier) {
    BridgeStatusLine(stringResource(textId), modifier)
}

@Composable
private fun BridgeStatusLine(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodySmall, color = TextMuted)
}

@Composable
private fun BridgeLoading() {
    val typography = MaterialTheme.typography
    SkeletonGroup {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SkeletonText(stringResource(R.string.network), typography.titleMedium)
                SkeletonText("100.64.0.0/16", typography.bodyMedium)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SkeletonText(stringResource(R.string.manage_devices_this_device), typography.titleMedium)
                SkeletonText(stringResource(R.string.manage_devices_this_device), typography.bodySmall)
                SkeletonText("100.64.0.1", typography.bodyMedium)
                SkeletonText(stringResource(R.string.widget_updated_just_now), typography.bodySmall)
            }
            Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SkeletonText("100.64.0.1:8080", typography.bodyMedium)
                SkeletonText("TCP", typography.bodySmall)
                SkeletonText(stringResource(R.string.bridge_listed), typography.bodySmall)
            }
        }
    }
}

@Composable
private fun BridgeLoadError(onRetry: () -> Unit) {
    SectionLoadError(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        onRetry = onRetry,
    )
}
