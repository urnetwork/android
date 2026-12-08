package com.bringyour.network.ui.bot.balance

import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/*
 * T7's words and figures from the spend view (DESIGN-COMPUTE §9.13), as pure
 * functions: amounts to the cent ("< $0.01" below one), the 7 UTC days with
 * their bounds in local time beside, each service's figures, net of refunds,
 * and each breakdown's rows, the largest first.
 */

/** One service's figures in the window. */
internal data class ComputeServiceSummary(
    val service: ComputeService,
    val figures: ComputeFigures,
    // inference: the remote models charged in the window
    val modelCount: Int,
)

/** One row of a breakdown, its rows across every charge kind added up. */
internal data class ComputeBreakdownRow(val name: ComputeRowName, val figures: ComputeFigures)

/** The services T7 always lists, in the mockup's order; adjustments and the rest show only where charged. */
private val listedServices = listOf(ComputeService.ENCLAVES, ComputeService.INFERENCE, ComputeService.WEB_SEARCH)

/** A line's figures in window: since the first charge, or the 7 days the view holds. */
internal fun computeLineFigures(line: ComputeSpendLine, window: ComputeWindow): ComputeFigures =
    if (window == ComputeWindow.ALL) line.total else line.days.fold(ComputeFigures(), ComputeFigures::plus)

/** Every service together in window. */
internal fun computeSpendTotal(spend: ComputeSpend, window: ComputeWindow): ComputeFigures =
    spend.lines.fold(ComputeFigures()) { sum, line -> sum + computeLineFigures(line, window) }

/** Each day's spend, every service together, oldest first. */
internal fun computeDailyAmounts(spend: ComputeSpend): List<Long> =
    spend.days.indices.map { index -> spend.lines.sumOf { it.days.getOrNull(index)?.amountNanoUsd ?: 0L } }

/** By service, from the spend view by model: the three services always, the others where charged. */
internal fun computeServices(spend: ComputeSpend, window: ComputeWindow): List<ComputeServiceSummary> {
    val byService = spend.lines.groupBy { it.service }
    val services = listedServices + byService.keys.filter { it !in listedServices }.sorted()
    return services.mapNotNull { service ->
        val lines = byService[service].orEmpty()
        val figures = lines.fold(ComputeFigures()) { sum, line -> sum + computeLineFigures(line, window) }
        if (service !in listedServices && figures.amountNanoUsd == 0L && figures.refundedNanoUsd == 0L) {
            return@mapNotNull null
        }
        val models = if (service == ComputeService.INFERENCE) {
            computeBreakdown(lines, window).count { it.figures.amountNanoUsd != 0L }
        } else 0
        ComputeServiceSummary(service = service, figures = figures, modelCount = models)
    }
}

/**
 * A breakdown's rows in window, each key's rows across the lines added up,
 * the largest first. A row that names no key (a charge of no model, a call no
 * agent made) counts in the totals only. A row with no total, as an agent's,
 * counts its days in either window: the caller says the 7 days.
 */
internal fun computeBreakdown(lines: List<ComputeSpendLine>, window: ComputeWindow): List<ComputeBreakdownRow> {
    val rows = linkedMapOf<String, ComputeBreakdownRow>()
    for (line in lines) {
        for (row in line.rows) {
            if (row.key.isEmpty()) continue
            val figures = row.total?.takeIf { window == ComputeWindow.ALL }
                ?: row.days.fold(ComputeFigures(), ComputeFigures::plus)
            val held = rows[row.key]
            rows[row.key] = ComputeBreakdownRow(
                name = held?.name?.takeIf { it.known } ?: row.name,
                figures = (held?.figures ?: ComputeFigures()) + figures,
            )
        }
    }
    return rows.values
        .filter { it.figures.amountNanoUsd != 0L || it.figures.refundedNanoUsd != 0L || it.figures.count != 0L }
        .sortedByDescending { it.figures.amountNanoUsd }
}

/** The window's first and last UTC days, as the person's locale writes a date; null before the view names any. */
internal fun computeWindowDays(spend: ComputeSpend, locale: Locale): Pair<String, String>? {
    val first = spend.days.firstOrNull()?.let(::computeDay) ?: return null
    val last = spend.days.lastOrNull()?.let(::computeDay) ?: return null
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    return first.format(format) to last.format(format)
}

/** The window's bounds, its first day's midnight UTC and its last day's end, in zone's time. */
internal fun computeWindowLocalBounds(spend: ComputeSpend, locale: Locale, zone: ZoneId): Pair<String, String>? {
    val first = spend.days.firstOrNull()?.let(::computeDay) ?: return null
    val last = spend.days.lastOrNull()?.let(::computeDay) ?: return null
    val format = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale).withZone(zone)
    val start = first.atStartOfDay(ZoneOffset.UTC).toInstant()
    val end = last.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()
    return format.format(start) to format.format(end)
}

/** The day the totals run from, as the locale writes it; null before any charge. */
internal fun computeFirstChargeDay(spend: ComputeSpend, locale: Locale): String? =
    computeDay(spend.firstChargeDay)?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

/** An api time (RFC 3339) as the locale writes its date, in zone; null where it does not read. */
internal fun computeDate(time: String, locale: Locale, zone: ZoneId): String? =
    runCatching { Instant.parse(time) }.getOrNull()?.let {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(zone).format(it)
    }

/** One of the view's UTC days (YYYY-MM-DD) as the locale writes a date; the day as written where it does not read. */
internal fun computeDayText(day: String, locale: Locale): String =
    computeDay(day)?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)) ?: day

private fun computeDay(day: String): LocalDate? = runCatching { LocalDate.parse(day) }.getOrNull()

/** A Checkout url opens only as https with a host: anything else from the api is not followed. */
internal fun computeCheckoutUrlOpens(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty()
}

/** Credits as dollars: a credit is one US dollar (D-BAL-2). */
internal fun computeCreditsNanoUsd(credits: Long): Long =
    if (credits <= Long.MAX_VALUE / NANO_USD_PER_DOLLAR) credits * NANO_USD_PER_DOLLAR else Long.MAX_VALUE

private const val NANO_USD_PER_DOLLAR = 1_000_000_000L
