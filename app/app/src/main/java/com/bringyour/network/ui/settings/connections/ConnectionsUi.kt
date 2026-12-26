package com.bringyour.network.ui.settings.connections

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.SidecarConnectService
import com.bringyour.sdk.SidecarConnectionEnding
import com.bringyour.sdk.SidecarConnectionFeatureList
import com.bringyour.sdk.SidecarConnectionRow
import com.bringyour.sdk.SidecarConnectionsSnapshot
import com.bringyour.sdk.SidecarConnectionsViewController

/** Settings > Connected services (sdk, sidecar_connections_view_controller.go). */
@Immutable
internal data class ConnectionsUi(
    val read: PageRead,
    val rows: KitWindow<Connection>,
    // this app can run a sign-in
    val canConnect: Boolean = false,
    val servicesRead: PageRead,
    val services: List<ConnectService> = emptyList(),
    // the one being connected, with what the person chose of it
    val service: ConnectService? = null,
    // what is being asked, an Sdk.SidecarConnectionAct*, and of which connection
    val actId: String = "",
    val actKey: String = "",
    // to read before the sign-in goes on, "" for none
    val disclosureId: String = "",
    val ending: ConnectionEnding? = null,
    // an Sdk.SidecarConnectionNotice*, with whose it is
    val noticeId: String = "",
    val noticeName: String = "",
    val noticeErrorId: String = "",
    val noticeText: String = "",
    val pageUrl: String = "",
    // null from an sdk that doesn't tell
    val replaces: ReplacesUi? = null,
)

@Immutable
internal data class Connection(
    override val key: String,
    val label: String,
    val serviceId: String,
    val serviceName: String = "",
    val accountName: String = "",
    // an Sdk.SidecarConnection* state
    val stateId: String,
    val features: List<ConnectionFeature> = emptyList(),
    val direct: Boolean = false,
    val connectedAtMillis: Long = 0,
) : KitRowValue

/** One thing a connection may be used for, in the policy's words. */
@Immutable
internal data class ConnectionFeature(val id: String, val words: String, val on: Boolean = false, val canAdd: Boolean = false)

@Immutable
internal data class ConnectService(
    val id: String,
    val name: String,
    val features: List<ConnectionFeature> = emptyList(),
    val summary: String = "",
)

/** What ending a connection does. [version] is what Disconnect names, 0 while it is read. */
@Immutable
internal data class ConnectionEnding(
    val version: Long,
    val key: String,
    val label: String,
    val accountName: String = "",
    val calendarNames: List<String> = emptyList(),
    val failed: Boolean = false,
    val notRevoked: Boolean = false,
)

internal fun connectionsController(controller: SidecarConnectionsViewController) =
    object : KitController<SidecarConnectionsSnapshot, ConnectionsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarConnectionsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarConnectionsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarConnectionsSnapshot, previous: ConnectionsUi?): ConnectionsUi {
            val rows = snapshot.list.rows(previous?.rows?.rows, snapshot.rows::get, ::connection)
            return ConnectionsUi(
                read = snapshot.read.toPage(),
                rows = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                canConnect = snapshot.canConnect,
                servicesRead = snapshot.servicesRead.toPage(),
                services = sdkValues(snapshot.services.len(), snapshot.services::get, ::connectService),
                service = snapshot.service?.let(::connectService),
                actId = snapshot.actId,
                actKey = snapshot.actKey,
                disclosureId = snapshot.disclosureId,
                ending = snapshot.ending?.let(::connectionEnding),
                noticeId = snapshot.noticeId,
                noticeName = snapshot.noticeName,
                noticeErrorId = snapshot.noticeErrorId,
                noticeText = snapshot.noticeText,
                pageUrl = snapshot.pageUrl,
                replaces = snapshot.replacesRead?.let { replacesUi(it, snapshot.replaces) },
            )
        }
    }

private fun connection(row: SidecarConnectionRow) = Connection(
    key = row.key,
    label = row.label,
    serviceId = row.serviceId,
    serviceName = row.serviceName,
    accountName = row.accountName,
    stateId = row.stateId,
    features = row.features.toUi(),
    direct = row.direct,
    connectedAtMillis = row.connectedAtMillis,
)

private fun SidecarConnectionFeatureList.toUi() =
    sdkValues(len(), this::get) { ConnectionFeature(it.id, it.words, it.on, it.canAdd) }

private fun connectService(service: SidecarConnectService) =
    ConnectService(service.id, service.name, service.features.toUi(), service.summary)

private fun connectionEnding(ending: SidecarConnectionEnding) = ConnectionEnding(
    version = ending.version,
    key = ending.key,
    label = ending.label,
    accountName = ending.accountName,
    calendarNames = sdkValues(ending.calendarNames.len(), ending.calendarNames::get) { it },
    failed = ending.failed,
    notRevoked = ending.notRevoked,
)
