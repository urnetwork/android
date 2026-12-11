package com.bringyour.network.ui.settings.automaticapprovals

internal enum class AutomaticApprovalMode { Ask, Auto }

/** A preference and acknowledgment from one verified native read. Neither field reports classifier readiness. */
internal data class AutomaticApprovalSettings(
    val mode: AutomaticApprovalMode,
    val disclosureVersion: Long,
    val acknowledged: Boolean,
)
