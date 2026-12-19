package com.bringyour.network.ui.bot.balance

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** A saved enclave supplies the role, shape and provider. Only a verified live status can say Running. */
@Serializable
internal data class ComputeEnclaveCard(
    @SerialName("enclave_id") val id: String,
    val name: String,
    val state: String,
    val incarnation: Long,
    val role: String,
    val shape: String,
    val provider: String,
    val keeper: String? = null,
) {
    val indexer get() = role == "indexer"
    private val known get() = incarnation > 0 && id.isNotBlank() && name.isNotBlank() &&
        botSanitize(name) == name && role in setOf("indexer", "agents")
    val restartable get() = known && state == "stopped" && incarnation < Long.MAX_VALUE
    val running get() = known && state == "running"

    /** A closed or ambiguous reservation cannot justify a Reserved until date. */
    fun reservedMonth(balance: ComputeReservations?): ComputeReserveRow? {
        if (!running) return null
        return balance?.reserves.orEmpty().singleOrNull { it.open && it.enclave == id }
    }

    override fun toString() = "ComputeEnclaveCard"
}

/** The preview request never claims to set the price or to have approved an action. */
@Serializable
private data class ComputeEnclaveSpec(
    val name: String,
    @SerialName("reserve_month") val reserve: Boolean,
    @SerialName("start_id") val startId: String? = null,
    val shape: String? = null,
    val provider: String? = null,
    val role: String? = null,
)

@Serializable
internal data class ComputeEnclaveTerms(
    @SerialName("enclave_id") val id: String,
    val name: String,
    val incarnation: Long,
    val shape: String,
    val role: String,
    val provider: String,
    val label: String,
    val egress: String,
    val keeper: Boolean,
    @SerialName("hour_nano_usd") val hour: Long,
    @SerialName("reserve_month") val reserve: Boolean,
    @SerialName("reserve_nano_usd") val amount: Long,
    @SerialName("disclosure_version") val version: Long,
    @SerialName("needs_disclosure") val needsDisclosure: Boolean,
    @SerialName("region_claim") val regionClaim: String = "",
) {
    override fun toString() = "ComputeEnclaveTerms"
}

@Serializable
private data class ComputeReviewReply(val review: ComputeEnclaveTerms)

@Serializable
private data class ComputeLaunchReply(@SerialName("enclave_id") val id: String)

/** Keep the entire native preview, including fields added by later SDKs, in memory only. */
internal class ComputeEnclaveReview(
    val terms: ComputeEnclaveTerms,
    private val original: String,
    val start: Boolean,
) {
    /** Re-enter the native approval path using the same reviewed action exactly once per click. */
    fun submit(create: (String) -> String, restart: (String) -> String) {
        val reply = if (start) restart(original) else create(original)
        check(SidecarJson.decodeFromString<ComputeLaunchReply>(reply).id == terms.id)
    }
}

/** Refuse changed terms before the person ever sees a confirmation. */
internal fun ComputePrices.preview(
    name: String,
    seller: ComputeSeller,
    indexer: Boolean,
    reserve: Boolean,
    card: ComputeEnclaveCard?,
    indexerShape: String? = null,
    launchPlan: (String) -> String,
): ComputeEnclaveReview {
    require(name.isNotBlank() && name == botSanitize(name))
    val verified = if (card == null) offeredMachines(seller.shape) else sellers(seller.shape)
    require(verified.singleOrNull { it.provider == seller.provider } == seller)
    val role = if (indexer) "indexer" else "agents"
    val spec = if (card != null) {
        require(card.restartable && card.name == name && card.shape == seller.shape && card.provider == seller.provider && card.role == role)
        ComputeEnclaveSpec(name, reserve, startId = card.id)
    } else {
        require(!indexer || (!indexerShape.isNullOrBlank() && seller.shape == indexerShape))
        ComputeEnclaveSpec(name, reserve, shape = seller.shape, provider = seller.provider, role = role)
    }
    val original = launchPlan(SidecarJson.encodeToString(spec))
    val terms = SidecarJson.decodeFromString<ComputeReviewReply>(original).review
    check(terms.id.isNotBlank() && terms.name == name && terms.shape == seller.shape && terms.role == role)
    check(terms.provider == seller.provider && terms.hour == seller.hour && terms.version > 0)
    check(terms.reserve == reserve && terms.amount == if (reserve) seller.reserve else 0L)
    check(terms.keeper == (card?.keeper != null) && terms.egress.isNotBlank())
    if (card == null) {
        val selected = checkNotNull(seller.machine)
        check(terms.incarnation == 1L && terms.egress == "auto")
        check(terms.label == selected.label && terms.regionClaim == selected.claim)
    }
    else check(terms.incarnation == card.incarnation + 1 && terms.id == card.id)
    check(if (terms.provider == "cathedral") terms.label.isEmpty() && terms.version >= 2 else terms.label.isNotBlank())
    return ComputeEnclaveReview(terms, original, card != null)
}

/** Exact signed text and the native review that presented it. */
internal class ComputeLaunchDisclosure(
    val id: String,
    val version: Long,
    val label: String,
    val asksText: String,
    val summary: String,
    val exposed: List<String>,
    val privateLines: List<String>,
    val mark: (Boolean) -> Unit,
)
