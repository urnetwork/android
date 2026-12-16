package com.bringyour.network.ui.bot.models

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/*
 * T4's words and choices from the catalog and the models key (DESIGN-UI T4,
 * DESIGN-COMPUTE §6.3, §16.4), as pure functions.
 */

/** The catalog's segments: every mode, or one. */
internal enum class ModelsMode { ALL, LOCAL, TEE, DIRECT }

/** The labels a TEE runs (§4.3): AP the lowest of them. */
private val teeLabels = setOf("AP", "A1", "A2")

/**
 * Whether a glob of the models key's allow matches name (the core's
 * harnessModelsGlobMatch): `*` takes any run of characters, every other
 * character matches itself.
 */
internal fun modelsGlobMatch(glob: String, name: String): Boolean {
    val parts = glob.split('*')
    if (parts.size == 1) return glob == name
    if (!name.startsWith(parts.first())) return false
    var rest = name.substring(parts.first().length)
    for (part in parts.subList(1, parts.size - 1)) {
        val index = rest.indexOf(part)
        if (index < 0) return false
        rest = rest.substring(index + part.length)
    }
    val last = parts.last()
    return last.length <= rest.length && rest.endsWith(last)
}

/** Whether allow lets entry run: every model where allow is null, any of its names matching a glob otherwise. */
internal fun modelsAllowed(entry: ModelEntry, allow: List<String>?): Boolean =
    allow == null || allow.any { glob -> entry.names.any { modelsGlobMatch(glob, it) } || modelsGlobMatch(glob, entry.name) }

/** Whether allow is every model: none set, or a glob that matches any name. */
internal fun modelsAllowEvery(allow: List<String>?): Boolean = allow == null || "*" in allow

/** Whether tee_only lets entry run: a local model, or a TEE label (§16.4). */
internal fun modelsTeeOnlyAllows(entry: ModelEntry): Boolean = entry.kind == ModelKind.LOCAL || entry.label in teeLabels

/** The entries mode shows, in the catalog's order. */
internal fun modelsInMode(entries: List<ModelEntry>, mode: ModelsMode): List<ModelEntry> = when (mode) {
    ModelsMode.ALL -> entries
    ModelsMode.LOCAL -> entries.filter { it.kind == ModelKind.LOCAL }
    ModelsMode.TEE -> entries.filter { it.kind == ModelKind.TEE }
    // a plan's models leave the device for the company's own host, as direct ones do (§30.7)
    ModelsMode.DIRECT -> entries.filter { it.kind == ModelKind.DIRECT || it.kind == ModelKind.OTHER || it.kind == ModelKind.PLAN }
}

/**
 * The sections mode shows, each kind's entries apart, local first, then TEE,
 * then direct, then each plan's own, one section a company, in the catalog's
 * order (§30.7: "your ChatGPT plan", "your Grok plan").
 */
internal fun modelsSections(entries: List<ModelEntry>, mode: ModelsMode): List<Pair<ModelKind, List<ModelEntry>>> {
    val shown = modelsInMode(entries, mode)
    val kinds = listOf(ModelKind.LOCAL, ModelKind.TEE, ModelKind.DIRECT).mapNotNull { kind ->
        val inKind = shown.filter { it.kind == kind || kind == ModelKind.DIRECT && it.kind == ModelKind.OTHER }
        if (inKind.isEmpty()) null else kind to inKind
    }
    val plans = shown.filter { it.kind == ModelKind.PLAN }.groupBy { it.provider }.values.map { ModelKind.PLAN to it }
    return kinds + plans
}

/** A plan's company as its section names it: ChatGPT for chatgpt, Grok for grok, else the provider as written. */
internal fun modelsPlanName(provider: String): String = when (provider) {
    "chatgpt" -> "ChatGPT"
    "grok" -> "Grok"
    else -> provider
}

/** The entry whose names hold model, null for none. */
internal fun modelsEntryOf(entries: List<ModelEntry>, model: String): ModelEntry? =
    if (model.isEmpty()) null else entries.firstOrNull { model == it.name || model == it.alias || model in it.names }

/** The canonical name of entry at effort, null where it answers none. */
internal fun modelsEffortName(entry: ModelEntry, effort: String): String? {
    if (effort == entry.defaultEffort && entry.name.isNotEmpty()) return entry.name
    val suffix = "-$effort"
    return entry.names.firstOrNull { it.endsWith(suffix) && (entry.alias.isEmpty() || it == entry.alias + suffix) }
        ?: entry.names.firstOrNull { it.endsWith(suffix) }
}

/** The effort model runs at within entry, its default where the name says none. */
internal fun modelsEffortOf(entry: ModelEntry, model: String): String =
    entry.efforts.firstOrNull { modelsEffortName(entry, it) == model } ?: entry.defaultEffort

/** The name a row shows: the alias where the model takes one, else its canonical name. */
internal fun modelsShownName(entry: ModelEntry): String = entry.alias.ifEmpty { entry.name }

/** A local model's size, in the locale's numbers: "1.2 GB", "850 MB". */
internal fun modelsSize(byteCount: Long, locale: Locale): String {
    val units = listOf("B" to 1L, "KB" to 1_000L, "MB" to 1_000_000L, "GB" to 1_000_000_000L, "TB" to 1_000_000_000_000L)
    val (unit, scale) = units.last { (_, scale) -> byteCount >= scale || scale == 1L }
    val format = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = if (scale >= 1_000_000_000L) 1 else 0
        minimumFractionDigits = 0
    }
    return format.format(BigDecimal.valueOf(byteCount).divide(BigDecimal.valueOf(scale), 1, RoundingMode.HALF_UP)) + " " + unit
}

/** A price per million tokens in USD: to the cent, more digits where a cent would read as nothing. */
internal fun modelsPrice(nanoUsd: Long, locale: Locale): String {
    val format = NumberFormat.getCurrencyInstance(locale).apply {
        currency = java.util.Currency.getInstance("USD")
        minimumFractionDigits = 2
        maximumFractionDigits = if (nanoUsd in 1 until 10_000_000) 4 else 2
    }
    return format.format(BigDecimal.valueOf(nanoUsd, 9))
}

/** A decode rate in whole tokens a second, at least 1. */
internal fun modelsTokensPerSecond(rate: ModelDecodeRate): Long = rate.tokensPerSecond.toLong().coerceAtLeast(1)

/** The fastest rate the release measured, null for none. */
internal fun modelsFastestRate(local: ModelLocal): ModelDecodeRate? = local.decodeRates.maxByOrNull { it.tokensPerSecond }

/** A pull's share done, 0 to 100, null while its size is unknown. */
internal fun modelsPullPercent(pull: ModelPull): Int? =
    if (pull.byteCount <= 0) null else ((pull.doneByteCount.coerceIn(0, pull.byteCount) * 100) / pull.byteCount).toInt()

/** The allow list a set of chosen entries makes: each one's every name, the catalog's order. */
internal fun modelsAllowOf(entries: List<ModelEntry>, chosen: Set<String>): List<String> =
    entries.filter { it.name in chosen }.flatMap { it.names }.distinct()
