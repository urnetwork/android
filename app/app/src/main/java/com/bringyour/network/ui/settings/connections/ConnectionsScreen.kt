package com.bringyour.network.ui.settings.connections

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What Connected services asks for. */
internal interface ConnectionsActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun chooseService(service: ConnectService) = Unit
    fun closeService() = Unit
    fun setFeature(feature: ConnectionFeature, on: Boolean) = Unit
    fun connect(service: ConnectService) = Unit
    fun addFeature(connection: Connection, feature: ConnectionFeature) = Unit
    fun useHere(connection: Connection) = Unit
    fun reconnect(connection: Connection) = Unit
    fun continueSignIn() = Unit
    fun cancelSignIn() = Unit
    fun askDisconnect(connection: Connection) = Unit
    fun keep() = Unit
    fun disconnect(ending: ConnectionEnding) = Unit
    fun replace(replace: ConnectionReplace) = Unit
    fun dismissReplace(replace: ConnectionReplace) = Unit
    fun setCalendarAgain(replace: ConnectionReplace) = Unit
    fun dismissNotice() = Unit
    fun disclosures() = Unit
    fun openPage(url: String) = Unit
}

/** Settings > Connected services: the accounts the person's agents may use. */
@Composable
internal fun ConnectionsScreen(
    viewModel: ConnectionsViewModel,
    onBack: () -> Unit,
    openDisclosures: () -> Unit,
    // Calendars, with the calendar of that key set up again
    openCalendar: (String) -> Unit,
    // what an agent asks for, chosen as the page opens
    asked: Route.ServiceAsked? = null,
) {
    val page = viewModel.connections
    val host by viewModel.hostState.collectAsState()
    val uris = LocalUriHandler.current
    val toCalendar by rememberUpdatedState(openCalendar)
    val actions = remember(viewModel, openDisclosures, uris) {
        object : ConnectionsActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun newer() {
                page.controller?.loadNewer()
            }

            override fun chooseService(service: ConnectService) {
                page.controller?.chooseService(service.id)
            }

            override fun closeService() {
                page.controller?.closeService()
            }

            override fun setFeature(feature: ConnectionFeature, on: Boolean) {
                page.controller?.setFeatureOn(feature.id, on)
            }

            override fun connect(service: ConnectService) {
                page.controller?.connect(service.id)
            }

            override fun addFeature(connection: Connection, feature: ConnectionFeature) {
                page.controller?.addFeature(connection.key, feature.id)
            }

            override fun useHere(connection: Connection) {
                page.controller?.useHere(connection.key)
            }

            override fun reconnect(connection: Connection) {
                page.controller?.reconnect(connection.key)
            }

            override fun continueSignIn() {
                page.controller?.continueSignIn()
            }

            override fun cancelSignIn() {
                page.controller?.cancelSignIn()
            }

            override fun askDisconnect(connection: Connection) {
                page.controller?.askDisconnect(connection.key)
            }

            override fun keep() {
                page.controller?.keepConnection()
            }

            override fun disconnect(ending: ConnectionEnding) {
                page.controller?.disconnect(ending.version, ending.notRevoked)
            }

            override fun replace(replace: ConnectionReplace) {
                page.controller?.replace(replace.key)
            }

            override fun dismissReplace(replace: ConnectionReplace) {
                page.controller?.dismissReplace(replace.key)
            }

            override fun setCalendarAgain(replace: ConnectionReplace) = toCalendar(replace.key)

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }

            override fun disclosures() = openDisclosures()

            override fun openPage(url: String) {
                runCatching { uris.openUri(url) }
            }
        }
    }
    // once: what the person chose since then stays
    var isAsked by rememberSaveable { mutableStateOf(false) }
    val controller = page.controller
    LaunchedEffect(controller) {
        if (asked == null || asked.connection.isNotEmpty() || controller == null || isAsked) return@LaunchedEffect
        isAsked = true
        controller.chooseAsked(asked.serviceId, asked.featureIds)
    }
    ConnectionsFrame(page.shown(), host, actions, onBack, askedLabel = asked?.connection.orEmpty())
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun ConnectionsFrame(ui: ConnectionsUi?, host: SidecarHostState, actions: ConnectionsActions, onBack: () -> Unit, askedLabel: String = "") {
    var openKey by rememberSaveable { mutableStateOf("") }
    // the connection of that label opens once it is read, and only the first time
    var sought by rememberSaveable { mutableStateOf(askedLabel) }
    val soughtKey = if (sought.isEmpty()) null else ui?.rows?.rows?.firstOrNull { it.label == sought }?.key
    LaunchedEffect(soughtKey) {
        if (soughtKey == null) return@LaunchedEffect
        openKey = soughtKey
        sought = ""
    }
    val service = ui?.service
    val open = ui?.rows?.rows?.firstOrNull { it.key == openKey }
    // a connection that is to be replaced is listed twice, by the same key
    var replaceKey by rememberSaveable { mutableStateOf("") }
    val replace = ui?.replaces?.rows?.firstOrNull { it.key == replaceKey }
    KitPanes(
        detail = when {
            service != null -> ({ ConnectPane(ui, service, actions) })
            replace != null -> ({ ReplacePane(ui, replace, actions) { replaceKey = "" } })
            open != null -> ({ ConnectionPane(ui, open, actions) { openKey = "" } })
            else -> null
        },
        onCloseDetail = {
            if (service != null) actions.closeService()
            openKey = ""
            replaceKey = ""
        },
        list = {
            ConnectionList(
                ui, host, open?.key.orEmpty(), replace?.key.orEmpty(), actions, onBack,
                onReplace = {
                    actions.closeService()
                    openKey = ""
                    replaceKey = it.key
                },
            ) {
                actions.closeService()
                replaceKey = ""
                openKey = it.key
            }
        },
    )
    ui?.ending?.let { DisconnectQuestion(it, ui, actions) }
}

