package com.bringyour.network.ui.settings.connections

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.JsonArray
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
    }
}

internal data class ConnectionServiceFeature(val name: String, val words: String)

internal data class ConnectionServiceRow(
    val id: String,
    val name: String,
    val features: List<ConnectionServiceFeature>,
    val disclosure: ConnectionServiceDisclosure,
    val policyVersion: ULong,
)

/** The signed disclosure as it accompanied this one service in the verified catalogue. */
internal data class ConnectionServiceDisclosure(
    val id: String,
    val version: UInt,
    val revision: UInt,
    val locale: String,
    val summary: String,
    val exposed: List<String>,
    val privateLines: List<String>,
)

internal fun decodeConnectionServices(catalogueJson: String): ConnectionServicesState {
    val invalid = ConnectionServicesState.Unavailable.InvalidCatalogue
    if (!catalogueJson.hasValidJsonTokens()) return invalid
    val catalogue = try {
        SidecarJson.parseToJsonElement(catalogueJson) as? JsonArray ?: return invalid
    } catch (_: IllegalArgumentException) {
        return invalid
    }
    if (catalogue.isEmpty()) return ConnectionServicesState.Empty

    val serviceIds = mutableSetOf<String>()
    val rows = catalogue.map { item ->
        val service = item as? JsonObject ?: return invalid
        val id = service.requiredString("id") ?: return invalid
        val name = service.requiredString("name") ?: return invalid
        val features = service.features() ?: return invalid
        val policyVersion = (service["policy_version"] as? JsonPrimitive)?.takeUnless { it.isString }
            ?.content?.toULongOrNull()?.takeIf { it > 0uL } ?: return invalid
        if (!serviceIds.add(id)) return invalid
        val disclosure = (service["disclosure"] as? JsonObject)?.disclosure(id) ?: return invalid
        ConnectionServiceRow(id, name, features, disclosure, policyVersion)
    }
    val firstVersion = rows.first().policyVersion
    if (rows.any { it.policyVersion != firstVersion }) return invalid
    return ConnectionServicesState.Loaded(rows)
}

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

private fun JsonObject.disclosure(serviceId: String): ConnectionServiceDisclosure? {
    val id = requiredString("id")?.takeIf { it == "connect:$serviceId" } ?: return null
    val version = requiredUnsigned("version")?.takeIf { it > 0u } ?: return null
    val revision = requiredUnsigned("revision") ?: return null
    val locale = requiredString("locale")?.takeIf { signedLocale.matches(it) } ?: return null
    val summary = requiredString("summary") ?: return null
    val exposed = requiredLines("exposed") ?: return null
    val privateLines = requiredLines("private") ?: return null
    return ConnectionServiceDisclosure(id, version, revision, locale, summary, exposed, privateLines)
}

// The signed policy's locale grammar includes native sibling tags such as fr-12.
private val signedLocale = Regex("[a-z]{2,3}(-[A-Za-z0-9]{2,8})*")

private fun JsonObject.requiredString(field: String): String? = (get(field) as? JsonPrimitive)?.requiredString()

private fun JsonPrimitive.requiredString(): String? = content.takeIf { isString && it.isNotBlank() }

private fun JsonObject.requiredUnsigned(field: String): UInt? =
    (get(field) as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toUIntOrNull()

private fun JsonObject.requiredLines(field: String): List<String>? =
    (get(field) as? JsonArray)?.map { (it as? JsonPrimitive)?.requiredString() ?: return null }

private val jsonNumber = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")

private fun String.isJsonLiteral(): Boolean =
    this == "null" || this == "true" || this == "false" || jsonNumber.matches(this)

// Check each raw literal before the tree parser can replace a repeated object's value.
private fun String.hasValidJsonTokens(): Boolean {
    var inString = false
    var escaped = false
    var literalStart = -1
    for ((index, character) in withIndex()) {
        if (inString) {
            if (character < ' ') return false
            when {
                escaped -> escaped = false
                character == '\\' -> escaped = true
                character == '"' -> inString = false
            }
        } else if (character in " \t\r\n{}[],:\"") {
            if (literalStart >= 0 && !substring(literalStart, index).isJsonLiteral()) return false
            literalStart = -1
            inString = character == '"'
        } else if (literalStart < 0) {
            literalStart = index
        }
    }
    return !inString && (literalStart < 0 || substring(literalStart).isJsonLiteral())
}
