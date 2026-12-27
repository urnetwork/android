package com.bringyour.network.ui.burner.indexer

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.ReadPart
import com.bringyour.network.ui.burner.category.dateText
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPillLine
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageShortName
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class IndexerViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val indexer = sidecarPage(host, access, { sidecar, api -> sidecar.openMailIndexerViewController(api) }, ::indexerController)
}

/** What the indexer asks for. */
internal interface IndexerActions {
    fun refresh() = Unit
    fun setUpStore(sidecarId: String) = Unit
    fun reviewStop(enclaveId: String) = Unit
    fun reviewDelete(enclaveId: String) = Unit
    fun reviewKeeper(enclaveId: String, sidecarId: String) = Unit
    fun reviewMailbox(on: Boolean) = Unit
    fun confirm(number: Long) = Unit
    fun closeReview() = Unit
    fun setReserve(enclaveId: String, on: Boolean) = Unit
    fun allowSearch(memberId: String, allow: Boolean) = Unit
}

/** Where the ways to have an indexer go, each a flow of its own. */
internal class IndexerPlaces(
    // the cloud wizard (CL1); [store] for a Community network's storage
    val onCloud: (store: Boolean) -> Unit = {},
    // pairing (ST18)
    val onPair: () -> Unit = {},
    // Storage, whose wizard moves the mail (ST7)
    val onMove: () -> Unit = {},
    // the credits that pay for a month
    val onCredits: () -> Unit = {},
    // the network's mail records, which turn mail on
    val onRecords: () -> Unit = {},
    // the enclave sheet (T67), which has the prices
    val sellers: @Composable () -> Unit = {},
)

/** The mail indexer: how to have one where none stands (B10), and the one that does (B11). */
@Composable
internal fun IndexerScreen(viewModel: IndexerViewModel, onBack: () -> Unit, places: IndexerPlaces) {
    val page = viewModel.indexer
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : IndexerActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun setUpStore(sidecarId: String) {
                page.controller?.setUpStore(sidecarId)
            }

            override fun reviewStop(enclaveId: String) {
                page.controller?.reviewStop(enclaveId)
            }

            override fun reviewDelete(enclaveId: String) {
                page.controller?.reviewDelete(enclaveId)
            }

            override fun reviewKeeper(enclaveId: String, sidecarId: String) {
                page.controller?.reviewKeeper(enclaveId, sidecarId)
            }

            override fun reviewMailbox(on: Boolean) {
                page.controller?.reviewMailbox(on)
            }

            override fun confirm(number: Long) {
                page.controller?.confirm(number)
            }

            override fun closeReview() {
                page.controller?.closeReview()
            }

            override fun setReserve(enclaveId: String, on: Boolean) {
                page.controller?.setReserve(enclaveId, on)
            }

            override fun allowSearch(memberId: String, allow: Boolean) {
                page.controller?.allowSearch(memberId, allow)
            }
        }
    }
    IndexerFrame(page.shown(), host, actions, places, onBack)
}

/** The indexer, drawn from state alone. */
@Composable
internal fun IndexerFrame(
    ui: IndexerUi?,
    host: SidecarHostState,
    actions: IndexerActions,
    places: IndexerPlaces,
    onBack: () -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val unknown = stringResource(R.string.burner_indexer_unknown)
    val retry = stringResource(R.string.retry)
    val words = pageWords(read = read, host = host, empty = unknown, failed = unknown)
    val searchTitle = stringResource(R.string.burner_search_indexers)
    var storing by rememberSaveable { mutableStateOf(false) }
    var keeping by rememberSaveable { mutableStateOf("") }
    KitScreen(title = stringResource(R.string.burner_indexer), onBack = onBack) {
        KitColumn {
            // without the network's mail there is nothing here to read, so what couldn't be read isn't said either
            if (ui?.mailOff == true) block("off") { MailOff(ui, places) } else read(read.shown, words, onRetry = actions::refresh) {
                when (ui?.indexer) {
                    Sdk.SidecarMailIndexerNone -> setup(ui, host, actions, places) { storing = true }
                    Sdk.SidecarMailIndexerStanding -> standing(ui, host, searchTitle, actions, places) { keeping = it }
                    // never offers another: a person could buy a second one
                    else -> block("unknown") { KitMessage(unknown, action = KitAction(retry, onClick = actions::refresh)) }
                }
            }
        }
    }
    ui?.store?.takeIf { storing }?.let { store -> StoreSheet(store, host, actions) { storing = false } }
    ui?.machines?.firstOrNull { it.enclaveId == keeping }?.let { machine ->
        KeeperSheet(machine, ui.search, actions) { keeping = "" }
    }
    ui?.review?.let { review -> ReviewSheet(review, ui, actions) }
}

