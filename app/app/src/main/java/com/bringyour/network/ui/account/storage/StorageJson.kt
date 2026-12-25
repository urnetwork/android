package com.bringyour.network.ui.account.storage

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/*
 * Storage().State()'s JSON (the sdk's sidecarStorageState, sidecar_storage.go,
 * with SidecarStorageStatus, SidecarMigration, SidecarPairing and the export
 * under the sdk's json names), decoded through the shared [SidecarJson]: a
 * field the app does not read is skipped, and one the sdk leaves out takes
 * its default, which is the sdk's own omitted value (0, "", false). Ids are
 * the sdk's text form.
 */

@Serializable
private class StorageStateWire(
    val status: StorageStatusWire? = null,
    val migrations: List<StorageMigrationWire>? = null,
    @SerialName("pairing_open") val pairingOpen: Boolean = false,
    @SerialName("pairing_open_until_millis") val pairingOpenUntilMillis: Long = 0,
    val pairings: List<StoragePairingWire>? = null,
    val candidates: List<StoragePairCandidateWire>? = null,
    val export: StorageExportWire? = null,
    @SerialName("backup_applied") val backupApplied: Boolean = false,
    val unavailable: List<StorageUnavailableWire>? = null,
)

@Serializable
private class StorageStatusWire(
    val mode: String = "",
    val holder: String = "",
    @SerialName("holder_id") val holderId: String? = null,
    @SerialName("holder_this") val holderThis: Boolean = false,
    @SerialName("holder_enclave") val holderEnclave: Boolean = false,
    @SerialName("holder_provider") val holderProvider: String = "",
    @SerialName("holder_end_millis") val holderEndMillis: Long = 0,
    @SerialName("holder_cloud") val holderCloud: String = "",
    @SerialName("holder_account") val holderAccount: String = "",
    @SerialName("grace_kind") val graceKind: String = "",
    @SerialName("grace_end_millis") val graceEndMillis: Long = 0,
    @SerialName("grace_warning_millis") val graceWarningMillis: Long = 0,
    val clearable: Boolean = false,
    val backup: Boolean = false,
    @SerialName("backup_recovery") val backupRecovery: Boolean = false,
    @SerialName("store_byte_count") val storeByteCount: Long = 0,
    @SerialName("cap_byte_count") val capByteCount: Long = 0,
    @SerialName("disk_byte_count") val diskByteCount: Long = 0,
    @SerialName("disk_free_byte_count") val diskFreeByteCount: Long = 0,
    val full: Boolean = false,
    val format2: Boolean = false,
    @SerialName("format2_purge") val format2Purge: Boolean = false,
    @SerialName("format2_drop") val format2Drop: Boolean = false,
    @SerialName("cache_byte_count") val cacheByteCount: Long = 0,
    @SerialName("cache_cap_byte_count") val cacheCapByteCount: Long = 0,
    @SerialName("queued_count") val queuedCount: Int = 0,
    @SerialName("holder_reachable") val holderReachable: Boolean = false,
    @SerialName("holder_unasked") val holderUnasked: Boolean = false,
    @SerialName("migration_byte_count") val migrationByteCount: Long = 0,
    @SerialName("migration_count") val migrationCount: Int = 0,
    val migration: String = "",
    @SerialName("paired_count") val pairedCount: Int = 0,
    @SerialName("pairing_pending") val pairingPending: Boolean = false,
)

@Serializable
private class StorageMigrationRepoWire(
    @SerialName("repo_id") val repoId: String? = null,
    val name: String = "",
    val kind: String = "",
    @SerialName("byte_count") val byteCount: Long = 0,
    val step: String = "",
    val finished: Boolean = false,
)

@Serializable
private class StorageMigrationClashWire(
    @SerialName("clash_id") val clashId: String? = null,
    val open: Boolean = false,
)

