package com.bringyour.network.ui.account.connected

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSearchAgain
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.network.ui.kit.writtenIn
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarConnectedAppRow
import com.bringyour.sdk.SidecarConnectedAppsSnapshot
import com.bringyour.sdk.SidecarConnectedAppsViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/** The sites the person signed in to with URnetwork (A5, sidecar_connected_apps_view_controller.go). */
@Immutable
internal data class ConnectedAppsUi(
    val read: PageRead,
    val sites: KitWindow<ConnectedSiteUi>,
    val showSearch: Boolean,
    val query: String,
    // the site whose page is open, "" for none, and the site as it is now: null once it isn't listed any more
    val siteKey: String,
    val site: ConnectedSiteUi?,
    val change: ConnectedAppsChangeUi?,
)

@Immutable
internal data class ConnectedSiteUi(
    // the site's origin
    override val key: String,
    override val group: String,
    val address: String,
    val signedInMillis: Long,
    val deviceName: String,
    val paying: Boolean,
    val refreshing: Boolean,
    val byteCount: Long,
    // null without usage
    val usageMonth: YearMonth?,
    val canRevoke: Boolean,
    val canForget: Boolean,
) : KitRowValue

@Immutable
internal data class ConnectedAppsChangeUi(val id: Long, val address: String, val actId: String, val stateId: String)

internal fun connectedAppsController(controller: SidecarConnectedAppsViewController) =
    object : KitController<SidecarConnectedAppsSnapshot, ConnectedAppsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarConnectedAppsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarConnectedAppsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarConnectedAppsSnapshot, previous: ConnectedAppsUi?): ConnectedAppsUi {
            val rows = snapshot.list.rows(previous?.sites?.rows, snapshot.rows::get, ::connectedSite)
            return ConnectedAppsUi(
                read = snapshot.read.toPage(),
                sites = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                // one that is set stays to be cleared, however few are left
                showSearch = snapshot.sizeId != Sdk.SidecarSizeSmall || snapshot.query.isNotEmpty(),
                query = snapshot.query,
                siteKey = snapshot.siteKey,
                site = snapshot.site?.let(::connectedSite),
                change = snapshot.change?.let { ConnectedAppsChangeUi(it.id, it.address, it.actId, it.stateId) },
            )
        }
    }

private fun connectedSite(row: SidecarConnectedAppRow) = ConnectedSiteUi(
    key = row.key,
    group = row.sectionId,
    address = row.address,
    signedInMillis = row.signedInMillis,
    deviceName = row.deviceName,
    paying = row.paying,
    refreshing = row.refreshing,
    byteCount = row.byteCount,
    usageMonth = if (row.hasUsage) YearMonth.of(row.usageYear.toInt(), row.usageMonth.toInt()) else null,
    canRevoke = row.canRevoke,
    canForget = row.canForget,
)

@HiltViewModel
internal class ConnectedAppsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val page = sidecarPage(
        host,
        access,
        { sidecar, api -> sidecar.openConnectedAppsViewController(api) },
        ::connectedAppsController,
        enrolled = false,
        isLoading = { it.read.isLoading },
    )
}

internal interface ConnectedAppsActions {
    fun refresh() = Unit
    fun more() = Unit
    fun earlier() = Unit
    fun atStart(atStart: Boolean) = Unit
    fun search(query: String) = Unit
    fun open(site: ConnectedSiteUi) = Unit
    fun closeSite() = Unit
    fun change(actId: String) = Unit
    fun confirm(id: Long) = Unit
    fun close(id: Long) = Unit
}

@Composable
internal fun ConnectedAppsScreen(viewModel: ConnectedAppsViewModel, onBack: () -> Unit, openApplications: () -> Unit) {
    val page = viewModel.page
    val ui = page.shown()
    val actions = remember(page) {
        object : ConnectedAppsActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun more() {
                page.controller?.loadMore()
            }

            override fun earlier() {
                page.controller?.loadEarlier()
            }

            override fun atStart(atStart: Boolean) {
                page.controller?.setAtStart(atStart)
            }

            override fun search(query: String) {
                page.controller?.setQuery(query)
            }

            override fun open(site: ConnectedSiteUi) {
                page.controller?.openSite(site.key)
            }

            override fun closeSite() {
                page.controller?.closeSite()
            }

            override fun change(actId: String) {
                page.controller?.openChange(actId)
            }

            override fun confirm(id: Long) {
                page.controller?.confirmChange(id)
            }

            override fun close(id: Long) {
                page.controller?.closeChange(id)
            }
        }
    }
    val site = ui?.site
    // a site that was forgotten, here or on another device, takes its page with it
    val gone = ui != null && ui.siteKey.isNotEmpty() && site == null && ui.read.shown.body != KitBody.Skeleton
    LaunchedEffect(gone) { if (gone) actions.closeSite() }
    KitPanes(
        detail = if (site == null) null else ({ ConnectedSiteFrame(site, busy = ui.change != null, actions) }),
        onCloseDetail = actions::closeSite,
        list = { ConnectedAppsFrame(ui, viewModel.hostState.now(), actions, onBack, openApplications) },
    )
    ui?.change?.let { ConnectedAppsConfirm(it, actions) }
}

