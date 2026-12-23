package com.bringyour.network.ui.bot.balance

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.upgrade.buyDataLinkAllowed
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Transient
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Display data for T63–T67. Only a complete ordered catalog can offer a purchase. */
@Serializable
internal data class ComputePlan(
    val plan: String,
    val name: String,
    @SerialName("month_nano_usd") val monthNanoUsd: Long,
    @SerialName("compute_credits") val credits: Long = 0,
    @SerialName("play_product_id") val playProductId: String = "",
    val tier: String = "",
)

@Serializable
internal data class ComputePaidPeriod(
    val tier: String,
    val state: String,
    val market: String,
    @SerialName("end_ms") val endMs: Long,
    @SerialName("start_ms") val startMs: Long = 0,
    /** The device whose store holds the plan, by the name this device's own config gives it (T64); blank if unknown. */
    @SerialName("store_device") val storeDevice: String = "",
) {
    /** The store's own line, "change or end it there", and on which device where that is known. */
    fun storeLine(message: String) = if (storeDevice.isBlank()) message else "$message · $storeDevice"
}

@Serializable
internal data class ComputePaygoState(
    val state: String,
    @SerialName("cap_nano_usd") val cap: Long = 0,
    @SerialName("block_nano_usd") val block: Long = 0,
    @SerialName("period_blocks_nano_usd") val charged: Long = 0,
)

@Serializable
internal data class ComputeSeller(
    @SerialName("shape_id") val shape: String,
    val provider: String,
    @SerialName("hour_nano_usd") val hour: Long,
    @SerialName("reserve_nano_usd") val reserve: Long,
    @Transient val machine: ComputeMachine? = null,
)

/** The comparison page uses an average month. Launch holds cover exactly 30 days. */
@Serializable
internal data class ComputeShapePrice(
    @SerialName("shape_id") val shape: String,
    @SerialName("month_nano_usd") val month: Long,
)

@Serializable
internal data class ComputePrices(
    val credits: ComputeCreditLimits? = null,
    @SerialName("enclave_offers") val enclaves: List<ComputeSeller>? = null,
    @Transient val machines: List<ComputeMachine> = emptyList(),
    @SerialName("enclaves") val summary: List<ComputeShapePrice>? = null,
    @SerialName("storage_gb_month_nano_usd") val storage: Long = 0,
    @SerialName("search_nano_usd") val search: Long = 0,
    @Transient val connected: List<ComputeConnected> = emptyList(),
) {
    /** A quote must agree with the full 30 days named on the approval. */
    fun sellers(shape: String): List<ComputeSeller> = enclaves.orEmpty().filter {
        it.shape == shape && it.provider.isNotBlank() && it.hour in 1..Long.MAX_VALUE / MONTH_HOURS &&
            it.reserve == it.hour * MONTH_HOURS
    }.sortedBy { it.reserve }

    private companion object {
        const val MONTH_HOURS = 30L * 24
    }
}

@Serializable
internal data class ComputeRequestRow(
    @SerialName("member_id") val memberId: String,
    @SerialName("requested_ms") val requestedMs: Long,
    val action: String,
    val plan: String,
)

