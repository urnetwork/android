package com.bringyour.network.ui.bot.providers

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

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
    @SerialName("stop_preview") val preview: JsonObject? = null,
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

internal fun directProviderIds(): Set<String> = directProviders.keys
private val modelPart = Regex("[a-z0-9.-]+")
private val modelEfforts = setOf("off", "minimal", "low", "medium", "high", "xhigh", "max")

private fun canonicalOn(provider: String, name: String): Boolean {
    if (name.substringBefore('-') != provider || name.substringAfterLast('-') !in modelEfforts) return false
    val model = name.substringAfter('-').substringBeforeLast('-', "")
    return model.matches(modelPart) && model.any { it.isLetterOrDigit() } &&
        !model.startsWith('-') && !model.endsWith('-')
}

@Serializable
private data class ProvidersWire(
    @SerialName("can_answer") val canAnswer: Boolean,
    val providers: List<ProviderWire>,
    val overruns: List<ChargeWire>,
    @SerialName("next_cursor") val cursor: String = "",
    @SerialName("verified_hardware") val hardware: List<String> = emptyList(),
)

/** Only a complete, independently inventoried policy observation enables Stop. */
@Serializable
private class StopWire(
    @SerialName("policy_revision") val revision: String,
    val models: List<String>,
    val moves: List<Move>,
) {
    // A missing destination must never be mistaken for an explicit null.
    @Serializable
    class Move(val model: String, val destination: JsonElement)

    fun review(id: String): StopPreview {
        require(revision.matches(Regex("[0-9A-Fa-f]{64}")))
        require(models == models.sorted() && models == moves.map { it.model })
        val inventory = models.toSet()
        require(inventory.size == models.size && models.all { canonicalOn(id, it) })
        val dispositions = moves.map {
            val target = it.destination
            val name = if (target == JsonNull) null else {
                require(target is JsonPrimitive && target.isString)
                directProviders.getValue(target.content).second
            }
            ProviderMove(it.model, name)
        }
        return StopPreview(revision, inventory, dispositions).also { require(it.valid(id)) }
    }
}

private fun ProviderWire.impact(): StopPreview? {
    val shown = preview ?: return null
    return runCatching { SidecarJson.decodeFromJsonElement<StopWire>(shown).review(provider) }.getOrNull()
}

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
        require(page.hardware == initial.hardware)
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
    require(initial.hardware.all { botSanitize(it) == it } && initial.hardware.distinct().size == initial.hardware.size)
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
            charges[id].orEmpty(), if (initial.canAnswer && state != ProviderState.STOPPED) row.impact() else null,
            row.open,
        )
    }
    check(verified())
    return ProviderReview(observation, access, direct, initial.hardware).also { require(it.valid()) }
}
