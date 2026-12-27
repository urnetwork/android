package com.bringyour.network.ui.account.cloud

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.tiers.TiersOverAct
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageShortName
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarCloudMachinesViewController

/** What the machines' page asks for. Each act names the machine or the price it was shown with. */
internal interface CloudMachinesActions {
    fun refresh() = Unit
    fun open(key: String) = Unit
    fun close() = Unit
    fun signInHere(machine: CloudMachine) = Unit
    fun cancelSignIn() = Unit
    fun setConsoleLink(link: String) = Unit
    fun start(machine: CloudMachine) = Unit
    fun cancelStart() = Unit
    fun stop(machine: CloudMachine) = Unit
    fun setSize(sizeId: String, diskGib: Long) = Unit
    fun resize(price: CloudPrice) = Unit
    fun delete(machine: CloudMachine, withStore: Boolean) = Unit
    // the person says that they deleted it in the cloud's own console
    fun deleteRemoved(machine: CloudMachine, withStore: Boolean) = Unit
    // what is left of one that costs nothing any more
    fun finishDelete(machine: CloudMachine) = Unit
    // off the list alone: no cloud is touched
    fun forget(machine: CloudMachine) = Unit
    fun dismissNotice() = Unit
}

/** Where a machine leads: the setup, for a new one with "" or one still being made, and moving the storage off it. */
internal class CloudMachineLinks(
    val setup: (key: String, kindId: String) -> Unit = { _, _ -> },
    val moveStorage: (() -> Unit)? = null,
)

/** CL10: the machines in the person's own cloud that this device manages. [openKey] is one to open at first. */
@Composable
internal fun CloudMachinesScreen(viewModel: CloudMachinesViewModel, openKey: String, links: CloudMachineLinks, onBack: () -> Unit) {
    val page = viewModel.machines
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : CloudMachinesActions {
            private inline fun ask(act: SidecarCloudMachinesViewController.() -> Unit) {
                page.controller?.act()
            }

            override fun refresh() = ask { refresh() }
            override fun open(key: String) = ask { open(key) }
            override fun close() = ask { closeMachine() }
            override fun signInHere(machine: CloudMachine) = ask { signInHere(machine.key) }
            override fun cancelSignIn() = ask { cancelSignIn() }
            override fun setConsoleLink(link: String) = ask { setConsoleLink(link) }
            override fun start(machine: CloudMachine) = ask { startMachine(machine.key) }
            override fun cancelStart() = ask { cancelStart() }
            override fun stop(machine: CloudMachine) = ask { stopMachine(machine.key) }
            override fun setSize(sizeId: String, diskGib: Long) = ask { setSize(sizeId, diskGib) }
            override fun resize(price: CloudPrice) = ask { resize(price.version) }
            override fun delete(machine: CloudMachine, withStore: Boolean) = ask { delete(machine.key, withStore) }
            override fun deleteRemoved(machine: CloudMachine, withStore: Boolean) = ask { deleteRemoved(machine.key, withStore) }
            override fun finishDelete(machine: CloudMachine) = ask { finishDelete(machine.key) }
            override fun forget(machine: CloudMachine) = ask { forget(machine.key) }
            override fun dismissNotice() = ask { dismissNotice() }
        }
    }
    val ui = page.shown()
    var opened by rememberSaveable { mutableStateOf(openKey.isEmpty()) }
    if (!opened && ui != null) {
        LaunchedEffect(openKey) {
            actions.open(openKey)
            opened = true
        }
    }
    CloudMachinesFrame(ui, host, actions, links, onBack)
    if (ui?.needsTiers == true) TiersOverAct(onNotNow = actions::cancelStart)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun CloudMachinesFrame(
    ui: CloudMachinesUi?,
    host: SidecarHostState,
    actions: CloudMachinesActions,
    links: CloudMachineLinks,
    onBack: () -> Unit,
) {
    KitPanes(
        detail = if (ui == null || ui.openKey.isEmpty()) null else ({ MachinePane(ui, host, actions, links) }),
        onCloseDetail = actions::close,
        list = { MachineList(ui, host, actions, links, onBack) },
    )
}

