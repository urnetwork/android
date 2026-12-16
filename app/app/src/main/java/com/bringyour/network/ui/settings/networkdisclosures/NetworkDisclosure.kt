package com.bringyour.network.ui.settings.networkdisclosures

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private val memberIdPattern = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
private val signedLocale = Regex("[a-z]{2,3}(-[A-Za-z0-9]{2,8})*")

@Serializable
internal data class NetworkDisclosure(
    val id: String,
    val version: Long,
    val revision: Long,
    val locale: String,
    @SerialName("label_text") val label: String = "",
    @SerialName("asks_text") val asksText: String,
    val summary: String,
    val exposed: List<String>,
    @SerialName("private") val privateLines: List<String>,
    val network: NetworkAcknowledgment? = null,
) {
    val acknowledged get() = network?.let { it.taken && it.stands && it.version >= version } == true
    override fun toString() = "NetworkDisclosure"
}

@Serializable
internal data class NetworkAcknowledgment(
    val id: String,
    val version: Long = 0,
    @SerialName("member_id") val memberId: String,
    val taken: Boolean,
    val stands: Boolean,
    @SerialName("in_grace") val inGrace: Boolean = false,
)

@Serializable
internal data class NetworkDisclosurePolicy(
    @SerialName("policy_version") val version: ULong,
    val locale: String,
    val disclosures: List<NetworkDisclosure>,
    val unavailable: String = "",
) {
    override fun toString() = "NetworkDisclosurePolicy"
}

internal fun readNetworkDisclosurePolicy(json: String, requestedLocale: String): NetworkDisclosurePolicy {
    val policy = SidecarJson.decodeFromString<NetworkDisclosurePolicy>(json)
    require(policy.version != 0UL && policy.unavailable.isEmpty() && requestedLocale.isNotBlank())
    require(policy.locale.equals(requestedLocale, ignoreCase = true))
    require(policy.disclosures.distinctBy { it.id }.size == policy.disclosures.size)
    for (row in policy.disclosures) {
        require(row.id.isNotBlank() && row.version in 1..0xffff_ffffL && row.revision in 0..0xffff_ffffL)
        require(signedLocale.matches(row.locale) && (row.locale.equals("en", true) ||
            row.locale.substringBefore('-').equals(requestedLocale.substringBefore('-'), true)))
        require(row.asksText.isNotBlank() && row.summary.isNotBlank())
        require((row.exposed + row.privateLines).none(String::isBlank))
        row.network?.let {
            require(it.id == row.id && it.version in 0..0xffff_ffffL)
            require(!it.taken || it.version > 0 && memberIdPattern.matches(it.memberId) &&
                it.memberId != "00000000-0000-0000-0000-000000000000")
            require(!it.stands || it.taken)
            require(!it.inGrace || it.stands && it.version < row.version)
        }
    }
    return policy
}
