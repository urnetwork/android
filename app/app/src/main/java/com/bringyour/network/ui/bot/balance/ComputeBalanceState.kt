package com.bringyour.network.ui.bot.balance

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarJson
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.util.Currency
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

internal data class ComputeBalanceAmounts(val balanceNanoUsd: Long, val availableNanoUsd: Long, val creditExpiry: Instant? = null)

internal sealed interface ComputeBalanceState {
    data class Host(val state: SidecarHostState) : ComputeBalanceState
    data object Loading : ComputeBalanceState
    data class Ready(val amounts: ComputeBalanceAmounts) : ComputeBalanceState
    data object Failed : ComputeBalanceState
}

/** The amounts on the current appearance of the screen. */
internal class ComputeBalanceModel(host: SidecarHostState) {
    var state by mutableStateOf<ComputeBalanceState>(ComputeBalanceState.Host(host))
        private set

    private var pending: Any? = null

    fun showHost(host: SidecarHostState) {
        pending = null
        state = ComputeBalanceState.Host(host)
    }

    fun beginRead(): Any {
        state = ComputeBalanceState.Loading
        return Any().also { pending = it }
    }

    fun finishRead(request: Any, amounts: ComputeBalanceAmounts?) {
        if (pending !== request) return
        pending = null
        state = amounts?.let { ComputeBalanceState.Ready(it) } ?: ComputeBalanceState.Failed
    }
}

/** The SDK supplies integer nano-USD amounts or a refusal. */
internal fun readComputeBalance(source: String): ComputeBalanceAmounts? {
    val reply = runCatching { SidecarJson.parseToJsonElement(source) }.getOrNull() as? JsonObject ?: return null
    if ("refusal" in reply) return null
    val balance = reply.nanoUsd("balance_nano_usd") ?: return null
    val available = reply.nanoUsd("available_nano_usd") ?: return null
    val expiry = (reply["credit_expire_time"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let {
        runCatching { Instant.parse(it) }.getOrNull()
    }
    return ComputeBalanceAmounts(balanceNanoUsd = balance, availableNanoUsd = available, creditExpiry = expiry)
}

internal fun loadComputeBalance(verified: () -> Boolean, read: () -> String): ComputeBalanceAmounts? {
    if (!verified()) return null
    val reply = runCatching { read() }.getOrNull() ?: return null
    if (!verified()) return null
    return readComputeBalance(reply)
}

private fun JsonObject.nanoUsd(key: String): Long? =
    (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull

/** Displays USD to the cent, keeping sub-cent amounts distinct from zero. */
internal fun computeBalanceMoney(nanoUsd: Long, locale: Locale): String {
    val currency = NumberFormat.getCurrencyInstance(locale).apply {
        this.currency = Currency.getInstance("USD")
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    val amount = BigDecimal.valueOf(nanoUsd, 9)
    val rounded = amount.setScale(2, RoundingMode.HALF_UP)
    if (nanoUsd != 0L && rounded.signum() == 0) {
        val bound = currency.format(BigDecimal.valueOf(amount.signum().toLong(), 2))
        return if (nanoUsd > 0) "< $bound" else "> $bound"
    }
    return currency.format(rounded)
}
