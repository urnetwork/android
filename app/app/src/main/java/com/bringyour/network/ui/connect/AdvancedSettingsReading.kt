package com.bringyour.network.ui.connect

import com.bringyour.sdk.AdvancedSettingsViewController
import com.bringyour.sdk.ConnectLocation

/**
 * One reading of the Advanced panel, the snapshot of the sdk's
 * AdvancedSettingsViewController, as the drawer's row and the editor draw it:
 * every value and list taken off the gomobile objects, each a call over JNI.
 * AdvancedSettingsViewModel reads it off the main thread and publishes it on
 * the main thread (readAdvancedSettings). Before this, the screen drew the
 * gomobile snapshot itself, so each value and every list item was a call over
 * JNI on the main thread at every redraw, and the speed check redraws at each
 * of its reports. The stats screens had the same pattern (factury
 * crash/android A12).
 *
 * The values are the sdk's, copied as they are: no rule of the app's.
 */
class AdvancedSettingsReading(
    val minProviders: Long,
    val minProvidersLowerBound: Long,
    val minProvidersUpperBound: Long,
    val maxProviders: Long,
    val maxProvidersLowerBound: Long,
    val maxProvidersUpperBound: Long,
    val residentialOnly: Boolean,
    val uniqueIp: Boolean,
    // New address, under Unique IP while it is on: whether it can be pressed,
    // and one of Sdk.AdvancedNewAddressNote* beside it
    val newAddressEnabled: Boolean,
    val newAddressNote: String,
    // the row's chips
    val chips: List<AdvancedSummaryChip>,
    val carrierId: String,
    val carrierName: String,
    val carrierEnabled: Boolean,
    // one of Sdk.AdvancedRowReason*, "" when the row picks
    val carrierReason: String,
    val carriers: List<AdvancedCarrierReading>,
    val carriersLoading: Boolean,
    val carriersFailed: Boolean,
    val fixedIpBackup: ConnectLocation?,
    val fixedIpBackupEnabled: Boolean,
    val fixedIpBackupReason: String,
    val useNearbyLocations: Boolean,
    val postQuantumEncryption: Boolean,
    // whether the panel has the switch at all
    val postQuantumEncryptionAvailable: Boolean,
    // one of Sdk.ExitFilterStatus*
    val exitFilterStatus: String,
    val speedConnected: Boolean,
    val speedHasSlowProviders: Boolean,
    // one of Sdk.ProviderSpeedButton*
    val speedButton: String,
    val speedRows: List<AdvancedSpeedRowReading>,
)

/** A carrier of the carrier picker, as the snapshot gives it (AdvancedCarrier). */
data class AdvancedCarrierReading(
    val carrierId: String,
    val name: String,
    val providerCount: Long,
    val selected: Boolean,
)

/**
 * A row of the speed check, as the snapshot gives it (AdvancedSpeedRow);
 * [clientId] is the provider's client id, "" when the row has none.
 */
data class AdvancedSpeedRowReading(
    val clientId: String,
    val place: String,
    // one of Sdk.ProviderSpeedState*
    val state: String,
    val hasLatency: Boolean,
    val latencyMillis: Long,
    val hasSpeed: Boolean,
    val speedMbps: Long,
    // the test could measure no more: the provider may be faster
    val speedAtLeast: Boolean,
    val slow: Boolean,
    // too old to answer the speed test: "Speed test not supported" in place
    // of its speed
    val legacy: Boolean,
    val removable: Boolean,
    // one of Sdk.ProviderSpeedIndicator*
    val indicator: String,
    val indicatorProgress: Double,
    // one of Sdk.ProviderSpeedTone*
    val tone: String,
)

/**
 * The panel's snapshot read whole, or null while the panel has none. Off the
 * main thread: every value is a call over JNI.
 */
internal fun readAdvancedSettings(vc: AdvancedSettingsViewController): AdvancedSettingsReading? {
    val snapshot = vc.snapshot ?: return null
    return AdvancedSettingsReading(
        minProviders = snapshot.minProviders,
        minProvidersLowerBound = snapshot.minProvidersLowerBound,
        minProvidersUpperBound = snapshot.minProvidersUpperBound,
        maxProviders = snapshot.maxProviders,
        maxProvidersLowerBound = snapshot.maxProvidersLowerBound,
        maxProvidersUpperBound = snapshot.maxProvidersUpperBound,
        residentialOnly = snapshot.residentialOnly,
        uniqueIp = snapshot.uniqueIp,
        newAddressEnabled = snapshot.newAddressEnabled,
        newAddressNote = snapshot.newAddressNote,
        chips = advancedSummaryChips(snapshot.chips),
        carrierId = snapshot.carrierId,
        carrierName = snapshot.carrierName,
        carrierEnabled = snapshot.carrierEnabled,
        carrierReason = snapshot.carrierReason,
        carriers = advancedCarriers(snapshot.carriers).map { carrier ->
            AdvancedCarrierReading(
                carrierId = carrier.carrierId,
                name = carrier.name,
                providerCount = carrier.providerCount,
                selected = carrier.selected,
            )
        },
        carriersLoading = snapshot.carriersLoading,
        carriersFailed = snapshot.carriersFailed,
        fixedIpBackup = snapshot.fixedIpBackup,
        fixedIpBackupEnabled = snapshot.fixedIpBackupEnabled,
        fixedIpBackupReason = snapshot.fixedIpBackupReason,
        useNearbyLocations = snapshot.useNearbyLocations,
        postQuantumEncryption = snapshot.postQuantumEncryption,
        postQuantumEncryptionAvailable = snapshot.postQuantumEncryptionAvailable,
        exitFilterStatus = snapshot.exitFilterStatus,
        speedConnected = snapshot.speedConnected,
        speedHasSlowProviders = snapshot.speedHasSlowProviders,
        speedButton = snapshot.speedButton,
        speedRows = advancedSpeedRows(snapshot.speedRows).map { row ->
            AdvancedSpeedRowReading(
                clientId = row.clientId?.idStr.orEmpty(),
                place = row.place,
                state = row.state,
                hasLatency = row.hasLatency,
                latencyMillis = row.latencyMillis,
                hasSpeed = row.hasSpeed,
                speedMbps = row.speedMbps,
                speedAtLeast = row.speedAtLeast,
                slow = row.slow,
                legacy = row.legacy,
                removable = row.removable,
                indicator = row.indicator,
                indicatorProgress = row.indicatorProgress,
                tone = row.tone,
            )
        },
    )
}
