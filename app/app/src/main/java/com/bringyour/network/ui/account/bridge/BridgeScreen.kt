package com.bringyour.network.ui.account.bridge

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.utils.relativeTime
import java.util.Locale
import kotlinx.coroutines.delay
import com.bringyour.network.ui.theme.PageBackground

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BridgeScreen(viewModel: BridgeViewModel, onBack: () -> Unit) {
    val model = viewModel.model
    val state = model.state
    val place = model.place
    val deviceScroll = key(viewModel, model.scrollVersion, place) { rememberLazyListState() }
    BackHandler(enabled = place != BridgePlace.Devices) { viewModel.back() }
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
    val languageTag = LocalConfiguration.current.locales[0].toLanguageTag()
    LifecycleResumeEffect(viewModel, languageTag) {
        viewModel.show(languageTag)
        onPauseOrDispose { viewModel.hide() }
    }
    BridgePublishingDialog(viewModel.publishing)
    viewModel.signInPage?.let { BridgeSignInDialog(it, viewModel::closeName) }
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.account_bridge), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = { if (!viewModel.back()) onBack() }, modifier = Modifier.focusRing(shape = CircleShape)) {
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
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PageBackground),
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
                    if (state.reloadFailed) item(key = "reload") { BridgeLoadError(viewModel::reload) }
                    val overview = state.overview
                    when (place) {
                        BridgePlace.Devices -> {
                            item(key = "publishing") { BridgePublishingControls(viewModel.publishing) }
                            overview.network?.let { network -> item(key = "network") { BridgeNetworkHeading(network) } }
                            item { TextButton(onClick = { viewModel.navigate(BridgePlace.Endpoints()) }) { Text(stringResource(R.string.bridge_endpoints)) } }
                            if (overview.devices.isEmpty()) {
                                item { BridgeStatusLine(R.string.bridge_no_devices) }
                            }
                            overview.devices.forEachIndexed { index, device ->
                                bridgeDevice(index, device, nowMillis, open = { viewModel.navigate(BridgePlace.Device(device.sidecar)) })
                            }
                        }
                        is BridgePlace.Device -> {
                            overview.devices.singleOrNull { it.sidecar == place.id }?.let { device ->
                                item { BridgeDeviceHeading(device, nowMillis) }
                                if (device.truncated) item { BridgeStatusLine(R.string.bridge_list_truncated) }
                                viewModel.localPage?.let { page -> item { key(page) { BridgeLocalControls(page) } } }
                                itemsIndexed(device.entries) { _, entry ->
                                    BridgeEndpointDetails(overview, device, entry, viewModel)
                                }
                            }
                        }
                        is BridgePlace.Blocked -> overview.blocked(place.target)?.let { entry ->
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BridgeIdentifier(entry.address.ifBlank { entry.name }, MaterialTheme.typography.titleMedium)
                                    BridgeStatusLine(R.string.blocked)
                                    if (entry.rule.isNotBlank()) {
                                        Text(stringResource(R.string.rules))
                                        BridgeIdentifier(entry.rule, MaterialTheme.typography.bodyMedium)
                                    }
                                    if (entry.ask) Text(stringResource(R.string.bridge_request_unavailable))
                                    Text(stringResource(R.string.bridge_rule_coming))
                                }
                            }
                        }
                        is BridgePlace.Endpoints -> {
                            item {
                                Column {
                                    Text(stringResource(R.string.bridge_endpoints), style = MaterialTheme.typography.titleMedium)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(selected = place.blockedOnly,
                                            onClick = { viewModel.navigate(place.copy(blockedOnly = !place.blockedOnly)) },
                                            label = { Text(stringResource(R.string.blocked)) })
                                        overview.devices.flatMap { it.entries }.map { it.kind }.distinct().forEach { kind ->
                                            FilterChip(selected = place.kind == kind,
                                                onClick = { viewModel.navigate(place.copy(kind = kind.takeUnless { it == place.kind })) },
                                                label = { BridgeKindHeading(kind) })
                                        }
                                    }
                                }
                            }
                            val endpoints = overview.devices.flatMap { device ->
                                device.entries.filter { entry ->
                                    (!place.blockedOnly || entry.badge == "blocked") && (place.kind == null || place.kind == entry.kind)
                                }.map { entry -> device to entry }
                            }
                            if (endpoints.isEmpty()) item {
                                BridgeStatusLine(if (overview.devices.all { it.hasCurrentEmptyList }) R.string.bridge_no_endpoints else R.string.bridge_no_matching)
                            }
                            if (overview.devices.any { it.truncated }) item { BridgeStatusLine(R.string.bridge_list_truncated) }
                            endpoints.groupBy { it.second.kind }.forEach { (kind, entries) ->
                                item { BridgeKindHeading(kind) }
                                itemsIndexed(entries) { _, (device, entry) ->
                                    Column {
                                        Text(device.name.ifBlank { device.privateName.ifBlank { device.sidecar } })
                                        BridgeEndpointDetails(overview, device, entry, viewModel)
                                    }
                                }
                            }
                        }
                    }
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