@Composable
private fun ConnectionList(
    ui: ConnectionsUi?,
    host: SidecarHostState,
    openKey: String,
    replaceKey: String,
    actions: ConnectionsActions,
    onBack: () -> Unit,
    onReplace: (ConnectionReplace) -> Unit,
    onOpen: (Connection) -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.connections_none),
        failed = stringResource(R.string.connections_failed),
    )
    val servicesRead = ui?.servicesRead ?: pageReadOf(host)
    val servicesWords = pageWords(
        read = servicesRead,
        host = host,
        empty = stringResource(R.string.connections_no_services),
        failed = stringResource(R.string.connections_services_failed),
    )
    val connect = stringResource(R.string.connections_connect_title)
    val elsewhere = stringResource(R.string.connections_no_browser)
    val notice = ui?.let { connectionNotice(it) }
    val page = ui?.pageUrl?.takeIf { it.isNotEmpty() && ui.ending == null }
    val pageLabel = stringResource(R.string.connections_provider_page)
    val close = stringResource(R.string.dismiss)
    val replacesTitle = stringResource(R.string.removed_access_title)
    val replacesLine = stringResource(R.string.removed_access_intro)
    val replacesWords = pageWords(
        read = ui?.replaces?.read ?: read,
        host = host,
        empty = "",
        failed = stringResource(R.string.removed_access_failed),
        unavailable = stringResource(R.string.removed_access_failed),
    )
    val replacing = ui?.actKey?.takeIf { ui.actId == Sdk.SidecarConnectionActReplace || ui.actId == Sdk.SidecarConnectionActDismissReplace }.orEmpty()
    KitScreen(title = stringResource(R.string.settings_connected_services), onBack = onBack) {
        KitWindowList(
            window = ui?.rows ?: noConnections,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            head = {
                notice?.let { block("notice") { KitMessage(it, action = KitAction(close, onClick = actions::dismissNotice), inCard = true) } }
                page?.let { url -> group("provider") { KitRow(title = pageLabel, end = KitEnd.Go(), onClick = { actions.openPage(url) }) } }
                // where the whole page has no answer it says that once, but what is known of these always stands
                ui?.replaces?.takeIf { read.shown.body in answered || it.rows.isNotEmpty() }?.let {
                    replaces(it, replacesTitle, replacesLine, replacesWords, replacing, replaceKey, actions::refresh, onReplace)
                }
                // connecting comes first where there is nothing connected
                if (ui != null && read.shown.body in answered) {
                    title(connect, key = "connect-title")
                    if (!ui.canConnect) {
                        note(elsewhere, key = "elsewhere")
                    } else {
                        read(servicesRead.shown, servicesWords, onRetry = actions::refresh, key = "services", inCard = true) {
                            rows(ui.services, key = { "service:" + it.id }) { service ->
                                KitRow(
                                    title = service.name,
                                    supporting = service.summary.ifEmpty { null },
                                    end = KitEnd.Go(),
                                    selected = service.id == ui.service?.id,
                                    onClick = { actions.chooseService(service) },
                                )
                            }
                        }
                    }
                }
                read(read.shown, words, onRetry = actions::refresh) {}
            },
        ) { connection ->
            KitRow(
                title = connection.label,
                supporting = kitFacts(connection.serviceName.ifEmpty { connection.serviceId }.takeIf { it != connection.label }, connection.accountName),
                end = connectionEnd(connection, ui?.actKey == connection.key && replacing.isEmpty()),
                selected = connection.key == openKey,
                onClick = { onOpen(connection) },
            )
        }
    }
}

