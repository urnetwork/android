package com.bringyour.network.ui.burner.records

import android.icu.text.ListFormatter
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.ReadPart
import com.bringyour.network.ui.burner.allowed.MailAllowedUi
import com.bringyour.network.ui.burner.allowed.allowedDomains
import com.bringyour.network.ui.burner.allowed.mailAllowedController
import com.bringyour.network.ui.burner.count
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class RecordsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val records = sidecarPage(
        host, access, { sidecar, api -> sidecar.openMailRecordsViewController(api) }, ::recordsController,
        isLoading = { it.read.isLoading },
    )
    val allowed = sidecarPage(host, access, { sidecar, api -> sidecar.openMailAllowedViewController(api) }, ::mailAllowedController)
}

/** What the mail records ask for. */
internal interface RecordsActions {
    fun refresh() = Unit
    fun checkNow() = Unit
    fun turnOn() = Unit

    /** Turns mail off for the whole network at once, so the person confirmed what that does. */
    fun turnOff() = Unit
    fun startAgain(id: String) = Unit

    /** Turns mail off on this device alone, once the person confirmed what that does. */
    fun turnOffHere() = Unit
    fun turnOnHere() = Unit

    /** Receives here in the place of a device that is gone, once the person confirmed that it is and what is lost. */
    fun receiveHere() = Unit
    fun refreshAllowed() = Unit

    /** Mail goes to [domain] only where its server can be authenticated, from now on. */
    fun endAllowed(domain: String) = Unit
    fun show(domain: String) = Unit
    fun searchDomains(query: String) = Unit
    fun moreDomains() = Unit
    fun searchRecords(query: String) = Unit
    fun moreRecords() = Unit
    fun openFix() = Unit
    fun closeFix() = Unit
    fun applyFix(id: String) = Unit
    fun replaceKey(id: String, key: String) = Unit
    fun skipKey(id: String, key: String) = Unit
    fun allowHost(reviewId: String) = Unit
    fun closeStep() = Unit
    fun copyStep(id: String) = Unit
    fun setUp(domain: String, withDelivery: Boolean) = Unit
    fun addDelivery(domain: String) = Unit
    fun protect(domain: String) = Unit
    fun manage(domain: String) = Unit
    fun stopManaging(domain: String) = Unit
    fun closeCopy() = Unit
    fun openProvider(url: String) = Unit
}

/** The mail records of every domain (B21), or of the one that [domain] names (TM10, TM11). */
@Composable
internal fun RecordsScreen(
    viewModel: RecordsViewModel,
    onBack: () -> Unit,
    domain: String = "",
    openIndexer: (() -> Unit)? = null,
    openTools: () -> Unit = {},
) {
    val page = viewModel.records
    val host by viewModel.hostState.collectAsState()
    val uris = LocalUriHandler.current
    LaunchedEffect(page.holder, domain) { if (domain.isNotEmpty()) page.controller?.showDomain(domain) }
    val actions = remember(viewModel, uris) {
        object : RecordsActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun checkNow() {
                page.controller?.checkNow()
            }

            override fun turnOn() {
                page.controller?.turnOnMail()
            }

            override fun turnOff() {
                page.controller?.turnOffMail()
            }

            override fun startAgain(id: String) {
                page.controller?.startAgain(id)
            }

            override fun turnOffHere() {
                page.controller?.turnOffHere()
            }

            override fun turnOnHere() {
                page.controller?.turnOnHere()
            }

            override fun receiveHere() {
                page.controller?.receiveHere()
            }

            override fun refreshAllowed() {
                viewModel.allowed.controller?.refresh()
            }

            override fun endAllowed(domain: String) {
                viewModel.allowed.controller?.end(domain)
            }

            override fun show(domain: String) {
                page.controller?.showDomain(domain)
            }

            override fun searchDomains(query: String) {
                page.controller?.searchDomains(query)
            }

            override fun searchRecords(query: String) {
                page.controller?.searchRecords(query)
            }

            override fun moreDomains() {
                page.controller?.loadMoreDomains()
            }

            override fun moreRecords() {
                page.controller?.loadMoreRecords()
            }

            override fun openFix() {
                page.controller?.openFix()
            }

            override fun closeFix() {
                page.controller?.closeFix()
            }

            override fun applyFix(id: String) {
                page.controller?.applyFix(id)
            }

            override fun replaceKey(id: String, key: String) {
                page.controller?.replaceKey(id, key)
            }

            override fun skipKey(id: String, key: String) {
                page.controller?.skipKey(id, key)
            }

            override fun allowHost(reviewId: String) {
                page.controller?.allowHost(reviewId)
            }

            override fun closeStep() {
                page.controller?.closeStep()
            }

            override fun copyStep(id: String) {
                page.controller?.copyStep(id)
            }

            override fun setUp(domain: String, withDelivery: Boolean) {
                page.controller?.setUpDomain(domain, withDelivery)
            }

            override fun addDelivery(domain: String) {
                page.controller?.addDelivery(domain)
            }

            override fun protect(domain: String) {
                page.controller?.protectDomain(domain)
            }

            override fun manage(domain: String) {
                page.controller?.manageDomain(domain)
            }

            override fun stopManaging(domain: String) {
                page.controller?.stopManaging(domain)
            }

            override fun closeCopy() {
                page.controller?.closeCopy()
            }

            override fun openProvider(url: String) {
                // the check waits for the person to be back, so it is told only of a page that opened
                if (runCatching { uris.openUri(url) }.isSuccess) page.controller?.openedProvider()
            }
        }
    }
    val one = domain.isNotEmpty()
    // this device's own list stands among the mail settings alone
    val allowed = if (one) null else viewModel.allowed.shown()
    RecordsFrame(page.shown(), host, actions, onBack, one = one, openIndexer = openIndexer, openTools = openTools, allowed = allowed)
}

