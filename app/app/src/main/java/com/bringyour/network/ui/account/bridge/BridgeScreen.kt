package com.bringyour.network.ui.account.bridge

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.filelinks.FileLinksPage
import com.bringyour.network.ui.account.filelinks.FileLinksViewModel
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.account.team.repoAccessHours
import com.bringyour.network.ui.account.team.teamPersonId
import com.bringyour.network.ui.account.team.teamPersonName
import com.bringyour.network.ui.account.team.teamRole
import com.bringyour.network.ui.bot.programs.workDuration
import com.bringyour.network.ui.bot.tiers.TiersOverAct
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitDotMark
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSearchAgain
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.rememberKitWindowState
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import java.util.Locale

/** What the Bridge's pages ask for. */
internal interface BridgeActions {
    fun refresh() = Unit
    fun openDevice(deviceId: String) = Unit
    fun openEveryone() = Unit
    fun openFiles() = Unit

    /** Shares with other networks: all of them, or a new one of a row's key. */
    fun openNetworkShares(targetKey: String = "") = Unit
    fun openEntry(key: String) = Unit
    fun openSignIn(entry: BridgeEntryUi) = Unit

    /** The public names of a computer's ports, and to publish [port]. */
    fun openNames(deviceId: String, port: Long? = null) = Unit
    fun searchDevices(query: String) = Unit
    fun searchEndpoints(query: String) = Unit
    fun filter(filterId: String) = Unit
    fun moreDevices() = Unit
    fun earlierDevices() = Unit
    fun moreEndpoints() = Unit
    fun earlierEndpoints() = Unit
    fun atStart(devices: Boolean, endpoints: Boolean) = Unit
    fun openDisclosure(version: Long) = Unit
    fun acknowledge(version: Long) = Unit
    fun use(entry: BridgeEntryUi, actId: String) = Unit
    fun closeUse(id: Long) = Unit
    fun hideDevice(hide: Boolean) = Unit
    fun confirmDevice() = Unit
    fun hidePort(portKey: String, hide: Boolean) = Unit
    fun labelPort(portKey: String, text: String, serviceType: String) = Unit
    fun confirmChange(id: Long) = Unit
    fun closeChange(id: Long) = Unit
    fun addRule(id: String) = Unit
    fun retryRule() = Unit
    fun accessHours(hours: Long) = Unit
    fun askAccess(reason: String) = Unit
    fun cancelAccess() = Unit
    fun makeEnclave(version: Long) = Unit
    fun cancelEnclave() = Unit
    fun stopEnclave(enclave: BridgeEnclaveUi) = Unit
    fun confirmStop(id: String) = Unit
    fun cancelStop(id: String) = Unit
    fun deleteEnclave(enclave: BridgeEnclaveUi) = Unit
    fun confirmDelete(id: String) = Unit
    fun cancelDelete(id: String) = Unit

    /** Asks for the way of [key]: the enclave is asked what it means, and then the person. */
    fun chooseInternet(enclave: BridgeEnclaveUi, key: String) = Unit
    fun confirmInternet(id: String) = Unit
    fun cancelInternet(id: String) = Unit

    /** On is asked first, off happens at once. */
    fun setProviderKeys(enclave: BridgeEnclaveUi, on: Boolean) = Unit
    fun confirmProviderKeys(id: String) = Unit
    fun cancelProviderKeys(id: String) = Unit
    fun openHarness(row: BridgeHarnessUi) = Unit

    /** A message to support, which the person writes and sends. */
    fun openSupport() = Unit
}

/** The Bridge: its devices, and beside them what one of them offers, or everyone. */
@Composable
internal fun BridgeScreen(
    viewModel: BridgeViewModel,
    onBack: () -> Unit,
    // a harness of the open device, in Bot
    onHarness: (row: BridgeHarnessUi, device: BridgeDeviceUi?) -> Unit,
    // T3, with a string resource that says why one tap wasn't enough, or 0
    onNewEnclave: (why: Int) -> Unit,
    onNetworkShares: (targetKey: String) -> Unit,
    openApprovals: () -> Unit,
    openDomains: () -> Unit,
    openSupport: () -> Unit,
    files: FileLinksViewModel = hiltViewModel(),
) {
    val ui = viewModel.bridge.shown()
    LaunchedEffect(viewModel.bridge.holder) { viewModel.bridgeOpened() }
    LaunchedEffect(ui) { if (ui != null) viewModel.endpointsRead(ui.endpointsOpen, ui.endpointsDeviceKey) }
    val host = viewModel.hostState.now()
    val openHarness by rememberUpdatedState { row: BridgeHarnessUi -> onHarness(row, ui?.device) }
    val openShares by rememberUpdatedState(onNetworkShares)
    val toSupport by rememberUpdatedState(openSupport)
    val actions = remember(viewModel) {
        bridgeActions(viewModel, onHarness = { openHarness(it) }, onNetworkShares = { openShares(it) }, onSupport = { toSupport() })
    }
    val place = viewModel.places.last()
    val back: () -> Unit = { if (!viewModel.back()) onBack() }
    BackHandler(enabled = 1 < viewModel.places.size, onBack = back)
    KitPanes(
        detail = if (place == BridgePlace.Devices) null else {
            {
                when (place) {
                    BridgePlace.Devices -> Unit
                    BridgePlace.Endpoints -> BridgeEndpointsFrame(ui, host, actions, back)
                    BridgePlace.Entry -> BridgeEntryFrame(ui, host, actions, back)
                    BridgePlace.SignIn -> viewModel.signIn?.let { BridgeSignInScreen(it, host, back) }
                    BridgePlace.Files -> FileLinksPage(files, back)
                    BridgePlace.Names -> viewModel.names?.let { PublishNamesScreen(it, viewModel.namesPort, host, openApprovals, openDomains, back) }
                }
            }
        },
        onCloseDetail = { viewModel.back() },
    ) {
        BridgeDevicesFrame(ui, host, actions, onBack, viewModel.directLinks.shown(), onDirectLinks = viewModel::setDirectLinks)
    }
    val new = ui?.newEnclave
    LaunchedEffect(new?.openForm) { if (new != null && viewModel.takesForm(new.openForm)) onNewEnclave(enclaveFormWhy(new.whyFormId)) }
    if (new?.needsTiers == true) TiersOverAct(onNotNow = actions::cancelEnclave)
    ui?.enclave?.let {
        BridgeStopEnclave(it, onConfirm = { actions.confirmStop(it.id) }, onCancel = { actions.cancelStop(it.id) })
        BridgeDeleteEnclave(it, onConfirm = { actions.confirmDelete(it.id) }, onCancel = { actions.cancelDelete(it.id) })
        BridgeInternetConfirm(it.internet, onConfirm = { actions.confirmInternet(it.id) }, onCancel = { actions.cancelInternet(it.id) })
        BridgeProviderKeysConfirm(it.providerKeys, onConfirm = { actions.confirmProviderKeys(it.id) }, onCancel = { actions.cancelProviderKeys(it.id) })
    }
    if (ui != null) BridgeUse(ui.use, actions)
    if (ui != null) BridgeChange(ui, actions)
}