private val answered = setOf(KitBody.Content, KitBody.Empty)

private val noConnections = KitWindow<Connection>(emptyList(), KitNewest.First)

@Composable
private fun connectionEnd(connection: Connection, busy: Boolean): KitEnd = when {
    busy -> KitEnd.Busy(stringResource(R.string.loading))
    connection.stateId == Sdk.SidecarConnectionActive -> KitEnd.Go()
    connection.stateId == Sdk.SidecarConnectionElsewhere -> KitEnd.Chip(stringResource(connectionState(connection.stateId)))
    else -> KitEnd.Chip(stringResource(connectionState(connection.stateId)), KitTone.Caution)
}

@StringRes
private fun connectionState(stateId: String): Int = when (stateId) {
    Sdk.SidecarConnectionActive -> R.string.connected
    Sdk.SidecarConnectionElsewhere -> R.string.connections_elsewhere
    Sdk.SidecarConnectionSuspended -> R.string.connections_suspended
    else -> R.string.connections_rejected
}

/** One connection: what an agent may do with it, and ending it. */
@Composable
private fun ConnectionPane(ui: ConnectionsUi, connection: Connection, actions: ConnectionsActions, onClose: () -> Unit) {
    val idle = ui.actId.isEmpty()
    val notice = connectionNotice(ui)
    val what = when (connection.stateId) {
        Sdk.SidecarConnectionRejected -> stringResource(R.string.connections_rejected_detail)
        Sdk.SidecarConnectionSuspended -> stringResource(R.string.connections_suspended_detail)
        Sdk.SidecarConnectionElsewhere -> stringResource(R.string.connections_elsewhere_detail)
        else -> null
    }
    val facts = connectionFacts(connection)
    val may = stringResource(R.string.connections_features)
    val add = stringResource(R.string.add)
    val signIn = when (connection.stateId) {
        Sdk.SidecarConnectionRejected -> KitAction(stringResource(R.string.reconnect), enabled = idle) { actions.reconnect(connection) }
        Sdk.SidecarConnectionElsewhere -> KitAction(stringResource(R.string.connections_use_here), enabled = idle) { actions.useHere(connection) }
        else -> null
    }
    val end = KitAction(stringResource(R.string.disconnect), danger = true, enabled = idle) { actions.askDisconnect(connection) }
    KitScreen(
        title = connection.label,
        onBack = onClose,
        foot = {
            if (signIn != null && ui.canConnect) {
                KitButtonPair(
                    secondary = { KitButton(end, KitWeight.Secondary, fill = true) },
                    primary = { KitButton(signIn, KitWeight.Primary, fill = true) },
                )
            } else {
                KitButton(end, KitWeight.Secondary, fill = true)
            }
        },
    ) {
        KitColumn {
            notice?.let { note(it, key = "notice") }
            what?.let { note(it, key = "state") }
            group("facts") { KitFacts(facts) }
            if (connection.features.isNotEmpty()) {
                title(may, key = "features-title")
                rows(connection.features, key = { "feature:" + it.id }) { feature ->
                    KitRow(
                        title = feature.words.ifEmpty { feature.id },
                        end = when {
                            feature.canAdd && ui.canConnect -> KitEnd.Act(KitAction(add, enabled = idle) { actions.addFeature(connection, feature) })
                            else -> KitEnd.Value(stringResource(if (feature.on) R.string.on else R.string.off))
                        },
                    )
                }
            }
        }
    }
    SignInQuestion(ui, actions)
}

@Composable
private fun connectionFacts(connection: Connection): List<KitFact> = buildList {
    add(KitFact(stringResource(R.string.connections_service), connection.serviceName.ifEmpty { connection.serviceId }))
    if (connection.accountName.isNotEmpty()) add(KitFact(stringResource(R.string.account), pageAddress(connection.accountName)))
    if (connection.connectedAtMillis != 0L) add(KitFact(stringResource(R.string.connected), pageTime(connection.connectedAtMillis)))
    // the service sees where the person is
    if (connection.direct) add(KitFact(stringResource(R.string.network), stringResource(R.string.connections_direct)))
}