@Composable
private fun MachineList(ui: CloudMachinesUi?, host: SidecarHostState, actions: CloudMachinesActions, links: CloudMachineLinks, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = stringResource(R.string.cloud_machines_none), failed = stringResource(R.string.cloud_machines_unread))
    val notice = ui?.notice?.takeIf { ui.openKey.isEmpty() }?.let { machineNotice(it, "", ui.leftCloudId) }
    val left = ui?.left?.takeIf { ui.openKey.isEmpty() }?.let { cloudLeftWords(it) }
    val new = stringResource(R.string.cloud_setup_entry)
    // they stand first, and only a delete can come of them
    val unfinished = ui?.machines.orEmpty().filter { it.isUnfinished }
    var deleting by rememberSaveable { mutableStateOf("") }
    KitScreen(title = stringResource(R.string.cloud_machines_title), onBack = onBack) {
        KitColumn {
            if (notice != null) {
                block("notice") {
                    KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true)
                }
            }
            left?.invoke(this)
            unfinished.forEach { machine ->
                block("unfinished:" + machine.key) {
                    val delete = KitAction(stringResource(R.string.delete), danger = true) { deleting = machine.key }
                    UnfinishedEnclave(machine, listOf(delete))
                }
            }
            read(read.shown, words, onRetry = actions::refresh) {
                val made = ui?.machines.orEmpty().filterNot { it.isUnfinished }
                if (made.isNotEmpty()) rows(made, key = { it.key }) { machine ->
                    KitRow(
                        title = cloudKind(machine.kindId),
                        pill = tierPill(machine.tierId),
                        supporting = kitFacts(cloudName(machine.cloudId), machine.regionId, machine.accountName),
                        supportingExtra = if (machine.isUnchecked) uncheckedLine(machine) else null,
                        end = if (machine.isUnchecked) KitEnd.Status(KitDot.Caution, stringResource(R.string.cloud_unchecked_title)) else cloudState(machine.stateId),
                        selected = machine.key == ui?.openKey,
                        onClick = {
                            when {
                                machine.isUnchecked -> actions.open(machine.key)
                                machine.stateId == Sdk.SidecarCloudMachineCreating || machine.stateId == Sdk.SidecarCloudMachineFailed ->
                                    links.setup(machine.key, machine.kindId)
                                else -> actions.open(machine.key)
                            }
                        },
                    )
                }
            }
            if (read.shown.body == KitBody.Content || read.shown.body == KitBody.Empty) {
                group("new") { KitRow(title = new, end = KitEnd.Go(), onClick = { links.setup("", "") }) }
            }
        }
    }
    unfinished.firstOrNull { it.key == deleting }?.let { machine ->
        // its own page shows how the delete goes, and asks for the cloud's sign-in where that is missing
        DeleteMachine(machine, onDelete = { withStore ->
            actions.open(machine.key)
            actions.delete(machine, withStore)
        }, links) { deleting = "" }
    }
}

/**
 * A machine whose making was cut off, as when the system ended the app (decision 1260): what is left of it, where it is,
 * and what it may cost, until it is deleted. Where the cloud wants a sign-in for that, [needsSignIn] says so instead.
 */
@Composable
internal fun UnfinishedEnclave(machine: CloudMachine, actions: List<KitAction>, needsSignIn: Boolean = false) {
    val cloud = cloudName(machine.cloudId)
    KitAttention(
        title = stringResource(R.string.cloud_unfinished_title),
        actions = actions,
        body = stringResource(if (needsSignIn) R.string.cloud_unfinished_signin else R.string.cloud_unfinished_line, cloud) + "\n" +
            kitFacts(cloud, machine.regionId, machine.accountName),
    )
}

/** Which removed device wrote a machine down, that nobody has looked at since. */
@Composable
private fun uncheckedLine(machine: CloudMachine): String = stringResource(
    if (machine.byDeviceRemoved) R.string.cloud_unchecked_removed_line else R.string.cloud_unchecked_line,
    if (machine.byDeviceName.isBlank()) stringResource(R.string.settings_confirm_no_device) else pageShortName(machine.byDeviceName),
)

