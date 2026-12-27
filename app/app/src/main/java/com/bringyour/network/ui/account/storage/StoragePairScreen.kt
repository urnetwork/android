package com.bringyour.network.ui.account.storage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

/** ST18. The parent supplies a store setup action only for a current verified Owner. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StoragePairScreen(onBack: () -> Unit, onChooseStore: (() -> Unit)? = null) {
    val viewModel = hiltViewModel<StorageViewModel>()
    val host by viewModel.hostState.collectAsState()
    val model = viewModel.model
    val ui = model.ui
    val state = (ui.view as? StorageView.Ready)?.state
    var resumed by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var removing by remember { mutableStateOf<StoragePairing?>(null) }
    val active = resumed && sidecarSurfaceRuns(host)
    val island = active && state?.offersPairing() == true
    val ready = island && state?.unavailable(StoragePart.PAIRINGS) == null
    val enabled = ready && ui.step == null
    val open = ready && state?.windowOpen(now) == true
    val hosted = active && state?.status?.mode == StorageMode.HOSTED && state.unavailable(StoragePart.STATUS) == null
    BackHandler(onBack = onBack)
    LaunchedEffect(hosted) {
        if (hosted) onBack()
    }
    LifecycleResumeEffect(viewModel) {
        now = System.currentTimeMillis()
        resumed = true
        viewModel.setVisible(true)
        onPauseOrDispose {
            removing = null
            resumed = false
            viewModel.setVisible(false)
        }
    }
    // The listener drives the peer list. Keep a comparison on screen only inside its own window.
    LaunchedEffect(open, state?.pairingOpenUntilMillis) {
        if (open && state != null) {
            delay((state.pairingOpenUntilMillis - System.currentTimeMillis()).coerceAtLeast(1))
            now = System.currentTimeMillis()
            model.refreshPairings()
        }
    }
    if (hosted) return
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.storage_pair_title), style = TopBarTitleTextStyle) },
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
            when {
                !active -> item { Text(stringResource(sidecarStateWords(host).lineId)) }
                ui.view == StorageView.Loading -> item { CircularProgressIndicator() }
                state?.status?.mode == StorageMode.NETWORK && state.unavailable(StoragePart.STATUS) == null ->
                    item { StorageCard { Text(stringResource(R.string.storage_pair_replaced)) } }
                !ready || state == null -> item {
                    StorageCard {
                        Text(stringResource(R.string.storage_unread))
                        TextButton(onClick = model::refreshPairings) { Text(stringResource(R.string.retry)) }
                    }
                }
                else -> {
                    item {
                        StorageCard {
                            Text(stringResource(R.string.storage_pair_intro))
                            if (open) {
                                Text(stringResource(R.string.storage_pair_open))
                                TextButton(onClick = model::refreshPairings, enabled = enabled) {
                                    Text(stringResource(R.string.dev_refresh))
                                }
                            } else {
                                PairButton(stringResource(R.string.storage_pair_start), enabled) {
                                    model.pair(StoragePairAction.Open)
                                }
                            }
                        }
                    }
                    when (val step = ui.step) {
                        is StorageStep.Sending -> item { CircularProgressIndicator() }
                        is StorageStep.Refused -> item { StorageRefusedCard(step, model::dismissRefusal) }
                        null -> Unit
                    }
                    for (row in state.pairings.filter { it.showAt(now) }) {
                        item {
                            val canUnpair = state.permits(StoragePairAction.Unpair(row), now)
                            PairingCard(
                                row = row,
                                open = open,
                                enabled = enabled,
                                action = { model.pair(it) },
                                askUnpair = if (canUnpair) ({ removing = row }) else null,
                            )
                        }
                    }
                    if (open) {
                        for (candidate in state.pairCandidates()) {
                            item {
                                PairButton(pairingName(candidate.name, candidate.peerId), enabled) {
                                    model.pair(StoragePairAction.Offer(candidate))
                                }
                            }
                        }
                    }
                    item {
                        StorageCard {
                            Text(stringResource(R.string.storage_pair_replaced))
                            if (onChooseStore != null) {
                                TextButton(onClick = onChooseStore, enabled = enabled) {
                                    Text(stringResource(R.string.storage_pair_choose))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    removing?.let { row ->
        val action = StoragePairAction.Unpair(row)
        if (enabled && state?.permits(action, now) == true) {
            FoldSafeAlertDialog(
                onDismissRequest = { removing = null },
                title = { Text(stringResource(R.string.storage_pair_unpair)) },
                text = { Text(pairingName(row.peer, row.peerId)) },
                confirmButton = {
                    TextButton(onClick = {
                        removing = null
                        model.pair(action)
                    }) {
                        Text(stringResource(R.string.storage_pair_unpair))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
    }
}

@Composable
internal fun pairingName(name: String, id: String): String {
    val label = storagePlainName(name).ifBlank {
        stringResource(R.string.device) + " " + storagePlainName(id).takeLast(6)
    }
    return storageWrap()(label)
}

@Composable
private fun PairButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().focusRing(shape = CircleShape),
        enabled = enabled,
    ) { Text(label) }
}

@Composable
private fun PairingCard(
    row: StoragePairing,
    open: Boolean,
    enabled: Boolean,
    action: (StoragePairAction) -> Unit,
    askUnpair: (() -> Unit)?,
) {
    val label = pairingName(row.peer, row.peerId)
    StorageCard {
        Text(label, style = MaterialTheme.typography.titleMedium)
        when {
            row.handOffPending -> Text(stringResource(R.string.storage_pair_wait))
            row.state == "paired" -> {
                Text(stringResource(R.string.storage_pair_paired))
                if (askUnpair != null) {
                    TextButton(onClick = askUnpair, enabled = enabled) {
                        Text(stringResource(R.string.storage_pair_unpair))
                    }
                }
            }
            row.state == "ended" || row.needsUnpair() || !open -> {
                Text(stringResource(R.string.storage_pair_ended))
                if (askUnpair != null) {
                    PairButton(stringResource(R.string.storage_pair_unpair), enabled, askUnpair)
                }
            }
            row.state == "incoming" -> {
                Text(stringResource(R.string.storage_pair_wants, label))
                PairButton(stringResource(R.string.storage_pair_start), enabled) {
                    action(StoragePairAction.Accept(row))
                }
            }
            row.comparable() -> {
                Text(stringResource(R.string.storage_pair_check, label))
                Text(
                    row.number,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        textDirection = TextDirection.Ltr,
                    ),
                )
                PairButton(stringResource(R.string.storage_pair_match), enabled) {
                    action(StoragePairAction.Compare(row, matches = true))
                }
                OutlinedButton(
                    onClick = { action(StoragePairAction.Compare(row, matches = false)) },
                    modifier = Modifier.fillMaxWidth().focusRing(shape = CircleShape),
                    enabled = enabled,
                ) { Text(stringResource(R.string.storage_pair_mismatch)) }
            }
            else -> Text(stringResource(R.string.storage_pair_wait))
        }
        if (row.sinceMillis > 0) {
            Text(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(row.sinceMillis)),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
