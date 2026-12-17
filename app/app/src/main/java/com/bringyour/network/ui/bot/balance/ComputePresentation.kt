package com.bringyour.network.ui.bot.balance

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URI
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

/*
 * T7's words and figures from the spend view (DESIGN-COMPUTE §9.13), as pure
 * functions: amounts to the cent ("< $0.01" below one), the 7 UTC days with
 * their bounds in local time beside, each service's figures, net of refunds,
 * and each breakdown's rows, the largest first; and auto-renew's amounts as
 * the person types them (§9.8), read and checked against their bounds.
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

/** A line's figures in window: since the first charge, or the 30 days the view holds. */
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
 * counts its days in either window: the caller says the 30 days.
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

/** The fields of auto-renew's amounts (§9.8): T, P and L. */
internal enum class ComputeAmountField { BELOW, PACK, LIMIT }

/** What a field takes: an amount from min to max, in whole dollars where whole. */
internal data class ComputeAmountRange(val minNanoUsd: Long, val maxNanoUsd: Long, val whole: Boolean) {
    operator fun contains(nanoUsd: Long): Boolean =
        nanoUsd in minNanoUsd..maxNanoUsd && (!whole || nanoUsd % NANO_USD_PER_DOLLAR == 0L)
}

/** Auto-renew's fields checked: the amounts where each is within its range, each field's range, and those outside. */
internal data class ComputeAmountsCheck(
    val amounts: ComputeThresholdAmounts?,
    val ranges: Map<ComputeAmountField, ComputeAmountRange>,
    val outside: Set<ComputeAmountField>,
)

/**
 * The amounts the fields hold, each within the bounds AutoRenew takes
 * (controller/compute_auto_renew.go computeThresholdFiguresOf): T a positive
 * amount up to the cap (a zero would keep the one in force), P whole credits
 * from 1 up to the largest pack, and L at least one top-up and at most the
 * cap. The cap and the largest pack are settings' (AN-100).
 */
internal fun computeThresholdCheck(below: String, pack: String, limit: String, settings: ComputeScreenSettings): ComputeAmountsCheck {
    val belowRange = ComputeAmountRange(NANO_USD_PER_CENT, settings.thresholdMaxNanoUsd, whole = false)
    val packRange = ComputeAmountRange(NANO_USD_PER_DOLLAR, computeCreditsNanoUsd(settings.thresholdPackMaxCredits), whole = true)
    val belowNanoUsd = computeParseUsd(below)?.takeIf { it in belowRange }
    val packNanoUsd = computeParseUsd(pack)?.takeIf { it in packRange }
    // a month allows at least one top-up
    val limitRange = ComputeAmountRange(packNanoUsd ?: NANO_USD_PER_DOLLAR, settings.thresholdMaxNanoUsd, whole = false)
    val limitNanoUsd = computeParseUsd(limit)?.takeIf { it in limitRange }
    val outside = buildSet {
        if (belowNanoUsd == null) add(ComputeAmountField.BELOW)
        if (packNanoUsd == null) add(ComputeAmountField.PACK)
        if (limitNanoUsd == null) add(ComputeAmountField.LIMIT)
    }
    val amounts = if (belowNanoUsd != null && packNanoUsd != null && limitNanoUsd != null) {
        ComputeThresholdAmounts(belowNanoUsd = belowNanoUsd, packCredits = packNanoUsd / NANO_USD_PER_DOLLAR, monthLimitNanoUsd = limitNanoUsd)
    } else null
    return ComputeAmountsCheck(
        amounts = amounts,
        ranges = mapOf(ComputeAmountField.BELOW to belowRange, ComputeAmountField.PACK to packRange, ComputeAmountField.LIMIT to limitRange),
        outside = outside,
    )
}

/**
 * A typed amount in US dollars to the cent, as nano-USD: digits (any
 * script's), with one decimal sign ('.', ',' or the Arabic '٫') and at most
 * two digits after it, a leading "$" allowed; null for anything else, a
 * grouping separator included, since "1,000" and "1.000" mean different
 * amounts by locale.
 */
internal fun computeParseUsd(text: String): Long? {
    val typed = text.trim().removePrefix("\$").trim()
    var dollars = 0L
    var cents = 0L
    var wholeDigits = 0
    // -1 before the decimal sign
    var fractionDigits = -1
    for (c in typed) {
        if (c in decimalSigns) {
            if (fractionDigits >= 0) return null
            fractionDigits = 0
            continue
        }
        val digit = Character.digit(c, 10)
        if (digit < 0) return null
        if (fractionDigits < 0) {
            // whole dollars below Long's, so the cents still fit
            if ((Long.MAX_VALUE / NANO_USD_PER_DOLLAR - 1 - digit) / 10 < dollars) return null
            dollars = dollars * 10 + digit
            wholeDigits += 1
        } else {
            if (2 <= fractionDigits) return null
            cents = cents * 10 + digit
            fractionDigits += 1
        }
    }
    if (wholeDigits == 0 && fractionDigits <= 0) return null
    if (fractionDigits == 1) cents *= 10
    return dollars * NANO_USD_PER_DOLLAR + cents * NANO_USD_PER_CENT
}

/** An amount as its field shows it: plain digits, whole dollars bare ("5"), else to the cent in the locale's decimal sign ("5,50"). */
internal fun computeAmountText(nanoUsd: Long, locale: Locale): String {
    val amount = BigDecimal.valueOf(nanoUsd, 9).setScale(2, RoundingMode.HALF_UP)
    if (amount.remainder(BigDecimal.ONE).signum() == 0) return amount.setScale(0).toPlainString()
    val sign = DecimalFormatSymbols.getInstance(locale).decimalSeparator.takeIf { it == '.' || it == ',' } ?: '.'
    return amount.toPlainString().replace('.', sign)
}

/** Whole dollars as the locale writes money: "$500". */
internal fun computeWholeDollars(nanoUsd: Long, locale: Locale): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance("USD")
        minimumFractionDigits = 0
        maximumFractionDigits = 0
    }.format(BigDecimal.valueOf(nanoUsd, 9))

// the decimal signs a typed amount may use
private val decimalSigns = setOf('.', ',', '٫')

private const val NANO_USD_PER_DOLLAR = 1_000_000_000L
private const val NANO_USD_PER_CENT = NANO_USD_PER_DOLLAR / 100

/** Calculate a single ratio over all of this model's input in the window. */
internal fun computeCacheShare(figures: ComputeFigures, locale: Locale): String? {
    if (figures.input <= 0 || figures.cached !in 0..figures.input || figures.writes < 0) return null
    val share = BigDecimal.valueOf(figures.cached).divide(BigDecimal.valueOf(figures.input), 4, java.math.RoundingMode.DOWN)
    return NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2 }.format(share)
}
