package com.bringyour.network.ui.settings.privacy

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.SidecarHumanInputSnapshot

/** What T42 draws: the sdk's SidecarHumanInputSnapshot. */
@Immutable
internal data class PrivatePrompt(
    // of the request that is shown, whatever comes or goes behind it: what was typed belongs to it, and an answer names it
    val version: Long,
    // "here", "unavailable" where this device can't check the person, or "" while nothing is asked
    val answer: String = "",
    val agent: String = "",
    val task: String = "",
    val call: String = "",
    // how long the call is, and how many characters of it and of the task draw nothing: the sdk writes those out
    val callLength: Int = 0,
    val hidden: Int = 0,
    val tainted: Boolean = false,
    val destination: String = "",
    // a SidecarHumanInputAddress* reason to read [destination] twice
    val flag: String = "",
    // the well-known domain that [destination] can be taken for, "" for none
    val resembles: String = "",
    // the command runs in an enclave, where what it stores stays
    val inEnclave: Boolean = false,
    val provider: String = "",
    val label: String = "",
    val egress: String = "",
    val fields: List<PrivateField> = emptyList(),
    // a SidecarHumanInput* reason of the last request that ended without the person's word
    val ended: String = "",
    // the last answer to this very request was not confirmed: nothing was sent, and it is asked again
    val unverified: Boolean = false,
    // the requests that wait, the shown one among them
    val pending: Int = 0,
)

@Immutable
internal data class PrivateField(
    val label: String,
    val saved: Boolean = false,
    val canUseForRun: Boolean = false,
    val canSave: Boolean = false,
    // the person has a value of this name for this address, which isn't used here; the prompt's own address is another connection to it
    val savedFor: String = "",
)

internal fun SidecarHumanInputSnapshot.toUi(): PrivatePrompt {
    val list = fields
    return PrivatePrompt(
        requestVersion, answer, agent, task, call, callCharCount.toInt(), hiddenCount.toInt(), tainted, destination, destinationFlag, resembles, inEnclave,
        provider = provider, label = label, egress = egress,
        fields = if (list == null) emptyList() else sdkValues(list.len(), list::get) { PrivateField(it.label, it.saved, it.canUseForRun, it.canSave, it.savedFor) },
        ended = endedReason,
        unverified = unverified,
        pending = pendingCount.toInt(),
    )
}
