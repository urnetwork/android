package com.bringyour.network.ui.account.bridge

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.harnesses.harnessSessions
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPillLine
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarBridgeEnclave
import com.bringyour.sdk.SidecarBridgeHarness
import com.bringyour.sdk.SidecarBridgeNewEnclave

/** One thing on a device, as its row names it. */
@Immutable
internal data class BridgeHoldUi(
    // an Sdk.SidecarBridgeHold*
    val kindId: String,
    // "" for an enclave and for the device's own harness
    val text: String = "",
)

/** A harness on the open device. Its words are other people's. */
@Immutable
internal data class BridgeHarnessUi(
    override val key: String,
    // "" for the device's own harness
    val name: String = "",
    // its session's name or its project, "" where it has more than one session
    val text: String = "",
    // an Sdk.SidecarHarness*, or Sdk.SidecarBridgeHarnessWaiting
    val statusId: String = "",
    val sessionCount: Int = 0,
    val tierId: String = "",
    // what a tap opens: an Sdk.SidecarBridgeOpen*, "" for nothing
    val openId: String = "",
    val harnessKey: String = "",
    val agentId: String = "",
    val runId: String = "",
    val attachedRunId: String = "",
    // those of a connected harness that has more than one, each as a row of its own
    val sessions: List<BridgeHarnessUi> = emptyList(),
) : KitRowValue

/** The enclave that the open device is. */
@Immutable
internal data class BridgeEnclaveUi(
    val id: String,
    // what Stop and Delete name
    val version: Long = 0,
    // an Sdk.SidecarBridgeEnclave*
    val stateId: String = "",
    val machine: String = "",
    val sellerName: String = "",
    val tierId: String = "",
    val tierOff: Boolean = false,
    val holderId: String = "",
    // 0 where it is not known
    val hourNanoUsd: Long = 0,
    val canStop: Boolean = false,
    // an Sdk.SidecarBridgeStep*
    val stopStepId: String = "",
    val canDelete: Boolean = false,
    // the same, never together with [stopStepId]
    val deleteStepId: String = "",
    // its machine is there, or may be, and what is on it goes with it
    val deleteLosesWork: Boolean = false,
    // why it is stopped or stopping, an Sdk.SidecarBridgeStop*, "" where nothing says it
    val stopCause: String = "",
    // null where nothing is to be said of it
    val internet: BridgeInternetUi? = null,
    // null where the person has no key, and for an enclave that can use none
    val providerKeys: BridgeProviderKeysUi? = null,
)

/** New enclave: what one tap would make, where one tap is enough. */
@Immutable
internal data class BridgeNewEnclaveUi(
    // what the tap names
    val version: Long = 0,
    val oneTap: Boolean = false,
    val machine: String = "",
    val sellerName: String = "",
    val tierId: String = "",
    val holderId: String = "",
    val hourNanoUsd: Long = 0,
    // a month that is set aside, 0 for none
    val monthNanoUsd: Long = 0,
    val needsTiers: Boolean = false,
    // an Sdk.SidecarBridgeMake*, "" while it is ready
    val stateId: String = "",
    // why its form opens, an Sdk.SidecarBridgeForm*, and how often it was asked for
    val whyFormId: String = "",
    val openForm: Long = 0,
    // the row that the last tap made
    val madeKey: String = "",
)

internal fun bridgeHarness(row: SidecarBridgeHarness): BridgeHarnessUi = BridgeHarnessUi(
    row.key, row.name, row.text, row.statusId, row.agentCount.toInt(), row.tierId, row.openId, row.harnessKey, row.agentId, row.runId, row.attachedRunId,
    row.sessions?.let { rows -> sdkValues(rows.len(), rows::get, ::bridgeHarness) }.orEmpty(),
)

internal fun bridgeEnclave(enclave: SidecarBridgeEnclave) = BridgeEnclaveUi(
    enclave.id, enclave.version, enclave.stateId, enclave.machine, enclave.sellerName, enclave.tierId, enclave.tierOff, enclave.holderId, enclave.hourNanoUsd,
    enclave.canStop, enclave.stopStepId, enclave.canDelete, enclave.deleteStepId, enclave.deleteLosesWork, enclave.stopCause,
    enclave.internet?.let(::bridgeInternet), enclave.providerKeys?.let(::bridgeProviderKeys),
)

