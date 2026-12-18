package com.bringyour.network.ui.bot.intent

import com.bringyour.network.sidecar.SidecarJson
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

@Serializable
internal data class Parallel(
    val hedge: String,
    @SerialName("when_busy") val busy: String,
) {
    val valid get() = hedge in listOf("auto", "on", "off") && busy in listOf("auto", "new_session", "queue")
}

@Serializable
internal data class Deadlines(
    @SerialName("default_minutes") val minutes: Long,
    @SerialName("proposal_cap_minutes") val maximum: Long,
    @SerialName("notify_first_pass") val notify: Boolean,
) {
    val valid get() = minutes in 1..MAX_MINUTES && maximum in 1..MAX_MINUTES

    private companion object {
        const val MAX_MINUTES = Long.MAX_VALUE / 60_000_000_000L
    }
}

/** Keep the original text verbatim. Never trim, normalize or split a surrogate pair in an edit. */
@Serializable
internal data class Instructions(
    val text: String,
    val vault: String,
    @SerialName("max_byte_count") val limit: Int,
    @SerialName("changed_at") val changed: String? = null,
) {
    val bytes get() = limit.coerceAtMost(8192)
    val writable get() = vault != UUID(0L, 0L).toString()

    override fun toString() = "Instructions"

    fun accepts(input: String): Boolean {
        if (!writable || input == text || input.length > bytes) return false
        val encoded = input.toByteArray(Charsets.UTF_8)
        return encoded.size <= bytes && encoded.toString(Charsets.UTF_8) == input
    }
}

internal data class AgentPreferences(
    val instructions: Instructions,
    val parallel: Parallel?,
    val deadlines: Deadlines?,
) {
    companion object {
        /** A future or malformed group can't be rewritten through an older editor. */
        fun read(json: String): AgentPreferences {
            val raw = SidecarJson.decodeFromString<JsonObject>(json)
            val instructions = SidecarJson.decodeFromJsonElement<Instructions>(raw)
            require(UUID.fromString(instructions.vault).toString() == instructions.vault)
            require(instructions.limit > 0)
            instructions.changed?.let { Instant.parse(it) }
            return AgentPreferences(
                instructions,
                raw["parallel"]?.takeIf { it is JsonObject && it.keys == setOf("hedge", "when_busy") }
                    ?.let { runCatching { SidecarJson.decodeFromJsonElement<Parallel>(it) }.getOrNull() }
                    ?.takeIf { it.valid },
                raw["deadline"]?.takeIf {
                    it is JsonObject && it.keys == setOf("default_minutes", "proposal_cap_minutes", "notify_first_pass")
                }?.let { runCatching { SidecarJson.decodeFromJsonElement<Deadlines>(it) }.getOrNull() }
                    ?.takeIf { it.valid },
            )
        }
    }
}

internal sealed interface PreferenceChange {
    data class Edit(val text: String) : PreferenceChange {
        override fun toString() = "Edit"
    }
    data class Timing(val next: Parallel) : PreferenceChange
    data class Limit(val next: Deadlines) : PreferenceChange
}

internal interface PreferenceWriter {
    fun edit(vault: String, before: String, text: String)
    fun timing(vault: String, beforeJson: String, nextJson: String)
    fun limit(vault: String, beforeJson: String, nextJson: String)
}

/** Called only by positive confirmation. Compare the source just before dispatch too. */
internal fun AgentPreferences.applyConfirmed(
    fresh: AgentPreferences,
    choice: PreferenceChange,
    writer: PreferenceWriter,
) {
    check(instructions.writable && this == fresh)
    val vault = instructions.vault
    when (choice) {
        is PreferenceChange.Edit -> {
            require(instructions.accepts(choice.text))
            writer.edit(vault, instructions.text, choice.text)
        }
        is PreferenceChange.Timing -> {
            val previous = checkNotNull(parallel)
            require(choice.next.valid && choice.next != previous)
            writer.timing(
                vault,
                Json.encodeToString(Parallel.serializer(), previous),
                Json.encodeToString(Parallel.serializer(), choice.next),
            )
        }
        is PreferenceChange.Limit -> {
            val previous = checkNotNull(deadlines)
            require(choice.next.valid && choice.next != previous)
            writer.limit(
                vault,
                Json.encodeToString(Deadlines.serializer(), previous),
                Json.encodeToString(Deadlines.serializer(), choice.next),
            )
        }
    }
}