private fun bridgeActions(
    viewModel: BridgeViewModel,
    onHarness: (BridgeHarnessUi) -> Unit,
    onNetworkShares: (String) -> Unit,
    onSupport: () -> Unit,
) = object : BridgeActions {
    private val controller get() = viewModel.bridge.controller

    override fun refresh() {
        controller?.refresh()
    }

    override fun openSupport() = onSupport()
    override fun openDevice(deviceId: String) = viewModel.openDevice(deviceId)
    override fun openEveryone() = viewModel.openEveryone()
    override fun openFiles() = viewModel.openFiles()
    override fun openNetworkShares(targetKey: String) = onNetworkShares(targetKey)
    override fun openEntry(key: String) = viewModel.openEntry(key)
    override fun openSignIn(entry: BridgeEntryUi) = viewModel.openSignIn(entry)
    override fun openNames(deviceId: String, port: Long?) = viewModel.openNames(deviceId, port)

    override fun searchDevices(query: String) {
        controller?.setDevicesQuery(query)
    }

    override fun searchEndpoints(query: String) {
        controller?.setQuery(query)
    }

    override fun filter(filterId: String) {
        controller?.openEndpoints(filterId)
    }

    override fun moreDevices() {
        controller?.loadMoreDevices()
    }

    override fun earlierDevices() {
        controller?.loadEarlierDevices()
    }

    override fun moreEndpoints() {
        controller?.loadMoreEndpoints()
    }

    override fun earlierEndpoints() {
        controller?.loadEarlierEndpoints()
    }

    override fun atStart(devices: Boolean, endpoints: Boolean) {
        controller?.setAtStart(devices, endpoints)
    }

    override fun openDisclosure(version: Long) {
        controller?.openDisclosure(version)
    }

    override fun acknowledge(version: Long) {
        controller?.acknowledgeDisclosure(version)
    }

    override fun use(entry: BridgeEntryUi, actId: String) {
        controller?.useEntry(entry.key, entry.version, actId)
    }

    override fun closeUse(id: Long) {
        controller?.closeUse(id)
    }

    override fun hideDevice(hide: Boolean) {
        controller?.setDeviceHidden(hide)
    }

    override fun confirmDevice() {
        controller?.confirmDevice()
    }

    override fun hidePort(portKey: String, hide: Boolean) {
        controller?.setPortHidden(portKey, hide)
    }

    override fun labelPort(portKey: String, text: String, serviceType: String) {
        controller?.setPortLabel(portKey, text, serviceType)
    }

    override fun confirmChange(id: Long) {
        controller?.confirmChange(id)
    }

    override fun closeChange(id: Long) {
        controller?.closeChange(id)
    }

    override fun addRule(id: String) {
        controller?.addRule(id)
    }

    override fun accessHours(hours: Long) {
        controller?.setAccessHours(hours)
    }

    override fun askAccess(reason: String) {
        controller?.askAccess(reason)
    }

    override fun cancelAccess() {
        controller?.cancelAccess()
    }

    override fun retryRule() {
        controller?.retryRule()
    }

    override fun makeEnclave(version: Long) {
        controller?.makeEnclave(version)
    }

    override fun cancelEnclave() {
        controller?.cancelEnclave()
    }

    override fun stopEnclave(enclave: BridgeEnclaveUi) {
        controller?.stopEnclave(enclave.id, enclave.version)
    }

    override fun confirmStop(id: String) {
        controller?.confirmStopEnclave(id)
    }

    override fun cancelStop(id: String) {
        controller?.cancelStopEnclave(id)
    }

    override fun deleteEnclave(enclave: BridgeEnclaveUi) {
        controller?.deleteEnclave(enclave.id, enclave.version)
    }

    override fun confirmDelete(id: String) {
        controller?.confirmDeleteEnclave(id)
    }

    override fun cancelDelete(id: String) {
        controller?.cancelDeleteEnclave(id)
    }

    override fun chooseInternet(enclave: BridgeEnclaveUi, key: String) {
        controller?.chooseEnclaveInternet(enclave.id, enclave.version, key)
    }

    override fun confirmInternet(id: String) {
        controller?.confirmEnclaveInternet(id)
    }

    override fun cancelInternet(id: String) {
        controller?.cancelEnclaveInternet(id)
    }

    override fun setProviderKeys(enclave: BridgeEnclaveUi, on: Boolean) {
        controller?.setEnclaveProviderKeys(enclave.id, enclave.version, on)
    }

    override fun confirmProviderKeys(id: String) {
        controller?.confirmEnclaveProviderKeys(id)
    }

    override fun cancelProviderKeys(id: String) {
        controller?.cancelEnclaveProviderKeys(id)
    }

    override fun openHarness(row: BridgeHarnessUi) = onHarness(row)
}

@Composable
private fun bridgeWords(ui: BridgeUi?, host: SidecarHostState) = pageWords(
    read = ui?.read ?: pageReadOf(host),
    host = host,
    empty = stringResource(R.string.bridge_no_devices),
    failed = stringResource(R.string.bridge_list_unavailable),
)

