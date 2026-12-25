package com.bringyour.network.ui.account.storage

/** Unasked: no dial of the holder ended since the app started, so only what waits for it is known. */
internal enum class StorageHolderReachability { Reachable, Unasked, Offline }

/** Only the current storage owner can supply this snapshot. The count is the write queue. */
internal data class StorageSyncStatusInput(
    val holderName: String,
    val holderReachability: StorageHolderReachability,
    val queuedCount: Int,
)

internal sealed interface StorageSyncStatusPresentation {
    val holderName: String

    data class Waiting(override val holderName: String, val queuedCount: Int) : StorageSyncStatusPresentation
    data class Offline(override val holderName: String, val queuedCount: Int) : StorageSyncStatusPresentation
}

/** A missing or incomplete snapshot supplies no holder or queue status. */
internal fun presentStorageSyncStatus(input: StorageSyncStatusInput?): StorageSyncStatusPresentation? {
    if (input == null || input.queuedCount < 0 ||
        (input.holderReachability != StorageHolderReachability.Offline && input.queuedCount == 0)
    ) return null

    val holder = storagePlainName(input.holderName)
    if (holder.isEmpty()) return null

    return when (input.holderReachability) {
        StorageHolderReachability.Reachable, StorageHolderReachability.Unasked ->
            StorageSyncStatusPresentation.Waiting(holder, input.queuedCount)
        StorageHolderReachability.Offline -> StorageSyncStatusPresentation.Offline(holder, input.queuedCount)
    }
}
