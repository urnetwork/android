package com.bringyour.network.ui.bot.limit

import com.bringyour.network.ui.bot.models.modelsPlanName
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/*
 * T23's words (DESIGN-UI T23, DESIGN-COMPUTE §30.9), as pure functions.
 */

/** The plan's company as the card names it: ChatGPT for chatgpt, Grok for grok. */
internal fun planLimitName(limit: PlanLimit): String = modelsPlanName(limit.provider)

/**
 * When the limit resets, in the person's zone and locale: the time alone on
 * the day it is now there, else the day and the time; null where the company
 * gave no time.
 */
internal fun planLimitResetWords(resetAtMillis: Long, nowMillis: Long, zone: ZoneId, locale: Locale): String? {
    if (resetAtMillis <= 0) return null
    val reset = Instant.ofEpochMilli(resetAtMillis).atZone(zone)
    val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
    val format = if (reset.toLocalDate() == now.toLocalDate()) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    } else {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    }
    return format.withLocale(locale).format(reset)
}

/** The choices a card offers, in the design's order: wait, the local model, the paid one with its price. */
internal fun planLimitChoices(limit: PlanLimit): List<PlanLimitChoice> = listOfNotNull(
    PlanLimitChoice.Wait,
    limit.localModel.takeIf { it.isNotEmpty() }?.let { PlanLimitChoice.Local(it) },
    limit.paid?.let { PlanLimitChoice.Paid(it.model) },
)