/** A5 in its frame: each site, those that may charge the data balance first. */
@Composable
internal fun ConnectedAppsFrame(
    ui: ConnectedAppsUi?,
    host: SidecarHostState,
    actions: ConnectedAppsActions,
    onBack: () -> Unit,
    openApplications: () -> Unit = {},
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.connected_apps_empty),
        failed = stringResource(R.string.connected_apps_failed),
        unavailable = when (read.errorId) {
            Sdk.SidecarConnectedAppsWrongNetwork -> stringResource(R.string.connected_apps_wrong_network)
            Sdk.SidecarConnectedAppsSignedOut -> stringResource(R.string.team_standing)
            else -> null
        },
    )
    val groups = mapOf(
        Sdk.SidecarConnectedAppsPaying to stringResource(R.string.connected_apps_paying),
        Sdk.SidecarConnectedAppsSignIns to stringResource(R.string.connected_apps_sign_in_only),
    )
    val searchLabel = stringResource(R.string.connected_apps_search)
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui?.query.orEmpty())) }
    KitSearchAgain(ui?.query?.takeIf { ui.showSearch }, { query.text }, actions::search)
    KitScreen(title = stringResource(R.string.account_connected_apps), onBack = onBack) {
        KitWindowList(
            window = ui?.sites ?: noSites,
            failed = words.failed,
            onOlder = actions::more,
            onNewer = actions::earlier,
            onFollowing = actions::atStart,
            groupTitle = { groups[it].orEmpty() },
            head = {
                // it needs no Sidecar, so it is there whatever this page can read
                group("applications") {
                    KitRow(
                        title = stringResource(R.string.applications_title),
                        supporting = stringResource(R.string.applications_line),
                        end = KitEnd.Go(),
                        onClick = openApplications,
                    )
                }
                if (ui?.showSearch == true) {
                    block("search") {
                        KitSearch(
                            value = query,
                            onChange = {
                                query = it
                                actions.search(it.text)
                            },
                            label = searchLabel,
                        )
                    }
                }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {}
            },
        ) { site -> ConnectedSite(site, selected = site.key == ui?.siteKey, onOpen = { actions.open(site) }) }
    }
}

private val noSites = KitWindow<ConnectedSiteUi>(emptyList(), KitNewest.First)

@Composable
private fun ConnectedSite(site: ConnectedSiteUi, selected: Boolean, onOpen: () -> Unit) {
    KitRow(
        title = pageAddress(site.address),
        modifier = Modifier.semantics { isSensitiveData = true },
        supporting = kitFacts(site.signedIn(), site.deviceName),
        end = KitEnd.Go(),
        selected = selected,
        onClick = onOpen,
    )
}

@Composable
private fun ConnectedSiteUi.signedIn(): String? =
    if (signedInMillis == 0L) null else stringResource(R.string.sessions_signed_in, pageDate(signedInMillis))

/** One site: what it may charge and what it used, and taking back either its payment or its sign-in. */
@Composable
internal fun ConnectedSiteFrame(site: ConnectedSiteUi, busy: Boolean, actions: ConnectedAppsActions) {
    val payment = site.payment()
    KitScreen(title = pageAddress(site.address), onBack = actions::closeSite) {
        KitColumn {
            group("site") {
                KitRow(
                    title = site.signedIn() ?: stringResource(R.string.connected_apps_sign_in_only),
                    modifier = Modifier.semantics { isSensitiveData = true },
                    supporting = site.deviceName.ifEmpty { null },
                )
                if (payment != null) KitRow(title = stringResource(R.string.connected_apps_paying), supporting = payment)
            }
            if (site.canRevoke || site.canForget) {
                group("change") {
                    if (site.canRevoke) {
                        KitRow(
                            title = stringResource(R.string.connected_apps_revoke),
                            supporting = stringResource(R.string.connected_apps_revoke_effect),
                            enabled = !busy,
                            onClick = { actions.change(Sdk.SidecarConnectedAppsRevoke) },
                        )
                    }
                    if (site.canForget) {
                        KitRow(
                            title = stringResource(R.string.connected_apps_forget),
                            supporting = stringResource(R.string.connected_apps_forget_effect),
                            enabled = !busy,
                            onClick = { actions.change(Sdk.SidecarConnectedAppsForget) },
                        )
                    }
                }
            }
        }
    }
}

// what it may charge and what it used, which a person decides on
@Composable
private fun ConnectedSiteUi.payment(): String? {
    if (refreshing) return stringResource(R.string.connected_apps_charge_refreshing)
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val used = usageMonth?.let { month ->
        val words = remember(month, locale) {
            month.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yMMMM")).writtenIn(locale))
        }
        stringResource(R.string.connected_apps_month_usage, Formatter.formatShortFileSize(context, byteCount), words)
    }
    val disclosed = if (paying) stringResource(R.string.connected_apps_charge_choice) else null
    return listOfNotNull(disclosed, used).joinToString("\n").ifEmpty { null }
}

@Composable
internal fun ConnectedAppsConfirm(change: ConnectedAppsChangeUi, actions: ConnectedAppsActions) {
    if (change.stateId == Sdk.SidecarConnectedAppsDone) {
        LaunchedEffect(change.id) { actions.close(change.id) }
        return
    }
    val unconfirmed = change.stateId == Sdk.SidecarConnectedAppsUnconfirmed
    val revoke = change.actId == Sdk.SidecarConnectedAppsRevoke
    val verb = stringResource(if (revoke) R.string.connected_apps_revoke else R.string.connected_apps_forget)
    KitConfirm(
        title = pageAddress(change.address),
        body = stringResource(
            when {
                unconfirmed -> R.string.connected_apps_unconfirmed
                revoke -> R.string.connected_apps_revoke_effect
                else -> R.string.connected_apps_forget_effect
            },
        ),
        confirm = if (unconfirmed) {
            KitAction(stringResource(R.string.done), onClick = { actions.close(change.id) })
        } else {
            KitAction(verb, danger = true, onClick = { actions.confirm(change.id) })
        },
        onDismiss = { actions.close(change.id) },
        busy = change.stateId == Sdk.SidecarConnectedAppsWorking,
    )
}