/** Mail is off for the network, and who can turn it on. */
@Composable
private fun MailOff(ui: IndexerUi, places: IndexerPlaces) {
    val turnOn = KitAction(stringResource(if (ui.mailTurnedOff) R.string.burner_mail_turn_on_again else R.string.burner_records_enable), onClick = places.onRecords)
    KitMessage(
        stringResource(if (ui.mailTurnedOff) R.string.burner_mail_turned_off else R.string.burner_mail_off),
        action = if (ui.mailOffAsk == Sdk.SidecarBurnerAskSetUp) turnOn else null,
    )
    if (ui.mailOffAsk == Sdk.SidecarBurnerAskAdmin) {
        KitNote(stringResource(if (ui.mailTurnedOff) R.string.burner_mail_turned_off_ask else R.string.burner_mail_off_ask))
    }
}

/** B10: why an indexer, and the ways to one that this network has. */
private fun KitColumnScope.setup(
    ui: IndexerUi,
    host: SidecarHostState,
    actions: IndexerActions,
    places: IndexerPlaces,
    onStore: () -> Unit,
) {
    block("why") { KitNote(stringResource(R.string.burner_indexer_why)) }
    if (ui.computerAsk.isNotEmpty()) block("own-computer") { KitNote(stringResource(R.string.burner_indexer_own_computer)) }
    if (ui.receiver.isNotEmpty()) {
        block("receiver") { KitNote(stringResource(R.string.burner_provider_elsewhere, ui.receiver)) }
    }
    when {
        // an Admin can't set this one up
        ui.computerAsk == Sdk.SidecarBurnerAskOwner -> block("ask") { KitMessage(stringResource(R.string.burner_indexer_own_computer_owner)) }
        ui.computerAsk.isEmpty() && ui.ask == Sdk.SidecarBurnerAskAdmin -> block("ask") { KitMessage(stringResource(R.string.burner_indexer_ask)) }
    }
    block("options-read") { ReadPart(ui.optionsRead, host, "", actions::refresh) {} }
    rows(ui.options.filter { it != Sdk.SidecarMailIndexerSellers }, key = { "way:$it" }) { way -> WayRow(way, ui, places, onStore) }
    if (Sdk.SidecarMailIndexerSellers in ui.options) block("sellers") { places.sellers() }
}

@Composable
private fun WayRow(way: String, ui: IndexerUi, places: IndexerPlaces, onStore: () -> Unit) {
    when (way) {
        Sdk.SidecarMailIndexerComputer -> KitRow(
            title = stringResource(R.string.burner_provider_store),
            supporting = ui.store?.name?.ifEmpty { null },
            end = KitEnd.Go(),
            onClick = onStore,
        )
        Sdk.SidecarMailIndexerCloud -> KitRow(
            title = stringResource(R.string.cloud_setup_entry),
            supporting = stringResource(R.string.cloud_setup_entry_line),
            supportingLines = 3,
            end = KitEnd.Go(),
            onClick = { places.onCloud(ui.store != null) },
        )
        Sdk.SidecarMailIndexerPair -> KitRow(
            title = stringResource(R.string.burner_provider_pair),
            end = KitEnd.Go(),
            onClick = places.onPair,
        )
        Sdk.SidecarMailIndexerMove -> KitRow(
            title = stringResource(R.string.burner_indexer_move),
            end = KitEnd.Go(),
            onClick = places.onMove,
        )
        // a way this build does not know is not offered
        else -> Unit
    }
}

/** B11: the indexer that stands, its machine if it is an enclave, and who answers searches. */
private fun KitColumnScope.standing(
    ui: IndexerUi,
    host: SidecarHostState,
    searchTitle: String,
    actions: IndexerActions,
    places: IndexerPlaces,
    onKeeper: (enclaveId: String) -> Unit,
) {
    // whoever set it up, and for as long as it stands
    ui.notice?.let { notice -> block("notice") { IndexerNoticeCard(notice, shared = ui.savedMail == true, standing = true) } }
    group("status") {
        KitRow(
            title = stringResource(R.string.burner_indexer_standing),
            supporting = if (ui.domains.isEmpty()) null else stringResource(R.string.burner_indexer_receives, ui.domains.joinToString()),
            supportingLines = 3,
        )
    }
    if (ui.storageFull) block("full") { KitMessage(stringResource(R.string.burner_storage_full), inCard = true) }
    if (ui.receiverProblem) block("problem") { KitMessage(stringResource(R.string.burner_indexer_problem), inCard = true) }
    ui.machines.forEach { machine ->
        group("machine:" + machine.enclaveId) { MachineRows(machine, ui, actions, places, onKeeper) }
    }
    if (ui.savedMail != null) group("saved-mail") { SavedMailRows(ui.savedMail, ui, actions) }
    title(searchTitle, key = "search-title")
    rows(ui.search, key = { "search:" + it.sidecarId }) { device -> SearchRow(device, ui, actions) }
    if (ui.search.isEmpty()) block("search-read") { ReadPart(ui.searchRead, host, "", actions::refresh) {} }
}

