package com.bringyour.network.ui.settings.devices

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What Other devices asks for. Revoke names the version of the plan the person read. */
internal interface OtherDevicesActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun choose(device: OtherDevice) = Unit
    fun answer(reasonId: String) = Unit
    fun heldAt(atMillis: Long) = Unit
    fun preview() = Unit
    fun previewAgain() = Unit
    fun setKey(line: RevokeLine, on: Boolean) = Unit
    fun morePlan() = Unit
    fun planBefore() = Unit
    fun back() = Unit
    fun revoke(revocation: RevocationUi) = Unit
    fun openWaiting(device: WaitingDevice) = Unit

    // the storage still moves from the device: it is lost or stolen after all, or the move goes on without it
    fun isGone() = Unit
    fun openMove() = Unit
}

/**
 * Settings > Other devices: those that wait to be let in, the person's others,
 * and taking one away. [openApproval] shows a waiting device's request, by the
 * request's id and the device's, and [openMove] the page of the storage's move.
 */
@Composable
internal fun OtherDevicesScreen(viewModel: OtherDevicesViewModel, openApproval: (String, String) -> Unit, openMove: () -> Unit, onBack: () -> Unit) {
    val page = viewModel.devices
    val waiting = viewModel.waiting.shown()
    LaunchedEffect(waiting?.approvalId) {
        if (waiting == null || waiting.approvalId.isEmpty()) return@LaunchedEffect
        // told before the page goes, so that coming back doesn't open it again
        viewModel.waiting.controller?.shown()
        openApproval(waiting.approvalId, waiting.approvalKey)
    }
    val host by viewModel.hostState.collectAsState()
    val toMove by rememberUpdatedState(openMove)
    val actions = remember(viewModel) {
        object : OtherDevicesActions {
            override fun refresh() {
                page.controller?.refresh()
                viewModel.waiting.controller?.refresh()
            }

            override fun openWaiting(device: WaitingDevice) {
                viewModel.waiting.controller?.open(device.key)
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun newer() {
                page.controller?.loadNewer()
            }

            override fun choose(device: OtherDevice) {
                page.controller?.choose(device.key)
            }

            override fun answer(reasonId: String) {
                page.controller?.answer(reasonId)
            }

            override fun heldAt(atMillis: Long) {
                page.controller?.setHeldAt(atMillis)
            }

            override fun preview() {
                page.controller?.preview(0)
            }

            override fun previewAgain() {
                page.controller?.previewAgain()
            }

            override fun setKey(line: RevokeLine, on: Boolean) {
                page.controller?.setKeyOn(line.key, on)
            }

            override fun morePlan() {
                page.controller?.loadMorePlan()
            }

            override fun planBefore() {
                page.controller?.loadPlanBefore()
            }

            override fun back() {
                page.controller?.back()
            }

            override fun isGone() {
                // to the question, with this answer: it asks since when
                page.controller?.back()
                page.controller?.answer(Sdk.SidecarRevokeCompromise)
            }

            override fun openMove() = toMove()

            override fun revoke(revocation: RevocationUi) {
                page.controller?.revoke(revocation.version)
            }
        }
    }
    OtherDevicesFrame(page.shown(), host, actions, onBack, waiting ?: WaitingDevicesUi())
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun OtherDevicesFrame(
    ui: OtherDevicesUi?,
    host: SidecarHostState,
    actions: OtherDevicesActions,
    onBack: () -> Unit,
    waiting: WaitingDevicesUi = WaitingDevicesUi(),
) {
    val revocation = ui?.revocation
    KitPanes(
        detail = if (revocation == null) null else ({ RevocationPane(revocation, actions) }),
        onCloseDetail = actions::back,
        list = { OtherDeviceList(ui, waiting, host, actions, onBack) },
    )
}

@Composable
private fun OtherDeviceList(
    ui: OtherDevicesUi?,
    waiting: WaitingDevicesUi,
    host: SidecarHostState,
    actions: OtherDevicesActions,
    onBack: () -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.other_devices_none),
        failed = stringResource(R.string.manage_devices_load_failed),
    )
    val outcome = ui?.let { revokeOutcome(it.outcomeId, it.outcomeName) }
    val waitingTitle = stringResource(R.string.waiting_for_approval)
    val waitingError = waitingError(waiting)
    val devicesTitle = stringResource(R.string.other_device_title)
    KitScreen(title = stringResource(R.string.other_device_title), onBack = onBack) {
        KitWindowList(
            window = ui?.rows ?: noDevices,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            head = {
                outcome?.let { note(it, key = "outcome") }
                if (waiting.isShown) {
                    title(waitingTitle, key = "waiting-title")
                    rows(waiting.rows, key = { "waiting:" + it.key }) { device -> WaitingRow(device, waiting, actions) }
                    waitingError?.let { note(it, key = "waiting-error") }
                    // the others have a name of their own only beside these
                    title(devicesTitle, key = "devices-title")
                }
                read(read.shown, words, onRetry = actions::refresh) {}
            },
        ) { device ->
            KitRow(
                title = deviceTitle(device.name),
                supporting = if (device.addedAtMillis == 0L) null else {
                    stringResource(R.string.approval_device_added, day(device.addedAtMillis))
                },
                end = when {
                    device.stateId == Sdk.SidecarDeviceLive -> KitEnd.Go()
                    device.canRevoke -> KitEnd.Go(stringResource(deviceState(device.stateId)))
                    else -> KitEnd.Value(stringResource(deviceState(device.stateId)))
                },
                selected = device.key == ui?.revocation?.deviceKey,
                onClick = if (device.canRevoke) ({ actions.choose(device) }) else null,
            )
        }
    }
}

