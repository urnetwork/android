package com.bringyour.network.ui.account.storage

import android.text.BidiFormatter
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.shell.ComingScreen
import com.bringyour.network.ui.shell.SidecarArea
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import kotlinx.coroutines.delay

/**
 * Account › Storage (ST3): where the network's data lives, the quiet sync
 * status (ST2), "Storage full" (ST2), this device's part with its cap or its
 * cache and the held store's format (ST4, StorageCapCard.kt), and a phone
 * island's backup switch (Q-UI-72), over the sdk's Storage(); a controller
 * that answers Coming draws the area's coming state.
 * Island holders can open Paired devices (ST18) and join the network's store
 * they found (ST7's first step). Future work includes
 * Export (ST5), Import (ST16), Keep offline, a grace's days and
 * Move now (ST14), and an enclave's countdown (ST17).
 */
@Composable
internal fun StorageScreen(
    viewModel: StorageViewModel,
    onBack: () -> Unit,
    onChooseStore: (() -> Unit)? = null,
) {
    var showPairing by remember { mutableStateOf(false) }
    if (showPairing) {
        StoragePairScreen(onBack = { showPairing = false }, onChooseStore = onChooseStore)
        return
    }
    val host by viewModel.hostState.collectAsState()
    LifecycleResumeEffect(viewModel) {
        viewModel.setVisible(true)
        onPauseOrDispose { viewModel.setVisible(false) }
    }
    val model = viewModel.model
    val ui = model.ui
    // nothing tells of a join's progress, which waits on another device
    LaunchedEffect(viewModel) {
        while (true) {
            delay(STORAGE_JOIN_READ_MILLIS)
            model.readJoin()
        }
    }
    if (ui.view == StorageView.Coming) {
        ComingScreen(area = SidecarArea.STORAGE, onBack = onBack)
        return
    }
    StorageContent(
        ui = ui,
        hostShows = sidecarSurfaceShows(host),
        hostLine = sidecarStateWords(host).lineId,
        actions = StorageActions(
            setBackup = model::setBackup,
            dismissRefusal = model::dismissRefusal,
            retry = model::retry,
            pair = { showPairing = true },
            setCap = model::setCap,
            setCacheCap = model::setCacheCap,
            setFormat = model::setFormat,
            judgeJoin = model::judgeJoin,
        ),
        onBack = onBack,
    )
}

/** What the screen's controls do: the model's calls, or nothing in a preview. */
internal class StorageActions(
    val setBackup: (Boolean) -> Unit = {},
    val dismissRefusal: () -> Unit = {},
    val retry: () -> Unit = {},
    val pair: () -> Unit = {},
    val setCap: (Long) -> Unit = {},
    val setCacheCap: (Long) -> Unit = {},
    val setFormat: (StorageFormat, StorageFormat) -> Unit = { _, _ -> },
    val judgeJoin: (StorageJoinCandidate, Boolean) -> Unit = { _, _ -> },
)