@Composable
private fun machineNotice(notice: CloudNotice, cloudId: String, leftCloudId: String): String = when (notice.id) {
    Sdk.SidecarCloudMachineNoticeSignedIn -> stringResource(R.string.cloud_notice_signed_in)
    Sdk.SidecarCloudMachineNoticeResized -> stringResource(R.string.cloud_notice_resized)
    Sdk.SidecarCloudMachineNoticeDeleted -> stringResource(R.string.cloud_notice_deleted)
    Sdk.SidecarCloudMachineNoticeForgotten -> stringResource(R.string.cloud_forget_done)
    Sdk.SidecarCloudMachineNoticeCheck -> stringResource(R.string.storage_act_check)
    else -> cloudError(notice.errorId, notice.text, cloudId, leftCloudId)
}

private const val SIZE = "size"
private const val DISK = "disk"
private const val STOP = "stop"
private const val RESIZE = "resize"
private const val DELETE = "delete"
private const val REMOVED = "removed"
private const val FORGET = "forget"

@Composable
private fun MachinePane(ui: CloudMachinesUi, host: SidecarHostState, actions: CloudMachinesActions, links: CloudMachineLinks) {
    val machine = ui.machine
    val unfinished = machine?.isUnfinished == true
    val unchecked = machine?.isUnchecked == true
    val emptied = machine?.stateId == Sdk.SidecarCloudMachineEmptied
    var asked by rememberSaveable(ui.openKey) { mutableStateOf("") }
    val unread = stringResource(R.string.cloud_machines_unread)
    val words = pageWords(ui.machineRead, host, empty = unread, failed = unread)
    // what the list knows of it stands while it is read, and when it can't be
    val shown = ui.machineRead.shown.let { read ->
        when {
            machine == null || read.body == KitBody.Content -> read
            read.body == KitBody.Skeleton || ui.needsSignIn -> KitShown(KitBody.Content)
            else -> KitShown(KitBody.Content, KitStale.RefreshFailed, read.retry)
        }
    }
    // the card of an unfinished enclave says itself that the sign-in is missing
    val notice = ui.notice?.takeUnless { unfinished && ui.needsSignIn && it.errorId == Sdk.SidecarCloudErrorSignIn }
        ?.let { machineNotice(it, machine?.cloudId.orEmpty(), ui.leftCloudId) }
    val left = ui.left?.let { cloudLeftWords(it) }
    val partsTitle = machine?.let { stringResource(R.string.cloud_parts_title, cloudName(it.cloudId)) }.orEmpty()
    val idle = ui.actId.isEmpty()
    val stopped = machine?.reasonText?.ifEmpty { null }?.let { stringResource(R.string.cloud_stopped_by, cloudName(machine.cloudId), pageName(it)) }
    val label = machine?.let { cloudLabel(it.kindId, it.cloudId, it.confidentialId) }
    val bills = machine?.let { cloudBills(it.cloudId) }
    KitScreen(
        title = machine?.let { cloudKind(it.kindId) } ?: stringResource(R.string.cloud_machines_title),
        onBack = actions::close,
        overflow = listOfNotNull(
            if (machine == null || unfinished || unchecked || emptied || ui.needsSignIn) null else {
                KitAction(stringResource(R.string.delete), danger = true, enabled = idle) { asked = DELETE }
            },
        ),
        foot = machineFoot(ui, actions, onDelete = { asked = DELETE }, onForget = { asked = FORGET }) { asked = STOP },
    ) {
        KitColumn {
            if (notice != null) {
                block("notice") {
                    KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true)
                }
            }
            left?.invoke(this)
            if (unfinished && machine != null) block("unfinished") { UnfinishedEnclave(machine, emptyList(), ui.needsSignIn) }
            if (unchecked && machine != null) {
                block("unchecked") { UncheckedMachine(machine) }
                group("state") { KitFacts(cloudFacts(machine)) }
                return@KitColumn
            }
            if (ui.canPasteLink) block("console") { CloudConsoleWait(canPasteLink = true, ui.linkErrorId, actions::setConsoleLink) }
            if (ui.canDeleteRemoved && machine != null) {
                group("removed") {
                    KitRow(
                        title = stringResource(R.string.cloud_deleted_in_console),
                        titleLines = KIT_WHOLE,
                        enabled = idle,
                        // one that held the storage is asked about like any other: the cloud may let this device in again by then
                        onClick = { if (machine.holdsStore) asked = REMOVED else actions.deleteRemoved(machine, withStore = false) },
                    )
                }
            }
            if (unfinished) return@KitColumn
            if (ui.needsSignIn) block("sign-in") { KitMessage(stringResource(R.string.cloud_error_sign_in), inCard = true) }
            stopped?.let { note(it, key = "reason") }
            if (ui.needsSignIn && machine == null) return@KitColumn
            read(shown, words, onRetry = actions::refresh) {
                if (machine == null) return@read
                if (emptied) {
                    block("emptied") { KitMessage(stringResource(R.string.cloud_emptied_line, cloudName(machine.cloudId)), inCard = true) }
                    group("state") { KitFacts(cloudFacts(machine.copy(sizeId = "", monthlyMicros = 0))) }
                    cloudPartsOf(machine, partsTitle)
                    return@read
                }
                group("state") {
                    KitRow(
                        title = cloudName(machine.cloudId),
                        pill = tierPill(machine.tierId),
                        supporting = if (machine.tierOff) stringResource(R.string.model_tiers_enclave_off) else null,
                        end = cloudState(machine.stateId),
                    )
                    KitFacts(cloudFacts(machine, kind = false))
                }
                label?.let { note(it, key = "label") }
                cloudPartsOf(machine, partsTitle)
                bills?.let { note(it, key = "bills") }
            }
            if (machine != null && !emptied && !ui.needsSignIn && ui.sizeIds.isNotEmpty()) {
                block("size") { MachineSize(ui, machine, actions, asked) { asked = it } }
            }
        }
    }
    if (machine == null) return
    when (asked) {
        STOP -> KitConfirm(
            title = stringResource(R.string.cloud_stop_ask),
            body = stringResource(R.string.cloud_stop_means, cloudName(machine.cloudId)),
            confirm = KitAction(stringResource(R.string.bot_run_stop), danger = true) {
                actions.stop(machine)
                asked = ""
            },
            onDismiss = { asked = "" },
        )
        DELETE -> DeleteMachine(machine, onDelete = { actions.delete(machine, it) }, links) { asked = "" }
        REMOVED -> DeleteMachine(machine, onDelete = { actions.deleteRemoved(machine, it) }, links) { asked = "" }
        FORGET -> KitConfirm(
            title = stringResource(R.string.cloud_forget_ask),
            body = stringResource(R.string.cloud_forget_means),
            confirm = KitAction(stringResource(R.string.cloud_forget), danger = true) {
                actions.forget(machine)
                asked = ""
            },
            onDismiss = { asked = "" },
        )
    }
}

