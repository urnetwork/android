package com.bringyour.network.ui.account.bridge

import com.bringyour.network.sidecar.SidecarJson
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Transient

@Serializable
private data class BridgeListSnapshot(val v: Int, val devices: List<BridgeDevice>)

private val bridgeListTimeFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm'Z'", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

@Serializable
internal data class BridgeDevice(
    val sidecar: String,
    val name: String = "",
    @SerialName("private_name") val privateName: String = "",
    val address: String = "",
    val whose: String,
    private val online: Boolean = false,
    private val updated: String = "",
    val badge: String = "",
    val waiting: String = "",
    val withheld: String? = null,
    val suspended: Boolean = false,
    val truncated: Boolean = false,
    val entries: List<BridgeEndpoint>,
) {
    val thisDevice: Boolean get() = whose == "this_device"

    @Transient
    val updatedAtMillis: Long? = updated.takeUnless { it.isBlank() }?.let { timestamp ->
        runCatching {
            val time = LocalDateTime.parse(timestamp, bridgeListTimeFormat)
            time.toInstant(ZoneOffset.UTC).toEpochMilli().takeIf { it > 0 && time.year <= 9999 }
        }.getOrNull()
    }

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
    @SerialName("desc") val serviceSummary: String = "",
    val badge: String = "",
    val hidden: Boolean = false,
    @SerialName("open_url") val openUrl: String = "",
    val openable: Boolean = false,
    val rule: String = "",
    val target: String = "",
    val to: String = "",
    val until: String = "",
    val ask: Boolean = false,
    @SerialName("desc_by") val descriptionSource: String = "",
) {
    val published: Boolean
        get() = !hidden && when (badge) {
            "hidden", "this_device_only", "not_over_overlay", "map_it" -> false
            else -> true
        }
}

/** Section 26.8's List answer. Its order already puts this device first. */
internal fun decodeBridgeDevices(json: String): List<BridgeDevice> {
    return rawBridgeDevices(json).map { device ->
        val entries = if (device.suspended || device.withheld != null) emptyList() else device.entries.filter { it.published }
        device.copy(entries = entries)
    }
}

internal fun rawBridgeDevices(json: String): List<BridgeDevice> {
    val snapshot = SidecarJson.decodeFromString<BridgeListSnapshot>(json)
    if (snapshot.v != 1) throw SerializationException("Unsupported listeners list version")
    if (snapshot.devices.any { it.sidecar.isBlank() } ||
        snapshot.devices.distinctBy { it.sidecar }.size != snapshot.devices.size
    ) {
        throw SerializationException("Invalid listeners device identity")
    }
    return snapshot.devices
}