@Serializable
internal data class ComputePlans(
    val plans: List<ComputePlan>,
    @SerialName("network_plan") val networkPlan: String,
    @SerialName("price_list") val prices: ComputePrices,
    @SerialName("sales_open") val salesOpen: Boolean = false,
    @SerialName("may_buy") val mayBuy: Boolean = false,
    val period: ComputePaidPeriod? = null,
    val paygo: ComputePaygoState? = null,
    val requests: List<ComputeRequestRow>? = null,
    @SerialName("network_id") val networkId: String? = null,
) {
    val paid get() = period?.takeUnless { it.state == "ended" }
    val current get() = paid?.tier ?: networkPlan
    fun plan(name: String) = plans.singleOrNull { it.plan == name }

    /** Opening a current request shows a plan. It cannot spend or confirm a purchase. */
    fun review(row: ComputeRequestRow, distribution: String?): ComputePrompt? {
        if (!mayBuy || row !in requests.orEmpty() || row.requestedMs <= 0 || row.memberId.isBlank()) return null
        if (row.action !in setOf("model", "enclave", "search", "storage")) return null
        if (row.plan == "credits") {
            if (paid?.tier != "ultra") return null
            return if (amounts(distribution, "card").isNotEmpty()) ComputePrompt("credits") else ComputePrompt("renewal", current)
        }
        val chosen = plan(row.plan) ?: return null
        if (chosen.tier.isEmpty()) return null
        if (paid == null) return ComputePrompt("tiers", chosen.tier)
        if (chosen.monthNanoUsd <= (plan(current)?.monthNanoUsd ?: return null)) return null
        return ComputePrompt("upgrade", chosen.tier)
    }

    fun direct(distribution: String?) = mayBuy && salesOpen && buyDataLinkAllowed(distribution)

    /** Continue applies to the displayed tier on this network and period (QD-1983). */
    fun matchesReview(reviewed: ComputePlans, tier: String, enrolledNetwork: String): Boolean {
        if (enrolledNetwork.isBlank() || networkId != enrolledNetwork || reviewed.networkId != enrolledNetwork) return false
        if (!mayBuy || !salesOpen || !reviewed.mayBuy || !reviewed.salesOpen) return false
        val offer = plan(tier) ?: return false
        return offer.tier == tier && offer == reviewed.plan(tier) &&
            networkPlan == reviewed.networkPlan && period == reviewed.period
    }

    fun subscribe(distribution: String?, tier: String): Boolean {
        if (!direct(distribution) || (period != null && period.market != "stripe")) return false
        val chosen = plan(tier) ?: return false
        if (chosen.tier.isEmpty()) return false
        return paid == null || chosen.monthNanoUsd > (plan(current)?.monthNanoUsd ?: return false)
    }

    /** No store distribution gets a credit purchase, link or invoice. */
    fun amounts(distribution: String?, asset: String): List<Long> {
        if (!direct(distribution)) return emptyList()
        val limits = prices.credits ?: return emptyList()
        val card = limits.offers().map { it.credits }
        if (asset == "card") return card
        if (asset !in assets || limits.cryptoMin <= 0 || limits.cryptoMax < limits.cryptoMin) return emptyList()
        return card.filter { it * NANO_USD in limits.cryptoMin..limits.cryptoMax }
    }

    companion object {
        const val NANO_USD = 1_000_000_000L
        val assets = listOf("usdc_solana", "zec", "xmr", "tao", "btc", "eth", "sol")
        private val order = listOf("community", "network_pro", "mini", "pro", "ultra", "team")

        fun decode(word: String): ComputePlans {
            val answer = SidecarJson.decodeFromString<ComputePlans>(word)
            require(answer.plans.map { it.plan } == order)
            require(answer.plans.all { it.name.isNotBlank() && it.monthNanoUsd >= 0 })
            require(answer.plans.filter { it.tier.isNotEmpty() }.map { it.plan } == order.subList(2, 5))
            require(answer.plans.all { it.tier.isEmpty() || (it.plan == it.tier && it.monthNanoUsd > 0 && it.credits > 0) })
            require(answer.plan(answer.current) != null)
            return answer
        }
    }
}

@Serializable
internal data class ComputeReserveRow(
    @SerialName("enclave_id") val enclave: String,
    @SerialName("period_end_ms") val endMs: Long,
    @SerialName("left_nano_usd") val left: Long,
    val renew: Boolean,
    val open: Boolean,
)

@Serializable
internal data class ComputeRetention(
    @SerialName("amount_nano_usd") val amount: Long,
    @SerialName("held_bytes") val bytes: Long,
    @SerialName("target_nano_usd") val target: Long,
    val funded: Boolean,
)

@Serializable
internal data class ComputeReservations(
    @SerialName("storage_reserve") val storage: ComputeRetention? = null,
    @SerialName("credit_expire_time") val expiry: String? = null,
    val reserves: List<ComputeReserveRow>? = null,
)

@Serializable
internal data class ComputeStorageEstimate(
    @SerialName("retention_nano_usd") val reserve: Long,
    @SerialName("month_nano_usd") val month: Long,
)

/** The device quote has a fixed set of fields and no payment credentials. */
@Serializable
private data class ComputeInvoiceWire(
    @SerialName("intent_id") val id: String,
    val quantity: Long,
    val asset: String,
    val network: String,
    @SerialName("network_warning") val warning: String,
    val amount: String,
    val address: String,
    val memo: String = "",
    val uri: String = "",
    @SerialName("expires_at") val expiry: String,
)

/** Keep only the checked display values in the sheet. */
internal data class ComputeCoinInvoice(
    val credits: Long,
    val asset: String,
    val network: String,
    val warning: String,
    val amount: String,
    val address: String,
    val memo: String,
    val expiry: String,
)

/**
 * A balance refusal, as the core chooses its sheet from it. The app says how its build was distributed
 * (BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION, connect's word for it) and the core's one list decides whether that
 * build sells credits and may link to web checkout (COMPUTE §48.7, TIER-3), as in every other app. Google Play's
 * build does neither in any country, so no storefront goes with it. No field has a default: SidecarJson leaves a
 * default out, and the core opens no sheet for a refusal without its reason.
 */
@Serializable
internal data class ComputeReason(
    val action: String,
    val reason: String,
    val distribution: String,
) {
    fun encode() = SidecarJson.encodeToString(this)
}