private val noDevices = KitWindow<BridgeDeviceUi>(emptyList(), KitNewest.First)
private val noEntries = KitWindow<BridgeEntryUi>(emptyList(), KitNewest.First)

/** BR1 in its frame: the network, each of its devices with what is on it, and a new enclave under them. */
@Composable
internal fun BridgeDevicesFrame(
    ui: BridgeUi?,
    host: SidecarHostState,
    actions: BridgeActions,
    onBack: () -> Unit,
    direct: DirectLinksUi? = null,
    onDirectLinks: (Boolean) -> Unit = {},
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = bridgeWords(ui, host)
    val everyone = stringResource(R.string.bridge_endpoints)
    val ownOnly = stringResource(R.string.bridge_own_only)
    val incomplete = stringResource(R.string.bridge_list_truncated)
    val files = stringResource(R.string.filelink_title)
    val networks = stringResource(R.string.netshare_title)
    var disclosing by rememberSaveable { mutableStateOf(false) }
    val new = ui?.newEnclave
    val list = rememberKitWindowState()
    // the row that a tap made is brought into view once
    var madeShown by rememberSaveable { mutableStateOf("") }
    val made = new?.madeKey.orEmpty()
    val listed = made.isNotEmpty() && made != madeShown && ui?.devices?.rows.orEmpty().any { it.key == made }
    LaunchedEffect(made, listed) {
        if (!listed) return@LaunchedEffect
        madeShown = made
        list.show(made)
    }
    val links = directLinksShown(direct, onDirectLinks)
    KitScreen(
        title = stringResource(R.string.account_bridge),
        onBack = onBack,
        foot = if (new == null) null else ({ BridgeNewEnclave(new, onMake = actions::makeEnclave, onCancel = actions::cancelEnclave) }),
    ) {
        KitWindowList(
            window = ui?.devices ?: noDevices,
            state = list,
            failed = words.failed,
            onOlder = actions::moreDevices,
            onNewer = actions::earlierDevices,
            onFollowing = { actions.atStart(it, true) },
            head = {
                if (ui != null) {
                    live(ui.live, onOpen = { disclosing = true }, onRetry = actions::refresh)
                    if (ui.showDeviceSearch) block("search") { BridgeSearch(ui.devicesQuery, R.string.bridge_search_devices, onSearch = actions::searchDevices) }
                }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                    if (ui == null) return@read
                    group("network") {
                        KitRow(
                            title = everyone,
                            supporting = kitFacts(ui.networkName, ui.block.takeIf { it.isNotEmpty() }?.let(::pageAddress)),
                            end = KitEnd.Go(kitCount(ui.endpointCount)),
                            onClick = actions::openEveryone,
                        )
                    }
                    if (ui.ownListsOnly) note(ownOnly, key = "own-only")
                    if (ui.subnetsIncomplete) note(incomplete, key = "incomplete")
                    group("sharing") {
                        KitRow(files, end = KitEnd.Go(), onClick = actions::openFiles)
                        KitRow(networks, end = KitEnd.Go(), onClick = { actions.openNetworkShares() })
                    }
                }
            },
            tail = { directLinks(links) },
        ) { device ->
            val enclave = bridgeEnclaveState(device.enclaveStateId)
            KitRow(
                title = device.shownName(),
                pill = tierPill(device.tierId),
                supporting = listOfNotNull(device.facts(), device.runningApps()).joinToString("\n").ifEmpty { null },
                end = when {
                    enclave != null -> KitEnd.Go(enclave.first, enclave.second)
                    device.enclaveStateId.isNotEmpty() -> KitEnd.Go()
                    else -> KitEnd.Go(bridgeStatus(device.statusId)?.let { stringResource(it) } ?: kitCount(device.offerCount))
                },
                onClick = { actions.openDevice(device.key) },
            )
        }
    }
    val live = ui?.live
    if (disclosing && live?.disclosure != null && live.stateId == Sdk.SidecarBridgeLiveReview) {
        BridgeDisclosureSheet(live, live.disclosure, actions, onDismiss = { disclosing = false })
    } else if (disclosing && live != null) {
        LaunchedEffect(live.stateId) { disclosing = false }
    }
}

// Nothing while the page follows the network, which is how it should be.
private fun KitColumnScope.live(live: BridgeLiveUi, onOpen: () -> Unit, onRetry: () -> Unit) {
    when (live.stateId) {
        Sdk.SidecarBridgeLiveReview -> block("live") {
            KitAttention(
                title = stringResource(R.string.bridge_not_live),
                body = stringResource(R.string.bridge_not_live_you),
                actions = listOf(KitAction(stringResource(R.string.other_device_review), onClick = onOpen)),
            )
        }
        Sdk.SidecarBridgeLiveNetwork -> group("live") {
            KitRow(
                stringResource(R.string.bridge_not_live),
                supporting = stringResource(R.string.bridge_not_live_admin),
                leading = { KitDotMark(KitDot.Waiting) },
            )
        }
        Sdk.SidecarBridgeLiveUnknown -> group("live") {
            KitRow(
                stringResource(R.string.bridge_not_live),
                supporting = stringResource(R.string.bridge_publish_unavailable),
                end = KitEnd.Act(KitAction(stringResource(R.string.retry), onClick = onRetry)),
            )
        }
    }
}

/** The whole text that is asked before this device tells the others what it offers. */
@Composable
private fun BridgeDisclosureSheet(live: BridgeLiveUi, text: BridgeDisclosureUi, actions: BridgeActions, onDismiss: () -> Unit) {
    // the person has all of it open, which the acknowledgment rests on
    LaunchedEffect(text.version) { actions.openDisclosure(text.version) }
    val asked = rememberKitAsked(remember(text) { (listOf(text.label, text.asks, text.summary) + text.exposed + text.private).joinToString("\n") })
    KitSheet(
        title = stringResource(R.string.bridge_share_list),
        onDismiss = onDismiss,
        asked = asked,
        foot = {
            if (live.failed) KitNote(stringResource(R.string.bridge_publish_unavailable), Modifier.padding(bottom = KitSpace.s))
            KitButtonPair(
                secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onDismiss), KitWeight.Secondary, fill = true) },
                primary = {
                    KitButton(
                        KitAction(
                            stringResource(R.string.bot_run_understand),
                            enabled = live.canAcknowledge && asked.read,
                            onClick = { actions.acknowledge(text.version) },
                        ),
                        KitWeight.Primary,
                        fill = true,
                        busy = live.working,
                    )
                },
            )
        },
    ) {
        if (text.label.isNotEmpty()) KitNote(text.label)
        KitNote(text.asks)
        KitNote(text.summary)
        BridgeDisclosed(R.string.bot_run_exposed, text.exposed)
        BridgeDisclosed(R.string.bot_run_private, text.private)
    }
}

