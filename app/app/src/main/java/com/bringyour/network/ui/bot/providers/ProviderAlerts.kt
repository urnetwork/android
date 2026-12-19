package com.bringyour.network.ui.bot.providers

import com.bringyour.network.sidecar.SidecarHostEvent
import java.time.LocalDate
import java.time.ZoneOffset

/** Only a reference to the in-process notice can reopen it. A click never answers a question. */
internal class ProviderAlert(val notice: ProviderNotice) {
    val offerStop = notice.again && ProviderChoice.STOP in notice.row.choices(notice.access)
}

internal class ProviderAlertPage(val data: ProviderReview, val row: DirectProvider, val stop: ProviderDecision?)

/**
 * One enrolled device and signed-in member. Call on the same worker as
 * Providers/Overruns. The local native event is a hint, never a source of
 * charges, role, model routes or a decision. Drop the alerts when it closes.
 */
internal class ProviderAlerts(
    private val generation: Long,
    private val observation: String,
    private val current: () -> Boolean,
    private val source: ProviderSource,
) {
    private val shown = mutableMapOf<String, ProviderAlert>()
    private val keptDay = mutableMapOf<String, LocalDate>()
    private val last = mutableMapOf<String, Pair<Long, String>>()

    @Volatile private var closed = false

    fun boundTo(controller: ProviderSource): Boolean = !closed && source === controller

    fun close() {
        closed = true
        synchronized(this) {
            shown.clear()
            keptDay.clear()
            last.clear()
        }
    }

    private fun read(): ProviderReview? {
        return runCatching {
            if (closed || !current()) return null
            source.read()?.takeIf { !closed && current() && it.valid() && it.observation == observation }
        }.getOrNull()
    }

    fun receive(event: SidecarHostEvent): ProviderAlert? {
        if (event.kind != "compute_overrun" || event.generation != generation || generation <= 0) return null
        val provider = event.fields[SidecarHostEvent.FIELD_OUTCOME] ?: return null
        val review = read() ?: return null
        val notice = review.notice(ProviderWake(observation, provider)) ?: return null
        val day = notice.charge.at.atZone(ZoneOffset.UTC).toLocalDate()
        val receipt = notice.row.revision to notice.charge.id
        synchronized(this) {
            if (closed || last[provider] == receipt) return null
            if (notice.again) {
                if (keptDay[provider]?.let { day <= it } == true) return null
                keptDay[provider] = day
            }
            last[provider] = receipt
            return ProviderAlert(notice).also { shown[provider] = it }
        }
    }

    /** A stale question may be gone, or the person may now have a different role. */
    fun open(alert: ProviderAlert, stop: Boolean): ProviderAlertPage? {
        val provider = alert.notice.row.id
        if (stop && !alert.offerStop) return null
        if (synchronized(this) { shown[provider] !== alert }) return null
        val review = read() ?: return null
        val notice = review.notice(ProviderWake(observation, provider)) ?: return null
        if (review.access != alert.notice.access || notice.again != alert.notice.again) return null
        val preview = if (stop) {
            val row = review.available(provider, ProviderChoice.STOP) ?: return null
            ProviderDecision(review, row, ProviderChoice.STOP)
        } else null
        synchronized(this) {
            if (closed || shown[provider] !== alert) return null
            shown.remove(provider)
        }
        return ProviderAlertPage(review, notice.row, preview)
    }
}
