package com.bringyour.network.ui.settings.privacy

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.SidecarHumanInputSnapshot

/** What T42 draws: the sdk's SidecarHumanInputSnapshot. */
@Immutable
internal data class PrivatePrompt(
    val version: Long,
    val canSubmit: Boolean = false,
    val agent: String = "",
    val task: String = "",
    val call: String = "",
    val tainted: Boolean = false,
    val destination: String = "",
    val warning: String = "",
    val provider: String = "",
    val label: String = "",
    val egress: String = "",
    val fields: List<PrivateField> = emptyList(),
    // a SidecarHumanInput* reason of the last request that ended without the person's word
    val ended: String = "",
)

@Immutable
internal data class PrivateField(val label: String, val saved: Boolean = false, val canUseForRun: Boolean = false, val canSave: Boolean = false)

internal fun SidecarHumanInputSnapshot.toUi(): PrivatePrompt {
    val list = fields
    return PrivatePrompt(
        version, canSubmit, agent, task, call, tainted, destination, warning, provider, label, egress,
        fields = if (list == null) emptyList() else sdkValues(list.len(), list::get) { PrivateField(it.label, it.saved, it.canUseForRun, it.canSave) },
        ended = endedReason,
    )
}