/** The records, drawn from state alone. */
@Composable
internal fun RecordsFrame(
    ui: RecordsUi?,
    host: SidecarHostState,
    actions: RecordsActions,
    onBack: () -> Unit,
    // one domain alone, opened from Team: there is no list to go back to
    one: Boolean = false,
    openIndexer: (() -> Unit)? = null,
    openTools: () -> Unit = {},
    allowed: MailAllowedUi? = null,
) {
    val page = ui?.page
    if (one) {
        DomainPane(ui, page, host, actions, onBack)
    } else {
        KitPanes(
            detail = if (page == null) null else ({ DomainPane(ui, page, host, actions) { actions.show("") } }),
            onCloseDetail = { actions.show("") },
            list = { DomainList(ui, host, actions, onBack, openIndexer, openTools, allowed) },
        )
    }
    ui?.fix?.let { fix -> FixSheet(fix, ui, host, actions) }
    ui?.copy?.let { copy -> CopySheet(copy, actions) }
}

/** B21: whether the mail is on, and each domain with what it needs. */
@Composable
private fun DomainList(
    ui: RecordsUi?,
    host: SidecarHostState,
    actions: RecordsActions,
    onBack: () -> Unit,
    openIndexer: (() -> Unit)?,
    openTools: () -> Unit,
    allowed: MailAllowedUi?,
) {
    var turningOn by remember { mutableStateOf(false) }
    // what the person is asked about, by the id they were shown
    var startingAgain by remember { mutableStateOf("") }
    var turningOffHere by remember { mutableStateOf(false) }
    var receivingHere by remember { mutableStateOf(false) }
    var turningOff by remember { mutableStateOf(false) }
    // a question that doesn't stand any more is closed for good: mail may go off and on again on another device
    LaunchedEffect(ui?.canTurnOff) { if (ui?.canTurnOff != true) turningOff = false }
    LaunchedEffect(ui?.canReceiveHere) { if (ui?.canReceiveHere != true) receivingHere = false }
    LaunchedEffect(ui?.canTurnOn) { if (ui?.canTurnOn != true) turningOn = false }
    // it never was on, or an Owner or Admin turned it off
    val turnOnWords = stringResource(if (ui?.turnedOff == true) R.string.burner_mail_turn_on_again else R.string.burner_records_enable)
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.burner_records_empty),
        failed = stringResource(R.string.load_failed),
    )
    val said = ui?.let { recordsNotice(it) }
    val recordsTitle = stringResource(R.string.burner_records_title)
    val allowedTitle = stringResource(R.string.burner_allowed_domains)
    val allowedLine = stringResource(R.string.burner_allowed_domains_note)
    val allowedFailed = stringResource(R.string.load_failed)
    val allowedWords = pageWords(allowed?.read ?: read, host, empty = "", failed = allowedFailed, unavailable = allowedFailed)
    KitScreen(
        title = stringResource(R.string.burner_settings),
        onBack = onBack,
        foot = {
            val unfinished = ui?.unfinished
            if (ui?.canTurnOn == true || ui?.turningOn == true) {
                KitButton(
                    KitAction(turnOnWords) { turningOn = true },
                    KitWeight.Primary,
                    fill = true,
                    busy = ui.turningOn,
                )
            } else if (unfinished?.canStartAgain == true) {
                KitButton(
                    KitAction(stringResource(R.string.burner_records_start_again)) { startingAgain = unfinished.id },
                    KitWeight.Primary,
                    fill = true,
                )
            } else if (ui?.canCheck == true) {
                KitButton(
                    KitAction(stringResource(R.string.burner_records_check), onClick = actions::checkNow),
                    KitWeight.Secondary,
                    fill = true,
                    busy = ui.checking,
                )
            }
        },
    ) {
        KitColumn {
            if (said != null) note(said, key = "said")
            group("mail") {
                KitRow(
                    title = stringResource(
                        when (ui?.mailState) {
                            Sdk.SidecarNetworkMailOn -> R.string.burner_records_on
                            Sdk.SidecarNetworkMailOff -> if (ui?.turnedOff == true) R.string.burner_mail_turned_off else R.string.burner_mail_off
                            Sdk.SidecarNetworkMailUnknown -> R.string.burner_unavailable
                            else -> R.string.burner_records_checking
                        },
                    ),
                    supporting = ui?.unfinished?.let { left ->
                        listOfNotNull(
                            unfinishedWords(left),
                            if (left.canStartAgain || ui.turningOn) null else stringResource(R.string.burner_records_unfinished_elsewhere),
                        ).joinToString("\n")
                    } ?: if (ui?.turnedOff == true && !ui.canTurnOn && !ui.turningOn) stringResource(R.string.burner_mail_turned_off_ask) else null,
                )
                if (ui != null && (ui.canReceiveHere || ui.receivingHere)) {
                    ReceiveHereRow(ui) { receivingHere = true }
                } else if (ui != null) {
                    HereRow(ui, actions) { turningOffHere = true }
                }
                if (openIndexer != null) {
                    KitRow(
                        title = stringResource(R.string.burner_indexer),
                        end = KitEnd.Go(ui?.receiver?.name?.ifEmpty { null }),
                        onClick = openIndexer,
                    )
                }
                if (ui?.mailState == Sdk.SidecarNetworkMailOn) {
                    KitRow(title = stringResource(R.string.burner_mail_tools), end = KitEnd.Go(), onClick = openTools)
                }
            }
            title(recordsTitle, key = "records-title")
            read(read.shown, words, onRetry = actions::refresh) {
                search("domains-search", ui?.canSearch == true, ui?.query.orEmpty(), ui?.domains?.isEmpty() == true, actions::searchDomains)
                rows(ui?.domains.orEmpty(), key = { it.key }) { row ->
                    KitRow(
                        title = pageAddress(row.key),
                        supporting = kitFacts(domainPrompt(row), domainChecked(row)),
                        end = KitEnd.Go(),
                        selected = row.key == ui?.page?.domain?.key,
                        onClick = { actions.show(row.key) },
                    )
                }
                more(ui?.moreDomains ?: KitMore.End, "", onMore = actions::moreDomains)
            }
            if (allowed != null) {
                allowedDomains(allowed, allowedTitle, allowedLine, allowedWords, onRetry = actions::refreshAllowed) { actions.endAllowed(it.domain) }
            }
            if (ui != null && (ui.canTurnOff || ui.turningOff)) {
                group("network-mail") {
                    val words = stringResource(R.string.burner_mail_turn_off_network)
                    KitRow(
                        title = words,
                        end = if (ui.turningOff) KitEnd.Busy(words) else KitEnd.Act(KitAction(stringResource(R.string.turn_off), danger = true) { turningOff = true }),
                    )
                }
            }
        }
    }
    if (turningOn && ui?.canTurnOn == true) {
        KitConfirm(
            title = turnOnWords,
            body = if (ui.turnedOff) {
                turnOnAgainNote(ui.ownDomains)
            } else {
                stringResource(R.string.burner_records_enable_note)
            },
            confirm = KitAction(turnOnWords) {
                turningOn = false
                actions.turnOn()
            },
            onDismiss = { turningOn = false },
        )
    }
    // gone by itself where mail went off meanwhile
    if (turningOff && ui?.canTurnOff == true) {
        KitConfirm(
            title = stringResource(R.string.burner_mail_turn_off_network_ask),
            body = turnOffNote(ui.ownDomains),
            confirm = KitAction(stringResource(R.string.turn_off), danger = true) {
                turningOff = false
                actions.turnOff()
            },
            onDismiss = { turningOff = false },
        )
    }
    // gone by itself where mail went off here meanwhile
    if (turningOffHere && ui?.canTurnOffHere == true) {
        KitConfirm(
            title = stringResource(R.string.burner_mail_turn_off_here),
            body = when (ui.others) {
                Sdk.SidecarMailOthersNone -> stringResource(R.string.burner_mail_turn_off_here_nobody_receives)
                Sdk.SidecarMailOthersReceive -> stringResource(R.string.burner_mail_turn_off_here_other_receives)
                // never a guess
                else -> ""
            },
            confirm = KitAction(stringResource(R.string.turn_off), danger = true) {
                turningOffHere = false
                actions.turnOffHere()
            },
            onDismiss = { turningOffHere = false },
        )
    }
    // gone by itself where the other device is back
    if (receivingHere && ui?.canReceiveHere == true) {
        KitConfirm(
            title = stringResource(R.string.burner_mail_receive_here),
            body = stringResource(R.string.burner_mail_receive_here_ask),
            confirm = KitAction(stringResource(R.string.burner_mail_receive_here)) {
                receivingHere = false
                actions.receiveHere()
            },
            onDismiss = { receivingHere = false },
        )
    }
    // gone by itself where the other device has finished it, or another stands there
    ui?.unfinished?.takeIf { it.canStartAgain && it.id == startingAgain }?.let { left ->
        KitConfirm(
            title = stringResource(R.string.burner_records_start_again),
            body = unfinishedWords(left) + "\n\n" + stringResource(R.string.burner_records_start_again_note),
            confirm = KitAction(stringResource(R.string.burner_records_start_again)) {
                startingAgain = ""
                actions.startAgain(left.id)
            },
            onDismiss = { startingAgain = "" },
        )
    }
}

