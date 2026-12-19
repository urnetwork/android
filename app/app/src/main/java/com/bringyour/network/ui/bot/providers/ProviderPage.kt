package com.bringyour.network.ui.bot.providers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** Keep all nine ledger decimals when a fraction of a cent went past the reservation. */
internal fun providerMoney(nanoUsd: Long, locale: Locale): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance("USD")
        minimumFractionDigits = 2
        maximumFractionDigits = 9
    }.format(BigDecimal.valueOf(nanoUsd, 9))

internal sealed interface ProviderPage {
    data object Loading : ProviderPage
    data object Unavailable : ProviderPage
    class Current(
        val review: ProviderReview,
        val result: ProviderOutcome? = null,
        requestedStop: ProviderDecision? = null,
    ) : ProviderPage {
        var stop by mutableStateOf(requestedStop)
            private set

        fun dismissStop() { stop = null }
    }
}

/** T7, Needs you and T60 share an authenticated read. Observations expire on every target change. */
internal class ProviderPages(private val dispatch: (() -> ProviderPage, (ProviderPage) -> Unit) -> Unit) {
    var page: ProviderPage by mutableStateOf(ProviderPage.Loading)
        private set
    private var source: ProviderSource? = null
    @Volatile
    private var ticket = Any()

    fun bind(source: ProviderSource?) {
        this.source = source
        refresh()
    }

    fun refresh() = request(null)

    fun open(alerts: ProviderAlerts, alert: ProviderAlert, stop: Boolean) {
        val controller = source ?: return
        if (!alerts.boundTo(controller)) return
        val active = Any()
        ticket = active
        page = ProviderPage.Loading
        dispatch(
            {
                val target = if (active === ticket) alerts.open(alert, stop) else null
                if (target == null) ProviderPage.Unavailable
                else ProviderPage.Current(target.data, requestedStop = target.stop)
            },
            { response -> if (ticket === active) page = response },
        )
    }

    fun answer(shown: ProviderPage.Current, decision: ProviderDecision) {
        if (page !== shown || shown.review !== decision.shown) return
        request(decision)
    }

    private fun request(decision: ProviderDecision?) {
        val active = Any()
        ticket = active
        page = ProviderPage.Loading
        val controller = source ?: return
        dispatch(
            {
                runCatching {
                    check(ticket === active)
                    val result = decision?.confirmed(controller) { ticket === active }
                    check(ticket === active)
                    val after = checkNotNull(controller.read()?.takeIf { it.valid() })
                    ProviderPage.Current(after, result)
                }.getOrElse { ProviderPage.Unavailable }
            },
            { response ->
                if (ticket === active) page = response
            },
        )
    }
}

/**
 * The authenticated event supplies the once-per-day decision after Keep. A topic hint or an
 * overrun from another account cannot synthesize an alert from cached fields.
 */
internal data class ProviderWake(
    val observation: String,
    val provider: String,
)

internal data class ProviderNotice(
    val row: DirectProvider,
    val charge: ChargeOverrun,
    val access: ProviderAccess,
    val again: Boolean,
)

internal fun ProviderReview.notice(wake: ProviderWake): ProviderNotice? {
    if (!valid() || observation != wake.observation) return null
    val row = direct.singleOrNull { it.id == wake.provider } ?: return null
    val charge = row.charges.maxByOrNull { it.at } ?: return null
    if (row.state == ProviderState.STOPPED) return null
    if (row.state == ProviderState.KEPT) {
        val answer = row.answered ?: return null
        if (access == ProviderAccess.MEMBER || row.sinceAnswer <= 0 || !charge.at.isAfter(answer.at)) return null
    } else if (!row.open || !row.outstanding && access != ProviderAccess.MEMBER) {
        return null
    }
    return ProviderNotice(row, charge, access, row.state == ProviderState.KEPT)
}