internal fun bridgeNewEnclave(new: SidecarBridgeNewEnclave) = BridgeNewEnclaveUi(
    new.version, new.oneTap, new.machine, new.sellerName, new.tierId, new.holderId, new.hourNanoUsd, new.monthNanoUsd, new.needsTiers, new.stateId,
    new.whyFormId, new.openForm, new.madeKey,
)

/** What is on a device, the most used first, "Codex, Claude Code, Enclave" and how many more. Null for nothing. */
@Composable
internal fun bridgeHolds(holds: List<BridgeHoldUi>, more: Int): String? {
    val names = holds.map { hold ->
        when {
            hold.kindId == Sdk.SidecarBridgeHoldEnclave -> stringResource(R.string.bridge_enclave)
            hold.text.isEmpty() -> stringResource(R.string.bridge_harness)
            hold.kindId == Sdk.SidecarBridgeHoldName -> pageAddress(hold.text)
            else -> pageName(hold.text)
        }
    }
    return (names + bridgeMore(more)).joinToString(", ").ifEmpty { null }
}

@Composable
internal fun bridgeMore(more: Int): List<String> =
    if (more <= 0) emptyList() else listOf(pluralStringResource(R.plurals.bridge_holds_more, more, more))

/** An enclave's state and its dot, null where it couldn't be asked. */
@Composable
internal fun bridgeEnclaveState(stateId: String): Pair<String, KitDot>? = when (stateId) {
    Sdk.SidecarBridgeEnclaveStarting -> stringResource(R.string.cloud_state_starting) to KitDot.Working
    Sdk.SidecarBridgeEnclaveRunning -> stringResource(R.string.bridge_enclave_running) to KitDot.Good
    Sdk.SidecarBridgeEnclaveStopping -> stringResource(R.string.cloud_state_stopping) to KitDot.Working
    Sdk.SidecarBridgeEnclaveStopped -> stringResource(R.string.bridge_enclave_stopped) to KitDot.Idle
    Sdk.SidecarBridgeEnclaveFailed -> stringResource(R.string.bridge_enclave_failed) to KitDot.Failed
    else -> null
}

@Composable
private fun hourPrice(nanoUsd: Long): String =
    stringResource(R.string.compute_tier_per_hour, kitMoney(nanoUsd, KitMoney.Exact, LocalConfiguration.current.locales[0]))

/**
 * The enclave on its device's page: how it stands with Stop, its machine, who sells it and what an hour costs, how it
 * reaches the internet, whether its agents may use the person's provider keys, and Delete, which one that failed or was
 * stopped has too. One that a hold on the network's compute stopped says that first, with support: nothing the person does starts it, and why there is a hold nobody is told.
 */