private fun machineFoot(
    ui: CloudMachinesUi,
    actions: CloudMachinesActions,
    onDelete: () -> Unit,
    onForget: () -> Unit,
    onStop: () -> Unit,
): (@Composable ColumnScope.() -> Unit)? {
    val machine = ui.machine
    val stateId = machine?.stateId
    return when {
        machine?.isUnchecked == true -> ({
            KitButton(
                KitAction(stringResource(R.string.cloud_forget), enabled = ui.actId.isEmpty() || ui.actId == Sdk.SidecarCloudMachineActForget, onClick = onForget),
                KitWeight.Secondary,
                fill = true,
                busy = ui.actId == Sdk.SidecarCloudMachineActForget,
            )
        })
        // the cloud's page is open in the browser, or was closed there
        ui.actId == Sdk.SidecarCloudMachineActSignIn -> cloudSignInFoot(actions::cancelSignIn)
        stateId == Sdk.SidecarCloudMachineEmptied && machine != null -> ({
            if (ui.finishSignsIn) KitNote(stringResource(R.string.cloud_emptied_google_line), Modifier.padding(bottom = KitSpace.s))
            KitButton(
                KitAction(stringResource(R.string.cloud_finish_delete), enabled = ui.canFinishDelete || ui.actId == Sdk.SidecarCloudMachineActDelete) {
                    actions.finishDelete(machine)
                },
                KitWeight.Primary,
                fill = true,
                busy = ui.actId == Sdk.SidecarCloudMachineActDelete,
            )
        })
        ui.needsSignIn -> ({
            // a machine whose first read was refused is known by its key alone
            val here = machine ?: CloudMachine(key = ui.openKey, cloudId = "", stateId = "")
            KitButton(
                KitAction(stringResource(R.string.cloud_sign_in_here), enabled = ui.canSignIn) { actions.signInHere(here) },
                KitWeight.Primary,
                fill = true,
            )
        })
        machine?.isUnfinished == true -> ({
            KitButton(
                KitAction(stringResource(R.string.delete), danger = true, enabled = ui.actId.isEmpty() || ui.actId == Sdk.SidecarCloudMachineActDelete, onClick = onDelete),
                KitWeight.Primary,
                fill = true,
                busy = ui.actId == Sdk.SidecarCloudMachineActDelete,
            )
        })
        stateId == Sdk.SidecarCloudMachineStopped -> ({
            KitButton(
                KitAction(stringResource(R.string.svc_start_action), enabled = ui.actId.isEmpty() || ui.actId == Sdk.SidecarCloudMachineActStart) { actions.start(machine) },
                KitWeight.Primary,
                fill = true,
                busy = ui.actId == Sdk.SidecarCloudMachineActStart,
            )
        })
        stateId == Sdk.SidecarCloudMachineRunning -> ({
            KitButton(
                KitAction(stringResource(R.string.bot_run_stop), enabled = ui.actId.isEmpty() || ui.actId == Sdk.SidecarCloudMachineActStop, onClick = onStop),
                KitWeight.Secondary,
                fill = true,
                busy = ui.actId == Sdk.SidecarCloudMachineActStop,
            )
        })
        else -> null
    }
}