@Composable
private fun ColumnScope.BridgeDisclosed(@StringRes title: Int, lines: List<String>) {
    if (lines.isEmpty()) return
    KitFacts(listOf(KitFact(stringResource(title), lines.joinToString("\n"))))
}

@Composable
private fun BridgeSearch(query: String, @StringRes label: Int, deviceId: String? = null, onSearch: (String) -> Unit) {
    // another device's endpoints start with an empty search
    var typed by rememberSaveable(deviceId, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(query)) }
    KitSearchAgain(query, { typed.text }, onSearch)
    KitSearch(
        value = typed,
        onChange = {
            typed = it
            onSearch(it.text)
        },
        label = stringResource(label),
    )
}

/** What a device offers (BR2), or everyone (BR3), by kind. */
@Composable
internal fun BridgeEndpointsFrame(ui: BridgeUi?, host: SidecarHostState, actions: BridgeActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = bridgeWords(ui, host)
    val device = ui?.device
    val sections = bridgeSections()
    // the connected harness whose sessions are over the page
    var opened by rememberSaveable(device?.key) { mutableStateOf("") }
    // the ways to the internet of its enclave are over the page
    var ways by rememberSaveable(device?.key) { mutableStateOf(false) }
    val none = stringResource(if (ui?.filterId.orEmpty().isEmpty() && ui?.query.orEmpty().isEmpty()) R.string.bridge_no_endpoints else R.string.bridge_no_matching)
    val truncated = stringResource(R.string.bridge_list_truncated)
    val harnesses = stringResource(R.string.bot_harnesses_title)
    val enclave = stringResource(R.string.bridge_enclave)
    val using = ui?.use?.stateId == Sdk.SidecarBridgeStepWorking
    val names = stringResource(R.string.publish_name_title)
    val noNames = stringResource(R.string.publish_name_enclave_stopped)
    val updated = device?.updatedMillis?.takeIf { 0 < it }?.let { stringResource(R.string.widget_updated_ago, pageTime(it)) }
    val share = device?.let { shown -> KitAction(stringResource(R.string.netshare_share_this)) { actions.openNetworkShares(shown.key) } }
    KitScreen(title = device?.shownName() ?: stringResource(R.string.bridge_endpoints), onBack = onBack, overflow = listOfNotNull(share)) {
        KitWindowList(
            window = ui?.endpoints ?: noEntries,
            failed = words.failed,
            onOlder = actions::moreEndpoints,
            onNewer = actions::earlierEndpoints,
            onFollowing = { actions.atStart(true, it) },
            groupTitle = { sections[it].orEmpty() },
            head = {
                if (ui?.showEndpointSearch == true) {
                    block("search") { BridgeSearch(ui.query, R.string.bridge_search_endpoints, device?.key, actions::searchEndpoints) }
                }
                if (ui != null && device == null && 1 < ui.filters.size) block("filters") { BridgeFilters(ui, sections, actions) }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                    if (ui == null) return@read
                    if (device != null) group("device") { KitFacts(device.details()) }
                    if (updated != null) note(updated, key = "updated")
                    ui.enclave?.let { shown ->
                        enclave(
                            enclave, shown, { actions.stopEnclave(shown) }, { actions.deleteEnclave(shown) }, actions::openSupport,
                            onInternet = { ways = true }, onProviderKeys = { actions.setProviderKeys(shown, it) },
                        )
                    }
                    harnesses(harnesses, ui.harnesses) { row -> if (row.openId == Sdk.SidecarBridgeOpenSessions) opened = row.key else actions.openHarness(row) }
                    ui.local?.let { local(it, actions) }
                    device?.let { names(it, names, noNames, actions) }
                    if (device?.truncated == true) note(truncated, key = "truncated")
                    if (ui.endpointsEmpty) note(none, key = "none")
                }
            },
        ) { entry ->
            KitRow(
                title = entry.shownName(),
                supporting = kitFacts(
                    if (device == null) entry.deviceName.ifEmpty { null } else null,
                    bridgeBadge(entry.badgeId)?.let { stringResource(it) },
                    entry.kindWords(),
                    entry.description,
                ),
                // what a person comes for; the page has the rest
                end = if (!entry.canCopy) KitEnd.Go() else {
                    KitEnd.Act(KitAction(stringResource(R.string.copy), enabled = !using, onClick = { actions.use(entry, Sdk.SidecarBridgeUseCopy) }))
                },
                onClick = { actions.openEntry(entry.key) },
            )
        }
    }
    ui?.enclave?.let { shown ->
        val internet = shown.internet?.takeIf { it.canChange }
        // one that can be changed again later doesn't open it by itself
        LaunchedEffect(internet == null) { if (internet == null) ways = false }
        if (ways && internet != null) {
            BridgeInternetSheet(
                internet,
                onChoose = {
                    ways = false
                    actions.chooseInternet(shown, it)
                },
                onClose = { ways = false },
            )
        }
    }
    // while the page is read there is nothing yet that a harness could be missing from
    if (ui != null && read.shown.body == KitBody.Content) BridgeSessions(opened, ui.harnesses, actions::openHarness) { opened = "" }
}

@Composable
private fun BridgeFilters(ui: BridgeUi, sections: Map<String, String>, actions: BridgeActions) {
    val all = stringResource(R.string.burner_all)
    val blocked = stringResource(R.string.blocked)
    KitChoice(
        options = listOf(KitOption("", all)) + ui.filters.map {
            KitOption(it.id, kitFacts(if (it.id == Sdk.SidecarBridgeFilterBlocked) blocked else sections[it.id], kitCount(it.count)).orEmpty())
        },
        selected = ui.filterId,
        onSelect = actions::filter,
    )
}

