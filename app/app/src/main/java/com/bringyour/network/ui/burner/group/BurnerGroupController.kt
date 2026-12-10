package com.bringyour.network.ui.burner.group

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.ui.burner.BurnerAddressCheck
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerCount
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerFolder
import com.bringyour.network.ui.burner.BurnerGroup
import com.bringyour.network.ui.burner.BurnerHomeSettings
import com.bringyour.network.ui.burner.BurnerListRequest
import com.bringyour.network.ui.burner.BurnerMail
import com.bringyour.network.ui.burner.BurnerMailPage
import com.bringyour.network.ui.burner.BurnerMailSettings
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSource
import com.bringyour.network.ui.burner.burnerCount
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.burner.burnerSender
import com.bringyour.network.ui.burner.forGroup

internal interface BurnerGroupController : BurnerSource {
    val teamSignInCurrent: Boolean

    fun book(answer: (BurnerRead<BurnerBook>) -> Unit)
    fun check(localPart: String, answer: (BurnerRead<BurnerAddressCheck>) -> Unit)
    fun peopleScope(expectedMemberId: String, answer: (GroupPeopleScope) -> Unit)
    fun directory(expectedMemberId: String, memberIds: Set<String>, answer: (BurnerRead<GroupDirectory>) -> Unit)
    fun preview(target: GroupTarget, answer: (BurnerRead<GroupPreview>) -> Unit)
    fun change(action: GroupAction, answer: (GroupResult) -> Unit)
}

internal data class GroupSettings(
    val home: BurnerHomeSettings,
    val teamPageLimit: Int,
    val previewLimit: Int,
    val previewPageLimit: Int,
) {
    companion object {
        fun default() = GroupSettings(BurnerHomeSettings.default(), teamPageLimit = 4, previewLimit = 3, previewPageLimit = 4)
    }
}

internal sealed interface GroupAction {
    sealed interface People : GroupAction {
        val actorId: String
        val memberIds: List<String>
        val dispatch: GroupDispatch
    }
    data class Create(
        val localPart: String, val displayName: String, val isPrivate: Boolean,
        override val memberIds: List<String>, override val actorId: String,
    ) : People {
        override val dispatch = GroupDispatch()
    }

    sealed interface Existing : GroupAction {
        val target: GroupTarget
    }
    data class Add(
        override val target: GroupTarget, override val memberIds: List<String>, override val actorId: String,
    ) : Existing, People {
        override val dispatch = GroupDispatch()
    }
    data class Remove(override val target: GroupTarget, val memberId: String) : Existing
    data class Delete(override val target: GroupTarget) : Existing
    class Invite(val memberId: String, val email: String) : GroupAction
}

internal data class GroupTarget(val address: String, val localPart: String, val repoId: String)

internal fun BurnerGroup.target() = GroupTarget(address, localPart, repoId)

// Main-thread retirement is visible to the mail worker before entering a queued native mutation.
internal class GroupDispatch {
    @Volatile var active = true
        private set

    fun cancel() {
        active = false
    }
}

internal enum class GroupPeopleScope {
    Unavailable, Memberless, StandingTeam, MemberTeam;

    val canSelectPeers: Boolean get() = this == MemberTeam
}

internal fun BurnerBook.groupSelf(): String =
    if (BurnerBookPart.PEOPLE in unavailable) "" else people.singleOrNull { it.me }?.memberId.orEmpty()

internal fun BurnerBook.allowsGroupPeople(action: GroupAction.People, scope: GroupPeopleScope): Boolean {
    if (!action.dispatch.active || scope == GroupPeopleScope.Unavailable ||
        action.actorId.isEmpty() || action.actorId != groupSelf()
    ) return false
    val available = people.filter { scope.canSelectPeers || it.me }.map { it.memberId }.toSet()
    if (!available.containsAll(action.memberIds)) return false
    if (action is GroupAction.Add) {
        val group = groups.singleOrNull { it.target() == action.target && it.manages } ?: return false
        return action.memberIds.isNotEmpty() && group.members.none { it.memberId in action.memberIds }
    }
    return true
}

internal data class GroupDirectory(
    val team: Boolean,
    val signedIn: Boolean,
    val role: String,
    val people: Map<String, GroupTeamMember>,
    val memberId: String = "",
    val networkId: String = "",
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

/** Collects the latest verified rows, and counts unread mail only if the scoped list is complete. */
internal fun readGroupPreview(
    target: GroupTarget,
    settings: GroupSettings,
    mailSettings: BurnerMailSettings,
    readPage: (BurnerListRequest) -> BurnerRead<BurnerMailPage>,
): BurnerRead<GroupPreview> {
    if (target.repoId.isBlank()) return BurnerRead.Failed(BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, ""))
    val recent = linkedMapOf<String, BurnerMail>()
    var cursor = ""
    var complete = false
    var unreadable = false
    for (pageIndex in 0 until settings.previewPageLimit) {
        val request = BurnerListRequest(BurnerFolder.INBOX, target.address, cursor, settings.previewLimit)
        val page = when (val read = readPage(request)) {
            is BurnerRead.Ok -> read.value.forGroup(target.address, target.repoId)
            is BurnerRead.Failed -> if (recent.isEmpty()) return read else break
        }
        page.mail.forEach { recent.putIfAbsent(it.id, it) }
        unreadable = unreadable || page.unreadable
        val next = page.nextCursor
        complete = next.isEmpty()
        if (complete || next == cursor || recent.size >= settings.previewLimit) break
        cursor = next
    }
    val unread = if (complete && !unreadable) {
        burnerCount(recent.values.count { !it.seen }, complete = true, settings = settings.home)
    } else {
        null
    }
    val latest = recent.values.take(settings.previewLimit).map {
        GroupPreviewMessage(it.id, burnerSender(it.from, mailSettings).shown, burnerLine(it.subject), !it.seen)
    }
    return BurnerRead.Ok(GroupPreview(unread, latest))
}