/** One that only a removed device wrote down: it may still run and cost money, and the cloud's own page of it says so. */
@Composable
private fun UncheckedMachine(machine: CloudMachine) {
    val links = LocalUriHandler.current
    KitAttention(
        title = stringResource(R.string.cloud_unchecked_title),
        body = uncheckedLine(machine),
        actions = if (machine.consoleUrl.isEmpty()) emptyList() else {
            listOf(KitAction(stringResource(R.string.cloud_unchecked_console)) { runCatching { links.openUri(machine.consoleUrl) } })
        },
    )
}

/** The size and the disk to change to, with the price of that, and the change itself once it differs. */
@Composable
private fun MachineSize(ui: CloudMachinesUi, machine: CloudMachine, actions: CloudMachinesActions, asked: String, onAsk: (String) -> Unit) {
    val price = ui.price
    val idle = ui.actId.isEmpty()
    KitGroup {
        KitRow(
            title = stringResource(R.string.storage_move_size),
            end = KitEnd.Go(cloudSize(ui.sizeId)),
            enabled = idle,
            onClick = { onAsk(SIZE) },
        )
        KitRow(
            title = stringResource(R.string.cloud_disk),
            end = KitEnd.Go(cloudDisk(ui.diskGib)),
            enabled = idle,
            onClick = { onAsk(DISK) },
        )
        if (ui.sizeId != machine.sizeId || ui.diskGib != machine.diskGib) {
            KitRow(
                title = stringResource(R.string.cloud_resize),
                supporting = when {
                    price != null -> stringResource(R.string.cloud_cost_month, cloudMoney(price.monthlyMicros))
                    ui.priceRead.shown.retry -> stringResource(R.string.cloud_price_unread)
                    else -> stringResource(R.string.cloud_price_reading)
                },
                end = when {
                    ui.actId == Sdk.SidecarCloudMachineActResize -> KitEnd.Busy(stringResource(R.string.cloud_resize))
                    else -> KitEnd.Act(KitAction(stringResource(R.string.change), enabled = ui.canResize) { onAsk(RESIZE) })
                },
            )
        }
    }
    when (asked) {
        SIZE -> CloudPick(
            title = stringResource(R.string.storage_move_size),
            ids = ui.sizeIds,
            chosen = ui.sizeId,
            words = { cloudSize(it) },
            onPick = { actions.setSize(it, ui.diskGib) },
            onDismiss = { onAsk("") },
        )
        DISK -> CloudPick(
            title = stringResource(R.string.cloud_disk),
            ids = remember(ui.diskGib, machine.diskGib) { cloudDisks(ui.diskGib, least = machine.diskGib) },
            chosen = ui.diskGib,
            words = { cloudDisk(it) },
            onPick = { actions.setSize(ui.sizeId, it) },
            onDismiss = { onAsk("") },
        )
        RESIZE -> if (price != null) {
            KitConfirm(
                title = stringResource(R.string.cloud_resize_ask),
                body = stringResource(R.string.cloud_resize_means, cloudMoney(price.monthlyMicros), cloudName(machine.cloudId)),
                confirm = KitAction(stringResource(R.string.cloud_resize)) {
                    actions.resize(price)
                    onAsk("")
                },
                onDismiss = { onAsk("") },
            )
        }
    }
}