// how often the screen reads a join again while it shows
private const val STORAGE_JOIN_READ_MILLIS = 5_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StorageContent(
    ui: StorageUi,
    hostShows: Boolean,
    hostLine: Int,
    actions: StorageActions,
    onBack: () -> Unit,
) {
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.account_storage), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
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
            // the host's own words while the sidecar's calls cannot run, whatever was read before
            if (!hostShows) {
                item { StorageCard { Text(stringResource(hostLine), style = MaterialTheme.typography.titleMedium) } }
            } else when (val view = ui.view) {
                StorageView.Loading -> item {
                    StorageCard { CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally)) }
                }
                StorageView.Coming -> Unit
                StorageView.Unreadable -> item {
                    StorageCard {
                        Text(
                            stringResource(R.string.storage_unread),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        Button(
                            onClick = actions.retry,
                            modifier = Modifier.fillMaxWidth().focusRing(shape = CircleShape),
                        ) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
                is StorageView.Ready -> {
                    item { StorageWhereCard(view.state) }
                    ui.join?.let { join ->
                        for (candidate in join.shown) {
                            item { StorageJoinCard(join, candidate, enabled = ui.step == null, judge = actions.judgeJoin) }
                        }
                    }
                    item { com.bringyour.network.ui.bot.balance.ComputePlanSummary(storageOnly = true) }
                    storageDevicePart(view.state.status)?.let { part ->
                        item { StorageDevicePartCard(part, ui.step, actions) }
                        if (part is StorageDevicePart.Holder) {
                            item { StorageFormatCard(part.format, ui.step, actions.setFormat) }
                        }
                    }
                    if (view.state.offersPairing()) {
                        item {
                            Button(
                                onClick = actions.pair,
                                modifier = Modifier.fillMaxWidth().focusRing(shape = CircleShape),
                                enabled = ui.step == null,
                            ) {
                                Text(stringResource(R.string.storage_pair_title))
                            }
                        }
                    }
                    if (storageOffersBackup(view.state.status)) {
                        item {
                            StorageBackupCard(
                                on = view.state.status?.backup == true,
                                sending = (ui.step as? StorageStep.Sending)?.act == StorageAct.BACKUP,
                                enabled = ui.step == null,
                                onChange = actions.setBackup,
                            )
                        }
                    }
                    if (view.state.unavailable.isNotEmpty()) {
                        item { StorageUnreadPartsCard(view.state.unavailable) }
                    }
                }
            }
            (ui.step as? StorageStep.Refused)?.let { refused ->
                item { StorageRefusedCard(refused, actions.dismissRefusal) }
            }
        }
    }
}

@Composable
internal fun StorageCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** A name or a size, isolated in its line's direction. */
@Composable
internal fun storageWrap(): (String) -> String {
    val bidi = BidiFormatter.getInstance(LocalLayoutDirection.current == LayoutDirection.Rtl)
    return { value -> bidi.unicodeWrap(value) }
}

@Composable
private fun storageSize(byteCount: Long): String =
    storageWrap()(Formatter.formatShortFileSize(LocalContext.current, byteCount))