/** What turning mail off for the whole network does to its addresses, to messages that wait, and to its own domains. */
@Composable
internal fun turnOffNote(domains: List<String>): String = listOfNotNull(
    stringResource(R.string.burner_mail_turn_off_network_note),
    stringResource(R.string.burner_mail_turn_off_network_waiting),
    domainsWords(R.string.burner_mail_turn_off_network_domains, domains),
).joinToString("\n\n")

/** What turning the network's mail on again does, and what is left to do at the DNS host of its own domains. */
@Composable
private fun turnOnAgainNote(domains: List<String>): String = listOfNotNull(
    stringResource(R.string.burner_mail_turn_on_again_note),
    domainsWords(R.string.burner_mail_turn_on_again_domains, domains),
).joinToString("\n\n")

/** [words] of the network's own domains, null where it has none. */
@Composable
private fun domainsWords(@StringRes words: Int, domains: List<String>): String? {
    if (domains.isEmpty()) return null
    val named = domains.map { pageAddress(it) }
    // all of them, however many: each has a record that the person changes
    return stringResource(words, remember(named) { ListFormatter.getInstance().format(named) })
}

/** From when mail comes in on a device that was just allowed to receive it. */
@Composable
internal fun mailStartsText(atMillis: Long): String = stringResource(
    R.string.burner_mail_starts_at,
    DateUtils.formatDateTime(LocalContext.current, atMillis, DateUtils.FORMAT_SHOW_TIME),
)