/**
 * Whether it may search what this person has saved: every member's own choice,
 * also of one who sees no machine. The mail that comes in is not part of it.
 */
@Composable
private fun SavedMailRows(shared: Boolean, ui: IndexerUi, actions: IndexerActions) {
    val title = stringResource(R.string.burner_indexer_mail_allow)
    KitRow(
        title = title,
        supporting = stringResource(if (shared) R.string.burner_indexer_mail_shared else R.string.burner_indexer_mail_allow_line),
        supportingLines = KIT_WHOLE,
        // let in only where it is known who can read it there, and taken back without that
        enabled = (ui.canShareMail || shared && ui.canChange) && !ui.mailboxTask.running,
        end = if (ui.mailboxTask.running) KitEnd.Busy(title) else KitEnd.Switch(shared, actions::reviewMailbox),
    )
    indexerTaskWords(ui.mailboxTask)?.let { KitRow(title = it) }
}

@Composable
private fun MachineRows(
    machine: IndexerMachine,
    ui: IndexerUi,
    actions: IndexerActions,
    places: IndexerPlaces,
    onKeeper: (enclaveId: String) -> Unit,
) {
    val name = machine.name.ifEmpty { stringResource(R.string.burner_indexer) }
    val busy = machine.task.running
    val locale = LocalConfiguration.current.locales[0]
    KitRow(
        title = name,
        pill = tierPill(machine.tierId),
        supporting = kitFacts(
            machineState(machine), machine.shape, machine.provider, machine.label.takeIf { machine.tierId.isEmpty() },
            if (machine.tierOff) stringResource(R.string.model_tiers_enclave_off) else null,
        ),
        supportingLines = 3,
        end = if (busy) KitEnd.Busy(name) else KitEnd.Menu(machineActions(machine, ui, actions), name),
    )
    indexerTaskWords(machine.task)?.let { said ->
        if (machine.task.errorId == Sdk.SidecarMailErrorIndexerUnfunded) {
            KitRow(title = said, end = KitEnd.Go(stringResource(R.string.compute_add_credit)), onClick = places.onCredits)
        } else {
            KitRow(title = said)
        }
    }
    // asked for in this menu, where there is no switch that says it
    if (ui.savedMail == null) indexerTaskWords(ui.mailboxTask)?.let { KitRow(title = it) }
    if (0 < machine.monthNanoUsd) {
        KitRow(title = stringResource(R.string.compute_per_month, kitMoney(machine.monthNanoUsd, KitMoney.Price, locale)))
    }
    if (machine.reserveKnown) {
        KitRow(
            title = stringResource(R.string.burner_indexer_reserve),
            supporting = if (machine.reservedUntilMillis == 0L) {
                stringResource(R.string.burner_indexer_reserve_line)
            } else {
                stringResource(R.string.burner_indexer_reserved, dateText(machine.reservedUntilMillis))
            },
            supportingLines = 3,
            enabled = ui.canChange && !busy,
            end = KitEnd.Switch(machine.reserveRenews) { on -> actions.setReserve(machine.enclaveId, on) },
        )
    }
    KitRow(
        title = stringResource(R.string.burner_indexer_keeper),
        supporting = stringResource(R.string.burner_indexer_keeper_line),
        supportingLines = 3,
        enabled = ui.canChange && !busy,
        end = KitEnd.Go(
            when {
                machine.keeperId.isEmpty() -> stringResource(R.string.none)
                else -> machine.keeperName.ifEmpty { null }
            },
        ),
        onClick = { onKeeper(machine.enclaveId) },
    )
}

