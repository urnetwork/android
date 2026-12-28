package com.bringyour.network.ui.settings.privacy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.run.modelSeenWords
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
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
    // what a redaction just made leaves as it is, an Sdk.SidecarPrivacyNote*
    val noteId: String = "",
    // that one could not reach what was shown, printed or copied outside the history
    val unreached: Boolean = false,
    // who was sent the value it redacted
    val copies: List<PriorCopy> = emptyList(),
    // of a value that the person redacted themselves: how many exports made earlier hold it, and that it went nowhere else in the clear
    val exportCount: Int = 0,
    val neverLeft: Boolean = false,
    // entries of the Team's record that hold a value redacted here, whose people were told, and those that this person was told of
    val teamNoticeCount: Int = 0,
    val teamFlagCount: Int = 0,
    val teamFlags: List<TeamRecordFlag> = emptyList(),
    val teamFlagMoreCount: Long = 0,
    // each list has a page of its own, as one of them is long
    val split: Boolean = false,
    // how many there are, before a search or a filter
    val questionCount: Int = 0,
    val decidedCount: Int = 0,
    val keptCount: Int = 0,
    val savedCount: Int = 0,
    // questions first, then what was decided
    val entries: List<PrivacyEntry> = emptyList(),
    val saved: List<SavedSecret> = emptyList(),
) {
    // a redaction that was just made left something to say (redactedWords)
    val saysRedacted: Boolean get() = unreached || copies.isNotEmpty() || 0 < exportCount || neverLeft
    val entryCount: Int get() = questionCount + decidedCount + keptCount
}

@Immutable
internal data class PrivacyEntry(
    val key: String,
    // its place in this very reading, which a decision names
    val index: Long,
    // an Sdk.SidecarPrivacySection*
    val sectionId: String = Sdk.SidecarPrivacySectionDecided,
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
    // what redacting it would leave as it is
    val noteId: String = "",
    val copies: List<PriorCopy> = emptyList(),
) {
    // waits for the person's decision. One that was kept can be redacted too, and waits for nothing
    val asks: Boolean get() = sectionId == Sdk.SidecarPrivacySectionQuestions
}

/** Someone who was sent the value before it was redacted, or may have been. */
@Immutable
internal data class PriorCopy(
    val who: List<String>,
    val atMillis: Long,
    val rotate: Boolean,
    // what protected it there, as the core's evidence names it (protectionWords)
    val label: String = "",
)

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
    // before the first answer, empty lists say nothing
    busy = busy || loading,
    listUnavailable = listUnavailable,
    savedUnavailable = savedUnavailable,
    deviceOnly = deviceOnly,
    rewritePending = rewritePending,
    rescanPending = rescanPending,
    teamDeliveryPending = teamDeliveryPending,
    noteId = noteId,
    split = split,
    questionCount = questions.toInt(),
    decidedCount = decidedCount.toInt(),
    keptCount = keptCount.toInt(),
    savedCount = savedCount.toInt(),
    entries = sdkValues(entries.len(), entries::get, SidecarPrivacyRow::toEntry),
    saved = sdkValues(saved.len(), saved::get) { row ->
        SavedSecret(row.key, row.index, row.label, row.destination, row.firstSeenMs, row.lastUsedMs, row.canErase)
    },
    unreached = unreached.isNotEmpty(),
    copies = caveats?.let { list -> sdkValues(list.len(), list::get, SidecarPrivacyCaveat::toCopy) }.orEmpty(),
    exportCount = exportCount.toInt(),
    neverLeft = neverLeft,
    teamNoticeCount = teamNoticeCount.toInt(),
    teamFlagCount = teamFlagCount.toInt(),
    teamFlags = toTeamFlags(),
    teamFlagMoreCount = teamFlagMoreCount,
)

private fun SidecarPrivacyRow.toEntry() = PrivacyEntry(
    key = key,
    index = index,
    sectionId = sectionId,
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
    noteId = noteId,
    copies = caveats?.let { list -> sdkValues(list.len(), list::get, SidecarPrivacyCaveat::toCopy) }.orEmpty(),
)

private fun SidecarPrivacyCaveat.toCopy() =
    PriorCopy(listOf(provider, model).filter(String::isNotBlank), atMs, rotate || possible, label)

/** The levels of evidence of a TEE, whose code stands beside its words where one value is read closely. */
internal val TEE_LEVELS = setOf("A1", "A2", "AP")

/**
 * What protects a secret where it goes or went, by which the person decides:
 * each level in words of its own, and a level this build doesn't know as its
 * code, never left out. [whole] where nothing behind it says more: there a
 * machine whose holder is known says so.
 */
@Composable
internal fun protectionWords(label: String, whole: Boolean = false): String? =
    if (whole && label == "A2") stringResource(R.string.bot_run_badge_tee_holder) else modelSeenWords(label) ?: label.ifBlank { null }

/** How an enclave reaches the internet. Null where this build has no words that are surely true. */
@Composable
internal fun egressWords(egress: String): String? = when (egress) {
    "none" -> stringResource(R.string.private_egress_none)
    "direct" -> stringResource(R.string.private_egress_direct)
    "auto", "exits" -> stringResource(R.string.private_egress_network)
    else -> null
}