/** Whose it is nobody has signed, so the row doesn't say: the request's page does, with the number. */
@Composable
private fun WaitingRow(device: WaitingDevice, waiting: WaitingDevicesUi, actions: OtherDevicesActions) = KitRow(
    title = deviceTitle(device.name),
    supporting = if (device.addedMillis == 0L) null else stringResource(R.string.approval_device_added, pageTime(device.addedMillis)),
    end = KitEnd.Go(if (device.key == waiting.openingKey) stringResource(R.string.loading) else null),
    onClick = if (waiting.openingKey.isEmpty()) ({ actions.openWaiting(device) }) else null,
)

/** Why the last press led to no request, with the name of its device. */
@Composable
private fun waitingError(waiting: WaitingDevicesUi): String? {
    val words = when (waiting.errorId) {
        "" -> return null
        Sdk.SidecarWaitingDeviceApproved -> R.string.team_wait_admitted
        Sdk.SidecarWaitingDeviceGone -> R.string.team_wait_gone
        Sdk.SidecarWaitingDeviceOther -> R.string.team_wait_other
        Sdk.SidecarWaitingDeviceUnproven -> R.string.waiting_device_not_provable
        Sdk.SidecarWaitingDeviceOffline -> R.string.load_failed
        else -> R.string.create_network_error
    }
    return stringResource(R.string.waiting_device_says, pageName(deviceTitle(waiting.errorName)), stringResource(words))
}

private val noDevices = KitWindow<OtherDevice>(emptyList(), KitNewest.First)

@Composable
private fun deviceTitle(name: String): String = name.ifEmpty { stringResource(R.string.remote_harnesses_unnamed) }

@StringRes
private fun deviceState(stateId: String): Int = when (stateId) {
    Sdk.SidecarDevicePending -> R.string.other_device_pending
    Sdk.SidecarDeviceParked -> R.string.other_device_park
    Sdk.SidecarDeviceRevoked -> R.string.other_device_revoked
    Sdk.SidecarDeviceLive -> R.string.other_device_live
    else -> R.string.other_device_inactive
}

@Composable
private fun revokeOutcome(outcomeId: String, name: String): String? = when (outcomeId) {
    Sdk.SidecarRevokeOutcomeNone -> null
    Sdk.SidecarRevokeOutcomeDone -> stringResource(R.string.other_device_done, pageName(deviceTitle(name)))
    Sdk.SidecarRevokeOutcomeCosign -> stringResource(R.string.other_device_cosign, pageName(deviceTitle(name)))
    Sdk.SidecarRevokeOutcomeSending -> stringResource(R.string.other_device_sending, pageName(deviceTitle(name)))
    else -> stringResource(R.string.other_device_unknown)
}

