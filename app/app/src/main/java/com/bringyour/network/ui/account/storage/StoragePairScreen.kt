package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What Paired devices asks for. */
internal interface StoragePairActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun open() = Unit
    fun offer(device: PairedDevice) = Unit
    fun compare(device: PairedDevice) = Unit
    fun closeNumber() = Unit
    fun confirm(number: PairNumber, matches: Boolean) = Unit
    fun unpair(device: PairedDevice) = Unit
    fun dismissNotice() = Unit
}

/** ST18: the devices this one pairs with while each keeps its own storage. */
@Composable
internal fun StoragePairScreen(onBack: () -> Unit, onChooseStore: (() -> Unit)? = null, viewModel: StoragePairViewModel = hiltViewModel()) {
    val page = viewModel.pairings
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : StoragePairActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun newer() {
                page.controller?.loadNewer()
            }

            override fun open() {
                page.controller?.openPairing()
            }

            override fun offer(device: PairedDevice) {
                page.controller?.offer(device.key)
            }

            override fun compare(device: PairedDevice) {
                page.controller?.compare(device.key)
            }

            override fun closeNumber() {
                page.controller?.closeNumber()
            }

            override fun confirm(number: PairNumber, matches: Boolean) {
                page.controller?.confirm(number.version, matches)
            }

            override fun unpair(device: PairedDevice) {
                page.controller?.unpair(device.key)
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }
        }
    }
    StoragePairFrame(page.shown(), host, actions, onBack, onChooseStore)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun StoragePairFrame(
    ui: StoragePairUi?,
    host: SidecarHostState,
    actions: StoragePairActions,
    onBack: () -> Unit,
    onChooseStore: (() -> Unit)? = null,
) {
    var unpairing by remember { mutableStateOf<PairedDevice?>(null) }
    val number = ui?.number
    KitPanes(
        detail = if (number == null) null else ({ NumberPane(number, ui.actingKey == number.key, actions) }),
        onCloseDetail = actions::closeNumber,
        list = { PairList(ui, host, actions, onBack, onChooseStore) { unpairing = it } },
    )
    // a pairing that ended by itself meanwhile takes its question with it
    val held = unpairing?.let { asked -> ui?.rows?.rows?.firstOrNull { it.key == asked.key && it.actionId == Sdk.SidecarPairingActionUnpair } }
    if (held != null) {
        KitConfirm(
            title = stringResource(R.string.storage_pair_unpair_title, pageName(pairName(held.name))),
            body = stringResource(R.string.storage_pair_unpair_body),
            confirm = KitAction(stringResource(R.string.storage_pair_unpair), danger = true) {
                unpairing = null
                actions.unpair(held)
            },
            onDismiss = { unpairing = null },
        )
    }
}

@Composable
private fun PairList(
    ui: StoragePairUi?,
    host: SidecarHostState,
    actions: StoragePairActions,
    onBack: () -> Unit,
    onChooseStore: (() -> Unit)?,
    onUnpair: (PairedDevice) -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val pairs = ui?.canPair != false
    val unread = stringResource(R.string.storage_unread)
    val words = pageWords(read, host, empty = stringResource(R.string.storage_pair_none), failed = unread)
    val notice = ui?.let { storageNotice(it.noticeId, it.noticeText) }
    val intro = stringResource(if (pairs) R.string.storage_pair_intro else pairReason(ui?.reasonId.orEmpty()))
    val open = if (ui?.open == true) stringResource(R.string.storage_pair_open) else null
    val groups = listOf(
        Sdk.SidecarPairingGroupWaiting to stringResource(R.string.bot_work_waiting),
        Sdk.SidecarPairingGroupPaired to stringResource(R.string.storage_pair_paired),
        Sdk.SidecarPairingGroupCandidate to stringResource(R.string.storage_pair_nearby),
        Sdk.SidecarPairingGroupEnded to stringResource(R.string.storage_pair_ended),
    ).toMap()
    val choose = onChooseStore?.let { KitAction(stringResource(R.string.storage_pair_choose), onClick = it) }
    KitScreen(
        title = stringResource(R.string.storage_pair_title),
        onBack = onBack,
        overflow = listOfNotNull(choose),
        foot = if (ui == null || !ui.canPair || ui.open) null else {
            { KitButton(KitAction(stringResource(R.string.storage_pair_start), onClick = actions::open), KitWeight.Primary, fill = true, busy = ui.opening) }
        },
    ) {
        KitWindowList(
            window = ui?.rows?.takeIf { pairs } ?: noPairs,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            groupTitle = { groups[it] ?: it },
            head = {
                if (notice != null) {
                    block("notice") {
                        KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true)
                    }
                }
                note(intro, key = "intro")
                open?.let { note(it, key = "open") }
                if (pairs) read(read.shown, words, onRetry = actions::refresh) {}
            },
        ) { device -> PairRow(device, acting = device.key == ui?.actingKey, comparing = device.key == ui?.number?.key, actions, onUnpair) }
    }
}