internal fun KitColumnScope.enclave(
    title: String,
    enclave: BridgeEnclaveUi,
    onStop: () -> Unit,
    onDelete: () -> Unit,
    onSupport: () -> Unit,
    onInternet: () -> Unit,
    onProviderKeys: (on: Boolean) -> Unit,
) {
    title(title, key = "enclave-title")
    if (enclave.stopCause == Sdk.SidecarBridgeStopHold) {
        block("hold") {
            KitMessage(
                stringResource(R.string.compute_hold),
                action = KitAction(stringResource(R.string.storage_move_support), onClick = onSupport),
                inCard = true,
            )
        }
    }
    group("enclave") {
        val state = bridgeEnclaveState(enclave.stateId)?.first ?: title
        val stopping = enclave.stopStepId == Sdk.SidecarBridgeStepWorking
        KitRow(
            title = state,
            supporting = kitFacts(
                if (enclave.tierOff) stringResource(R.string.model_tiers_enclave_off) else null,
                if (enclave.stopStepId == Sdk.SidecarBridgeStepFailed) stringResource(R.string.compute_launch_failed) else null,
            ),
            end = when {
                stopping -> KitEnd.Busy(state)
                enclave.canStop -> KitEnd.Act(KitAction(stringResource(R.string.bridge_enclave_stop), danger = true, onClick = onStop))
                else -> KitEnd.None
            },
        )
        KitFacts(
            listOfNotNull(
                enclave.machine.ifEmpty { null }?.let { KitFact(stringResource(R.string.compute_launch_machine), it) },
                enclave.sellerName.ifEmpty { null }?.let { KitFact(stringResource(R.string.bridge_enclave_seller), pageName(it), pill = tierPill(enclave.tierId)) },
                if (enclave.hourNanoUsd == 0L) null else KitFact(stringResource(R.string.compute_launch_price), hourPrice(enclave.hourNanoUsd)),
            ),
        )
        enclave.internet?.let { BridgeInternetRow(it, onInternet) }
        enclave.providerKeys?.let { BridgeProviderKeysRow(it, onProviderKeys) }
        val deleting = enclave.deleteStepId == Sdk.SidecarBridgeStepWorking
        val failed = enclave.deleteStepId == Sdk.SidecarBridgeStepFailed
        if (enclave.canDelete || deleting || failed) {
            val delete = stringResource(R.string.bridge_enclave_delete)
            KitRow(
                title = delete,
                // the person's approval comes as a request of its own, on any of their devices
                supporting = when {
                    deleting -> stringResource(R.string.bridge_enclave_delete_waits)
                    failed -> stringResource(R.string.compute_launch_failed)
                    else -> null
                },
                end = if (deleting) KitEnd.Busy(delete) else KitEnd.None,
                enabled = deleting || enclave.canDelete,
                danger = true,
                onClick = if (deleting) null else onDelete,
            )
        }
    }
    if (enclave.holderId == CATHEDRAL) block("holder") { KitNote(stringResource(R.string.compute_holder_cathedral)) }
}

/** What stops with it is lost, so it is asked first. */
@Composable
internal fun BridgeStopEnclave(enclave: BridgeEnclaveUi?, onConfirm: () -> Unit, onCancel: () -> Unit) {
    if (enclave?.stopStepId != Sdk.SidecarBridgeStepConfirm) return
    KitConfirm(
        title = stringResource(R.string.bridge_enclave_stop_title),
        body = stringResource(R.string.bridge_enclave_stop_body),
        confirm = KitAction(stringResource(R.string.bridge_enclave_stop), danger = true, onClick = onConfirm),
        onDismiss = onCancel,
    )
}

/** Its machine is gone for good, and what is on it, or only a name and settings: it is asked first, in the words of the one. */
@Composable
internal fun BridgeDeleteEnclave(enclave: BridgeEnclaveUi?, onConfirm: () -> Unit, onCancel: () -> Unit) {
    if (enclave?.deleteStepId != Sdk.SidecarBridgeStepConfirm) return
    KitConfirm(
        title = stringResource(R.string.bridge_enclave_delete_title),
        body = stringResource(if (enclave.deleteLosesWork) R.string.bridge_enclave_delete_body_work else R.string.bridge_enclave_delete_body),
        confirm = KitAction(stringResource(R.string.bridge_enclave_delete), danger = true, onClick = onConfirm),
        onDismiss = onCancel,
    )
}

/** The harnesses of the open device, each with its state, which open in Bot. */
internal fun KitColumnScope.harnesses(title: String, rows: List<BridgeHarnessUi>, onOpen: (BridgeHarnessUi) -> Unit) {
    if (rows.isEmpty()) return
    title(title, key = "harnesses-title")
    rows(rows, key = { "harness:" + it.key }) { HarnessRow(it, if (it.name.isEmpty()) stringResource(R.string.bridge_harness) else pageName(it.name), it.text, onOpen) }
}

@Composable
private fun HarnessRow(row: BridgeHarnessUi, title: String, text: String, onOpen: (BridgeHarnessUi) -> Unit) {
    val state = harnessState(row.statusId)
    KitRow(
        title = title,
        pill = tierPill(row.tierId),
        supporting = kitFacts(
            text.ifEmpty { null }?.let { pageName(it) },
            // one session of a connected harness is named by its text
            if (row.name.isEmpty() || 1 < row.sessionCount) harnessSessions(row.sessionCount, row.statusId) else null,
        ),
        end = when {
            state == null -> if (row.openId.isEmpty()) KitEnd.None else KitEnd.Go()
            row.openId.isEmpty() -> KitEnd.Status(state.second, stringResource(state.first))
            else -> KitEnd.Go(stringResource(state.first), state.second)
        },
        onClick = if (row.openId.isEmpty()) null else ({ onOpen(row) }),
    )
}