@Composable
private fun RevocationPane(revocation: RevocationUi, actions: OtherDevicesActions) {
    when (revocation.stepId) {
        Sdk.SidecarRevokeStepReason -> RevokeReasonStep(revocation, actions)
        Sdk.SidecarRevokeStepPlan, Sdk.SidecarRevokeStepRevoking -> RevokePlanStep(revocation, actions)
        Sdk.SidecarRevokeStepRefused -> KitScreen(title = deviceTitle(revocation.deviceName), onBack = actions::back) {
            KitColumn {
                if (revocation.refusalId == Sdk.SidecarCodeRevokeMoving) {
                    block("moving") { KitMessage(stringResource(R.string.other_device_moving, pageName(deviceTitle(revocation.deviceName))), inCard = true) }
                    group("ways") {
                        KitRow(
                            title = stringResource(R.string.other_device_gone),
                            supporting = stringResource(R.string.other_device_compromise_effect),
                            end = KitEnd.Go(),
                            onClick = actions::isGone,
                        )
                        KitRow(title = stringResource(R.string.storage_move_lost_go_on), end = KitEnd.Go(), onClick = actions::openMove)
                    }
                    return@KitColumn
                }
                block("refusal") {
                    KitMessage(
                        revokeRefusal(revocation),
                        action = if (revocation.refusalId == Sdk.SidecarCodeRevokeParksSelf) null else {
                            KitAction(stringResource(R.string.retry), onClick = actions::previewAgain)
                        },
                    )
                }
            }
        }
        else -> KitScreen(title = deviceTitle(revocation.deviceName), onBack = actions::back) {
            KitColumn { block("reading") { KitSkeleton(4) } }
        }
    }
}

/** Whether the person still has the device, and for one that is lost or stolen, since when. The controller holds the answer: none is chosen before. */
@Composable
private fun RevokeReasonStep(revocation: RevocationUi, actions: OtherDevicesActions) {
    var picking by remember(revocation.deviceKey) { mutableStateOf(false) }
    val held = revocation.heldAtMillis
    val question = stringResource(if (revocation.removed) R.string.other_device_was_gone else R.string.other_device_question)
    val gone = stringResource(R.string.other_device_compromise_effect)
    val notSure = stringResource(R.string.other_device_not_sure)
    val options = listOf(
        KitOption(Sdk.SidecarRevokeCompromise, stringResource(R.string.other_device_gone), detail = gone),
        KitOption(
            Sdk.SidecarRevokeLost,
            stringResource(R.string.other_device_have),
            detail = stringResource(R.string.other_device_lost_effect),
        ),
    )
    KitScreen(
        title = deviceTitle(revocation.deviceName),
        onBack = actions::back,
        foot = {
            KitButton(
                KitAction(stringResource(R.string.continue_txt), enabled = revocation.canPreview, onClick = actions::preview),
                KitWeight.Primary,
                fill = true,
            )
        },
    ) {
        KitColumn {
            title(question, key = "question")
            if (revocation.removed) {
                note(gone, key = "gone")
            } else {
                block("answer") { KitChoice(options, revocation.reasonId, actions::answer) }
            }
            if (revocation.reasonId == Sdk.SidecarRevokeCompromise) {
                group("held") {
                    KitRow(
                        title = stringResource(R.string.other_device_last_held),
                        end = KitEnd.Go(if (held == 0L) null else dateTime(held)),
                        onClick = { picking = true },
                    )
                }
                note(notSure, key = "not-sure")
            }
        }
    }
    if (picking) {
        HeldTimePicker(held, onDismiss = { picking = false }) {
            actions.heldAt(it)
            picking = false
        }
    }
}

