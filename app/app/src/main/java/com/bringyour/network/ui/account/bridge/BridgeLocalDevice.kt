package com.bringyour.network.ui.account.bridge

/** A native label or hide applies to the local overlay port, including every service on it. */
internal data class BridgePort(val proto: String, val number: Int) {
    override fun toString() = "${proto.uppercase()} $number"
}

internal data class BridgeLocalPort(val port: BridgePort, val hidden: Boolean, val entries: List<BridgeEndpoint>)
internal data class BridgeLocalDevice(val id: String, val hidden: Boolean, val ports: List<BridgeLocalPort>)

internal fun bridgeLocalDevice(json: String, localId: String, selectedId: String): BridgeLocalDevice? {
    if (localId.isBlank() || selectedId != localId) return null
    val device = rawBridgeDevices(json).singleOrNull { it.thisDevice } ?: return null
    if (device.sidecar != localId || device.suspended || device.withheld != null && device.withheld != "hidden") return null
    if (device.withheld == "hidden") return BridgeLocalDevice(device.sidecar, true, emptyList())
    val ports = device.entries.filter {
        it.kind in setOf("socket", "map", "forward", "ssh") && it.port in 1..65535 && it.proto in setOf("tcp", "udp") &&
            ((it.published && !it.hidden && it.badge == "listed") || (it.hidden && it.badge == "hidden"))
    }.groupBy { BridgePort(it.proto, it.port) }.mapNotNull { (port, entries) ->
        val hidden = entries.map { it.hidden }.distinct().singleOrNull() ?: return@mapNotNull null
        BridgeLocalPort(port, hidden, entries)
    }
    return BridgeLocalDevice(device.sidecar, false, ports)
}

internal sealed interface BridgeLocalAction {
    val id: String
    data class Device(override val id: String, val hide: Boolean) : BridgeLocalAction
    data class HidePort(override val id: String, val local: BridgeLocalPort, val hide: Boolean) : BridgeLocalAction
    data class Label(override val id: String, val local: BridgeLocalPort, val text: String, val serviceType: String) : BridgeLocalAction
}

internal fun BridgeLocalDevice.permits(action: BridgeLocalAction): Boolean {
    if (action.id != id) return false
    return when (action) {
        is BridgeLocalAction.Device -> hidden != action.hide
        is BridgeLocalAction.HidePort -> !hidden && action.local.hidden != action.hide && ports.singleOrNull { it.port == action.local.port } == action.local
        is BridgeLocalAction.Label -> !hidden && !action.local.hidden && action.text.none(Char::isISOControl) && action.serviceType.none { it.isISOControl() || it.isWhitespace() } &&
            (action.text.isNotEmpty() || action.serviceType.isEmpty()) &&
            ports.singleOrNull { it.port == action.local.port } == action.local
    }
}
