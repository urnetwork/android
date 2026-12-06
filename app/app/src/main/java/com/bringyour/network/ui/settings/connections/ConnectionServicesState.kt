package com.bringyour.network.ui.settings.connections

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal sealed interface ConnectionServicesState {
    data object Hidden : ConnectionServicesState
    data class Host(val state: SidecarHostState) : ConnectionServicesState
    data object Loading : ConnectionServicesState
    data object Empty : ConnectionServicesState
    data class Loaded(val rows: List<ConnectionServiceRow>) : ConnectionServicesState

    enum class Unavailable : ConnectionServicesState {
        Refused,
        InvalidCatalogue,
        MissingDisclosure,
    }
}

internal data class ConnectionServiceFeature(val name: String, val words: String)

internal data class ConnectionServiceRow(
    val id: String,
    val name: String,
    val features: List<ConnectionServiceFeature>,
    val disclosureSummary: String,
)

/**
 * The route supplies summaries from verified disclosure views for this read's current policy,
 * language and admission. Keys are the full disclosure identifiers.
 */
internal data class ConnectionServicesRead(
    val catalogueJson: String,
    val verifiedDisclosureSummaries: Map<String, String> = emptyMap(),
)

internal fun decodeConnectionServices(read: ConnectionServicesRead): ConnectionServicesState {
    val invalid = ConnectionServicesState.Unavailable.InvalidCatalogue
    if (read.catalogueJson.hasUnescapedControl()) return invalid
    val catalogue = try {
        SidecarJson.parseToJsonElement(read.catalogueJson) as? JsonArray ?: return invalid
    } catch (_: IllegalArgumentException) {
        return invalid
    }
    if (catalogue.isEmpty()) return ConnectionServicesState.Empty
    if (!catalogue.hasValidLiterals()) return invalid

    val serviceIds = mutableSetOf<String>()
    val services = catalogue.map { item ->
        val service = item as? JsonObject ?: return invalid
        val id = service.requiredString("id") ?: return invalid
        val name = service.requiredString("name") ?: return invalid
        val features = service.features() ?: return invalid
        if (!serviceIds.add(id)) return invalid
        CatalogueService(id, name, features)
    }
    val rows = services.map { service ->
        val summary = read.verifiedDisclosureSummaries["connect:${service.id}"]
        if (summary.isNullOrBlank()) return ConnectionServicesState.Unavailable.MissingDisclosure
        ConnectionServiceRow(service.id, service.name, service.features, summary)
    }
    return ConnectionServicesState.Loaded(rows)
}

private data class CatalogueService(
    val id: String,
    val name: String,
    val features: List<ConnectionServiceFeature>,
)

private fun JsonObject.features(): List<ConnectionServiceFeature>? {
    val features = get("features") as? JsonArray ?: return null
    if (features.isEmpty()) return null
    val names = mutableSetOf<String>()
    return features.map { item ->
        val feature = item as? JsonObject ?: return null
        val name = feature.requiredString("name") ?: return null
        val words = feature.requiredString("words") ?: return null
        if (!names.add(name)) return null
        ConnectionServiceFeature(name, words)
    }
}

private fun JsonObject.requiredString(field: String): String? =
    (get(field) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

private val jsonNumber = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")

// The tree parser can preserve bare tokens and unescaped string controls.
private fun JsonElement.hasValidLiterals(): Boolean {
    val pending = ArrayDeque<JsonElement>()
    pending.addLast(this)
    while (pending.isNotEmpty()) {
        when (val item = pending.removeLast()) {
            is JsonArray -> pending.addAll(item)
            is JsonObject -> pending.addAll(item.values)
            is JsonPrimitive -> {
                if (!item.isString && item != JsonNull &&
                    item.content != "true" && item.content != "false" && !jsonNumber.matches(item.content)
                ) {
                    return false
                }
            }
        }
    }
    return true
}

private fun String.hasUnescapedControl(): Boolean {
    var inString = false
    var escaped = false
    for (character in this) {
        if (character < ' ' && (inString || character !in "\t\r\n")) return true
        when {
            escaped -> escaped = false
            character == '\\' && inString -> escaped = true
            character == '"' -> inString = !inString
        }
    }
    return false
}