/** The refusal of [action] for want of balance, from a build of [distribution]. */
internal fun balanceReason(action: String, distribution: String) = ComputeReason(action, "balance", distribution)

@Serializable
internal data class ComputePrompt(
    val sheet: String,
    val plan: String = "",
    @SerialName("raise_cap") val raiseCap: Boolean = false,
)

@Serializable
internal data class ComputePlanCheckout(val url: String)

@Serializable
internal data class ComputeReserveReply(val unfunded: Boolean)

/** Re-read rights, distribution, fees and eligibility at the instant of checkout. */
internal fun computePurchase(
    catalog: ComputePlans,
    distribution: String?,
    amount: Long,
    method: String,
    buy: (Long, String) -> String,
): ComputeReceipt {
    require(amount in catalog.amounts(distribution, method))
    val result = buy(amount, method)
    if (method == "card") {
        return computeCheckoutReceipt(SidecarJson.decodeFromString<ComputePlanCheckout>(result).url)
    }
    val invoice = try {
        Json.decodeFromString<ComputeInvoiceWire>(result)
    } catch (_: SerializationException) {
        // A decoder exception can contain fragments of the prior response.
        throw IllegalArgumentException()
    }
    // Amount is an accepted credit offer, so its nano-USD value is
    // exactly divisible by the positive step in this reviewed catalog.
    val step = requireNotNull(catalog.prices.credits).step
    require(invoice.id.isNotBlank() && invoice.quantity == computeCreditsNanoUsd(amount) / step)
    require(invoice.asset == method && invoice.network.isNotBlank() && invoice.warning.isNotBlank() &&
        invoice.amount.isNotBlank() && invoice.address.isNotBlank() && invoice.expiry.isNotBlank())
    return ComputeReceipt(
        invoice = ComputeCoinInvoice(
            credits = amount,
            asset = invoice.asset,
            network = invoice.network,
            warning = invoice.warning,
            amount = invoice.amount,
            address = invoice.address,
            memo = invoice.memo,
            expiry = invoice.expiry,
        ),
    )
}

internal data class ComputeReceipt(val url: String? = null, val invoice: ComputeCoinInvoice? = null)

internal fun computeCheckoutReceipt(url: String): ComputeReceipt {
    require(computeCheckoutUrlOpens(url))
    return ComputeReceipt(url = url)
}

/** A completed first action skips the other introduction. Neither introduction mentions plans. */
internal enum class ComputeSuggestion {
    BURNER, BOT, COMPUTE, DONE;

    fun after(used: Boolean) = when {
        this == DONE || this == COMPUTE -> DONE
        used || this == BOT -> COMPUTE
        else -> BOT
    }
}

internal data class ComputePlanUi(
    val catalog: ComputePlans? = null,
    val reservations: ComputeReservations? = null,
    val prompt: ComputePrompt? = null,
    val action: String = "",
    val estimate: ComputeStorageEstimate? = null,
    val estimatedBytes: Long? = null,
    val receipt: ComputeReceipt? = null,
    val cards: List<ComputeEnclaveCard> = emptyList(),
    val indexerShape: String? = null,
    val review: ComputeEnclaveReview? = null,
    val disclosure: ComputeLaunchDisclosure? = null,
    val disclosureOpened: Boolean = false,
    val busy: Boolean = false,
    val failed: Boolean = false,
)

/** All sheet choices caused by a refusal come from Compute().Upsell. */
internal interface ComputePlanActions {
    fun open(action: String, sheet: String = "")
    fun dismiss()
    fun subscribe(plan: String)
    fun buy(amount: Long, method: String)
    fun request()
    fun reserve(enclave: String, on: Boolean)
    fun preview(name: String, seller: ComputeSeller, reserve: Boolean, card: ComputeEnclaveCard?)
    fun disclosure(shown: ComputeLaunchDisclosure, acknowledge: Boolean)
    fun launch()
    fun refresh()
}

/** A refusal can follow its own estimate before the estimate finishes rendering.
 * Preserve any unrelated purchase, review or disclosure already in progress. */
internal fun ComputePlanUi.acceptsEvent(action: String): Boolean =
    prompt == null || (prompt.sheet == "storage" && action == "storage")

internal fun computeEventAction(kind: String, value: String?, eventGeneration: Long, generation: Long): String? {
    if (generation <= 0 || eventGeneration != generation) return null
    if (value == null) return null
    return when (kind) {
        "compute_needed" -> value.takeIf { it in setOf("model", "enclave", "search", "storage") }
        "storage_estimate" -> value.takeIf { (it.toLongOrNull() ?: 0L) > 0 }
        else -> null
    }
}