/** The switch of mail on this device alone, where it is on or the person turned it off, and what that means. */
@Composable
private fun HereRow(ui: RecordsUi, actions: RecordsActions, turnOff: () -> Unit) {
    val on = when (ui.hereState) {
        Sdk.SidecarMailHereOn -> true
        Sdk.SidecarMailHereOff -> false
        else -> return
    }
    val title = stringResource(R.string.storage_on_this_device)
    KitRow(
        title = title,
        supporting = if (on && ui.startsAtMillis != 0L) {
            mailStartsText(ui.startsAtMillis)
        } else {
            stringResource(
                when {
                    on -> R.string.burner_mail_pauses_locked
                    ui.others == Sdk.SidecarMailOthersNone -> R.string.burner_mail_off_here_nobody_receives
                    ui.others == Sdk.SidecarMailOthersReceive -> R.string.burner_mail_off_here_other_receives
                    else -> R.string.burner_mail_off_here
                },
            )
        },
        end = if (ui.turningHere) {
            KitEnd.Busy(title)
        } else {
            KitEnd.Switch(on) { turn -> if (turn) actions.turnOnHere() else turnOff() }
        },
        enabled = ui.canTurnOnHere || ui.canTurnOffHere || ui.turningHere,
    )
}

/** In the place of that switch, where the device that has the mail can't be reached: the switch could only fail. */
@Composable
private fun ReceiveHereRow(ui: RecordsUi, ask: () -> Unit) {
    val words = stringResource(R.string.burner_mail_receive_here)
    KitRow(
        title = words,
        supporting = if (ui.hereState == Sdk.SidecarMailHereOff) stringResource(R.string.burner_mail_off_here_nobody_receives) else null,
        end = if (ui.receivingHere) KitEnd.Busy(words) else KitEnd.Go(),
        onClick = if (ui.receivingHere) null else ask,
    )
}

/** Which device began to turn the mail on. */
@Composable
internal fun unfinishedWords(left: MailUnfinished): String =
    if (left.device.isEmpty()) stringResource(R.string.burner_records_unfinished_unnamed)
    else stringResource(R.string.burner_records_unfinished, left.device)

/** What the last act came to, null for nothing to say. */
@Composable
private fun recordsNotice(ui: RecordsUi): String? = taskWords(ui.task, R.string.burner_group_write_unknown) { errorId ->
    // nothing was changed: the other device is there after all
    if (errorId == Sdk.SidecarMailErrorReceiveHere && ui.others == Sdk.SidecarMailOthersReceive) R.string.burner_mail_off_here_other_receives
    else recordsRefusal(errorId)
}