private val noPairs = KitWindow<PairedDevice>(emptyList(), KitNewest.First)

private fun pairReason(reasonId: String): Int = when (reasonId) {
    Sdk.SidecarPairingReasonIndexer -> R.string.storage_pair_replaced
    Sdk.SidecarPairingReasonHosted -> R.string.storage_hosted_line
    else -> R.string.storage_unread
}

@Composable
private fun pairName(name: String): String = name.ifEmpty { stringResource(R.string.remote_harnesses_unnamed) }

@Composable
private fun PairRow(
    device: PairedDevice,
    acting: Boolean,
    comparing: Boolean,
    actions: StoragePairActions,
    onUnpair: (PairedDevice) -> Unit,
) {
    val name = pairName(device.name)
    val state = when {
        device.endingWaits -> stringResource(R.string.storage_pair_wait)
        device.stateId == "incoming" -> stringResource(R.string.storage_pair_asks)
        device.groupId == Sdk.SidecarPairingGroupWaiting && device.actionId.isEmpty() -> stringResource(R.string.storage_pair_wait)
        device.receivesMail -> stringResource(R.string.storage_pair_mail)
        else -> null
    }
    KitRow(
        title = name,
        supporting = kitFacts(state, device.sinceMillis.takeIf { it != 0L }?.let { pageTime(it) }),
        end = when {
            acting -> KitEnd.Busy(name)
            device.actionId == Sdk.SidecarPairingActionOffer ->
                KitEnd.Act(KitAction(stringResource(R.string.storage_pair_act)) { actions.offer(device) })
            device.actionId == Sdk.SidecarPairingActionCompare ->
                KitEnd.Act(KitAction(stringResource(R.string.storage_pair_compare)) { actions.compare(device) })
            device.actionId == Sdk.SidecarPairingActionUnpair ->
                KitEnd.Act(KitAction(stringResource(R.string.storage_pair_unpair), danger = true) { onUnpair(device) })
            else -> KitEnd.None
        },
        selected = comparing,
    )
}

/** The number both devices show. Only the person can say that they are the same. */
@Composable
private fun NumberPane(number: PairNumber, confirming: Boolean, actions: StoragePairActions) {
    val check = stringResource(R.string.storage_pair_check, pageName(pairName(number.deviceName)))
    KitScreen(
        title = stringResource(R.string.storage_pair_compare),
        onBack = actions::closeNumber,
        foot = {
            KitButtonPair(
                secondary = {
                    KitButton(
                        KitAction(stringResource(R.string.storage_pair_mismatch), enabled = !confirming) { actions.confirm(number, matches = false) },
                        KitWeight.Secondary,
                        fill = true,
                    )
                },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.storage_pair_match)) { actions.confirm(number, matches = true) },
                        KitWeight.Primary,
                        fill = true,
                        busy = confirming,
                    )
                },
            )
        },
    ) {
        KitColumn {
            note(check, key = "check")
            block("number") { KitCode(number.text) }
        }
    }
}
