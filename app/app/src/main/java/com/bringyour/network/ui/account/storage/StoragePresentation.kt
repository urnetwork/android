package com.bringyour.network.ui.account.storage

import com.bringyour.network.ui.shell.MigrationBar
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * Pure functions from the storage as read to what ST1 to ST4 draw. Each
 * answers null, or the bar's None, where the read does not say enough: a line
 * is drawn from what the sdk reported or not at all, never from a guess.
 * Sizes stay byte counts; the screen formats them for the person's locale.
 */

/** A holder's, a provider's or an account's name, plain within a line: no direction overrides, no line breaks. */
internal fun storagePlainName(name: String): String = buildString {
    for (character in name) {
        when {
            character in '‪'..'‮' || character in '⁦'..'⁩' -> Unit
            character.isISOControl() || character == ' ' || character == ' ' -> append(' ')
            else -> append(character)
        }
    }
}.trim()

/** The cloud a holder VM runs in (owner decision 817), as the status names it. */
internal enum class StorageCloud(val id: String) {
    GCP("gcp"),
    AWS("aws"),
    ;

    companion object {
        fun of(id: String): StorageCloud? = entries.firstOrNull { it.id == id }
    }
}

/** ST3's first lines: where the network's data lives, in plain words. */
internal sealed interface StorageWhere {
    // Community with no store indexer: "On this device", after "Your data lives on your devices, ..."
    data object Island : StorageWhere

    // "On nas, your store indexer"
    data class Indexer(val holder: String) : StorageWhere

    // "On ravenwood-store, your VM in Google Cloud project sam-home", and that the cloud can read its memory (CL4)
    data class CloudVm(val holder: String, val cloud: StorageCloud, val account: String) : StorageWhere

    // a provider's indexer enclave: "Your data lives on your indexer enclave, on its disk at Hippius. ..." (ST17)
    data class ProviderEnclave(val provider: String, val endMillis: Long) : StorageWhere

    // a confidential VM in the person's own cloud: no countdown, their cloud bills it
    data class CloudEnclave(val cloud: StorageCloud, val account: String) : StorageWhere

    // Pro and Team: the hosted store, and in a grace its kind and end (ST14)
    data class Hosted(val graceKind: StorageGraceKind?, val graceEndMillis: Long) : StorageWhere
}

/**
 * Where the data lives, or null where the status does not say: an unknown
 * mode, a network store with no holder name, or a cloud this app does not
 * know.
 */
internal fun storageWhere(status: StorageStatus?): StorageWhere? {
    status ?: return null
    return when (status.mode) {
        null -> null
        StorageMode.HOSTED -> StorageWhere.Hosted(
            graceKind = status.graceKind,
            graceEndMillis = if (status.graceKind == null) 0 else status.graceEndMillis,
        )
        StorageMode.ISLAND -> StorageWhere.Island
        StorageMode.NETWORK -> {
            val holder = storagePlainName(status.holder)
            val account = storagePlainName(status.holderAccount)
            val cloud = if (status.holderCloud.isEmpty()) null else StorageCloud.of(status.holderCloud) ?: return null
            when {
                status.holderEnclave && cloud != null ->
                    if (account.isEmpty()) null else StorageWhere.CloudEnclave(cloud, account)
                status.holderEnclave -> storagePlainName(status.holderProvider).takeIf { it.isNotEmpty() }
                    ?.let { StorageWhere.ProviderEnclave(it, status.holderEndMillis) }
                cloud != null ->
                    if (holder.isEmpty() || account.isEmpty()) null else StorageWhere.CloudVm(holder, cloud, account)
                holder.isEmpty() -> null
                else -> StorageWhere.Indexer(holder)
            }
        }
    }
}

/** ST3's "this device's part" and ST4's cap it offers. */
internal sealed interface StorageDevicePart {
    // this device holds the store: its size, its cap (0 none), the disk's room, whether it is full, and its format
    data class Holder(
        val storeByteCount: Long,
        val capByteCount: Long,
        val diskByteCount: Long,
        val diskFreeByteCount: Long,
        val full: Boolean,
        val format: StorageFormat = StorageFormat(),
    ) : StorageDevicePart