/** Why an act on the mail or its records was refused. */
@StringRes
internal fun recordsRefusal(errorId: String): Int = when (errorId) {
    Sdk.SidecarMailErrorRecordsChanged -> R.string.burner_records_changed
    Sdk.SidecarMailErrorRecordsRole -> R.string.burner_records_admin
    Sdk.SidecarMailErrorBegunElsewhere -> R.string.burner_records_unfinished_unnamed
    // for the whole network, so no device turns it on by itself
    "MAIL_TURNED_OFF" -> R.string.burner_mail_turned_off
    // nothing was done: an old sign-in changes no mail of a whole network
    Sdk.SidecarTeamErrorSignInAgain -> R.string.api_error_sign_in_again
    else -> R.string.burner_unavailable
}

@Composable
private fun domainPrompt(row: DomainRow): String = when (row.promptId) {
    Sdk.SidecarMailDomainSet -> stringResource(R.string.burner_records_ready)
    Sdk.SidecarMailDomainFix -> stringResource(R.string.burner_records_fix_count, kitCount(row.fixCount))
    Sdk.SidecarMailDomainOnDevice -> stringResource(
        R.string.burner_records_device,
        row.device.ifEmpty { stringResource(R.string.burner_provider_other_device) },
    )
    Sdk.SidecarMailDomainAskAdmin -> stringResource(R.string.burner_records_admin)
    Sdk.SidecarMailDomainChecking -> stringResource(R.string.burner_records_checking)
    Sdk.SidecarMailDomainOurs -> stringResource(R.string.burner_records_ours)
    Sdk.SidecarMailDomainRemove -> stringResource(R.string.burner_records_remove)
    else -> stringResource(R.string.burner_unavailable)
}

@Composable
private fun domainChecked(row: DomainRow): String? =
    if (row.checkedMillis == 0L) null else stringResource(R.string.burner_records_checked, pageTime(row.checkedMillis))

/** One domain: what it needs, its records, and for the person's own domain its set up and its policy. */
@Composable
private fun DomainPane(ui: RecordsUi?, page: DomainPage?, host: SidecarHostState, actions: RecordsActions, onClose: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.burner_records_empty),
        failed = stringResource(R.string.load_failed),
    )
    val said = ui?.let { recordsNotice(it) }
    val history = stringResource(R.string.burner_records_history)
    val title = stringResource(R.string.burner_records_title)
    var openKey by rememberSaveable { mutableStateOf("") }
    val busy = ui?.task?.running == true
    KitScreen(
        title = page?.domain?.key?.let { pageAddress(it) } ?: title,
        onBack = onClose,
        foot = {
            if (page?.canFix == true) {
                KitButton(
                    KitAction(stringResource(R.string.burner_records_fix), enabled = !busy, onClick = actions::openFix),
                    KitWeight.Primary,
                    fill = true,
                )
            } else if (ui?.canCheck == true) {
                KitButton(
                    KitAction(stringResource(R.string.burner_records_check), enabled = !busy, onClick = actions::checkNow),
                    KitWeight.Secondary,
                    fill = true,
                    busy = ui.checking,
                )
            }
        },
    ) {
        KitColumn {
            if (said != null) note(said, key = "said")
            read(read.shown, words, onRetry = actions::refresh) {
                if (ui == null || page == null) {
                    block("gone") { KitMessage(stringResource(R.string.burner_records_empty)) }
                    return@read
                }
                block("prompt") { KitNote(kitFacts(domainPrompt(page.domain), domainChecked(page.domain)).orEmpty()) }
                hostReview(page, actions, busy)
                setUp(page, actions, busy)
                policy(page, ui, actions, busy)
                title(title, key = "records-title")
                search("records-search:" + page.domain.key, page.canSearch, page.query, page.records.isEmpty(), actions::searchRecords)
                rows(page.records, key = { "record:" + it.key }) { record -> RecordRow(record) { openKey = record.key } }
                more(page.moreRecords, "", key = "more-records", onMore = actions::moreRecords)
                if (page.events.isNotEmpty()) {
                    title(history, key = "history")
                    rows(page.events.withIndex().toList(), key = { "event:" + it.index }) { (_, event) ->
                        KitRow(
                            title = recordPurpose(event.purposeId).first,
                            supporting = eventWords(event),
                            end = KitEnd.Value(pageTime(event.timeMillis)),
                        )
                    }
                }
            }
        }
    }
    page?.records?.firstOrNull { it.key == openKey }?.let { record -> RecordSheet(record) { openKey = "" } }
}

/** The mail host of the person's domain, to allow only after what that gives is read whole. */
private fun KitColumnScope.search(key: String, canSearch: Boolean, query: String, isEmpty: Boolean, onSearch: (String) -> Unit) {
    if (!canSearch) return
    block(key) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitListSearch(query, stringResource(R.string.burner_search_title), onSearch)
            if (query.isNotEmpty() && isEmpty) KitNote(stringResource(R.string.bot_agents_no_match))
        }
    }
}

