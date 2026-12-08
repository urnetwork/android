package com.bringyour.network.ui.bot.balance

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/*
 * The JSON of Compute()'s answers T7 reads, decoded through SidecarJson. A
 * refusal the api answered with a code reads {"refusal": {"code"}}; an answer
 * missing what T7 relies on is no answer. Every name shown is sanitized.
 */
internal object ComputeJson {

    /** The api's refusal code where json is one, else null. */
    fun refusal(json: String): String? {
        val reply = runCatching { SidecarJson.parseToJsonElement(json).jsonObject }.getOrNull() ?: return null
        val refusal = reply["refusal"] as? JsonObject ?: return null
        return (refusal["code"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() } ?: ""
    }

    /** An act refused by an error whose message names the api's code ("compute refused: <code>"). */
    fun refusalOfError(message: String?): String? =
        message?.substringAfter(REFUSED_PREFIX, "")?.trim()?.takeIf { it.isNotEmpty() }

    /** Balance(): the two amounts as the balance card reads them, whole integers or no answer, and the rest. */
    fun account(json: String): ComputeRead<ComputeAccount> {
        refusal(json)?.let { return ComputeRead.Refused(it) }
        val amounts = readComputeBalance(json) ?: return ComputeRead.Failed("")
        val read = runCatching { SidecarJson.decodeFromString<BalanceJson>(json) }.getOrNull()
            ?: return ComputeRead.Failed("")
        return ComputeRead.Ok(
            ComputeAccount(
                balanceNanoUsd = amounts.balanceNanoUsd,
                availableNanoUsd = amounts.availableNanoUsd,
                heldNanoUsd = read.heldNanoUsd,
                promoNanoUsd = read.promoNanoUsd,
                state = accountState(read.state),
                threshold = read.autoRenew?.threshold?.let {
                    ComputeThreshold(
                        on = it.on,
                        belowNanoUsd = it.belowNanoUsd,
                        packCredits = it.packCredits,
                        monthLimitNanoUsd = it.monthLimitNanoUsd,
                        offReason = it.offReason,
                    )
                },
                monthly = read.autoRenew?.monthly?.let { ComputeMonthly(on = it.on, credits = it.credits) },
                mayBuy = read.mayBuy,
                salesOpen = read.salesOpen,
                atRiskEnclaveCount = read.atRiskEnclaveIds.size,
            ),
        )
    }

    fun accountState(state: String): ComputeAccountState = when (state) {
        "active" -> ComputeAccountState.ACTIVE
        "low" -> ComputeAccountState.LOW
        "grace" -> ComputeAccountState.GRACE
        "suspended" -> ComputeAccountState.SUSPENDED
        "closed" -> ComputeAccountState.CLOSED
        else -> ComputeAccountState.UNKNOWN
    }

    /** Packs("stripe"): the products, none where the person may not buy or sales are closed. */
    fun packs(json: String): ComputeRead<List<ComputePack>> {
        refusal(json)?.let { return ComputeRead.Refused(it) }
        val read = runCatching { SidecarJson.decodeFromString<PacksJson>(json) }.getOrNull()
            ?: return ComputeRead.Failed("")
        if (!read.mayBuy) return ComputeRead.Refused(REFUSAL_MAY_NOT_BUY)
        if (!read.salesOpen) return ComputeRead.Refused(REFUSAL_SALES_CLOSED)
        return ComputeRead.Ok(
            read.packs.filter { 0 < it.credits }
                .map { ComputePack(credits = it.credits, monthly = it.monthly) }
                .distinct()
                .sortedWith(compareBy({ it.monthly }, { it.credits })),
        )
    }

    /** Checkout's request, as POST /compute/checkout takes it. */
    fun checkoutRequest(request: ComputeCheckoutRequest): String = buildJsonObject {
        when (request) {
            is ComputeCheckoutRequest.Pack -> {
                put("pack_credits", request.credits)
                if (request.threshold) put("auto_renew", "threshold")
            }
            is ComputeCheckoutRequest.Monthly -> {
                put("auto_renew", "monthly")
                put("monthly_credits", request.credits)
            }
        }
    }.toString()

    fun redemption(json: String): ComputeRead<ComputeRedemption> {
        refusal(json)?.let { return ComputeRead.Refused(it) }
        val read = runCatching { SidecarJson.decodeFromString<RedemptionJson>(json) }.getOrNull()
            ?: return ComputeRead.Failed("")
        val credit = read.creditNanoUsd ?: return ComputeRead.Failed("")
        return ComputeRead.Ok(ComputeRedemption(creditNanoUsd = credit, expireTime = read.expireTime))
    }

    /** AutoRenew's change for the threshold mode, at its amounts as they stand. */
    fun thresholdChange(on: Boolean): String = buildJsonObject {
        put("mode", "threshold")
        put("on", on)
    }.toString()

    fun monthlyStop(): String = buildJsonObject {
        put("mode", "monthly")
        put("on", false)
    }.toString()

    fun spendRequest(by: String): String = buildJsonObject { put("by", by) }.toString()

    fun spend(json: String): ComputeRead<ComputeSpend> {
        refusal(json)?.let { return ComputeRead.Refused(it) }
        val read = runCatching { SidecarJson.decodeFromString<SpendJson>(json) }.getOrNull()
            ?: return ComputeRead.Failed("")
        val dayCount = read.days.size
        fun days(days: List<FiguresJson?>): List<ComputeFigures> =
            List(dayCount) { index -> days.getOrNull(index)?.figures() ?: ComputeFigures() }
        return ComputeRead.Ok(
            ComputeSpend(
                days = read.days,
                firstChargeDay = read.firstChargeDay,
                heldNanoUsd = read.heldNanoUsd,
                lines = read.lines.map { line ->
                    ComputeSpendLine(
                        service = service(line.service, line.kind),
                        total = line.total?.figures() ?: ComputeFigures(),
                        days = days(line.days),
                        rows = line.rows.map { row ->
                            ComputeSpendRow(
                                name = row.name?.let {
                                    ComputeRowName(text = botSanitize(it.text), known = it.trust != TRUST_UNKNOWN && it.text.isNotEmpty())
                                } ?: ComputeRowName(text = "", known = false),
                                key = row.row?.let { it.catalogId ?: it.agentId ?: it.memberId ?: it.enclaveId }.orEmpty(),
                                total = row.row?.total?.figures(),
                                days = days(row.row?.days.orEmpty()),
                            )
                        },
                    )
                },
            ),
        )
    }

    // the view's service where it names one, else the kind's (§9.13)
    private fun service(service: String, kind: Int): ComputeService = when (service) {
        "inference" -> ComputeService.INFERENCE
        "enclaves" -> ComputeService.ENCLAVES
        "web_search" -> ComputeService.WEB_SEARCH
        "adjustments" -> ComputeService.ADJUSTMENTS
        else -> when (kind) {
            1 -> ComputeService.INFERENCE
            2, 3, 4 -> ComputeService.ENCLAVES
            5 -> ComputeService.ADJUSTMENTS
            6 -> ComputeService.WEB_SEARCH
            else -> ComputeService.OTHER
        }
    }

    fun terms(json: String): ComputeRead<ComputeTerms> {
        refusal(json)?.let { return ComputeRead.Refused(it) }
        val read = runCatching { SidecarJson.decodeFromString<TermsJson>(json) }.getOrNull()
            ?: return ComputeRead.Failed("")
        val clause = read.webSearchClause?.takeIf { 0 < it.version && it.text.isNotBlank() }
        return ComputeRead.Ok(
            ComputeTerms(
                clauseVersion = clause?.version,
                clauseText = clause?.text?.let(::botSanitize).orEmpty(),
                accepted = read.accepted.filter { it.clause == CLAUSE_WEB_SEARCH }
                    .sortedByDescending { it.version }
                    .map { ComputeTermsAcceptance(version = it.version, memberId = it.memberId, acceptTime = it.acceptTime) },
                mayAccept = read.mayAccept,
                searchAccepted = read.searchAccepted,
                searchCurrent = read.searchCurrent,
            ),
        )
    }

    const val REFUSAL_MAY_NOT_BUY = "may_not_buy"
    const val REFUSAL_SALES_CLOSED = "sales_closed"
    const val REFUSAL_CARD_REQUIRED = "card_required"
    const val REFUSAL_TERMS_CHANGED = "terms_changed"

    // the sdk's error for a refused Checkout or AutoRenew: "compute refused: <code>"
    private const val REFUSED_PREFIX = "compute refused:"
    private const val TRUST_UNKNOWN = "unknown"
    private const val CLAUSE_WEB_SEARCH = "web_search"
}

@Serializable
private data class ThresholdJson(
    val on: Boolean = false,
    @SerialName("below_nano_usd") val belowNanoUsd: Long = 0,
    @SerialName("pack_credits") val packCredits: Long = 0,
    @SerialName("month_limit_nano_usd") val monthLimitNanoUsd: Long = 0,
    @SerialName("off_reason") val offReason: String = "",
)

@Serializable
private data class MonthlyJson(val on: Boolean = false, val credits: Long = 0)

@Serializable
private data class AutoRenewJson(val threshold: ThresholdJson? = null, val monthly: MonthlyJson? = null)

@Serializable
private data class BalanceJson(
    @SerialName("held_nano_usd") val heldNanoUsd: Long = 0,
    @SerialName("promo_nano_usd") val promoNanoUsd: Long = 0,
    val state: String = "",
    @SerialName("auto_renew") val autoRenew: AutoRenewJson? = null,
    @SerialName("may_buy") val mayBuy: Boolean = false,
    @SerialName("sales_open") val salesOpen: Boolean = false,
    @SerialName("at_risk_enclave_ids") val atRiskEnclaveIds: List<String> = listOf(),
)

@Serializable
private data class PackJson(val monthly: Boolean = false, val credits: Long = 0)

@Serializable
private data class PacksJson(
    @SerialName("may_buy") val mayBuy: Boolean = false,
    @SerialName("sales_open") val salesOpen: Boolean = false,
    val packs: List<PackJson> = listOf(),
)

@Serializable
private data class RedemptionJson(
    @SerialName("credit_nano_usd") val creditNanoUsd: Long? = null,
    @SerialName("expire_time") val expireTime: String = "",
)

@Serializable
private data class UnitsJson(val searches: Long = 0)

@Serializable
private data class FiguresJson(
    @SerialName("amount_nano_usd") val amountNanoUsd: Long = 0,
    @SerialName("refunded_nano_usd") val refundedNanoUsd: Long = 0,
    val count: Long = 0,
    val units: UnitsJson = UnitsJson(),
) {
    fun figures() = ComputeFigures(
        amountNanoUsd = amountNanoUsd,
        refundedNanoUsd = refundedNanoUsd,
        count = count,
        searches = units.searches,
    )
}

@Serializable
private data class NameJson(val text: String = "", val trust: String = "")

@Serializable
private data class RowKeyJson(
    @SerialName("catalog_id") val catalogId: String? = null,
    @SerialName("agent_id") val agentId: String? = null,
    @SerialName("member_id") val memberId: String? = null,
    @SerialName("enclave_id") val enclaveId: String? = null,
    val total: FiguresJson? = null,
    val days: List<FiguresJson?> = listOf(),
)

@Serializable
private data class RowJson(val name: NameJson? = null, val row: RowKeyJson? = null)

@Serializable
private data class LineJson(
    val service: String = "",
    val kind: Int = 0,
    val total: FiguresJson? = null,
    val days: List<FiguresJson?> = listOf(),
    val rows: List<RowJson> = listOf(),
)

@Serializable
private data class SpendJson(
    val days: List<String> = listOf(),
    @SerialName("first_charge_day") val firstChargeDay: String = "",
    @SerialName("held_nano_usd") val heldNanoUsd: Long = 0,
    val lines: List<LineJson> = listOf(),
)

@Serializable
private data class ClauseJson(val version: Long = 0, val text: String = "")

@Serializable
private data class AcceptanceJson(
    val clause: String = "",
    val version: Long = 0,
    @SerialName("member_id") val memberId: String = "",
    @SerialName("accept_time") val acceptTime: String = "",
)

@Serializable
private data class TermsJson(
    @SerialName("web_search_clause") val webSearchClause: ClauseJson? = null,
    val accepted: List<AcceptanceJson> = listOf(),
    @SerialName("may_accept") val mayAccept: Boolean = false,
    @SerialName("search_accepted") val searchAccepted: Boolean = false,
    @SerialName("search_current") val searchCurrent: Boolean = false,
)