    // another device holds it: this device's cache and the cache's cap (0 none), Community only
    data class Cache(val cacheByteCount: Long, val cacheCapByteCount: Long) : StorageDevicePart
}

/**
 * This device's part, or null where it has none to show: on Pro and Team,
 * whose hosted store has no cap or cache of this device's own (ST3), and
 * where the status says nothing.
 */
internal fun storageDevicePart(status: StorageStatus?): StorageDevicePart? {
    status ?: return null
    return when (status.mode) {
        null, StorageMode.HOSTED -> null
        StorageMode.ISLAND, StorageMode.NETWORK -> if (status.holderThis) {
            StorageDevicePart.Holder(
                storeByteCount = status.storeByteCount,
                capByteCount = status.capByteCount,
                diskByteCount = status.diskByteCount,
                diskFreeByteCount = status.diskFreeByteCount,
                full = status.full,
                format = status.format,
            )
        } else if (status.mode == StorageMode.NETWORK) {
            StorageDevicePart.Cache(status.cacheByteCount, status.cacheCapByteCount)
        } else {
            // an island this device does not hold is no state the sdk names
            null
        }
    }
}

// the unit a cap is typed in, the one the screen's own sizes are drawn in (Formatter's GB)
private val STORAGE_CAP_UNIT_BYTE_COUNT = BigDecimal(1_000_000_000)

/** A cap as the editor's field first shows it, exact, so a cap saved untouched stays what it was. */
internal fun storageCapText(byteCount: Long): String =
    if (byteCount <= 0) "" else BigDecimal(byteCount).divide(STORAGE_CAP_UNIT_BYTE_COUNT).stripTrailingZeros().toPlainString()

/**
 * The bytes of a cap typed in GB, in any script's digits, with a point or a
 * comma for its fraction; null for what is no size above zero, so nothing is
 * sent. 0 is never the answer: it would mean no cap, which is a choice of its
 * own.
 */
internal fun storageCapBytes(text: String): Long? {
    val plain = StringBuilder()
    for (character in text.trim()) {
        when {
            character.isDigit() -> plain.append(Character.digit(character, 10))
            character == '.' || character == ',' || character == '\u066B' -> plain.append('.')
            else -> return null
        }
    }
    val size = plain.toString().toBigDecimalOrNull() ?: return null
    val byteCount = size.multiply(STORAGE_CAP_UNIT_BYTE_COUNT).setScale(0, RoundingMode.DOWN)
    if (byteCount < BigDecimal.ONE || byteCount > BigDecimal(Long.MAX_VALUE)) return null
    return byteCount.toLong()
}

/** What the person is asked before a change of the format is sent (ST4). */
internal enum class StorageFormatQuestion { ON, OFF, PURGE, DROP }

/**
 * The question a change of the format from [shown] to [next] asks first: what
 * turning it on or off does, and of a deletion that it is for good. Null where
 * nothing is to be asked: no change, or a deletion turned off, which only
 * keeps more. One switch moves at a time, so one question is enough.
 */
internal fun storageFormatQuestion(shown: StorageFormat, next: StorageFormat): StorageFormatQuestion? = when {
    next.on && !shown.on -> StorageFormatQuestion.ON
    !next.on && shown.on -> StorageFormatQuestion.OFF
    next.purge && !shown.purge -> StorageFormatQuestion.PURGE
    next.drop && !shown.drop -> StorageFormatQuestion.DROP
    else -> null
}

/**
 * "Storage full on nas" (ST2): the holder's name while its store is at its
 * cap, on the holder and on the devices whose changes it refuses; null
 * otherwise.
 */
internal fun storageFullHolder(status: StorageStatus?): String? {
    status ?: return null
    if (!status.full || status.mode == null || status.mode == StorageMode.HOSTED) return null
    return storagePlainName(status.holder).takeIf { it.isNotEmpty() }
}

