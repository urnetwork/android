package com.bringyour.network.ui.account.bridge

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.account.team.texts
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarBridgeDeviceRow
import com.bringyour.sdk.SidecarBridgeEntryRow
import com.bringyour.sdk.SidecarBridgeLive
import com.bringyour.sdk.SidecarBridgeLocal
import com.bringyour.sdk.SidecarBridgeRule
import com.bringyour.sdk.SidecarBridgeAccess
import com.bringyour.sdk.SidecarBridgeSnapshot
import com.bringyour.sdk.SidecarBridgeViewController

/** The Bridge (BR1 to BR4, sidecar_bridge_view_controller.go). */
@Immutable
internal data class BridgeUi(
    val read: PageRead,
    val networkName: String,
    val block: String,
    // this device holds the lists of the person's own devices alone
    val ownListsOnly: Boolean,
    val subnetsIncomplete: Boolean,
    val live: BridgeLiveUi,
    val endpointCount: Long,
    val showDeviceSearch: Boolean,
    val showEndpointSearch: Boolean,
    // the search of the devices, and that of the endpoints beside or over them
    val devicesQuery: String,
    val query: String,
    val devices: KitWindow<BridgeDeviceUi>,
    val filterId: String,
    val filters: List<BridgeFilterUi>,
    val endpointsEmpty: Boolean,
    val endpoints: KitWindow<BridgeEntryUi>,
    // the device whose endpoints are shown, null for everyone's
    val device: BridgeDeviceUi?,
    // on the open device: its harnesses, and the enclave it is
    val harnesses: List<BridgeHarnessUi> = emptyList(),
    val enclave: BridgeEnclaveUi? = null,
    // null where none can be made from here
    val newEnclave: BridgeNewEnclaveUi? = null,
    val local: BridgeLocalUi?,
    val entry: BridgeEntryUi?,
    val rule: BridgeRuleUi?,
    val use: BridgeUseUi?,
    val change: BridgeChangeUi?,
    // the page of a device or of everyone's endpoints is open: false again once that device is gone
    val endpointsOpen: Boolean = false,
    val endpointsDeviceKey: String = "",
    // asking for access to the open endpoint, null where nothing is asked
    val access: BridgeAccessUi? = null,
)

@Immutable
internal data class BridgeFilterUi(val id: String, val count: Long)

@Immutable
internal data class BridgeDeviceUi(
    // a device's sidecar id, or an enclave's from before it has an address: only ever handed back
    override val key: String,
    val name: String,
    val privateName: String,
    val address: String,
    val whoseId: String,
    // Sdk.SidecarBridgeStatus*
    val statusId: String,
    val updatedMillis: Long,
    val truncated: Boolean,
    val offerCount: Long,
    val offersNothing: Boolean,
    // what is on it, the most used first, and how many more
    val holds: List<BridgeHoldUi> = emptyList(),
    val holdsMore: Int = 0,
    // the Go apps that run on it
    val goApps: List<String> = emptyList(),
    val goAppsMore: Int = 0,
    // an Sdk.SidecarBridgeEnclave* for an enclave of the person's, else ""
    val enclaveStateId: String = "",
    val tierId: String = "",
    val tierOff: Boolean = false,
    // whether its ports can have public names, an Sdk.SidecarBridgePublishName*; "" for no word of it
    val publishNameId: String = "",
) : KitRowValue

@Immutable
internal data class BridgeEntryUi(
    override val key: String,
    // the row's version, which a copy or an open names
    val version: Long,
    // a Sdk.SidecarBridgeSection* value
    override val group: String,
    val deviceId: String,
    val deviceName: String,
    val kindId: String,
    val protoId: String,
    val port: Long,
    val address: String,
    val privateName: String,
    val name: String,
    val description: String,
    val destination: String,
    val untilMillis: Long,
    val audienceId: String,
    val addressUncertain: Boolean,
    val badgeId: String,
    val rule: String,
    val canAskAccess: Boolean,
    val canCopy: Boolean,
    val canOpen: Boolean,
    val canSignIn: Boolean,
    val canPublishName: Boolean = false,
) : KitRowValue

@Immutable
internal data class BridgeLiveUi(
    // Sdk.SidecarBridgeLive*
    val stateId: String,
    val disclosure: BridgeDisclosureUi?,
    val canAcknowledge: Boolean,
    val working: Boolean,
    val failed: Boolean,
)

/** The whole text of a disclosure, in the language and the words the core gave it in. */
@Immutable
internal data class BridgeDisclosureUi(
    val version: Long,
    val label: String,
    val asks: String,
    val summary: String,
    val exposed: List<String>,
    val private: List<String>,
)