private fun KitColumnScope.hostReview(page: DomainPage, actions: RecordsActions, busy: Boolean) {
    val host = page.host ?: return
    when (host.state) {
        Sdk.SidecarMailHostLoading -> block("host") { KitSkeleton(1) }
        Sdk.SidecarMailHostFailed -> block("host") {
            KitMessage(
                stringResource(R.string.load_failed),
                action = KitAction(stringResource(R.string.retry), onClick = actions::refresh),
                inCard = true,
            )
        }
        Sdk.SidecarMailHostReview -> block("host") {
            val known = host.disclosureId == Sdk.SidecarMailHostDisclosureWeak
            KitAttention(
                title = stringResource(R.string.burner_records_policy_allow),
                // words this build does not have are never agreed to
                body = stringResource(if (known) R.string.burner_records_policy_disclosure else R.string.burner_unavailable),
                command = host.host + "\n" + host.owner,
                actions = if (!known) {
                    emptyList()
                } else {
                    listOf(KitAction(stringResource(R.string.hotspot_proxy_allow), enabled = !busy) { actions.allowHost(host.reviewId) })
                },
            )
        }
        Sdk.SidecarMailHostApproved -> block("host") { KitNote(stringResource(R.string.burner_records_policy_allowed)) }
        else -> Unit
    }
}

private fun KitColumnScope.setUp(page: DomainPage, actions: RecordsActions, busy: Boolean) {
    if (!page.canChange) return
    if (page.needsSetUp) {
        block("set-up") {
            var delivery by remember(page.domain.key) { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                KitNote(stringResource(R.string.burner_records_delegate))
                if (page.canAddDelivery) {
                    KitGroup {
                        KitRow(
                            title = stringResource(R.string.burner_consent_mx),
                            end = KitEnd.Switch(delivery) { delivery = it },
                        )
                    }
                }
                KitButton(
                    KitAction(stringResource(R.string.burner_records_setup), enabled = !busy) {
                        actions.setUp(page.domain.key, delivery && page.canAddDelivery)
                    },
                    KitWeight.Primary,
                    fill = true,
                )
            }
        }
    } else if (page.canAddDelivery) {
        group("delivery") {
            KitRow(
                title = recordPurpose(Sdk.SidecarMailRecordDelivery).first,
                supporting = recordPurpose(Sdk.SidecarMailRecordDelivery).second,
                end = KitEnd.Act(
                    KitAction(stringResource(R.string.copy), enabled = !busy) { actions.addDelivery(page.domain.key) },
                ),
            )
        }
    }
}

/** How the domain is protected from mail that fakes it: managed, or each step approved. */
private fun KitColumnScope.policy(page: DomainPage, ui: RecordsUi, actions: RecordsActions, busy: Boolean) {
    val policy = page.policy ?: return
    block("policy") {
        var stopping by remember { mutableStateOf(false) }
        var manage by remember(page.domain.key) { mutableStateOf(false) }
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitNote(stringResource(R.string.burner_records_policy))
            if (policy.managed || policy.leaving) {
                KitGroup {
                    KitRow(
                        title = stringResource(R.string.burner_records_managed, policy.stage),
                        supporting = kitFacts(
                            if (policy.sinceMillis == 0L) null else pageTime(policy.sinceMillis),
                            holdWords(policy),
                        ),
                    )
                    if (page.canStopManaging) {
                        KitRow(
                            title = stringResource(R.string.burner_records_stop),
                            end = KitEnd.Act(KitAction(stringResource(R.string.burner_records_stop), danger = true, enabled = !busy) { stopping = true }),
                        )
                    }
                }
            } else if (page.canChange) {
                KitChoice(
                    options = listOf(
                        KitOption(
                            false,
                            stringResource(R.string.burner_records_approve),
                            stringResource(R.string.burner_records_policy_note),
                        ),
                        KitOption(
                            true,
                            stringResource(R.string.burner_records_manage),
                            stringResource(R.string.burner_records_manage_note),
                        ),
                    ),
                    selected = manage,
                    onSelect = { manage = it },
                )
                KitButton(
                    KitAction(stringResource(R.string.continue_txt), enabled = !busy) {
                        if (manage) actions.manage(page.domain.key) else actions.protect(page.domain.key)
                    },
                    KitWeight.Secondary,
                    fill = true,
                )
                if (!manage) PolicyStep(page.step, ui, actions, busy)
            }
        }
        if (stopping) {
            KitConfirm(
                title = stringResource(R.string.burner_records_stop),
                body = stringResource(R.string.burner_records_replace_cname),
                confirm = KitAction(stringResource(R.string.burner_records_stop), danger = true) {
                    stopping = false
                    actions.stopManaging(page.domain.key)
                },
                onDismiss = { stopping = false },
            )
        }
    }
}