// The public names of its ports: an enclave has none while it isn't running, and of a device that isn't the person's own computer there is no word.
private fun KitColumnScope.names(device: BridgeDeviceUi, title: String, none: String, actions: BridgeActions) {
    when (device.publishNameId) {
        Sdk.SidecarBridgePublishNameCan -> group("names") { KitRow(title, end = KitEnd.Go(), onClick = { actions.openNames(device.key) }) }
        // the row that opens them, which can't be used: a screen reader hears that too
        Sdk.SidecarBridgePublishNameEnclave -> group("names") { KitRow(title, supporting = none, enabled = false, onClick = { actions.openNames(device.key) }) }
    }
}

// What this device tells the others of itself, and the ports it keeps to itself.
private fun KitColumnScope.local(local: BridgeLocalUi, actions: BridgeActions) {
    if (local.unconfirmed) {
        block("confirm") {
            KitAttention(
                title = stringResource(R.string.bridge_confirm_ports),
                body = kitFacts(*local.ports.filter { !it.hidden }.map { it.shownPort() }.toTypedArray()),
                actions = listOf(KitAction(stringResource(R.string.bridge_confirm), onClick = actions::confirmDevice)),
            )
        }
    }
    group("local") {
        KitRow(
            title = stringResource(R.string.bridge_visible),
            supporting = stringResource(R.string.bridge_all_endpoints),
            end = KitEnd.Switch(!local.hidden) { actions.hideDevice(!it) },
        )
        if (!local.hidden) {
            local.ports.filter { it.hidden }.forEach { port ->
                KitRow(
                    title = port.shownPort(),
                    supporting = port.label.ifEmpty { port.description },
                    end = KitEnd.Act(KitAction(stringResource(R.string.burner_category_show), onClick = { actions.hidePort(port.key, false) })),
                )
            }
        }
    }
}

/** One endpoint, and for a blocked one what would open it (BR4). */
@Composable
internal fun BridgeEntryFrame(ui: BridgeUi?, host: SidecarHostState, actions: BridgeActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = bridgeWords(ui, host)
    val entry = ui?.entry
    val gone = stringResource(R.string.bridge_no_matching)
    val uncertain = stringResource(R.string.bridge_address_uncertain)
    val ruleTitle = stringResource(R.string.bridge_rule_title)
    val ruleWords = words.copy(failed = stringResource(R.string.bridge_rule_unread))
    var labelling by remember(entry?.key) { mutableStateOf(false) }
    val port = ui?.local?.takeIf { entry != null && it.deviceId == entry.deviceId }
        ?.ports?.firstOrNull { it.port == entry?.port && it.protoId == entry.protoId && !it.hidden }
    val using = ui?.use?.stateId == Sdk.SidecarBridgeStepWorking
    // the rule this person may add, or that is being added
    val addable = ui?.rule?.takeIf { it.canAdd || it.stepId == Sdk.SidecarBridgeStepWorking }
    val access = ui?.access
    // the person's own words to those who decide, kept while the endpoint is the same
    var reason by rememberSaveable(entry?.key, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val ask = access?.takeIf { it.canAsk }
    val accessTitle = stringResource(R.string.bridge_access_title)
    val locale = LocalConfiguration.current.locales[0]
    KitScreen(
        title = entry?.shownName() ?: stringResource(R.string.bridge_endpoints),
        onBack = onBack,
        overflow = listOfNotNull(entry?.let { shown -> KitAction(stringResource(R.string.netshare_share_this)) { actions.openNetworkShares(shown.key) } }),
        foot = if (entry == null || !entry.canCopy && !entry.canOpen && addable == null && ask == null) null else {
            { BridgeEntryFoot(entry, addable, using, actions, ask) { actions.askAccess(reason.text) } }
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                if (entry == null) {
                    note(gone, key = "gone")
                    return@read
                }
                group("entry") { KitFacts(entry.details()) }
                if (entry.addressUncertain) note(uncertain, key = "uncertain")
                if (entry.canSignIn) {
                    group("sign-in") {
                        KitRow(
                            title = stringResource(R.string.bridge_visitor_sign_in),
                            end = KitEnd.Go(bridgeAudience(entry.audienceId)?.let { stringResource(it) }),
                            onClick = { actions.openSignIn(entry) },
                        )
                    }
                }
                if (port != null || entry.canPublishName) {
                    group("port") {
                        if (port != null) {
                            KitRow(
                                title = stringResource(R.string.bridge_port_label),
                                end = KitEnd.Go(port.label.ifEmpty { null }),
                                onClick = { labelling = true },
                            )
                        }
                        if (entry.canPublishName) {
                            KitRow(
                                title = stringResource(R.string.publish_name_give),
                                end = KitEnd.Go(),
                                onClick = { actions.openNames(entry.deviceId, entry.port) },
                            )
                        }
                        if (port != null) {
                            KitRow(
                                title = stringResource(R.string.bridge_visible),
                                end = KitEnd.Switch(true) { if (!it) actions.hidePort(port.key, true) },
                            )
                        }
                    }
                }
                ui.rule?.let { rule(entry, it, ruleTitle, ruleWords, actions, asks = access != null) }
                access?.let { access(it, accessTitle, ruleWords, locale, reason, { text -> reason = text }, actions) }
            }
        }
    }
    if (labelling && port != null) {
        BridgeLabelSheet(port, onSave = { text, type ->
            labelling = false
            actions.labelPort(port.key, text, type)
        }, onDismiss = { labelling = false })
    }
}

