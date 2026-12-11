package com.bringyour.network.ui.settings.automaticapprovals

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.settings.disclosures.PersonalDisclosure
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject

internal val AutomaticApprovalMode.wire: String get() = when (this) {
    AutomaticApprovalMode.Ask -> "ask"
    AutomaticApprovalMode.Auto -> "auto"
}

internal data class AutomaticApprovalReview(
    val prior: AutomaticApprovalMode,
    val target: AutomaticApprovalMode,
    val disclosure: PersonalDisclosure?,
) {
    val canSave get() = prior != target &&
        (target == AutomaticApprovalMode.Ask || disclosure?.let { it.covered && it.acknowledged == it.version } == true)
}

private val signedLocale = Regex("[a-z]{2,3}(-[A-Za-z0-9]{2,8})*")

internal fun automaticApprovalReview(json: String, target: AutomaticApprovalMode, locale: String): AutomaticApprovalReview {
    val row = SidecarJson.parseToJsonElement(json).jsonObject
    fun field(name: String) = row[name] as? JsonPrimitive
    fun mode(name: String): AutomaticApprovalMode {
        val value = field(name)?.takeIf { it.isString }?.content
        return AutomaticApprovalMode.entries.single { it.wire == value }
    }
    val prior = mode("mode")
    require(mode("target_mode") == target && locale.isNotBlank())
    val acknowledged = requireNotNull(field("acknowledged")?.takeUnless { it.isString }?.booleanOrNull)
    val version = requireNotNull(field("disclosure_version")?.takeUnless { it.isString }?.content?.toLongOrNull())
    if (target == AutomaticApprovalMode.Ask) {
        require(version == 0L && !acknowledged && "disclosure" !in row)
        return AutomaticApprovalReview(prior, target, null)
    }
    val signed = row["disclosure"] as JsonObject
    for (name in listOf("version", "revision", "acknowledged", "asks", "covered", "changed")) {
        require((signed[name] as? JsonPrimitive)?.isString == false)
    }
    val disclosure = SidecarJson.decodeFromJsonElement<PersonalDisclosure>(signed)
    require(version in 1L..0xffff_ffffL && disclosure.version == version && disclosure.revision in 0L..0xffff_ffffL)
    require(disclosure.id == "approvals:auto" && disclosure.scope == "person" && disclosure.asks)
    require(disclosure.covered == acknowledged && disclosure.acknowledged == (if (acknowledged) version else 0L))
    require(signedLocale.matches(disclosure.locale) && (disclosure.locale == "en" ||
        disclosure.locale.substringBefore('-').equals(locale.substringBefore('-'), true)))
    require(disclosure.summary.isNotBlank() && disclosure.asksText.isNotBlank() &&
        (disclosure.exposed + disclosure.privateLines).none(String::isBlank))
    return AutomaticApprovalReview(prior, target, disclosure)
}

/** The operation retains the opaque native review which supplied this exact presentation. */
internal class AutomaticApprovalProposal(val view: AutomaticApprovalReview, val saveIfCurrent: (() -> Boolean) -> Unit)

internal interface AutomaticApprovalSource {
    fun current(): Boolean
    fun prepare(mode: AutomaticApprovalMode): AutomaticApprovalProposal
}