/** What taking the device away does, whole, over the button that does it. */
@Composable
private fun RevokePlanStep(revocation: RevocationUi, actions: OtherDevicesActions) {
    var confirming by remember(revocation.version) { mutableStateOf(false) }
    val revoking = revocation.stepId == Sdk.SidecarRevokeStepRevoking
    val name = deviceTitle(revocation.deviceName)
    val facts = revokeFacts(revocation)
    val cosign = if (1 < revocation.signatureCount) stringResource(R.string.other_device_admin_approval) else null
    val presence = if (revocation.noPresence) stringResource(R.string.other_device_no_key_here) else null
    val lost = stringResource(R.string.other_device_lost_effect)
    val effects = revocation.counts.mapValues { (effect, count) -> kitFacts(stringResource(revokeEffect(effect)), kitCount(count)).orEmpty() }
    KitScreen(
        title = name,
        onBack = actions::back,
        foot = {
            KitButton(
                KitAction(stringResource(R.string.agent_prefs_revoke), danger = true, enabled = revocation.canRevoke) { confirming = true },
                KitWeight.Primary,
                fill = true,
                busy = revoking,
            )
        },
    ) {
        KitWindowList(
            window = revocation.plan,
            failed = stringResource(R.string.other_device_plan_failed),
            onOlder = actions::morePlan,
            onNewer = actions::planBefore,
            groupTitle = { effects[it] ?: it },
            head = {
                presence?.let { note(it, key = "presence") }
                group("facts") { KitFacts(facts) }
                cosign?.let { note(it, key = "cosign") }
                if (revocation.reasonId == Sdk.SidecarRevokeLost) note(lost, key = "lost")
            },
        ) { line ->
            KitRow(
                title = line.name.ifEmpty { revokeKind(line.kindId)?.let { stringResource(it) } ?: line.kindId },
                supporting = if (line.name.isEmpty()) pageAddress(line.idText) else revokeKind(line.kindId)?.let { stringResource(it) } ?: line.kindId,
                end = if (line.canChoose) KitEnd.Switch(line.on) { actions.setKey(line, it) } else KitEnd.None,
                enabled = !revoking,
            )
        }
    }
    if (confirming) {
        KitConfirm(
            title = if (revocation.removed) stringResource(R.string.other_device_was_gone) else {
                stringResource(R.string.other_device_confirm, pageName(name))
            },
            body = stringResource(if (revocation.removed) R.string.other_device_compromise_effect else R.string.other_device_confirm_body),
            confirm = KitAction(stringResource(R.string.agent_prefs_revoke), danger = true) {
                confirming = false
                actions.revoke(revocation)
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun revokeFacts(revocation: RevocationUi): List<KitFact> = buildList {
    val gone = revocation.reasonId == Sdk.SidecarRevokeCompromise
    add(
        KitFact(
            stringResource(R.string.approval_field_reason),
            stringResource(if (gone) R.string.other_device_gone else R.string.other_device_removal_ordinary),
        ),
    )
    if (gone) add(KitFact(stringResource(R.string.other_device_last_held), dateTime(revocation.heldAtMillis)))
    if (revocation.sinceAtMillis != 0L) add(KitFact(stringResource(R.string.other_device_undone_from), dateTime(revocation.sinceAtMillis)))
    if (1 < revocation.signatureCount) {
        add(KitFact(stringResource(R.string.other_device_signatures), kitCount(revocation.signatureCount)))
    }
    if (revocation.asksPresence) {
        add(
            KitFact(
                stringResource(R.string.approval_field_confirm),
                stringResource(R.string.other_device_presence_required),
                if (revocation.noPresence) KitTone.Caution else null,
            ),
        )
    }
}

@Composable
private fun dateTime(millis: Long): String =
    DateUtils.formatDateTime(LocalContext.current, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)

@Composable
private fun day(millis: Long): String =
    DateUtils.formatDateTime(LocalContext.current, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)

@StringRes
private fun revokeEffect(effectId: String): Int = when (effectId) {
    Sdk.SidecarRevokeEffectVoid -> R.string.other_device_void
    Sdk.SidecarRevokeEffectPark -> R.string.other_device_park
    Sdk.SidecarRevokeEffectReseal -> R.string.other_device_reseal
    Sdk.SidecarRevokeEffectKey -> R.string.other_device_keys_removed
    else -> R.string.other_device_stands
}

/** Null for a kind this build has no words for, which shows its own name. */
@StringRes
private fun revokeKind(kindId: String): Int? = when (kindId) {
    "device" -> R.string.device
    "key" -> R.string.other_device_key
    "recovery_binding" -> R.string.other_device_kind_recovery
    "evs_share" -> R.string.other_device_kind_share
    "delegation" -> R.string.other_device_kind_delegation
    else -> null
}

@Composable
private fun revokeRefusal(revocation: RevocationUi): String = when (revocation.refusalId) {
    Sdk.SidecarCodeRevokeParksSelf ->
        stringResource(if (revocation.anotherCanRevoke) R.string.other_device_parks_self_another else R.string.other_device_parks_self)
    Sdk.SidecarCodeRevokeStale -> stringResource(R.string.other_device_stale_plan)
    Sdk.SidecarCodeUnavailable -> stringResource(R.string.other_device_unreachable)
    else -> revocation.refusalText.ifEmpty { stringResource(R.string.other_device_refused) }
}