@Serializable
private class StorageMigrationWire(
    @SerialName("migration_id") val migrationId: String? = null,
    val reason: String = "",
    val source: String = "",
    @SerialName("source_name") val sourceName: String = "",
    val destination: String = "",
    @SerialName("destination_name") val destinationName: String = "",
    val state: String = "",
    val driver: Boolean = false,
    @SerialName("held_elsewhere") val heldElsewhere: Boolean = false,
    val repos: List<StorageMigrationRepoWire>? = null,
    val clashes: List<StorageMigrationClashWire>? = null,
    @SerialName("byte_count") val byteCount: Long = 0,
    @SerialName("moved_byte_count") val movedByteCount: Long = 0,
    val code: String = "",
    val message: String = "",
)

@Serializable
private class StoragePairCandidateWire(
    @SerialName("sidecar_id") val peerId: String = "",
    val name: String = "",
    val state: String = "",
    @SerialName("this") val thisDevice: Boolean = false,
    @SerialName("read_only") val readOnly: Boolean = false,
    val ephemeral: Boolean = false,
)

@Serializable
private class StoragePairingWire(
    @SerialName("pairing_id") val pairingId: String? = null,
    @SerialName("peer_id") val peerId: String? = null,
    val peer: String = "",
    val state: String = "",
    val number: String = "",
    val confirmed: Boolean = false,
    @SerialName("peer_confirmed") val peerConfirmed: Boolean = false,
    val receiver: Boolean = false,
    @SerialName("unpaired_by_peer") val unpairedByPeer: Boolean = false,
    @SerialName("hand_off_pending") val handOffPending: Boolean = false,
    @SerialName("unpair_needs_confirmation") val unpairNeedsConfirmation: Boolean = false,
    @SerialName("since_millis") val sinceMillis: Long = 0,
)

@Serializable
private class StorageExportWire(
    val state: String = "",
    @SerialName("byte_count") val byteCount: Long = 0,
    @SerialName("written_byte_count") val writtenByteCount: Long = 0,
    @SerialName("kept_byte_count") val keptByteCount: Long = 0,
    val code: String = "",
    val message: String = "",
)

@Serializable
private class StorageUnavailableWire(
    val part: String = "",
    val code: String = "",
    val message: String = "",
)

// a repo's step once a skip left it in the source (the core's SidecarMigrationStepSkipped)
private const val STORAGE_REPO_STEP_SKIPPED = "skipped"

/**
 * State()'s JSON as the app's [StorageState], or null where it does not
 * decode, or where a count or size it carries is negative: the screen then
 * draws the storage as unread, never a made-up one. A migration with no id,
 * or a part the app does not know, is left out, since nothing could act on it
 * or name it.
 */