/**
 * The sessions of the connected harness that the person opened, by its [key] in the [rows] that are there now. It
 * closes with the harness, and once one session or none is left.
 */
@Composable
internal fun BridgeSessions(key: String, rows: List<BridgeHarnessUi>, onOpen: (BridgeHarnessUi) -> Unit, onClose: () -> Unit) {
    if (key.isEmpty()) return
    val harness = rows.firstOrNull { it.key == key }?.takeIf { 1 < it.sessions.size }
    // a harness that comes back later doesn't open it again
    LaunchedEffect(harness == null) { if (harness == null) onClose() }
    if (harness == null) return
    val name = pageName(harness.name)
    KitSheet(title = name, onDismiss = onClose) {
        KitGroup {
            harness.sessions.forEach { session ->
                HarnessRow(session, if (session.text.isEmpty()) name else pageName(session.text), "") {
                    onClose()
                    onOpen(it)
                }
            }
        }
    }
}

private fun harnessState(statusId: String): Pair<Int, KitDot>? = when (statusId) {
    "working" -> R.string.bot_harnesses_working to KitDot.Working
    Sdk.SidecarBridgeHarnessWaiting -> R.string.bot_agent_status_waiting to KitDot.Waiting
    "ready" -> R.string.bot_harnesses_ready to KitDot.Good
    "denied" -> R.string.bot_run_denied to KitDot.Offline
    "not_answering" -> R.string.remote_harnesses_state_not_answering to KitDot.Offline
    "stopped" -> R.string.bot_harnesses_not_ready to KitDot.Idle
    else -> null
}

/** Under the list: New enclave, with all that one tap spends where one tap is enough. */
@Composable
internal fun ColumnScope.BridgeNewEnclave(new: BridgeNewEnclaveUi, onMake: (version: Long) -> Unit, onCancel: () -> Unit) {
    val waiting = new.stateId == Sdk.SidecarBridgeMakeWaiting
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(KitSpace.xs)) {
        KitButton(
            KitAction(stringResource(R.string.bridge_new_enclave), enabled = !waiting) { onMake(new.version) },
            KitWeight.Secondary,
            fill = true,
            busy = new.stateId == Sdk.SidecarBridgeMakeConfirming,
        )
        when {
            waiting -> {
                KitNote(stringResource(R.string.bridge_enclave_waits))
                KitButton(KitAction(stringResource(R.string.cancel), onClick = onCancel), KitWeight.Text)
            }
            new.stateId == Sdk.SidecarBridgeMakeFailed -> KitNote(stringResource(R.string.compute_launch_failed))
        }
        if (new.oneTap) {
            KitPillLine(kitFacts(new.machine, pageName(new.sellerName)), tierPill(new.tierId), after = hourPrice(new.hourNanoUsd))
            if (0 < new.monthNanoUsd) {
                KitNote(stringResource(R.string.bridge_enclave_month, kitMoney(new.monthNanoUsd, KitMoney.Exact, LocalConfiguration.current.locales[0])))
            }
            if (new.holderId == CATHEDRAL) KitNote(stringResource(R.string.compute_holder_cathedral))
        }
    }
}

/** Why one tap wasn't enough, over the form that opened for it. 0 where the form says it by itself. */
@StringRes
internal fun enclaveFormWhy(whyFormId: String): Int = when (whyFormId) {
    Sdk.SidecarBridgeFormPrice -> R.string.bridge_enclave_price
    Sdk.SidecarBridgeFormDisclosure -> R.string.bridge_enclave_disclosure
    Sdk.SidecarBridgeFormNoMachine -> R.string.bridge_enclave_no_machine
    Sdk.SidecarBridgeFormBalance -> R.string.bridge_enclave_balance
    Sdk.SidecarBridgeFormTier -> R.string.bridge_enclave_tier
    else -> 0
}

private const val CATHEDRAL = "cathedral"
