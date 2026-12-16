package com.bringyour.network.ui.storage

internal enum class StorageHolderReachability { Reachable, Offline }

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
        (input.holderReachability == StorageHolderReachability.Reachable && input.queuedCount == 0)
    ) return null

    val holder = buildString {
        for (character in input.holderName) {
            when {
                character in '\u202a'..'\u202e' || character in '\u2066'..'\u2069' -> Unit
                character.isISOControl() || character == '\u2028' || character == '\u2029' -> append(' ')
                else -> append(character)
            }
        }
    }.trim()
    if (holder.isEmpty()) return null

    return when (input.holderReachability) {
        StorageHolderReachability.Reachable -> StorageSyncStatusPresentation.Waiting(holder, input.queuedCount)
        StorageHolderReachability.Offline -> StorageSyncStatusPresentation.Offline(holder, input.queuedCount)
    }
}
