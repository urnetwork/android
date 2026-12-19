package com.bringyour.network.ui.bot.models

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Locale

/** A member restriction. The core enforces this and the network floor together, at dispatch. */
internal data class ModelResidency(
    val rule: String = "anywhere",
    val places: List<String> = emptyList(),
) {
    init {
        when (rule) {
            "anywhere", "custodian" -> require(places.isEmpty())
            "allow", "deny" -> {
                require(places.isNotEmpty() && places.all { it == BLOC || it in countries })
                require(places.distinct().size == places.size)
            }
            else -> throw IllegalArgumentException("Unsupported residency")
        }
    }

    fun json(): JsonElement = if (places.isEmpty()) {
        JsonPrimitive(rule)
    } else {
        JsonObject(mapOf(rule to JsonArray(places.sorted().map { JsonPrimitive(it) })))
    }

    companion object {
        const val BLOC = "EU/EEA"
        private val countries = Locale.getISOCountries().toSet()

        fun read(value: JsonElement?): ModelResidency {
            if (value == null) return ModelResidency()
            if (value is JsonPrimitive && value.isString) return ModelResidency(value.content)
            require(value is JsonObject && value.size == 1)
            val entry = value.entries.single()
            val array = entry.value
            require(array is JsonArray && array.isNotEmpty())
            return ModelResidency(
                entry.key,
                array.map {
                    require(it is JsonPrimitive && it.isString)
                    it.content
                }.sorted(),
            )
        }

        /** The person reviews the actual country codes, including a region suggested by the phone. */
        fun list(rule: String, text: String): ModelResidency? {
            val places = text.split(',').map { it.trim().uppercase(Locale.ROOT) }.sorted()
            return runCatching { ModelResidency(rule, places) }.getOrNull()
        }
    }
}

/** An older daemon omits the choice and the disclosure. Never infer the default from that. */
internal val ModelsSettings.canChooseCache: Boolean
    get() = !unreadable && cacheLonger in setOf("auto", "off") && cacheLongerLine.isNotBlank()