/** Copy and Open, or for a blocked one that this person may open up, Copy and the [rule] that does it. */
@Composable
private fun BridgeEntryFoot(
    entry: BridgeEntryUi,
    rule: BridgeRuleUi?,
    using: Boolean,
    actions: BridgeActions,
    // the request that can be made, where the rule is not the person's to add
    ask: BridgeAccessUi?,
    onAsk: () -> Unit,
) {
    val copy = KitAction(stringResource(R.string.copy), enabled = !using, onClick = { actions.use(entry, Sdk.SidecarBridgeUseCopy) })
    if (rule == null && ask != null) {
        val request = KitAction(stringResource(R.string.bridge_access_ask), onClick = onAsk)
        val asking = ask.stepId == Sdk.SidecarBridgeStepWorking
        if (!entry.canCopy) return KitButton(request, KitWeight.Primary, fill = true, busy = asking)
        return KitButtonPair(
            secondary = { KitButton(copy, KitWeight.Secondary, fill = true) },
            primary = { KitButton(request, KitWeight.Primary, fill = true, busy = asking) },
        )
    }
    if (rule != null) {
        val add = KitAction(stringResource(R.string.bridge_rule_add), onClick = { actions.addRule(rule.id) })
        val adding = rule.stepId == Sdk.SidecarBridgeStepWorking
        if (!entry.canCopy) return KitButton(add, KitWeight.Primary, fill = true, busy = adding)
        return KitButtonPair(
            secondary = { KitButton(copy, KitWeight.Secondary, fill = true) },
            primary = { KitButton(add, KitWeight.Primary, fill = true, busy = adding) },
        )
    }
    if (!entry.canOpen) return KitButton(copy, KitWeight.Primary, fill = true)
    val open = KitAction(stringResource(R.string.widget_open), enabled = !using, onClick = { actions.use(entry, Sdk.SidecarBridgeUseOpen) })
    if (!entry.canCopy) return KitButton(open, KitWeight.Primary, fill = true)
    KitButtonPair(
        secondary = { KitButton(copy, KitWeight.Secondary, fill = true) },
        primary = { KitButton(open, KitWeight.Primary, fill = true) },
    )
}

// The one rule that would open a blocked endpoint, and whom else it lets in. Adding it is at the foot.
private fun KitColumnScope.rule(entry: BridgeEntryUi, rule: BridgeRuleUi, heading: String, words: KitReadWords, actions: BridgeActions, asks: Boolean) {
    title(heading, key = "rule-title")
    read(rule.read.shown, words, onRetry = actions::retryRule, key = "rule", skeletonRows = 1, inCard = true) {
        group("rule") {
            if (rule.unplannedId.isNotEmpty() || rule.id.isEmpty()) {
                KitRow(
                    stringResource(R.string.bridge_rule_none),
                    supporting = rule.fix.ifEmpty { entry.rule }.takeIf { it.isNotEmpty() }?.let(::pageAddress),
                )
                return@group
            }
            KitRow(title = pageAddress(rule.rule), titleStyle = KitType.code)
            KitFacts(
                listOf(
                    KitFact(stringResource(R.string.bridge_own_device), kitCount(rule.ownCount)),
                    KitFact(stringResource(R.string.bridge_member_device), kitCount(rule.memberCount)),
                    KitFact(stringResource(R.string.bridge_tagged_device), kitCount(rule.taggedCount)),
                ),
            )
        }
    }
    val said = when {
        rule.stepId == Sdk.SidecarBridgeRuleAdded -> R.string.bridge_rule_added
        rule.stepId == Sdk.SidecarBridgeRuleChanged -> R.string.team_error_changed
        rule.stepId == Sdk.SidecarBridgeRuleMayNotEdit -> R.string.team_reason_role
        rule.stepId == Sdk.SidecarBridgeStepFailed -> R.string.product_updates_email_outcome_unknown
        // with a way to ask under it, nothing says that there is none
        !asks && rule.read.shown.body == KitBody.Content && rule.id.isNotEmpty() && !rule.canAdd && rule.stepId.isEmpty() ->
            if (entry.canAskAccess) R.string.bridge_request_unavailable else R.string.team_reason_role
        else -> null
    }
    if (said != null) block("rule-said") { KitNote(stringResource(said)) }
}

// Asking for access to a blocked endpoint: who decides, for how long, and where the request stands. The button is at the foot.
private fun KitColumnScope.access(
    access: BridgeAccessUi,
    heading: String,
    words: KitReadWords,
    locale: Locale,
    reason: TextFieldValue,
    onReason: (TextFieldValue) -> Unit,
    actions: BridgeActions,
) {
    title(heading, key = "access-title")
    read(access.read.shown, words, onRetry = actions::retryRule, key = "access", skeletonRows = 2, inCard = true) {
        if (access.deciders.isNotEmpty() || access.roleIds.isNotEmpty()) {
            block("access-deciders") { BridgeDeciders(access) }
        }
        // a choice only while it can be asked; a request that stands says its own times
        if (access.canAsk) {
            block("access-for") { BridgeAccessFor(access, locale, actions::accessHours) }
            block("access-reason") {
                URTextInput(value = reason, onValueChange = onReason, label = stringResource(R.string.bridge_access_reason))
            }
        }
        if (access.stateId.isNotEmpty() || access.stepId.isNotEmpty()) {
            block("access-state") { BridgeAccessState(access, actions) }
        }
    }
}

/** Who decides, said before the button. Their addresses are their own text. */
@Composable
private fun BridgeDeciders(access: BridgeAccessUi) {
    KitGroup {
        KitRow(stringResource(R.string.bridge_access_deciders), titleStyle = KitType.detail)
        access.deciders.forEach { decider ->
            KitRow(
                title = teamPersonName(decider.name),
                modifier = Modifier.semantics { isSensitiveData = true },
                supporting = kitFacts(
                    if (decider.you) stringResource(R.string.team_people_you) else null,
                    when (decider.forId) {
                        Sdk.SidecarBridgeAccessForOwner -> stringResource(R.string.bridge_access_owner)
                        Sdk.SidecarBridgeAccessForSponsor -> stringResource(R.string.bridge_access_sponsor)
                        else -> null
                    },
                    teamPersonId(decider.name, decider.memberId),
                ),
            )
        }
        access.roleIds.forEach { role -> KitRow(stringResource(R.string.bridge_access_role, stringResource(teamRole(role)))) }
        val more = access.deciderCount - access.deciders.size
        if (0 < more) KitRow(stringResource(R.string.bridge_access_more, more.toInt()))
        if (1 < access.count) KitRow(pluralStringResource(R.plurals.bridge_access_count, access.count.toInt(), access.count.toInt()), titleLines = KIT_WHOLE)
        if (access.adminToo) KitRow(stringResource(R.string.bridge_access_admin_too), titleLines = KIT_WHOLE)
    }
}

