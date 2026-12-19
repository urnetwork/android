package com.bringyour.network.ui.bot.providers

import java.time.Instant

internal enum class ProviderState { IN_USE, KEPT, PAUSED, STOPPED }
internal enum class ProviderChoice(val wire: String) { KEEP("keep"), STOP("stop"), RESUME("resume") }

/** A read has already been filtered by the authority on the device and the charge reader. */
internal enum class ProviderAccess { MEMBER, PERSONAL, NETWORK_ADMIN }

internal data class ChargeOverrun(
    val id: String,
    val at: Instant,
    val declared: String,
    val served: String,
    val chargedNanoUsd: Long,
    val reservedNanoUsd: Long,
    val overNanoUsd: Long,
    val budget: String,
    val agent: String?,
) {
    fun valid(): Boolean = id.isNotBlank() && served.isNotBlank() &&
        chargedNanoUsd > 0 && reservedNanoUsd >= 0 && chargedNanoUsd > reservedNanoUsd &&
        overNanoUsd == chargedNanoUsd - reservedNanoUsd
}

/** An absent destination stops this exact model. No alternate is inferred from its price. */
internal data class ProviderMove(val model: String, val destination: String?)

/** The catalog and policy must account for every affected model independently of the preview. */
internal data class StopPreview(
    val policyRevision: String,
    val models: Set<String>,
    val moves: List<ProviderMove>,
) {
    fun valid(id: String): Boolean {
        if (policyRevision.isBlank() || models.isEmpty()) return false
        if (moves.size != models.size || moves.map { it.model }.toSet() != models) return false
        return moves.all { change ->
            change.model.isNotBlank() && change.model.none(Char::isISOControl) &&
                (change.destination == null || change.destination.isNotBlank() &&
                    !change.destination.equals(id, ignoreCase = true) && change.destination.none(Char::isISOControl))
        }
    }
}

internal data class ProviderAnswer(val by: String?, val at: Instant)

internal data class DirectProvider(
    val id: String,
    val name: String,
    val revision: Long,
    val state: ProviderState,
    val question: Boolean,
    val answered: ProviderAnswer?,
    val count: Long,
    val totalOverNanoUsd: Long,
    val sinceAnswer: Long,
    val charges: List<ChargeOverrun>,
    val impact: StopPreview?,
    val open: Boolean = question || state == ProviderState.PAUSED,
) {
    val outstanding get() = question || state == ProviderState.PAUSED

    fun valid(): Boolean {
        if (id.isBlank() || name.isBlank() || revision < 0 || count < 0 || totalOverNanoUsd < 0 || sinceAnswer < 0) return false
        if ((count == 0L) != (totalOverNanoUsd == 0L)) return false
        if ((state == ProviderState.KEPT || state == ProviderState.STOPPED) != (answered != null)) return false
        if (open && answered != null || !open && (question || state == ProviderState.PAUSED)) return false
        if (answered != null && (question || answered.by?.isBlank() == true)) return false
        if (state != ProviderState.KEPT && sinceAnswer != 0L) return false
        if (charges.any { !it.valid() } || charges.distinctBy { it.id }.size != charges.size) return false
        return true
    }

    fun choices(access: ProviderAccess): List<ProviderChoice> {
        if (access == ProviderAccess.MEMBER) return emptyList()
        if (state == ProviderState.STOPPED) return listOf(ProviderChoice.RESUME)
        return buildList {
            if (question) add(ProviderChoice.KEEP)
            if (impact?.valid(id) == true) add(ProviderChoice.STOP)
        }
    }
}

/** An opaque observation of the authenticated member and policy. Never derive access from a displayed role. */
internal data class ProviderReview(
    val observation: String,
    val access: ProviderAccess,
    val direct: List<DirectProvider>,
    val verifiedHardware: List<String>,
) {
    fun valid(): Boolean = observation.isNotBlank() && direct.distinctBy { it.id }.size == direct.size &&
        direct.all { it.valid() } && verifiedHardware.all { it.isNotBlank() } &&
        direct.none { row -> access == ProviderAccess.MEMBER && (row.impact != null || row.question) }

    fun ordered(): List<DirectProvider> = direct.sortedByDescending { it.outstanding }

    fun pending(): List<DirectProvider> = if (access == ProviderAccess.MEMBER) emptyList() else ordered().filter { it.outstanding }

    fun available(id: String, choice: ProviderChoice): DirectProvider? =
        direct.singleOrNull { it.id == id && choice in it.choices(access) }
}

internal enum class ProviderOutcome { ACCEPTED, ALREADY_ANSWERED, REFUSED }

internal interface ProviderSource {
    /** Return null for a missing, tagged, disconnected or unverified user. */
    fun read(): ProviderReview?

    /** Require the active binding and fresh policy on the read worker before calling the SDK. */
    fun answer(before: ProviderReview, id: String, choice: ProviderChoice): ProviderOutcome
}

internal class ProviderDecision(
    val shown: ProviderReview,
    val row: DirectProvider,
    val choice: ProviderChoice,
) {
    private var consumed = false

    /** Positive confirmation is bound to the entire preview, including all the models a Stop affects. */
    @Synchronized
    fun confirmed(source: ProviderSource, currentPage: () -> Boolean): ProviderOutcome {
        if (consumed) return ProviderOutcome.REFUSED
        consumed = true
        if (!currentPage() || !shown.valid() || shown.available(row.id, choice) != row) return ProviderOutcome.REFUSED
        val current = source.read()?.takeIf { it.valid() } ?: return ProviderOutcome.REFUSED
        if (shown.access != current.access || shown.observation != current.observation) return ProviderOutcome.REFUSED
        val now = current.direct.singleOrNull { it.id == row.id } ?: return ProviderOutcome.REFUSED
        if (row.outstanding && !now.outstanding && now.answered != null) return ProviderOutcome.ALREADY_ANSWERED
        if (current.available(row.id, choice) != row || !currentPage()) return ProviderOutcome.REFUSED
        return source.answer(current, row.id, choice)
    }
}