@Immutable
internal data class BridgeLocalUi(val deviceId: String, val hidden: Boolean, val unconfirmed: Boolean, val ports: List<BridgePortUi>)

@Immutable
internal data class BridgePortUi(val key: String, val protoId: String, val port: Long, val hidden: Boolean, val label: String, val description: String)

/** What would open a blocked endpoint, and whom else it lets in. */
@Immutable
internal data class BridgeRuleUi(
    val read: PageRead,
    val id: String,
    val fix: String,
    val unplannedId: String,
    val rule: String,
    val ownCount: Long,
    val memberCount: Long,
    val taggedCount: Long,
    val canAdd: Boolean,
    val stepId: String,
)

/** Asking those who decide for access to a blocked endpoint (SidecarBridgeAccess). */
@Immutable
internal data class BridgeAccessUi(
    val read: PageRead,
    // an Sdk.SidecarBridgeAccess* state, "" before the first answer
    val stateId: String = "",
    val deciders: List<BridgeDeciderUi> = emptyList(),
    val deciderCount: Long = 0,
    // the roles any of whose members decide
    val roleIds: List<String> = emptyList(),
    // how many of all of those have to say yes
    val count: Long = 0,
    val adminToo: Boolean = false,
    // none where the rule allows less than an hour: the access then lasts forMillis
    val hourChoices: List<Long> = emptyList(),
    val hours: Long = 0,
    val forMillis: Long = 0,
    // of the request that stands, 0 for not known
    val askedMillis: Long = 0,
    val untilMillis: Long = 0,
    val againMillis: Long = 0,
    val canAsk: Boolean = false,
    val canCancel: Boolean = false,
    val stepId: String = "",
)

/** A member who decides. [name] is their address, "" where this device doesn't know it. */
@Immutable
internal data class BridgeDeciderUi(val memberId: String, val name: String = "", val you: Boolean = false, val forId: String = "")

@Immutable
internal data class BridgeUseUi(val id: Long, val actId: String, val stateId: String, val text: String)

@Immutable
internal data class BridgeChangeUi(val id: Long, val actId: String, val portKey: String, val hide: Boolean, val stateId: String)

internal fun bridgeController(controller: SidecarBridgeViewController) = object : KitController<SidecarBridgeSnapshot, BridgeUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarBridgeSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarBridgeSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarBridgeSnapshot, previous: BridgeUi?): BridgeUi {
        val devices = snapshot.devices.rows(previous?.devices?.rows, snapshot.deviceRows::get, ::bridgeDevice)
        val endpoints = snapshot.endpoints.rows(previous?.endpoints?.rows, snapshot.endpointRows::get, ::bridgeEntry)
        return BridgeUi(
            read = snapshot.read.toPage(),
            networkName = snapshot.networkName,
            block = snapshot.block,
            ownListsOnly = snapshot.ownListsOnly,
            subnetsIncomplete = snapshot.subnetsIncomplete,
            live = bridgeLive(snapshot.live, previous?.live?.disclosure),
            endpointCount = snapshot.endpointCount,
            showDeviceSearch = snapshot.devicesSizeId != Sdk.SidecarSizeSmall,
            showEndpointSearch = snapshot.endpointsSizeId != Sdk.SidecarSizeSmall,
            devicesQuery = snapshot.devicesQuery,
            query = snapshot.query,
            devices = snapshot.devices.toWindow(devices, KitNewest.First, snapshot.version),
            filterId = snapshot.filterId,
            filters = sdkValues(snapshot.filters.len(), snapshot.filters::get) { BridgeFilterUi(it.id, it.count) },
            endpointsEmpty = snapshot.endpointsEmpty,
            endpoints = snapshot.endpoints.toWindow(endpoints, KitNewest.First, snapshot.version),
            device = snapshot.device?.let(::bridgeDevice),
            endpointsOpen = snapshot.endpointsOpen,
            endpointsDeviceKey = snapshot.endpointsDeviceId,
            harnesses = snapshot.harnesses?.let { rows -> sdkValues(rows.len(), rows::get, ::bridgeHarness) }.orEmpty(),
            enclave = snapshot.enclave?.let(::bridgeEnclave),
            newEnclave = snapshot.newEnclave?.let(::bridgeNewEnclave),
            local = snapshot.local?.let(::bridgeLocal),
            entry = snapshot.entry?.let(::bridgeEntry),
            rule = snapshot.rule?.let(::bridgeRule),
            access = snapshot.access?.let(::bridgeAccess),
            use = snapshot.use?.let { BridgeUseUi(it.id, it.actId, it.stateId, it.text) },
            change = snapshot.change?.let { BridgeChangeUi(it.id, it.actId, it.portKey, it.hide, it.stateId) },
        )
    }
}