/** The step up of the policy that the sdk suggests, once there is one: exactly what changes, approved once, and its record copied. */
@Composable
private fun PolicyStep(step: DnsPolicyStep?, ui: RecordsUi, actions: RecordsActions, busy: Boolean) {
    val copy = rememberKitCopy()
    val label = stringResource(R.string.burner_records_dmarc)
    // the button says that it copies: the value goes to the clipboard once, as the approval's answer comes
    var copies by remember { mutableStateOf(false) }
    val record = step?.record.orEmpty()
    // the card says that it was copied only once the clipboard has it
    var copied by remember(record) { mutableStateOf(false) }
    LaunchedEffect(record) {
        if (copies && record.isNotEmpty()) copy(label, record, true) { copied = true }
        copies = false
    }
    when {
        step == null -> Unit
        step.loading -> KitSkeleton(1)
        step.record.isNotEmpty() -> KitAttention(
            title = if (copied) stringResource(R.string.burner_records_guided_done) else step.current + " → " + step.next,
            command = step.owner + "\n" + step.record,
            actions = listOf(KitAction(stringResource(R.string.copy)) { copy(label, step.record, true) { copied = true } }),
        )
        step.id.isNotEmpty() -> KitAttention(
            title = step.current + " → " + step.next,
            body = stringResource(
                if (step.next == "quarantine") R.string.burner_records_guided_quarantine else R.string.burner_records_guided_reject,
            ),
            command = step.owner,
            actions = listOf(
                KitAction(
                    stringResource(R.string.burner_records_guided_approve),
                    enabled = !busy && ui.act != Sdk.SidecarMailRecordsActStep,
                ) {
                    copies = true
                    actions.copyStep(step.id)
                },
                KitAction(stringResource(R.string.not_now), onClick = actions::closeStep),
            ),
        )
    }
}

@Composable
private fun holdWords(policy: DnsPolicy): String? = when (policy.holdId) {
    Sdk.SidecarMailPolicyHoldNone -> null
    Sdk.SidecarMailPolicyHoldUnsigned ->
        stringResource(R.string.burner_records_unsigned, kitCount(policy.holdCount), pageAddress(policy.holdNetwork))
    Sdk.SidecarMailPolicyHoldReplaced -> stringResource(R.string.burner_records_replaced)
    Sdk.SidecarMailPolicyHoldChecking -> stringResource(R.string.burner_records_checking)
    else -> stringResource(R.string.burner_records_reports)
}

@Composable
private fun RecordRow(record: DnsRecord, onOpen: (() -> Unit)? = null) {
    val (name, purpose) = recordPurpose(record.purposeId)
    val end = when (record.stateId) {
        Sdk.SidecarMailRecordSet, Sdk.SidecarMailRecordNote -> KitEnd.Go(stringResource(recordState(record.stateId)))
        else -> KitEnd.Chip(stringResource(recordState(record.stateId)), if (record.stateId in wrong) KitTone.Caution else KitTone.Neutral)
    }
    KitRow(title = name, supporting = purpose, end = end, onClick = onOpen)
}

private val wrong = setOf(Sdk.SidecarMailRecordMissing, Sdk.SidecarMailRecordUnexpected)

@StringRes
private fun recordState(stateId: String): Int = when (stateId) {
    Sdk.SidecarMailRecordSet -> R.string.burner_cleanup_verified
    Sdk.SidecarMailRecordMissing -> R.string.burner_records_missing
    Sdk.SidecarMailRecordUnexpected -> R.string.burner_records_wrong
    Sdk.SidecarMailRecordChecking -> R.string.burner_records_history_pending
    Sdk.SidecarMailRecordNote -> R.string.burner_records_note
    Sdk.SidecarMailRecordUnreachable -> R.string.burner_records_history_unreachable
    else -> R.string.burner_check_failed
}

/** A record's short name and what it does: the shared words hold both, "DKIM · verifies the sender’s signature". */
@Composable
private fun recordPurpose(purposeId: String): Pair<String, String?> {
    val words = stringResource(
        when (purposeId) {
            Sdk.SidecarMailRecordEncrypted -> R.string.burner_records_encrypted
            Sdk.SidecarMailRecordSender -> R.string.burner_records_sender
            Sdk.SidecarMailRecordSigning -> R.string.burner_records_signing
            Sdk.SidecarMailRecordPolicy -> R.string.burner_records_policy
            Sdk.SidecarMailRecordSecure -> R.string.burner_records_secure
            Sdk.SidecarMailRecordReports -> R.string.burner_records_tls
            else -> R.string.burner_records_delivery
        },
    )
    return words.substringBefore(" · ") to words.substringAfter(" · ", "").ifEmpty { null }
}

@Composable
private fun eventWords(event: DnsEvent): String = when (event.actionId) {
    Sdk.SidecarMailRecordEventFixed -> stringResource(R.string.burner_records_fixed)
    Sdk.SidecarMailRecordEventManaged -> stringResource(R.string.burner_records_managed, event.stage)
    Sdk.SidecarMailRecordEventStopped -> stringResource(R.string.burner_records_stopped)
    Sdk.SidecarMailRecordEventReplaced -> stringResource(R.string.burner_records_replaced)
    Sdk.SidecarMailRecordEventHeld -> stringResource(R.string.burner_records_hold, event.stage)
    Sdk.SidecarMailRecordEventWeakened -> stringResource(R.string.burner_records_history_weakened)
    Sdk.SidecarMailRecordEventUnsigned -> stringResource(R.string.burner_records_history_bogus)
    else -> stringResource(recordState(event.actionId))
}

