package com.bringyour.network.ui.bot.providers

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/** The device supplies display names. Neither the broker nor untrusted card text can name an actor. */
@Serializable
private data class LocalLabel(val text: String, val trust: String) {
    fun verified(): String? = text.takeIf { trust == "plain" && it.isNotBlank() && botSanitize(it) == it }
}

@Serializable
private data class ProviderWire(
    val provider: String,
    val state: String,
    val open: Boolean,
    val revision: Long,
    val count: Long,
    @SerialName("overrun_nano_usd") val sum: Long,
    @SerialName("since_answer") val since: Long = 0,
    @SerialName("answer_time_ms") val at: Long = 0,
    @SerialName("answered_by_name") val name: LocalLabel? = null,
)

@Serializable
private data class ChargeWire(
    @SerialName("charge_id") val id: String,
    @SerialName("agent_name") val agent: LocalLabel? = null,
    @SerialName("provider_slug") val slug: String,
    val provider: Int,
    @SerialName("catalog_id") val served: String,
    @SerialName("declared_id") val declared: String = "",
    @SerialName("binding_budget") val binding: String = "",
    @SerialName("amount_nano_usd") val amount: Long,
    @SerialName("overrun_nano_usd") val over: Long,
    @SerialName("settle_time_ms") val at: Long,
) {
    fun row(): ChargeOverrun {
        require(directProviders[slug]?.first == provider && amount >= over && over > 0 && at > 0)
        val key = UUID.fromString(id)
        require(key != UUID(0, 0) && key.toString() == id)
        require(binding.isEmpty() || binding.matches(Regex("(agent|device|tagged|ceiling|policy)_(day|month)")))
        require(botSanitize(served) == served && botSanitize(declared) == declared)
        return ChargeOverrun(
            id, Instant.ofEpochMilli(at), declared, served, amount, amount - over, over, binding, agent?.verified(),
        ).also { require(it.valid()) }
    }
}

private val directProviders = mapOf("saygm" to (3 to "SayGM"), "engy" to (2 to "Engy"))

@Serializable
private data class ProvidersWire(
    @SerialName("can_answer") val canAnswer: Boolean,
    val providers: List<ProviderWire>,
    val overruns: List<ChargeWire>,
    @SerialName("next_cursor") val cursor: String = "",
)

/** Only verified device projections may supply Stop previews. Missing impact keeps that action closed. */
internal data class ProviderRoutes(
    val moves: Map<String, StopPreview>,
    val hardware: List<String>,
)

/**
 * Providers and every Overruns page share one SDK handle. Require all controls, the member and the
 * displayed revision to stay fixed for the entire cursor chain, including a last page with no rows.
 */
internal fun readProviders(
    observation: String,
    personal: Boolean,
    verified: () -> Boolean,
    first: () -> String,
    more: (String) -> String,
    routes: () -> ProviderRoutes?,
): ProviderReview {
    check(verified())
    val initial = SidecarJson.decodeFromString<ProvidersWire>(first())
    val access = when {
        !initial.canAnswer -> ProviderAccess.MEMBER
        personal -> ProviderAccess.PERSONAL
        else -> ProviderAccess.NETWORK_ADMIN
    }
    val ids = initial.providers.map { it.provider }.toSet()
    require(ids.size == initial.providers.size && ids.all { it in directProviders })
    val charges = mutableMapOf<String, MutableList<ChargeOverrun>>()
    val visited = mutableSetOf<String>()
    val seen = mutableSetOf<String>()
    var page = initial
    while (true) {
        check(verified())
        require(page.canAnswer == initial.canAnswer && page.providers == initial.providers)
        for (item in page.overruns) {
            require(item.slug in ids && seen.add(item.id))
            charges.getOrPut(item.slug) { mutableListOf() }.add(item.row())
        }
        if (page.cursor.isEmpty()) break
        require(visited.add(page.cursor))
        val next = SidecarJson.encodeToString(mapOf("cursor" to page.cursor))
        check(verified())
        page = SidecarJson.decodeFromString<ProvidersWire>(more(next))
    }
    check(verified())
    val effects = routes()
    val direct = initial.providers.map { row ->
        val id = row.provider
        val state = when (row.state) {
            "in_use" -> ProviderState.IN_USE
            "kept" -> ProviderState.KEPT
            "paused" -> ProviderState.PAUSED
            "stopped" -> ProviderState.STOPPED
            else -> error("state")
        }
        require(state != ProviderState.PAUSED || row.open)
        require(!row.open || state == ProviderState.PAUSED || state == ProviderState.IN_USE)
        require(row.at >= 0)
        val answer = if (row.at == 0L) null else ProviderAnswer(row.name?.verified(), Instant.ofEpochMilli(row.at))
        DirectProvider(
            id, directProviders.getValue(id).second, row.revision,
            state, row.open && initial.canAnswer, answer, row.count, row.sum, row.since,
            charges[id].orEmpty(), effects?.moves?.get(id)?.takeIf { initial.canAnswer },
        )
    }
    check(verified())
    return ProviderReview(observation, access, direct, effects?.hardware.orEmpty()).also { require(it.valid()) }
}