private fun bridgeDevice(row: SidecarBridgeDeviceRow) = BridgeDeviceUi(
    key = row.key,
    name = row.name,
    privateName = row.privateName,
    address = row.address,
    whoseId = row.whoseId,
    statusId = row.statusId,
    updatedMillis = row.updatedMillis,
    truncated = row.truncated,
    offerCount = row.publicCount + row.portCount + row.subnetCount + row.lanDeviceCount,
    offersNothing = row.offersNothing,
    holds = row.holds?.let { holds -> sdkValues(holds.len(), holds::get) { BridgeHoldUi(it.kindId, it.text) } }.orEmpty(),
    holdsMore = row.holdsMoreCount.toInt(),
    goApps = row.goApps?.let { apps -> sdkValues(apps.len(), apps::get) { it } }.orEmpty(),
    goAppsMore = row.goAppsMoreCount.toInt(),
    enclaveStateId = row.enclaveStateId,
    tierId = row.tierId,
    tierOff = row.tierOff,
    publishNameId = row.publishNameId,
)

private fun bridgeEntry(row: SidecarBridgeEntryRow) = BridgeEntryUi(
    key = row.key,
    version = row.version,
    group = row.sectionId,
    deviceId = row.deviceId,
    deviceName = row.deviceName,
    kindId = row.kindId,
    protoId = row.protoId,
    port = row.port,
    address = row.address,
    privateName = row.privateName,
    name = row.name,
    description = row.description,
    destination = row.destination,
    untilMillis = row.untilMillis,
    audienceId = row.audienceId,
    addressUncertain = row.addressUncertain,
    badgeId = row.badgeId,
    rule = row.rule,
    canAskAccess = row.canAskAccess,
    canCopy = row.canCopy,
    canOpen = row.canOpen,
    canSignIn = row.canSignIn,
    canPublishName = row.canPublishName,
)

// the text is read again only when it changed: it can be long
private fun bridgeLive(live: SidecarBridgeLive, previous: BridgeDisclosureUi?) = BridgeLiveUi(
    stateId = live.stateId,
    disclosure = live.disclosure?.let { text ->
        previous?.takeIf { it.version == text.version } ?: BridgeDisclosureUi(
            version = text.version,
            label = text.labelText,
            asks = text.asksText,
            summary = text.summary,
            exposed = text.exposed.texts(),
            private = text.getPrivate().texts(),
        )
    },
    canAcknowledge = live.canAcknowledge,
    working = live.working,
    failed = live.failed,
)

private fun bridgeLocal(local: SidecarBridgeLocal) = BridgeLocalUi(
    deviceId = local.deviceId,
    hidden = local.hidden,
    unconfirmed = local.unconfirmed,
    ports = sdkValues(local.ports.len(), local.ports::get) {
        BridgePortUi(it.key, it.protoId, it.port, it.hidden, it.label, it.description)
    },
)

private fun bridgeAccess(access: SidecarBridgeAccess): BridgeAccessUi {
    val deciders = access.deciders
    val hours = access.hourChoices
    return BridgeAccessUi(
        read = access.read.toPage(),
        stateId = access.stateId,
        deciders = sdkValues(deciders.len(), deciders::get) { BridgeDeciderUi(it.memberId, it.name, it.you, it.forId) },
        deciderCount = access.deciderCount,
        roleIds = access.roleIds.texts(),
        count = access.count,
        adminToo = access.adminToo,
        hourChoices = List(hours.len().toInt()) { hours.get(it.toLong()) },
        hours = access.hours,
        forMillis = access.forMillis,
        askedMillis = access.askedMillis,
        untilMillis = access.untilMillis,
        againMillis = access.againMillis,
        canAsk = access.canAsk,
        canCancel = access.canCancel,
        stepId = access.stepId,
    )
}

private fun bridgeRule(rule: SidecarBridgeRule) = BridgeRuleUi(
    read = rule.read.toPage(),
    id = rule.id,
    fix = rule.fix,
    unplannedId = rule.unplannedId,
    rule = rule.rule,
    ownCount = rule.ownCount,
    memberCount = rule.memberCount,
    taggedCount = rule.taggedCount,
    canAdd = rule.canAdd,
    stepId = rule.stepId,
)