/**
 * The quiet sync status's snapshot (ST2): only where a store indexer holds the
 * network's store and this device is not it, whose changes wait in its write
 * queue for the holder. Null elsewhere: an island and the holder itself
 * queue nothing, and the hosted store's sync is not this line's.
 */
internal fun storageSyncStatusInput(status: StorageStatus?): StorageSyncStatusInput? {
    status ?: return null
    if (status.mode != StorageMode.NETWORK || status.holderThis) return null
    return StorageSyncStatusInput(
        holderName = status.holder,
        holderReachability = when {
            status.holderReachable -> StorageHolderReachability.Reachable
            status.holderUnasked -> StorageHolderReachability.Unasked
            else -> StorageHolderReachability.Offline
        },
        queuedCount = status.queuedCount,
    )
}

/**
 * Whether ST3 offers "Include in this phone's backup" (Q-UI-72): only where
 * this phone holds its own storage, its island, which is the network's store
 * while the phone gives it to the store indexer it named. Its state is the
 * status's Backup.
 */
internal fun storageOffersBackup(status: StorageStatus?): Boolean =
    status != null && (status.mode == StorageMode.ISLAND || status.mode == StorageMode.NETWORK) &&
        status.holderThis && !status.clearable

/**
 * The migration bar (ST1) for the storage as read. None while the status
 * names no content outside the current store (its migration bytes are the
 * bar's gate), and None where the read cannot say what waits; otherwise the
 * oldest migration that is not over draws the bar: its progress while it
 * moves, else what waits, where and how much. Once every migration is done,
 * a repo a skip left in its source keeps the bar in quieter words. Content
 * the status counts with no migration listed draws the bar with its size
 * alone, so content outside the store is never hidden.
 */
internal fun migrationBarOf(state: StorageState?): MigrationBar {
    val status = state?.status ?: return MigrationBar.None
    if (status.migrationByteCount <= 0) return MigrationBar.None
    val open = state.migrations.firstOrNull {
        it.state != null && it.state != StorageMigrationState.DONE && it.state != StorageMigrationState.FAILED
    }
    if (open != null) {
        val destination = storagePlainName(open.destinationName).ifEmpty {
            // a network store's own holder, where the migration names none yet
            if (open.destination == StorageMode.NETWORK.id || status.mode == StorageMode.NETWORK) {
                storagePlainName(status.holder)
            } else {
                ""
            }
        }
        val source = storagePlainName(open.sourceName)
        when (open.state) {
            StorageMigrationState.RUNNING, StorageMigrationState.PAUSED ->
                if (destination.isNotEmpty() && open.byteCount > 0) {
                    return MigrationBar.Moving(
                        destination = destination,
                        movedByteCount = open.movedByteCount.coerceAtMost(open.byteCount),
                        byteCount = open.byteCount,
                        paused = open.state == StorageMigrationState.PAUSED,
                    )
                }
            else -> {
                val waiting = open.repos.filter { !it.finished }
                if (destination.isNotEmpty() && source.isNotEmpty() && waiting.isNotEmpty()) {
                    return MigrationBar.Waiting(
                        repoCount = waiting.size,
                        byteCount = waiting.sumOf { it.byteCount },
                        source = source,
                        destination = destination,
                    )
                }
            }
        }
        return MigrationBar.Outside(status.migrationByteCount)
    }
    val skipped = state.migrations.asReversed().firstNotNullOfOrNull { migration ->
        migration.repos.firstOrNull { it.skipped }?.let { repo -> migration to repo }
    }
    if (skipped != null) {
        val (migration, repo) = skipped
        val name = storagePlainName(repo.name)
        val source = storagePlainName(migration.sourceName)
        if (name.isNotEmpty() && source.isNotEmpty()) return MigrationBar.Skipped(repo = name, source = source)
    }
    return MigrationBar.Outside(status.migrationByteCount)
}
