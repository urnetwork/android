package com.bringyour.network.ui.settings.automaticapprovals

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject

internal enum class AutomaticApprovalMode { Ask, Auto }

/** A preference and acknowledgment from one verified native read. Neither field reports classifier readiness. */
internal data class AutomaticApprovalSettings(
    val mode: AutomaticApprovalMode,
    val disclosureVersion: Long,
    val acknowledged: Boolean,
)

internal fun automaticApprovalSettings(wire: String): AutomaticApprovalSettings {
    val row = SidecarJson.parseToJsonElement(wire).jsonObject
    val mode = when ((row["mode"] as? JsonPrimitive)?.takeIf { it.isString }?.content) {
        "auto" -> AutomaticApprovalMode.Auto
        "ask" -> AutomaticApprovalMode.Ask
        else -> error("Unknown approval mode")
    }
    val version = (row["disclosure_version"] as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toLongOrNull()
    require(version != null && version in 1L..0xffff_ffffL)
    val acknowledged = (row["acknowledged"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
    return AutomaticApprovalSettings(mode, version, requireNotNull(acknowledged))
}

/** The native snapshot belongs to the local Sidecar. Recheck the app's observation across the read. */
internal fun readAutomaticApprovalSettings(verified: () -> Boolean, read: () -> String): AutomaticApprovalSettings? {
    if (!verified()) return null
    val settings = automaticApprovalSettings(read())
    return settings.takeIf { verified() }
}
