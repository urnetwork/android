package com.bringyour.network.ui.account.bridge

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

@Serializable
private data class BridgeListSnapshot(val v: Int, val devices: List<BridgeDevice>)

@Serializable
internal data class BridgeDevice(
    val sidecar: String,
    val name: String = "",
    @SerialName("private_name") val privateName: String = "",
    val address: String = "",
    val whose: String,
    private val online: Boolean = false,
    val badge: String = "",
    val waiting: String = "",
    val withheld: String? = null,
    val suspended: Boolean = false,
    val truncated: Boolean = false,
    val entries: List<BridgeEndpoint>,
) {
    val thisDevice: Boolean get() = whose == "this_device"

    val status: BridgeDeviceStatus
        get() = when {
            suspended -> BridgeDeviceStatus.Suspended
            badge == "offline" -> BridgeDeviceStatus.Offline
            badge == "waiting" || waiting.isNotEmpty() ||
                withheld in setOf("disclosure", "device", "network_ack") -> BridgeDeviceStatus.Waiting
            withheld != null -> BridgeDeviceStatus.Unavailable
            badge == "no_address" -> BridgeDeviceStatus.NoAddress
            badge == "not_from_here" -> BridgeDeviceStatus.NotFromHere
            else -> BridgeDeviceStatus.None
        }

    val hasCurrentEmptyList: Boolean
        get() = online && entries.isEmpty() && !truncated && when (status) {
            BridgeDeviceStatus.None, BridgeDeviceStatus.NoAddress, BridgeDeviceStatus.NotFromHere -> true
            BridgeDeviceStatus.Waiting, BridgeDeviceStatus.Unavailable, BridgeDeviceStatus.Suspended,
            BridgeDeviceStatus.Offline -> false
        }
}

internal enum class BridgeDeviceStatus { None, Waiting, Unavailable, Suspended, Offline, NoAddress, NotFromHere }

@Serializable
internal data class BridgeEndpoint(
    val kind: String,
    val proto: String = "",
    val port: Int = 0,
    val address: String = "",
    @SerialName("private_name") val privateName: String = "",
    val name: String = "",
    @SerialName("desc") val description: String = "",
    val badge: String = "",
    val hidden: Boolean = false,
) {
    val published: Boolean
        get() = !hidden && when (badge) {
            "hidden", "this_device_only", "not_over_overlay", "map_it" -> false
            else -> true
        }
}

/** Section 26.8's List answer. Its order already puts this device first. */
internal fun decodeBridgeDevices(json: String): List<BridgeDevice> {
    val snapshot = SidecarJson.decodeFromString<BridgeListSnapshot>(json)
    if (snapshot.v != 1) throw SerializationException("Unsupported listeners list version")
    if (snapshot.devices.any { it.sidecar.isBlank() } ||
        snapshot.devices.distinctBy { it.sidecar }.size != snapshot.devices.size
    ) {
        throw SerializationException("Invalid listeners device identity")
    }
    return snapshot.devices.map { device ->
        val entries = if (device.suspended || device.withheld != null) {
            emptyList()
        } else {
            device.entries.filter { endpoint -> endpoint.published }
        }
        device.copy(entries = entries)
    }
}
