package com.bringyour.network.ui.bot.balance

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.upgrade.buyDataLinkAllowed
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/** Purchase ranges arrive with this network's current catalog in Tiers(). */
@Serializable
internal data class ComputeCreditLimits(
    @SerialName("step_nano_usd") val step: Long,
    @SerialName("card_min_nano_usd") val cardMin: Long,
    @SerialName("card_max_nano_usd") val cardMax: Long,
    @SerialName("crypto_min_nano_usd") val cryptoMin: Long = 0,
    @SerialName("crypto_max_nano_usd") val cryptoMax: Long = 0,
) {
    /** Validate before enumerating amounts controlled by a remote price list. */
    fun offers(): List<ComputePack> {
        if (step <= 0 || step % UNIT != 0L || cardMin < step || cardMin % step != 0L ||
            cardMax < cardMin || cardMax % step != 0L || cardMax / step > MAX_STEPS
        ) return emptyList()
        return (cardMin..cardMax step step).map { ComputePack(it / UNIT, monthly = false) }
    }

    private companion object {
        const val UNIT = 1_000_000_000L
        const val MAX_STEPS = 100
    }
}

@Serializable
private data class ComputeCreditPrices(val credits: ComputeCreditLimits? = null)

@Serializable
private data class ComputeCardCatalog(
    @SerialName("may_buy") val mayBuy: Boolean = false,
    @SerialName("sales_open") val salesOpen: Boolean = false,
    @SerialName("price_list") val priceList: ComputeCreditPrices? = null,
)

@Serializable
private data class ComputeCardCheckout(val url: String)

/** Only non-store distributions with sales open may use Stripe. */
internal fun computeCardOffers(distribution: String?, tiers: String): ComputeRead<List<ComputePack>> {
    if (!buyDataLinkAllowed(distribution)) return ComputeRead.Refused(ComputeJson.REFUSAL_MAY_NOT_BUY)
    ComputeJson.refusal(tiers)?.let { return ComputeRead.Refused(it) }
    val reply = runCatching { SidecarJson.decodeFromString<ComputeCardCatalog>(tiers) }.getOrNull()
        ?: return ComputeRead.Failed("")
    if (!reply.mayBuy) return ComputeRead.Refused(ComputeJson.REFUSAL_MAY_NOT_BUY)
    if (!reply.salesOpen) return ComputeRead.Refused(ComputeJson.REFUSAL_SALES_CLOSED)
    val offers = reply.priceList?.credits?.offers().orEmpty()
    return if (offers.isEmpty()) ComputeRead.Failed("") else ComputeRead.Ok(offers)
}

/** Check current rights, price and distribution again immediately before the act. */
internal fun computeCardPurchase(
    distribution: String?,
    tiers: String,
    request: ComputeCheckoutRequest,
    buy: (Long, String) -> String,
): ComputeRead<String> {
    if (request !is ComputeCheckoutRequest.Pack || request.threshold || request.amounts != null) {
        return ComputeRead.Refused(ComputeJson.REFUSAL_MAY_NOT_BUY)
    }
    when (val offers = computeCardOffers(distribution, tiers)) {
        is ComputeRead.Failed -> return offers
        is ComputeRead.Refused -> return offers
        is ComputeRead.Ok -> if (offers.value.none { it.credits == request.credits }) return ComputeRead.Failed("")
    }
    val word = buy(request.credits, "card")
    ComputeJson.refusal(word)?.let { return ComputeRead.Refused(it) }
    val url = runCatching { SidecarJson.decodeFromString<ComputeCardCheckout>(word).url }.getOrNull()
    return if (url != null && computeCheckoutUrlOpens(url)) ComputeRead.Ok(url) else ComputeRead.Failed("")
}