internal fun decodeStorageState(json: String): StorageState? {
    val wire = try {
        SidecarJson.decodeFromString(StorageStateWire.serializer(), json)
    } catch (_: SerializationException) {
        return null
    } catch (_: IllegalArgumentException) {
        return null
    }
    val status = wire.status?.let { statusOf(it) ?: return null }
    val migrations = (wire.migrations ?: emptyList()).mapNotNull { migration ->
        val id = migration.migrationId?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        if (migration.byteCount < 0 || migration.movedByteCount < 0) return null
        val repos = (migration.repos ?: emptyList()).map { repo ->
            if (repo.byteCount < 0) return null
            StorageMigrationRepo(
                repoId = repo.repoId.orEmpty(),
                name = repo.name,
                kind = repo.kind,
                byteCount = repo.byteCount,
                finished = repo.finished,
                skipped = repo.step == STORAGE_REPO_STEP_SKIPPED,
            )
        }
        StorageMigration(
            migrationId = id,
            reason = migration.reason,
            source = migration.source,
            sourceName = migration.sourceName,
            destination = migration.destination,
            destinationName = migration.destinationName,
            state = StorageMigrationState.of(migration.state),
            driver = migration.driver,
            heldElsewhere = migration.heldElsewhere,
            repos = repos,
            byteCount = migration.byteCount,
            movedByteCount = migration.movedByteCount,
            openClashCount = (migration.clashes ?: emptyList()).count { it.open },
            code = migration.code,
            message = migration.message,
        )
    }
    val pairings = (wire.pairings ?: emptyList()).mapNotNull { pairing ->
        val peerId = pairing.peerId?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        StoragePairing(
            pairingId = pairing.pairingId.orEmpty(),
            peerId = peerId,
            peer = pairing.peer,
            state = pairing.state,
            number = pairing.number,
            sinceMillis = pairing.sinceMillis,
            confirmed = pairing.confirmed,
            peerConfirmed = pairing.peerConfirmed,
            receiver = pairing.receiver,
            unpairedByPeer = pairing.unpairedByPeer,
            handOffPending = pairing.handOffPending,
            unpairNeedsConfirmation = pairing.unpairNeedsConfirmation,
        )
    }
    val export = wire.export?.let { export ->
        if (export.byteCount < 0 || export.writtenByteCount < 0 || export.keptByteCount < 0) return null
        StorageExport(
            state = export.state,
            byteCount = export.byteCount,
            writtenByteCount = export.writtenByteCount,
            keptByteCount = export.keptByteCount,
            code = export.code,
            message = export.message,
        )
    }
    val unavailable = (wire.unavailable ?: emptyList()).mapNotNull { row ->
        StoragePart.of(row.part)?.let { StorageUnavailable(it, row.code, row.message) }
    }
    return StorageState(
        status = status,
        migrations = migrations,
        pairingOpen = wire.pairingOpen,
        pairingOpenUntilMillis = wire.pairingOpenUntilMillis,
        pairings = pairings,
        candidates = wire.candidates.orEmpty().mapNotNull {
            if (it.thisDevice || it.readOnly || it.ephemeral || it.state != "live" || it.peerId.isBlank()) null
            else StoragePairCandidate(it.peerId, it.name)
        },
        export = export,
        backupApplied = wire.backupApplied,
        unavailable = unavailable,
    )
}

/** The status, or null where a count or size is negative. */
private fun statusOf(wire: StorageStatusWire): StorageStatus? {
    val counts = listOf(
        wire.storeByteCount, wire.capByteCount, wire.diskByteCount, wire.diskFreeByteCount,
        wire.cacheByteCount, wire.cacheCapByteCount, wire.migrationByteCount,
        wire.queuedCount.toLong(), wire.migrationCount.toLong(), wire.pairedCount.toLong(),
    )
    if (counts.any { it < 0 }) return null
    return StorageStatus(
        mode = StorageMode.of(wire.mode),
        holder = wire.holder,
        holderId = wire.holderId.orEmpty(),
        holderThis = wire.holderThis,
        holderEnclave = wire.holderEnclave,
        holderProvider = wire.holderProvider,
        holderEndMillis = wire.holderEndMillis,
        holderCloud = wire.holderCloud,
        holderAccount = wire.holderAccount,
        graceKind = StorageGraceKind.of(wire.graceKind),
        graceEndMillis = wire.graceEndMillis,
        graceWarningMillis = wire.graceWarningMillis,
        clearable = wire.clearable,
        backup = wire.backup,
        backupRecovery = wire.backupRecovery,
        storeByteCount = wire.storeByteCount,
        capByteCount = wire.capByteCount,
        diskByteCount = wire.diskByteCount,
        diskFreeByteCount = wire.diskFreeByteCount,
        full = wire.full,
        format = StorageFormat(on = wire.format2, purge = wire.format2Purge, drop = wire.format2Drop),
        cacheByteCount = wire.cacheByteCount,
        cacheCapByteCount = wire.cacheCapByteCount,
        queuedCount = wire.queuedCount,
        holderReachable = wire.holderReachable,
        holderUnasked = wire.holderUnasked,
        migrationByteCount = wire.migrationByteCount,
        migrationCount = wire.migrationCount,
        migration = wire.migration,
        pairedCount = wire.pairedCount,
        pairingPending = wire.pairingPending,
    )
}