@Composable
private fun BridgeAccessFor(access: BridgeAccessUi, locale: Locale, onHours: (Long) -> Unit) {
    val working = access.stepId == Sdk.SidecarBridgeStepWorking
    KitGroup {
        KitRow(stringResource(R.string.bridge_access_for), titleStyle = KitType.detail)
        if (access.hourChoices.isEmpty()) {
            KitRow(workDuration(access.forMillis / 1000, locale))
        } else {
            access.hourChoices.forEach { hours ->
                val words = repoAccessHours(hours) ?: return@forEach
                KitRow(stringResource(words), end = KitEnd.Choice(access.hours == hours), enabled = !working, onClick = { onHours(hours) })
            }
        }
    }
}

/** Where the request stands, and why the last press did nothing. */
@Composable
private fun BridgeAccessState(access: BridgeAccessUi, actions: BridgeActions) {
    val state = when (access.stateId) {
        Sdk.SidecarBridgeAccessWaiting ->
            if (access.askedMillis == 0L) stringResource(R.string.other_device_pending)
            else stringResource(R.string.bridge_access_waiting, pageDate(access.askedMillis, time = true))
        Sdk.SidecarBridgeAccessApproved -> stringResource(R.string.bridge_access_approved)
        Sdk.SidecarBridgeAccessGranted ->
            if (access.untilMillis == 0L) null else stringResource(R.string.bridge_access_granted, pageDate(access.untilMillis, time = true))
        Sdk.SidecarBridgeAccessRefused ->
            if (access.againMillis == 0L) stringResource(R.string.bridge_access_refused_plain)
            else stringResource(R.string.bridge_access_refused, pageDate(access.againMillis, time = true))
        Sdk.SidecarBridgeAccessNoRule -> stringResource(R.string.bridge_access_no_rule)
        else -> null
    }
    val step = when (access.stepId) {
        Sdk.SidecarBridgeAccessChanged -> stringResource(R.string.bridge_access_changed)
        Sdk.SidecarBridgeAccessTooMany -> stringResource(R.string.bridge_access_too_many)
        Sdk.SidecarBridgeStepFailed -> stringResource(R.string.bridge_access_failed)
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        state?.let { KitNote(it) }
        step?.let { KitNote(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (access.canCancel) {
            val working = access.stepId == Sdk.SidecarBridgeStepWorking
            KitButton(KitAction(stringResource(R.string.bridge_access_cancel), enabled = !working, onClick = actions::cancelAccess), KitWeight.Text)
        }
    }
}

@Composable
private fun BridgeLabelSheet(port: BridgePortUi, onSave: (text: String, serviceType: String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(TextFieldValue(port.label)) }
    var type by remember { mutableStateOf(TextFieldValue()) }
    KitSheet(
        title = stringResource(R.string.bridge_port_label),
        onDismiss = onDismiss,
        foot = {
            KitButtonPair(
                secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onDismiss), KitWeight.Secondary, fill = true) },
                primary = {
                    KitButton(
                        KitAction(
                            stringResource(R.string.save),
                            // a type names what the label describes
                            enabled = type.text.isBlank() || text.text.isNotBlank() && type.text.trim().none { it.isWhitespace() },
                            onClick = { onSave(text.text, type.text) },
                        ),
                        KitWeight.Primary,
                        fill = true,
                    )
                },
            )
        },
    ) {
        URTextInput(value = text, onValueChange = { text = it }, label = stringResource(R.string.bridge_port_label))
        URTextInput(
            value = type,
            onValueChange = { type = it },
            label = stringResource(R.string.bridge_service_type),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        )
        KitNote(stringResource(R.string.bridge_label_scope))
    }
}

/** Copies or opens an endpoint once the controller has checked that it is still the one shown. */
@Composable
private fun BridgeUse(use: BridgeUseUi?, actions: BridgeActions) {
    if (use == null || use.stateId == Sdk.SidecarBridgeStepWorking) return
    val copy = rememberKitCopy()
    val links = LocalUriHandler.current
    val label = stringResource(R.string.bridge_endpoints)
    if (use.stateId == Sdk.SidecarBridgeStepDone) {
        LaunchedEffect(use.id) {
            if (use.actId == Sdk.SidecarBridgeUseCopy) copy(label, use.text, true) else runCatching { links.openUri(use.text) }
            actions.closeUse(use.id)
        }
        return
    }
    KitConfirm(
        title = label,
        body = stringResource(if (use.stateId == Sdk.SidecarBridgeStepChanged) R.string.team_error_changed else R.string.something_went_wrong),
        confirm = KitAction(stringResource(R.string.done), onClick = { actions.closeUse(use.id) }),
        onDismiss = { actions.closeUse(use.id) },
    )
}

/** Asks before a change that tells other devices more, and says one that did not take. */
@Composable
private fun BridgeChange(ui: BridgeUi, actions: BridgeActions) {
    val change = ui.change ?: return
    val asks = change.stateId == Sdk.SidecarBridgeStepConfirm
    if (change.stateId == Sdk.SidecarBridgeStepDone) {
        LaunchedEffect(change.id) { actions.closeChange(change.id) }
        return
    }
    // hiding and labelling are made at once and show in the list
    if (change.stateId == Sdk.SidecarBridgeStepWorking && (change.hide || change.actId == Sdk.SidecarBridgeActLabel)) return
    val port = ui.local?.ports?.firstOrNull { it.key == change.portKey }
    val verb = stringResource(if (change.actId == Sdk.SidecarBridgeActConfirmDevice) R.string.bridge_confirm else R.string.burner_category_show)
    KitConfirm(
        title = kitFacts(verb, port?.shownPort() ?: stringResource(R.string.bridge_all_endpoints)).orEmpty(),
        body = stringResource(
            when (change.stateId) {
                Sdk.SidecarBridgeStepChanged -> R.string.team_error_changed
                Sdk.SidecarBridgeStepFailed -> R.string.product_updates_email_outcome_unknown
                else -> R.string.bridge_visibility_scope
            },
        ),
        confirm = KitAction(
            if (change.stateId == Sdk.SidecarBridgeStepChanged || change.stateId == Sdk.SidecarBridgeStepFailed) stringResource(R.string.done) else verb,
            onClick = { if (asks) actions.confirmChange(change.id) else actions.closeChange(change.id) },
        ),
        onDismiss = { actions.closeChange(change.id) },
        busy = change.stateId == Sdk.SidecarBridgeStepWorking,
    )
}