/**
 * What is left in the person's cloud, on Bot's first page, until it is deleted: [open] leads to the machine, where Delete is.
 * It is read again each time the page comes back, since the delete is another page's. No cloud is asked for it.
 */
@Composable
internal fun unfinishedEnclaves(viewModel: CloudUnfinishedViewModel, open: (key: String) -> Unit): (@Composable () -> Unit)? {
    val page = viewModel.enclaves
    LifecycleResumeEffect(page.controller) {
        page.controller?.refresh()
        onPauseOrDispose {}
    }
    val unfinished = page.shown()?.machines.orEmpty()
    return if (unfinished.isEmpty()) null else ({ UnfinishedEnclaveCards(unfinished, open) })
}

/** The two that the page has room for; the machines' page lists the rest. */
@Composable
internal fun UnfinishedEnclaveCards(unfinished: List<CloudMachine>, open: (key: String) -> Unit) {
    unfinished.take(2).forEach { machine ->
        UnfinishedEnclave(machine, listOf(KitAction(stringResource(R.string.cloud_machines_title)) { open(machine.key) }))
    }
}

/** Never deletes the network's store silently: one that holds it says so, offers the move, and takes a second yes. */
@Composable
private fun DeleteMachine(machine: CloudMachine, onDelete: (withStore: Boolean) -> Unit, links: CloudMachineLinks, onDismiss: () -> Unit) {
    // the yes to its store is said anew each time, never brought back with the page
    var withStore by remember(machine.key) { mutableStateOf(false) }
    val means = stringResource(if (machine.holdsStore) R.string.cloud_error_holds_store else R.string.cloud_delete_means)
    KitConfirm(
        title = stringResource(R.string.cloud_delete_ask),
        body = if (machine.endsIndexer) means + "\n\n" + stringResource(R.string.cloud_delete_ends_indexer) else means,
        confirm = KitAction(stringResource(R.string.delete), danger = true, enabled = !machine.holdsStore || withStore) {
            onDelete(withStore)
            onDismiss()
        },
        onDismiss = onDismiss,
        extra = if (!machine.holdsStore) null else ({
            KitGroup {
                links.moveStorage?.let { move ->
                    KitRow(
                        title = stringResource(R.string.storage_move_title),
                        end = KitEnd.Go(),
                        onClick = {
                            onDismiss()
                            move()
                        },
                    )
                }
                KitRow(
                    title = stringResource(R.string.cloud_delete_store_too),
                    supporting = stringResource(R.string.cloud_delete_means),
                    end = KitEnd.Switch(withStore) { withStore = it },
                )
            }
        }),
    )
}
