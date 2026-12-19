package com.bringyour.network.ui.bot.balance

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** A verified T3 price on the enrolled device. No plan, credential or account choice. */
@Serializable
internal data class ComputeConnected(
    val cloud: String,
    @SerialName("region_claim") val claim: String,
    @SerialName("shape_id") val shape: String,
    val label: String,
    val holder: String,
    val disclosure: String,
    @SerialName("hour_nano_usd") val hour: Long,
) {
    fun currentFor(requested: String): Boolean {
        if (shape != requested || requested.isBlank() || hour !in 1..Long.MAX_VALUE / 720) return false
        return when (cloud) {
            "aws" -> holder == "AWS" && label == "AP" && claim in setOf("us-east-2", "eu-west-1") &&
                disclosure == "AWS, and whoever holds this AWS account, could change what it boots without your devices seeing"
            "gcp" -> holder == "Google Cloud" && claim in setOf("us-central1", "europe-west3", "europe-west4", "asia-southeast1") &&
                when (label) {
                    "A1" -> disclosure == "Your devices check everything it boots"
                    "AP" -> disclosure == "Your devices check its chip's report and its firmware. Google vouches for the rest of what it boots"
                    else -> false
                }
            else -> false
        }
    }

    override fun toString() = "ComputeConnected"
}

/** A refusal, extra field, ambiguous account or substituted shape has no usable comparison. */
internal fun connectedPrices(json: String?, shape: String): List<ComputeConnected> {
    if (json == null) return emptyList()
    val rows = try {
        Json.decodeFromString<List<ComputeConnected>>(json)
    } catch (_: IllegalArgumentException) {
        return emptyList()
    }
    if (rows.any { !it.currentFor(shape) } || rows.distinctBy { it.cloud to it.claim }.size != rows.size) return emptyList()
    return rows
}

/** Only a brokered row can reach a plan or reserve action. */
internal sealed interface ComputeEnclavePrice {
    val hour: Long

    data class Broker(val seller: ComputeSeller) : ComputeEnclavePrice {
        override val hour get() = seller.hour
    }

    data class Cloud(val offer: ComputeConnected) : ComputeEnclavePrice {
        override val hour get() = offer.hour
    }
}

/** Keep CPU order within a price tie. A saved restart never changes its destination. */
internal fun ComputePrices.comparison(shape: String, card: ComputeEnclaveCard?): List<ComputeEnclavePrice> {
    if (card != null) return sellers(shape).filter { card.provider == it.provider }.map { ComputeEnclavePrice.Broker(it) }
    return (offeredMachines(shape).map { ComputeEnclavePrice.Broker(it) } +
        connected.filter { it.currentFor(shape) }.map { ComputeEnclavePrice.Cloud(it) }).sortedBy { it.hour }
}
