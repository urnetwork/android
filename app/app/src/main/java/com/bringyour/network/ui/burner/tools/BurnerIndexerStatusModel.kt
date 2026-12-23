package com.bringyour.network.ui.burner.tools

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerIndexerState
import java.util.concurrent.CancellationException

internal sealed interface BurnerIndexerStatus {
    data class Host(val state: SidecarHostState) : BurnerIndexerStatus
    data object Idle : BurnerIndexerStatus
    data object Loading : BurnerIndexerStatus
    data object Setup : BurnerIndexerStatus
    data object Unavailable : BurnerIndexerStatus
    data class Standing(val search: BurnerIndexerSearchStatus) : BurnerIndexerStatus
}

internal sealed interface BurnerIndexerSearchStatus {
    data object Loading : BurnerIndexerSearchStatus
    data object Unavailable : BurnerIndexerSearchStatus
    data class Available(val rows: List<BurnerSearchIndexerStatus>) : BurnerIndexerSearchStatus
}

internal fun pendingBurnerIndexerStatus(
    previous: BurnerIndexerStatus,
    sameOwnerRetry: Boolean,
): BurnerIndexerStatus = if (sameOwnerRetry && previous is BurnerIndexerStatus.Standing &&
    previous.search == BurnerIndexerSearchStatus.Unavailable
) {
    BurnerIndexerStatus.Standing(BurnerIndexerSearchStatus.Loading)
} else {
    BurnerIndexerStatus.Loading
}

internal data class BurnerSearchIndexerStatus(
    val id: String,
    val name: String,
    val state: BurnerIndexerState,
)

/** The mail status and the eligible search indexers have independent sources. */
internal fun readBurnerIndexerStatus(
    current: () -> Boolean,
    readMailStanding: () -> Boolean?,
    readSearchIndexers: () -> List<BurnerSearchIndexerStatus>,
): BurnerIndexerStatus {
    if (!current()) return BurnerIndexerStatus.Unavailable
    val standing = readIndexerValue(readMailStanding)
    if (!current()) return BurnerIndexerStatus.Unavailable
    // An unread status may be of an indexer that stands: setup could buy a second one.
    if (standing == null) return BurnerIndexerStatus.Unavailable
    if (!standing) return BurnerIndexerStatus.Setup
    val indexers = readIndexerValue(readSearchIndexers).orEmpty().filter {
        it.id.isNotBlank() && it.name.isNotBlank()
    }
    if (!current()) return BurnerIndexerStatus.Unavailable
    // Missing or ambiguous search status leaves the mail standing claim intact.
    val search = if (indexers.isNotEmpty() && indexers.distinctBy { it.id }.size == indexers.size) {
        BurnerIndexerSearchStatus.Available(indexers)
    } else {
        BurnerIndexerSearchStatus.Unavailable
    }
    return BurnerIndexerStatus.Standing(search)
}

private fun <T> readIndexerValue(read: () -> T): T? = try {
    read()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}