/** A service to connect: what an agent may do with it is the person's choice, none at first. */
@Composable
private fun ConnectPane(ui: ConnectionsUi, service: ConnectService, actions: ConnectionsActions) {
    val connecting = ui.actId == Sdk.SidecarConnectionActConnect
    val may = stringResource(R.string.connections_features)
    val notice = connectionNotice(ui)
    KitScreen(
        title = service.name,
        onBack = if (connecting) actions::cancelSignIn else actions::closeService,
        foot = {
            KitButton(
                KitAction(stringResource(R.string.connect), enabled = service.features.any { it.on }) { actions.connect(service) },
                KitWeight.Primary,
                fill = true,
                busy = connecting,
            )
        },
    ) {
        KitColumn {
            notice?.let { note(it, key = "notice") }
            if (service.summary.isNotEmpty()) note(service.summary, key = "summary")
            title(may, key = "features-title")
            rows(service.features, key = { "feature:" + it.id }) { feature ->
                KitRow(
                    title = feature.words.ifEmpty { feature.id },
                    end = KitEnd.Switch(feature.on) { actions.setFeature(feature, it) },
                    enabled = !connecting,
                )
            }
        }
    }
    SignInQuestion(ui, actions)
}

/** What the service sees is read before the browser opens. */
@Composable
internal fun SignInQuestion(ui: ConnectionsUi, actions: ConnectionsActions) {
    if (ui.disclosureId.isEmpty()) return
    KitConfirm(
        title = stringResource(R.string.connections_read_first),
        body = stringResource(R.string.connections_read_first_body),
        confirm = KitAction(stringResource(R.string.continue_txt), onClick = actions::continueSignIn),
        onDismiss = actions::cancelSignIn,
        extra = { KitButton(KitAction(stringResource(R.string.settings_auto_approval_review), onClick = actions::disclosures), KitWeight.Text) },
    )
}

@Composable
private fun DisconnectQuestion(ending: ConnectionEnding, ui: ConnectionsUi, actions: ConnectionsActions) {
    val calendars = ending.calendarNames.takeIf { it.isNotEmpty() }
        ?.let { stringResource(R.string.connections_calendars_go, it.joinToString { name -> pageName(name) }) }
    KitConfirm(
        title = stringResource(R.string.connections_disconnect_title, pageName(ending.label)),
        body = when {
            ending.failed -> stringResource(R.string.connections_ending_failed)
            ending.notRevoked -> stringResource(R.string.connections_not_revoked)
            else -> listOfNotNull(stringResource(R.string.connections_disconnect_body), calendars).joinToString(" ")
        },
        confirm = KitAction(
            stringResource(if (ending.notRevoked) R.string.connections_remove_anyway else R.string.disconnect),
            danger = true,
            enabled = ending.version != 0L && !ending.failed,
        ) { actions.disconnect(ending) },
        onDismiss = actions::keep,
        busy = ui.actId == Sdk.SidecarConnectionActDisconnect || (ending.version == 0L && !ending.failed),
    )
}

/** How the last act went; null for nothing to say. */
@Composable
internal fun connectionNotice(ui: ConnectionsUi): String? = when (ui.noticeId) {
    Sdk.SidecarConnectionNoticeNone -> null
    Sdk.SidecarConnectionNoticeConnected -> stringResource(R.string.connections_connected, pageName(ui.noticeName))
    Sdk.SidecarConnectionNoticeFeaturesOff -> stringResource(R.string.connections_features_off, pageName(ui.noticeName))
    Sdk.SidecarConnectionNoticeDisconnected -> stringResource(R.string.connections_disconnected, pageName(ui.noticeName))
    Sdk.SidecarConnectionNoticeCheck -> stringResource(R.string.connections_check)
    Sdk.SidecarConnectionNoticeReplaced -> stringResource(R.string.removed_access_replaced, pageName(ui.noticeName))
    // the service ends no single sign-in, so nothing here says that the old one has ended
    Sdk.SidecarConnectionNoticeReplacedOldStands -> stringResource(R.string.removed_access_replaced_old_stands, pageName(ui.noticeName))
    // the old sign-ins have ended, and there is no new one: said first, also where there is a reason
    Sdk.SidecarConnectionNoticeReplaceUnfinished -> listOfNotNull(
        stringResource(R.string.removed_access_replace_unfinished, pageName(ui.noticeName)),
        if (ui.noticeErrorId.isEmpty()) null else connectionError(ui),
    ).joinToString("\n")
    else -> connectionError(ui)
}

/** Why the last act was refused. */
@Composable
private fun connectionError(ui: ConnectionsUi): String = when (ui.noticeErrorId) {
    Sdk.SidecarConnectionErrorExpired -> stringResource(R.string.connections_expired)
    Sdk.SidecarConnectionErrorMaxCount -> stringResource(R.string.connections_max)
    Sdk.SidecarConnectionErrorChanged -> stringResource(R.string.connections_changed)
    Sdk.SidecarConnectionErrorNoBrowser -> stringResource(R.string.connections_no_browser)
    // only of Replace: the question of Disconnect says its own
    Sdk.SidecarConnectionErrorNotRevoked -> stringResource(R.string.removed_access_not_ended)
    else -> ui.noticeText.ifEmpty { stringResource(R.string.connections_refused) }
}