@Composable
private fun machineActions(machine: IndexerMachine, ui: IndexerUi, actions: IndexerActions): List<KitAction> {
    val stopped = machine.state in setOf("stopped", "stopping", "failed")
    // the page's switch has both, unless nobody could say whether the mail is shared. It is let
    // in only where it is known who can read it there, and taken back without that
    val mailbox = if (ui.savedMail != null) {
        emptyList()
    } else {
        listOf(
            KitAction(stringResource(R.string.burner_indexer_mail_allow), enabled = ui.canShareMail && !ui.mailboxTask.running) { actions.reviewMailbox(true) },
            KitAction(stringResource(R.string.burner_indexer_mail_stop), enabled = ui.canChange && !ui.mailboxTask.running) { actions.reviewMailbox(false) },
        )
    }
    return mailbox + listOfNotNull(
        if (stopped) {
            null
        } else {
            KitAction(stringResource(R.string.burner_indexer_stop), danger = true, enabled = ui.canChange) { actions.reviewStop(machine.enclaveId) }
        },
        KitAction(stringResource(R.string.burner_indexer_delete), danger = true, enabled = ui.canChange) { actions.reviewDelete(machine.enclaveId) },
    )
}

/** What the machine does, in words. A state the core could not say is never said to run. */
@Composable
private fun machineState(machine: IndexerMachine): String = stringResource(
    when (machine.state) {
        "requested", "provisioning" -> R.string.sidecar_state_starting
        "running" -> if (machine.unreachable) R.string.burner_indexer_unreachable else R.string.burner_indexer_running
        "stopping" -> R.string.burner_indexer_stopping
        "failed" -> R.string.burner_indexer_lost
        "stopped" -> when (machine.stopCause) {
            "balance" -> R.string.burner_indexer_stopped_balance
            "loss" -> R.string.burner_indexer_lost
            else -> R.string.burner_indexer_stopped
        }
        else -> R.string.burner_indexer_unknown
    },
)

@Composable
private fun SearchRow(device: SearchDevice, ui: IndexerUi, actions: IndexerActions) {
    val state = when (device.state) {
        "online" -> stringResource(R.string.burner_indexer_online)
        "busy" -> stringResource(R.string.burner_indexer_busy)
        "unreachable" -> stringResource(R.string.burner_indexer_unreachable)
        else -> null
    }
    KitRow(
        title = device.name,
        supporting = kitFacts(state, device.member, indexerTaskWords(device.task)),
        enabled = ui.searchRead.shown.stale == KitStale.None,
        end = when {
            device.own -> KitEnd.None
            device.task.running -> KitEnd.Busy(device.name)
            else -> KitEnd.Switch(device.allowed) { allow -> actions.allowSearch(device.memberId, allow) }
        },
    )
}

/** The computer that would hold the network's storage and receive its mail, and what that means. */
@Composable
private fun StoreSheet(store: StoreOffer, host: SidecarHostState, actions: IndexerActions, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val done = store.task.state == Sdk.SidecarMailTaskDone
    // which computer it is, over the warning that ends the sheet
    val asked = if (done) null else rememberKitAsked(store.sidecarId + "\n" + store.name)
    KitSheet(
        title = stringResource(R.string.burner_provider_store_title),
        onDismiss = onDismiss,
        asked = asked,
        foot = {
            if (store.sidecarId.isNotEmpty() && !done) {
                // the id it was drawn with, so another computer is never confirmed in its place
                KitButton(
                    KitAction(stringResource(R.string.burner_provider_store_confirm), enabled = asked?.read == true) { actions.setUpStore(store.sidecarId) },
                    KitWeight.Primary,
                    fill = true,
                    busy = store.task.running,
                )
            }
        },
    ) {
        KitNote(stringResource(R.string.burner_provider_store_explain))
        when {
            done -> KitNote(stringResource(R.string.burner_provider_store_done))
            else -> {
                taskWords(store.task, R.string.burner_group_write_unknown) { R.string.burner_provider_store_refused }?.let { KitNote(it) }
                ReadPart(store.read, host, stringResource(R.string.burner_provider_store_unavailable), actions::refresh) {
                    KitRow(
                        title = store.name.ifEmpty { store.sidecarId },
                        supporting = stringResource(R.string.burner_provider_store_free, Formatter.formatFileSize(context, store.freeBytes)),
                    )
                    KitNote(stringResource(R.string.burner_provider_store_warning))
                }
            }
        }
    }
}

/** Which of the person's devices keeps the indexer. The device answers for the one that is chosen. */
@Composable
private fun KeeperSheet(machine: IndexerMachine, search: List<SearchDevice>, actions: IndexerActions, onDismiss: () -> Unit) {
    val choose = { sidecarId: String ->
        onDismiss()
        if (sidecarId != machine.keeperId) actions.reviewKeeper(machine.enclaveId, sidecarId)
    }
    KitSheet(title = stringResource(R.string.burner_indexer_keeper), onDismiss = onDismiss) {
        KitNote(stringResource(R.string.burner_indexer_keeper_line))
        KitRow(
            title = stringResource(R.string.none),
            end = KitEnd.Choice(machine.keeperId.isEmpty()),
            onClick = { choose("") },
        )
        search.filter { it.own }.forEach { device ->
            KitRow(
                title = device.name,
                end = KitEnd.Choice(device.sidecarId == machine.keeperId),
                onClick = { choose(device.sidecarId) },
            )
        }
    }
}

