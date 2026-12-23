package com.bringyour.network.ui.settings.privacy

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.SidecarPrivacyCaveat
import com.bringyour.sdk.SidecarPrivacyRow
import com.bringyour.sdk.SidecarPrivacySnapshot

/** Settings > Privacy (T40, T41) as values, read off the main thread. No secret is in it, only its masked form. */
@Immutable
internal data class PrivacyUi(
    val busy: Boolean = false,
    // a part that could not be read leaves the other
    val listUnavailable: Boolean = false,
    val savedUnavailable: Boolean = false,
    val deviceOnly: Boolean = false,
    val rewritePending: Boolean = false,
    val rescanPending: Boolean = false,
    val teamDeliveryPending: Boolean = false,
    // questions first, then what was decided
    val entries: List<PrivacyEntry> = emptyList(),
    val saved: List<SavedSecret> = emptyList(),
)

@Immutable
internal data class PrivacyEntry(
    val key: String,
    // its place in this very reading, which a decision names
    val index: Long,
    // the provider's format it is of, "" where that is not known
    val kind: String = "",
    val tail: String = "",
    val maskedContext: String = "",
    val place: String = "",
    val run: String = "",
    val decidedBy: String = "",
    val decidedMillis: Long = 0,
    val firstSeenMillis: Long = 0,
    val kept: Boolean = false,
    val canKeep: Boolean = false,
    val canRedact: Boolean = false,
    val canRedactAll: Boolean = false,
    val recommended: Boolean = false,
    val copies: List<PriorCopy> = emptyList(),
) {
    val asks: Boolean get() = canKeep || canRedact
}

/** Someone who was sent the value before it was redacted, or may have been. */
@Immutable
internal data class PriorCopy(val who: List<String>, val atMillis: Long, val rotate: Boolean)

@Immutable
internal data class SavedSecret(
    val key: String,
    val index: Long,
    val label: String,
    val destination: String,
    val firstSeenMillis: Long,
    val lastUsedMillis: Long = 0,
    val canErase: Boolean = false,
)

internal fun SidecarPrivacySnapshot.toUi() = PrivacyUi(
    busy = busy,
    listUnavailable = listUnavailable,
    savedUnavailable = savedUnavailable,
    deviceOnly = deviceOnly,
    rewritePending = rewritePending,
    rescanPending = rescanPending,
    teamDeliveryPending = teamDeliveryPending,
    entries = sdkValues(entries.len(), entries::get) { it }.mapIndexed { index, row -> row.toEntry(index.toLong()) },
    saved = sdkValues(saved.len(), saved::get) { it }.mapIndexed { index, row ->
        SavedSecret(row.key, index.toLong(), row.label, row.destination, row.firstSeenMs, row.lastUsedMs, row.canErase)
    },
)

private fun SidecarPrivacyRow.toEntry(index: Long) = PrivacyEntry(
    key = key,
    index = index,
    kind = kind.takeIf { kindClass == "vendor" }.orEmpty(),
    tail = tail,
    maskedContext = maskedContext,
    place = place,
    run = run,
    decidedBy = decidedBy,
    decidedMillis = decidedMs,
    firstSeenMillis = firstSeenMs,
    kept = kept,
    canKeep = canKeep,
    canRedact = canRedact,
    canRedactAll = canRedactAll,
    recommended = recommended,
    copies = caveats?.let { list -> sdkValues(list.len(), list::get, SidecarPrivacyCaveat::toCopy) }.orEmpty(),
)

private fun SidecarPrivacyCaveat.toCopy() =
    PriorCopy(listOf(provider, model, label).filter(String::isNotBlank), atMs, rotate || possible)
