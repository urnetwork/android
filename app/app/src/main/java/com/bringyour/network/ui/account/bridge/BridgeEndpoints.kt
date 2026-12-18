package com.bringyour.network.ui.account.bridge

import java.net.URI

internal sealed interface BridgePlace {
    data object Devices : BridgePlace
    data class Device(val id: String) : BridgePlace
    data class Blocked(val target: BridgeTarget, val from: BridgePlace) : BridgePlace
    data class Endpoints(val blockedOnly: Boolean = false, val kind: String? = null) : BridgePlace
}

internal data class BridgeTarget(val deviceId: String, val entry: BridgeEndpoint)

internal enum class BridgeEndpointAction { Copy, Open }

internal fun BridgeOverview.endpoint(target: BridgeTarget, action: BridgeEndpointAction): String? {
    val device = devices.singleOrNull { it.sidecar == target.deviceId } ?: return null
    if (device.suspended || device.withheld != null) return null
    val entry = device.entries.singleOrNull { it == target.entry && it.published } ?: return null
    if (entry.address.isBlank() || entry.address.any { it.isISOControl() || it.isWhitespace() }) return null
    if (action == BridgeEndpointAction.Copy) return entry.address
    if (!entry.openable || (entry.badge != "reachable" && !(device.thisDevice && entry.badge == "listed"))) return null
    // The native viewer emits only scheme://endpoint. Never turn a label, rule or guessed port into a link.
    val uri = runCatching { URI(entry.openUrl) }.getOrNull() ?: return null
    if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrEmpty() || uri.rawUserInfo != null ||
        uri.rawAuthority != entry.address || !uri.rawPath.isNullOrEmpty() || uri.rawQuery != null || uri.rawFragment != null
    ) return null
    return entry.openUrl
}

internal fun BridgeOverview.blocked(target: BridgeTarget): BridgeEndpoint? {
    val device = devices.singleOrNull { it.sidecar == target.deviceId && !it.suspended && it.withheld == null } ?: return null
    return device.entries.singleOrNull { it == target.entry && it.published && it.badge == "blocked" }
}

/** Only a published TLS row in this exact device view may open its sign-in settings. */
internal fun BridgeOverview.signInTarget(target: BridgeTarget): Boolean {
    val device = devices.singleOrNull { it.sidecar == target.deviceId && !it.suspended && it.withheld == null } ?: return false
    val entry = device.entries.singleOrNull { it == target.entry } ?: return false
    return entry.kind == "tls" && entry.published && entry.name.isNotBlank() && entry.port in 1..65535
}
