package com.bringyour.network.ui.bot.balance

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/** A verified network listing. The provider's location claim proves no custody or residency. */
@Serializable
internal data class ComputeMachine(
    @SerialName("shape_id") val shape: String,
    val provider: String,
    @SerialName("hour_nano_usd") val hour: Long = 0,
    val label: String = "",
    @SerialName("region_claim") val claim: String = "",
) {
    fun ready(): Boolean = shape.isNotBlank() && shape == botSanitize(shape) && shape.none { it.isWhitespace() } &&
        provider.isNotBlank() && provider == botSanitize(provider) && provider.none { it.isWhitespace() } && hour > 0 &&
        claim == botSanitize(claim) && claim.trim() == claim && claim.none { it.isISOControl() } &&
        claim.all { it.isLetterOrDigit() || it in " -.," || it.category in setOf(
            CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK,
        ) } &&
        (if (provider == "cathedral") label.isEmpty() else label in setOf("AP", "A1", "A2"))

    override fun toString() = "ComputeMachine"
}

/** An older peer may still list running enclaves and their saved restart choices. */
internal fun readComputeMachines(read: () -> String): List<ComputeMachine> = try {
    SidecarJson.decodeFromString<List<ComputeMachine>>(read())
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    emptyList()
}

/** Join independent prices to the native network inventory. Native CPU order breaks price ties. */
internal fun ComputePrices.offeredMachines(shape: String): List<ComputeSeller> {
    val matches = machines.filter { it.shape == shape }
    val prices = sellers(shape)
    return matches.mapNotNull { machine ->
        if (!machine.ready() || matches.count { it.provider == machine.provider } != 1) return@mapNotNull null
        if (enclaves.orEmpty().count { it.shape == shape && it.provider == machine.provider } != 1) return@mapNotNull null
        prices.singleOrNull { it.provider == machine.provider && it.hour == machine.hour }?.copy(machine = machine)
    }.sortedBy { it.hour }
}

/** Even one provider requires a choice. Only a restart has a previously selected provider. */
internal fun initialEnclaveChoice(sellers: List<ComputeSeller>, card: ComputeEnclaveCard?): ComputeSeller? =
    card?.takeIf { it.restartable }?.let { saved ->
        sellers.singleOrNull { it.provider == saved.provider && it.shape == saved.shape }
    }
