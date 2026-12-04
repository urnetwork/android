package com.bringyour.network.ui.burner.group

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.ui.burner.BurnerAddressCheck
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerCount
import com.bringyour.network.ui.burner.BurnerGroup
import com.bringyour.network.ui.burner.BurnerHomeSettings
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSource

internal interface BurnerGroupController : BurnerSource {
    val teamSignInCurrent: Boolean

    fun book(answer: (BurnerRead<BurnerBook>) -> Unit)
    fun check(localPart: String, answer: (BurnerRead<BurnerAddressCheck>) -> Unit)
    fun directory(expectedMemberId: String, memberIds: Set<String>, answer: (BurnerRead<GroupDirectory>) -> Unit)
    fun preview(address: String, answer: (BurnerRead<GroupPreview>) -> Unit)
    fun change(action: GroupAction, answer: (GroupResult) -> Unit)
}

internal data class GroupSettings(
    val home: BurnerHomeSettings,
    val teamPageLimit: Int,
    val previewLimit: Int,
) {
    companion object {
        fun default() = GroupSettings(BurnerHomeSettings.default(), teamPageLimit = 4, previewLimit = 3)
    }
}

internal sealed interface GroupAction {
    data class Create(val localPart: String, val displayName: String, val isPrivate: Boolean, val memberIds: List<String>) : GroupAction
    sealed interface Existing : GroupAction {
        val target: GroupTarget
    }
    data class Add(override val target: GroupTarget, val memberIds: List<String>) : Existing
    data class Remove(override val target: GroupTarget, val memberId: String) : Existing
    data class Delete(override val target: GroupTarget) : Existing
    class Invite(val memberId: String, val email: String) : GroupAction
}

internal data class GroupTarget(val address: String, val localPart: String, val repoId: String)

internal fun BurnerGroup.target() = GroupTarget(address, localPart, repoId)

internal data class GroupDirectory(
    val team: Boolean,
    val signedIn: Boolean,
    val role: String,
    val people: Map<String, GroupTeamMember>,
    val memberId: String = "",
) {
    val canInvite: Boolean get() = signedIn && team && (role == "owner" || role == "admin")

    fun belongsTo(expectedMemberId: String): Boolean = signedIn && team &&
        expectedMemberId.isNotEmpty() && memberId == expectedMemberId
}

internal data class GroupTeamMember(val id: String, val displayName: String, val email: String)

internal data class GroupMemberPage(val members: List<GroupTeamMember>, val more: Boolean)

internal val teamAuthorityRefusals =
    setOf("closed", "credential", "role", "session_changed", "signed_out", "wrong_member", "wrong_network")

internal fun readGroupDirectory(
    state: GroupDirectory,
    expectedMemberId: String,
    memberIds: Set<String>,
    pageLimit: Int,
    readPage: (after: String) -> BurnerRead<GroupMemberPage>,
): BurnerRead<GroupDirectory> {
    if (!state.belongsTo(expectedMemberId) || memberIds.isEmpty()) return BurnerRead.Ok(state.copy(people = emptyMap()))

    val people = mutableMapOf<String, GroupTeamMember>()
    var cursor = ""
    for (pageIndex in 0 until pageLimit) {
        val page = when (val read = readPage(cursor)) {
            is BurnerRead.Ok -> read.value
            is BurnerRead.Failed -> {
                if (read.failure.code in teamAuthorityRefusals) return read
                break
            }
        }
        page.members.filter { it.id in memberIds }.associateByTo(people) { it.id }
        val next = page.members.lastOrNull()?.id.orEmpty()
        if (!page.more || next.isEmpty() || next == cursor || people.size == memberIds.size) break
        cursor = next
    }
    return BurnerRead.Ok(state.copy(people = people))
}

internal data class GroupMemberResult(val memberId: String, val answer: SidecarAnswer)

internal class GroupInvitation(val code: String, val expiresMillis: Long) {
    override fun toString(): String = "GroupInvitation"
}

internal data class GroupResult(
    val outcome: SidecarAnswer,
    val added: List<String> = emptyList(),
    val failed: List<GroupMemberResult> = emptyList(),
    val invitation: GroupInvitation? = null,
)

internal data class GroupPreview(val unread: BurnerCount?, val latest: List<GroupPreviewMessage>)

internal data class GroupPreviewMessage(val id: String, val sender: String, val subject: String, val unread: Boolean) {
    override fun toString(): String = "GroupPreviewMessage"
}