@Composable
private fun StorageWhereCard(state: StorageState) {
    val wrap = storageWrap()
    val status = state.status
    StorageCard {
        when (val where = storageWhere(status)) {
            null -> Text(stringResource(R.string.storage_unread), style = MaterialTheme.typography.bodyMedium)
            StorageWhere.Island -> {
                Text(stringResource(R.string.storage_where_devices), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.storage_on_this_device), style = MaterialTheme.typography.titleMedium)
            }
            is StorageWhere.Indexer -> Text(
                stringResource(R.string.storage_on_indexer, wrap(where.holder)),
                style = MaterialTheme.typography.titleMedium,
            )
            is StorageWhere.CloudVm -> {
                Text(
                    stringResource(
                        when (where.cloud) {
                            StorageCloud.GCP -> R.string.storage_on_cloud_vm_gcp
                            StorageCloud.AWS -> R.string.storage_on_cloud_vm_aws
                        },
                        wrap(where.holder), wrap(where.account),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(
                        when (where.cloud) {
                            StorageCloud.GCP -> R.string.storage_cloud_vm_memory_gcp
                            StorageCloud.AWS -> R.string.storage_cloud_vm_memory_aws
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }
            is StorageWhere.ProviderEnclave -> Text(
                stringResource(R.string.storage_enclave_provider, wrap(where.provider)),
                style = MaterialTheme.typography.bodyMedium,
            )
            is StorageWhere.CloudEnclave -> Text(
                stringResource(
                    when (where.cloud) {
                        StorageCloud.GCP -> R.string.storage_enclave_cloud_gcp
                        StorageCloud.AWS -> R.string.storage_enclave_cloud_aws
                    },
                    wrap(where.account),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            is StorageWhere.Hosted -> Text(
                stringResource(R.string.storage_hosted_line),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (status != null && status.mode != StorageMode.HOSTED && status.diskByteCount > 0) {
            Text(
                stringResource(
                    R.string.storage_size_and_room,
                    storageSize(status.storeByteCount),
                    storageSize(status.diskFreeByteCount),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        storageFullHolder(status)?.let { holder ->
            Text(
                stringResource(R.string.storage_full_on_holder, wrap(holder)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        StorageSyncStatusLine(storageSyncStatusInput(status))
    }
}

@Composable
private fun StorageDevicePartCard(part: StorageDevicePart, step: StorageStep?, actions: StorageActions) {
    StorageCard {
        when (part) {
            is StorageDevicePart.Holder -> Text(
                if (part.capByteCount == 0L) {
                    stringResource(R.string.storage_store_cap_none, storageSize(part.storeByteCount))
                } else {
                    stringResource(
                        R.string.storage_store_cap,
                        storageSize(part.storeByteCount),
                        storageSize(part.capByteCount),
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            is StorageDevicePart.Cache -> Text(
                if (part.cacheCapByteCount == 0L) {
                    stringResource(R.string.storage_cache_cap_none, storageSize(part.cacheByteCount))
                } else {
                    stringResource(
                        R.string.storage_cache_cap,
                        storageSize(part.cacheByteCount),
                        storageSize(part.cacheCapByteCount),
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        StorageCapEditor(part, step, actions.setCap, actions.setCacheCap)
    }
}

@Composable
private fun StorageBackupCard(on: Boolean, sending: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    StorageCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.storage_backup_switch),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (sending) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            } else {
                Switch(checked = on, onCheckedChange = onChange, enabled = enabled)
            }
        }
        Text(stringResource(R.string.storage_backup_line), style = MaterialTheme.typography.bodySmall, color = TextMuted)
    }
}

@Composable
private fun StorageUnreadPartsCard(parts: List<StorageUnavailable>) {
    StorageCard {
        Text(stringResource(R.string.storage_part_unread), style = MaterialTheme.typography.bodyMedium)
        for (part in parts) {
            if (part.message.isNotEmpty()) {
                Text(part.message, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }
    }
}

@Composable
internal fun StorageRefusedCard(refused: StorageStep.Refused, onDismiss: () -> Unit) {
    StorageCard {
        Text(
            refused.message.ifEmpty { stringResource(R.string.storage_act_refused) },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        TextButton(onClick = onDismiss, modifier = Modifier.focusRing(shape = CircleShape)) {
            Text(stringResource(R.string.dismiss))
        }
    }
}

@Preview
@Composable
private fun StorageScreenIslandPreview() {
    URNetworkTheme {
        StorageContent(
            ui = StorageUi(
                view = StorageView.Ready(
                    StorageState(
                        status = StorageStatus(
                            mode = StorageMode.ISLAND,
                            holder = "fixture-phone",
                            holderThis = true,
                            backup = true,
                            storeByteCount = 1_200_000_000,
                            diskByteCount = 64_000_000_000,
                            diskFreeByteCount = 20_000_000_000,
                        ),
                    ),
                ),
            ),
            hostShows = true,
            hostLine = R.string.account_storage,
            actions = StorageActions(),
            onBack = {},
        )
    }
}

@Preview
@Composable
private fun StorageScreenIndexerPreview() {
    URNetworkTheme {
        StorageContent(
            ui = StorageUi(
                view = StorageView.Ready(
                    StorageState(
                        status = StorageStatus(
                            mode = StorageMode.NETWORK,
                            holder = "fixture-store",
                            queuedCount = 12,
                            holderReachable = false,
                            cacheByteCount = 400_000_000,
                            cacheCapByteCount = 2L shl 30,
                        ),
                    ),
                ),
            ),
            hostShows = true,
            hostLine = R.string.account_storage,
            actions = StorageActions(),
            onBack = {},
        )
    }
}