private fun LazyListScope.bridgeDevice(index: Int, device: BridgeDevice, nowMillis: Long, open: () -> Unit) {
    item(key = "device:${device.sidecar}") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (index > 0) HorizontalDivider(Modifier.padding(bottom = 8.dp))
            Column(Modifier.fillMaxWidth().clickable(onClick = open).heightIn(min = 48.dp).padding(vertical = 8.dp)) {
                BridgeDeviceHeading(device, nowMillis)
            }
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
    val detail = listOf(kind, protocol, entry.serviceSummary).filter { it.isNotBlank() }.joinToString(" · ")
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
private fun BridgeKindHeading(kind: String) {
    val resource = when (kind) {
        "forward" -> R.string.bridge_forward
        "map" -> R.string.bridge_port_map
        "socket" -> R.string.bridge_listening_port
        "sock" -> R.string.bridge_named_socket
        "ssh", "tls" -> null
        else -> R.string.compute_service_other
    }
    Text(resource?.let { stringResource(it) } ?: kind.uppercase(Locale.ROOT),
        style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BridgeEndpointDetails(overview: BridgeOverview, device: BridgeDevice, entry: BridgeEndpoint, viewModel: BridgeViewModel) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val target = BridgeTarget(device.sidecar, entry)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BridgeEndpointRow(entry)
        listOf(R.string.name_label to entry.privateName, R.string.bridge_destination to entry.target,
            R.string.bridge_destination to entry.to, R.string.expires to entry.until, R.string.rules to entry.rule)
            .filter { (_, value) -> value.isNotBlank() && value != entry.address }.distinct().forEach { (label, value) ->
                Text(stringResource(label), style = MaterialTheme.typography.labelSmall)
                BridgeIdentifier(value, MaterialTheme.typography.bodySmall)
            }
        if (overview.signInTarget(target)) {
            TextButton(onClick = { viewModel.signIn(target) }) {
                Text(stringResource(R.string.bridge_visitor_sign_in))
            }
        }
        var failed by remember(target, viewModel.model.scrollVersion) { mutableStateOf(false) }
        if (failed) BridgeStatusLine(R.string.something_went_wrong)
        FlowRow {
            if (overview.blocked(target) != null) {
                TextButton(onClick = { viewModel.navigate(BridgePlace.Blocked(target, viewModel.model.place)) }) {
                    Text(stringResource(R.string.blocked))
                }
            }
            if (overview.endpoint(target, BridgeEndpointAction.Copy) != null) {
                val label = stringResource(R.string.bridge_endpoints)
                TextButton(onClick = {
                    viewModel.useEndpoint(target, BridgeEndpointAction.Copy) { address ->
                        val manager = context.getSystemService(ClipboardManager::class.java)
                        val clip = ClipData.newPlainText(label, address)
                        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                        failed = runCatching { requireNotNull(manager).setPrimaryClip(clip) }.isFailure
                    }
                }) { Text(stringResource(R.string.copy)) }
            }
            if (overview.endpoint(target, BridgeEndpointAction.Open) != null) {
                TextButton(onClick = {
                    viewModel.useEndpoint(target, BridgeEndpointAction.Open) { url ->
                        failed = runCatching { uriHandler.openUri(url) }.isFailure
                    }
                }) { Text(stringResource(R.string.widget_open)) }
            }
        }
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
                SkeletonText("xxx.xx.x.x/xx", typography.bodyMedium)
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
