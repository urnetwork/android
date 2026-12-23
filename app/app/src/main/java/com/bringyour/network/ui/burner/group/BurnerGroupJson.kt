package com.bringyour.network.ui.burner.group

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.checkedSidecarReply
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerRead
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal object BurnerGroupJson {
    fun request(action: GroupAction): String = buildJsonObject {
        when (action) {
            is GroupAction.Create -> {
                put("local_part", action.localPart)
                put("display_name", action.displayName)
                put("private", action.isPrivate)
                putJsonArray("member_ids") { action.memberIds.forEach { add(it) } }
            }
            is GroupAction.Add -> {
                put("group", action.target.localPart)
                putJsonArray("member_ids") { action.memberIds.forEach { add(it) } }
            }
            is GroupAction.Remove -> {
                put("group", action.target.localPart)
                put("member_id", action.memberId)
            }
            is GroupAction.Delete -> put("local_part", action.target.localPart)
            is GroupAction.Invite -> put("email", action.email)
        }
    }.toString()

    fun teamPage(after: String): String = buildJsonObject {
        if (after.isNotEmpty()) put("after", after)
    }.toString()

    fun directory(json: String): GroupDirectory {
        val state = SidecarJson.decodeFromString<TeamState>(json)
        return GroupDirectory(state.team, state.signedIn, state.role, emptyMap(), state.memberId, state.networkId)
    }

    fun members(json: String): BurnerRead<GroupMemberPage> = runCatching {
        val page = SidecarJson.decodeFromString<TeamMembers>(json)
        if (page.ok) BurnerRead.Ok(GroupMemberPage(page.members.byId().values.toList(), page.more))
        else BurnerRead.Failed(BurnerFailure(page.code, ""))
    }.getOrElse { BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, "")) }

    fun result(action: GroupAction, json: String): GroupResult = runCatching {
        // Invite is a Team reply. The other actions are Mail Book replies.
        if (action !is GroupAction.Invite) checkedSidecarReply(json)
        val wire = SidecarJson.decodeFromString<ActionReply>(json)
        val answer = SidecarAnswers.ofJson(json)
        val outcome = if (answer is SidecarAnswer.Done) SidecarAnswer.Done("") else answer
        val invitation = if (action is GroupAction.Invite && wire.ok) {
            require(wire.invite.isNotBlank())
            // the whole link where this device made one, which ur login --invite takes and by which this device then
            // asks about the person's first device; else the bearer alone, which an app joins with (sidecar §7.5)
            GroupInvitation(wire.link.ifBlank { wire.invite }, wire.expireMillis)
        } else {
            null
        }
        GroupResult(
            outcome = outcome,
            added = wire.added,
            failed = wire.failed.map {
                val refusal = if (it.approvalId.isNotEmpty()) SidecarAnswer.ApprovalPending(it.approvalId)
                else SidecarAnswer.Refused(it.code, it.message)
                GroupMemberResult(it.memberId, refusal)
            },
            invitation = invitation,
        )
    }.getOrElse {
        GroupResult(SidecarAnswer.Refused(SidecarAnswers.CODE_MALFORMED_ANSWER, ""))
    }
}

private fun List<TeamMember>.byId(): Map<String, GroupTeamMember> =
    filter { it.memberId.isNotEmpty() }.associate { it.memberId to GroupTeamMember(it.memberId, it.displayName, it.email) }

@Serializable
private class TeamState(
    val team: Boolean,
    @SerialName("signed_in") val signedIn: Boolean,
    @SerialName("member_id") val memberId: String = "",
    @SerialName("network_id") val networkId: String = "",
    val role: String = "",
)

@Serializable
private class TeamMembers(
    val ok: Boolean,
    val members: List<TeamMember> = emptyList(),
    val more: Boolean = false,
    val code: String = "",
)

@Serializable
private class TeamMember(
    @SerialName("member_id") val memberId: String,
    // The present SDK exposes email. A future display name can fill this field.
    @SerialName("display_name") val displayName: String = "",
    val email: String = "",
)

@Serializable
private class ActionReply(
    val ok: Boolean,
    val added: List<String> = emptyList(),
    val failed: List<MemberFailure> = emptyList(),
    val invite: String = "",
    val link: String = "",
    @SerialName("expire_millis") val expireMillis: Long = 0,
)

@Serializable
private class MemberFailure(
    @SerialName("member_id") val memberId: String,
    val code: String = "",
    val message: String = "",
    @SerialName("approval_id") val approvalId: String = "",
)
