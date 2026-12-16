package com.bringyour.network.ui.settings.disclosures

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.checkedSidecarReply
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class PersonalDisclosure(
    val id: String,
    val version: Long,
    val revision: Long,
    val locale: String,
    val scope: String = "",
    val asks: Boolean,
    @SerialName("asks_text") val asksText: String,
    @SerialName("label_text") val signedLabel: String = "",
    val summary: String,
    val exposed: List<String>,
    @SerialName("private") val privateLines: List<String>,
    val acknowledged: Long,
    val covered: Boolean,
    val changed: Boolean,
) {
    enum class Coverage { NoAcknowledgmentNeeded, Current, EarlierInGrace, CurrentRequired }
    val coverage: Coverage get() = when {
        !asks -> Coverage.NoAcknowledgmentNeeded
        covered && acknowledged >= version -> Coverage.Current
        covered && acknowledged > 0 -> Coverage.EarlierInGrace
        else -> Coverage.CurrentRequired
    }
    val canAcknowledge get() = scope == "person" && acknowledged < version
    fun sameText(other: PersonalDisclosure) =
        copy(acknowledged = other.acknowledged, covered = other.covered, changed = other.changed) == other
    override fun toString() = "PersonalDisclosure"
}

@Serializable
private data class DisclosureRegistry(
    @SerialName("policy_version") val policyVersion: ULong,
    val locale: String,
    val disclosures: List<PersonalDisclosure>,
    val unavailable: String = "",
)

internal data class PersonalDisclosures(
    val rows: List<PersonalDisclosure>,
    val scopeUnavailable: Boolean,
    val policyVersion: ULong,
)

private val signedLocale = Regex("[a-z]{2,3}(-[A-Za-z0-9]{2,8})*")

internal fun personalDisclosures(json: String, requestedTag: String): PersonalDisclosures {
    val result = SidecarJson.decodeFromString<DisclosureRegistry>(checkedSidecarReply(json))
    require(result.policyVersion > 0UL && result.unavailable.isEmpty() && requestedTag.isNotBlank())
    require(result.locale.equals(requestedTag, true) || (result.locale.isEmpty() && requestedTag.equals("en", true)))
    require(result.disclosures.distinctBy { it.id }.size == result.disclosures.size)
    val rows = result.disclosures.filter { it.scope == "person" }
    for (row in rows) {
        require(row.id.isNotBlank() && row.version in 1..0xffff_ffffL && row.revision in 0..0xffff_ffffL &&
            row.acknowledged in 0..0xffff_ffffL)
        // Core may select another regional variant of the requested language before falling back to English.
        val signedLanguage = row.locale.substringBefore('-')
        require(signedLocale.matches(row.locale) && (row.locale == "en" ||
            requestedTag.substringBefore('-').equals(signedLanguage, true)))
        require(row.asksText.isNotBlank() && row.summary.isNotBlank() && (row.exposed + row.privateLines).none(String::isBlank))
    }
    return PersonalDisclosures(rows, result.disclosures.any { it.scope !in setOf("person", "network") }, result.policyVersion)
}