/** What is to be confirmed, as the device said it, and what became of it. */
@Composable
private fun ReviewSheet(review: IndexerReview, ui: IndexerUi, actions: IndexerActions) {
    val done = review.task.state == Sdk.SidecarMailTaskDone
    if (done) {
        // its machine shows the change
        LaunchedEffect(review.number) { actions.closeReview() }
        return
    }
    val locale = LocalConfiguration.current.locales[0]
    val keeper = ui.search.firstOrNull { it.sidecarId == review.keeperId }?.name
    val tier = tierPill(ui.machines.firstOrNull { it.provider == review.provider }?.tierId.orEmpty())
    val (title, body, confirm) = when (review.kind) {
        Sdk.SidecarMailIndexerStop -> Triple(R.string.burner_indexer_stop, stringResource(R.string.burner_indexer_stop_line), R.string.burner_indexer_stop)
        Sdk.SidecarMailIndexerDelete ->
            Triple(R.string.burner_indexer_delete, stringResource(R.string.burner_indexer_delete_line), R.string.burner_indexer_delete)
        Sdk.SidecarMailIndexerKeeper -> Triple(
            R.string.burner_indexer_keeper,
            keeperTerms(review, keeper),
            R.string.change,
        )
        else -> if (review.on) {
            Triple(R.string.burner_indexer_mail_allow, stringResource(R.string.burner_indexer_mail_allow_line), R.string.hotspot_proxy_allow)
        } else {
            Triple(R.string.burner_indexer_mail_stop, stringResource(R.string.burner_indexer_mail_stop_line), R.string.burner_indexer_mail_stop)
        }
    }
    // by the review itself: the notice may be missing
    val readers = if (review.kind == Sdk.SidecarMailIndexerMailbox && review.on) review.readers else ""
    val danger = review.kind == Sdk.SidecarMailIndexerStop || review.kind == Sdk.SidecarMailIndexerDelete
    KitConfirm(
        title = stringResource(title),
        body = body,
        confirm = KitAction(stringResource(confirm), danger = danger, enabled = review.canConfirm) { actions.confirm(review.number) },
        onDismiss = actions::closeReview,
        busy = review.task.running || review.number == 0L && review.errorId.isEmpty(),
        request = listOf(stringResource(title), body, review.name, readers).joinToString("\n"),
    ) {
        MailReadersWarning(readers)
        kitFacts(review.name, review.shape, review.provider, review.label)?.let { KitNote(it) }
        if (review.kind == Sdk.SidecarMailIndexerMailbox && review.on && tier != null) KitPillLine(null, tier)
        if (0 < review.commitmentNanoUsd) {
            KitNote(stringResource(R.string.burner_indexer_commitment, kitMoney(review.commitmentNanoUsd, KitMoney.Price, locale)))
        }
        if (review.errorId.isNotEmpty()) KitNote(stringResource(indexerErrorWord(review.errorId)))
        indexerTaskWords(review.task)?.let { KitNote(it) }
    }
}

/** What a keeper does by itself, in the app's language: the core's own terms are English alone. */
@Composable
private fun keeperTerms(review: IndexerReview, keeper: String?): String =
    if (review.on) stringResource(R.string.burner_indexer_keeper_terms, pageShortName(keeper ?: review.keeperId)) else stringResource(R.string.none)

@Composable
private fun indexerTaskWords(task: MailTask): String? = when {
    // it was done, and another device is still to follow
    task.errorId == Sdk.SidecarMailErrorIndexerPending -> stringResource(R.string.burner_indexer_pending)
    else -> taskWords(task, R.string.burner_group_write_unknown, ::indexerErrorWord)
}

private fun indexerErrorWord(errorId: String): Int = when (errorId) {
    Sdk.SidecarMailErrorIndexerChanged -> R.string.burner_records_changed
    Sdk.SidecarMailErrorIndexerDisclosure -> R.string.burner_indexer_disclosure
    Sdk.SidecarMailErrorIndexerKeeper -> R.string.burner_indexer_keeper_refused
    Sdk.SidecarMailErrorIndexerUnfunded -> R.string.burner_indexer_unfunded
    Sdk.SidecarMailErrorIndexerPending -> R.string.burner_indexer_pending
    else -> R.string.burner_unavailable
}
