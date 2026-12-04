package com.bringyour.network.ui.burner.tools

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.burner.burnerLine
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement

/** The metadata this screen displays from one verified SDK record. */
internal data class CalendarLinkRow(
    val repoId: String,
    val label: String,
    val calendar: String?,
    val host: String?,
    val writable: Boolean,
    val isDefault: Boolean,
) {
    override fun toString(): String = "CalendarLinkRow"
}

@Serializable
private data class CalendarLinkFields(
    @SerialName("repo_id") val repoId: String,
    val label: String,
    val form: String,
    val calendar: String,
    val egress: String,
    val host: String? = null,
    val writable: Boolean,
    @SerialName("default") val isDefault: Boolean,
)

internal fun decodeCalendarLinks(json: String): CalendarLinksRead = try {
    when (val answer = SidecarJson.parseToJsonElement(json)) {
        is JsonArray -> decodeCalendarLinkRows(answer)
        is JsonObject -> {
            val refusal = answer["refusal"] as? JsonObject
            val code = refusal?.get("code") as? JsonPrimitive
            if (code?.isString == true && code.content == "refused") CalendarLinksRead.Refused
            else CalendarLinksRead.Failed
        }
        else -> CalendarLinksRead.Failed
    }
} catch (_: IllegalArgumentException) {
    CalendarLinksRead.Failed
}

private fun decodeCalendarLinkRows(answer: JsonArray): CalendarLinksRead {
    val seen = mutableSetOf<UUID>()
    val rows = answer.map { item ->
        val objectFields = item as? JsonObject ?: return CalendarLinksRead.Failed
        if (!objectFields.hasString("label") || !objectFields.hasString("calendar") ||
            objectFields.booleanField("writable") == null || objectFields.booleanField("default") == null
        ) {
            return CalendarLinksRead.Failed
        }
        val fields = SidecarJson.decodeFromJsonElement<CalendarLinkFields>(objectFields)
        val repoId = UUID.fromString(fields.repoId)
        if (repoId.toString() != fields.repoId || repoId == UUID(0, 0) || !seen.add(repoId)) {
            return CalendarLinksRead.Failed
        }
        val label = fields.label
        val calendarName = burnerLine(fields.calendar)
        if (!calendarLinkLabel.matches(label) || calendarName.isBlank() || !validCalendarLinkForm(fields.form) ||
            (fields.egress != "auto" && fields.egress != "direct") || (fields.form == "ics" && fields.writable)
        ) {
            return CalendarLinksRead.Failed
        }
        val calendar = calendarName.takeUnless { it.equals(label, ignoreCase = true) }
        val host = safeCalendarLinkHost(fields.host)?.takeUnless {
            it.equals(label, ignoreCase = true) || it.equals(calendar, ignoreCase = true)
        }
        CalendarLinkRow(fields.repoId, label, calendar, host, fields.writable, fields.isDefault)
    }
    return CalendarLinksRead.Loaded(rows)
}

private val calendarLinkLabel = Regex("[a-z0-9][a-z0-9-]*")

private fun JsonObject.hasString(name: String): Boolean =
    (get(name) as? JsonPrimitive)?.isString == true

private fun JsonObject.booleanField(name: String): Boolean? =
    (get(name) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

private fun validCalendarLinkForm(form: String): Boolean = when (form) {
    "caldav", "ics", "google", "microsoft" -> true
    else -> false
}

/** Display a host only. In particular, never project a URL or its user information. */
private fun safeCalendarLinkHost(host: String?): String? {
    if (host.isNullOrEmpty() || host != burnerLine(host)) return null
    val safe = if (':' in host) {
        host.count { it == ':' } >= 2 && host.all { it in "0123456789abcdefABCDEF:." }
    } else {
        host.all { it.isLetterOrDigit() || it == '-' || it == '.' }
    }
    return host.takeIf { safe }
}