@Composable
private fun BridgeDeviceUi.shownName(): String = name.ifEmpty {
    if (whoseId == THIS_DEVICE) stringResource(R.string.manage_devices_this_device)
    else privateName.ifEmpty { stringResource(R.string.sessions_device_unknown) }
}

// whose it is, unless its name says so, its address, and what is on it
@Composable
private fun BridgeDeviceUi.facts(): String? = kitFacts(
    if (whoseId == THIS_DEVICE && name.isEmpty()) null else bridgeOwner(whoseId)?.let { stringResource(it) },
    address.takeIf { it.isNotEmpty() }?.let(::pageAddress),
    bridgeHolds(holds, holdsMore),
)

// they belong to their device, and are no rows of their own
@Composable
private fun BridgeDeviceUi.runningApps(): String? =
    if (goApps.isEmpty()) null else stringResource(R.string.bridge_go_apps, (goApps.map { pageName(it) } + bridgeMore(goAppsMore)).joinToString(", "))

@Composable
private fun BridgeDeviceUi.details(): List<KitFact> = listOfNotNull(
    bridgeOwner(whoseId)?.let { KitFact(stringResource(R.string.device), stringResource(it)) },
    address.takeIf { it.isNotEmpty() }?.let { KitFact(stringResource(R.string.burner_address_label), pageAddress(it)) },
    privateName.takeIf { it.isNotEmpty() }?.let { KitFact(stringResource(R.string.name_label), pageAddress(it)) },
    bridgeStatus(statusId)?.let { KitFact(stringResource(R.string.bot_agent_status), stringResource(it)) },
)

// the address, else the name it is published under, else its port
private fun BridgeEntryUi.shownName(): String =
    pageAddress(address.ifEmpty { name.ifEmpty { privateName.ifEmpty { port.toString() } } })

@Composable
private fun BridgeEntryUi.kindWords(): String? = kitFacts(
    when (kindId) {
        "forward" -> stringResource(R.string.bridge_forward)
        "map" -> stringResource(R.string.bridge_port_map)
        "sock" -> stringResource(R.string.bridge_named_socket)
        "tls", "ssh" -> kindId.uppercase()
        else -> null
    },
    protoId.uppercase().ifEmpty { null },
)

@Composable
private fun BridgeEntryUi.details(): List<KitFact> = listOfNotNull(
    KitFact(stringResource(R.string.device), deviceName),
    bridgeBadge(badgeId)?.let { KitFact(stringResource(R.string.bot_agent_status), stringResource(it)) },
    kitFacts(kindWords(), description)?.let { KitFact(stringResource(R.string.bridge_service), it) },
    privateName.takeIf { it.isNotEmpty() }?.let { KitFact(stringResource(R.string.name_label), pageAddress(it)) },
    destination.takeIf { it.isNotEmpty() }?.let { KitFact(stringResource(R.string.bridge_destination), pageAddress(it)) },
    untilMillis.takeIf { 0 < it }?.let { KitFact(stringResource(R.string.expires), pageTime(it)) },
    rule.takeIf { it.isNotEmpty() }?.let { KitFact(stringResource(R.string.rules), pageAddress(it)) },
).filter { it.value.isNotEmpty() }

private fun BridgePortUi.shownPort(): String = pageAddress(listOf(protoId.uppercase(), port.toString()).filter { it.isNotEmpty() }.joinToString(" "))

@Composable
private fun bridgeSections(): Map<String, String> = mapOf(
    Sdk.SidecarBridgeSectionPublic to stringResource(R.string.bridge_section_public),
    Sdk.SidecarBridgeSectionServices to stringResource(R.string.bridge_section_services),
    Sdk.SidecarBridgeSectionForwards to stringResource(R.string.bridge_section_forwards),
    Sdk.SidecarBridgeSectionRoutes to stringResource(R.string.bridge_section_routes),
)

private const val THIS_DEVICE = "this_device"

@StringRes
private fun bridgeOwner(whoseId: String): Int? = when (whoseId) {
    THIS_DEVICE -> R.string.manage_devices_this_device
    "own" -> R.string.bridge_own_device
    "member" -> R.string.bridge_member_device
    "tagged" -> R.string.bridge_tagged_device
    else -> null
}

@StringRes
private fun bridgeStatus(statusId: String): Int? = when (statusId) {
    Sdk.SidecarBridgeStatusSuspended -> R.string.bridge_device_suspended
    Sdk.SidecarBridgeStatusOffline -> R.string.network_menu_offline
    Sdk.SidecarBridgeStatusWaiting -> R.string.network_menu_badge_waiting
    Sdk.SidecarBridgeStatusUnavailable -> R.string.bridge_list_unavailable
    Sdk.SidecarBridgeStatusNoAddress -> R.string.network_menu_badge_no_address
    Sdk.SidecarBridgeStatusNotFromHere -> R.string.network_menu_badge_not_from_here
    else -> null
}

@StringRes
private fun bridgeBadge(badgeId: String): Int? = when (badgeId) {
    "listed" -> R.string.bridge_listed
    "reachable" -> R.string.bridge_reachable
    "blocked" -> R.string.blocked
    "shared_port" -> R.string.network_menu_badge_shared_port
    "not_from_here" -> R.string.network_menu_badge_not_from_here
    "no_address" -> R.string.network_menu_badge_no_address
    "offline" -> R.string.network_menu_offline
    else -> null
}