/** One record whole: its name, its type and its value, each exactly as it is set. */
@Composable
private fun RecordSheet(record: DnsRecord, onClose: () -> Unit) {
    KitSheet(title = recordPurpose(record.purposeId).first, onDismiss = onClose) { RecordDetail(record) }
}

@Composable
private fun RecordDetail(record: DnsRecord) {
    val copy = rememberKitCopy()
    val label = stringResource(R.string.burner_records_title)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitGroup { KitFacts(listOf(KitFact(record.type, stringResource(recordState(record.stateId))))) }
        for (value in listOf(record.owner) + record.want.lines()) {
            if (value.isBlank()) continue
            KitCode(value)
            if (record.canCopy) KitButton(KitAction(stringResource(R.string.copy)) { copy(label, value, true) }, KitWeight.Text)
        }
        if (record.have.isNotEmpty()) KitNote(stringResource(R.string.burner_records_current, record.have))
    }
}

/** B22: a key that differs is put back first, each one by itself (UI-90), and then exactly what Fix changes. */
@Composable
internal fun FixSheet(fix: RecordsFix, ui: RecordsUi, host: SidecarHostState, actions: RecordsActions) {
    val asked = rememberKitAsked(remember(fix.key, fix.changes) { fix.key?.toString() ?: fix.changes.joinToString("\n") })
    KitSheet(
        title = stringResource(R.string.burner_records_fix),
        onDismiss = actions::closeFix,
        foot = { FixFoot(fix, ui, actions, asked.read) },
        asked = asked,
    ) { FixContent(fix, host, actions) }
}

@Composable
internal fun ColumnScope.FixFoot(fix: RecordsFix, ui: RecordsUi, actions: RecordsActions, read: Boolean = true) {
    val busy = ui.task.running
    val key = fix.key
    if (key != null) {
        KitButton(
            KitAction(stringResource(R.string.burner_records_replace_button), enabled = fix.canReplace && !busy && read) { actions.replaceKey(fix.id, key.key) },
            KitWeight.Primary,
            fill = true,
            busy = busy,
        )
        KitButton(KitAction(stringResource(R.string.not_now), enabled = !busy) { actions.skipKey(fix.id, key.key) }, KitWeight.Text)
    } else if (fix.canApply) {
        KitButton(
            KitAction(stringResource(R.string.burner_records_fix), enabled = !busy && read) { actions.applyFix(fix.id) },
            KitWeight.Primary,
            fill = true,
            busy = busy && ui.act == Sdk.SidecarMailRecordsActFix,
        )
    }
}

@Composable
internal fun ColumnScope.FixContent(fix: RecordsFix, host: SidecarHostState, actions: RecordsActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        ReadPart(fix.read, host, stringResource(R.string.burner_records_ready), actions::openFix) {}
        val key = fix.key
        if (key != null) {
            if (1 < fix.keyCount) KitNote(stringResource(R.string.burner_records_key_step, count(fix.keyNumber), count(fix.keyCount)))
            KitNote(stringResource(R.string.burner_records_replace))
            RecordDetail(key)
        } else if (fix.changes.isNotEmpty()) {
            KitNote(stringResource(R.string.burner_records_only))
            for (record in fix.changes) RecordDetail(record)
        }
    }
}

/** The records to set at the domain's DNS host, or the host's own page for them, opened on a tap alone. */
@Composable
private fun CopySheet(copy: RecordsCopy, actions: RecordsActions) {
    KitSheet(
        title = stringResource(R.string.burner_consent_copy),
        onDismiss = actions::closeCopy,
        foot = {
            if (copy.applyUrl.isNotEmpty() && !copy.loading) {
                KitButton(
                    KitAction(stringResource(R.string.burner_records_provider, copy.provider.ifEmpty { copy.applyHost })) {
                        actions.openProvider(copy.applyUrl)
                    },
                    KitWeight.Primary,
                    fill = true,
                )
            } else {
                KitButton(KitAction(stringResource(R.string.burner_records_check), onClick = actions::checkNow), KitWeight.Secondary, fill = true)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
            if (copy.loading) {
                KitSkeleton(2)
            } else {
                if (copy.provider.isNotEmpty()) KitNote(stringResource(R.string.burner_consent_dns, copy.provider))
                if (copy.act == Sdk.SidecarMailRecordsActStop) KitNote(stringResource(R.string.burner_records_replace_cname))
                for (record in copy.rows) RecordDetail(record)
                KitNote(stringResource(R.string.burner_records_wait))
            }
        }
    }
}
