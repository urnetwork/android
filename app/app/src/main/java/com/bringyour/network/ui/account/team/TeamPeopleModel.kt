package com.bringyour.network.ui.account.team

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal enum class TeamPeopleRole(val wireName: String) {
    Owner("owner"),
    Admin("admin"),
    NetworkAdmin("network_admin"),
    ItAdmin("it_admin"),
    BillingAdmin("billing_admin"),
    Auditor("auditor"),
    Member("member"),
}

internal class TeamPerson(
    val id: String,
    val email: String?,
    val role: TeamPeopleRole?,
    val roleSigned: Boolean,
    val pending: Boolean,
    val me: Boolean,
)

internal class TeamPeoplePage(val people: List<TeamPerson>, val next: String?)

internal sealed interface TeamPeopleAnswer {
    class Page(val value: TeamPeoplePage) : TeamPeopleAnswer
    data object RoleRefused : TeamPeopleAnswer
    data object SignedOut : TeamPeopleAnswer
    data object Retry : TeamPeopleAnswer
    data object ScopeLost : TeamPeopleAnswer
}

private val teamMemberId = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")

internal fun isTeamMemberId(value: String): Boolean =
    value != "00000000-0000-0000-0000-000000000000" && teamMemberId.matches(value)

internal fun teamPeopleRequestJson(after: String?): String = buildJsonObject {
    if (after != null) {
        require(isTeamMemberId(after))
        put("after", after)
    }
}.toString()

internal fun decodeTeamPeopleAnswer(json: String, memberId: String, after: String?): TeamPeopleAnswer =
    try {
        require(isTeamMemberId(memberId) && (after == null || isTeamMemberId(after)))
        val reply = requireNotNull(SidecarJson.parseToJsonElement(json) as? JsonObject)
        val ok = requireNotNull(reply.boolean("ok"))
        val code = reply.string("code")
        if (ok) {
            require(code.isNullOrEmpty())
            TeamPeopleAnswer.Page(reply.page(memberId, after))
        } else {
            when (code) {
                "role" -> TeamPeopleAnswer.RoleRefused
                "signed_out" -> TeamPeopleAnswer.SignedOut
                "error", "rate_limited", "request" -> TeamPeopleAnswer.Retry
                // An unavailable native proof can mean that its Core authority moved.
                else -> TeamPeopleAnswer.ScopeLost
            }
        }
    } catch (_: IllegalArgumentException) {
        TeamPeopleAnswer.Retry
    }

private fun JsonObject.page(memberId: String, after: String?): TeamPeoplePage {
    val more = boolean("more") ?: false
    val members = get("members")?.let { requireNotNull(it as? JsonArray) }.orEmpty()
    var previous = after
    val people = members.map { entry ->
        val row = requireNotNull(entry as? JsonObject)
        val id = requireNotNull(row.string("member_id"))
        val me = row.boolean("me") ?: false
        // The server sorts UUIDs by their bytes, which is also their canonical text order.
        require(isTeamMemberId(id) && (previous == null || id > requireNotNull(previous)))
        require(!me || id == memberId)
        previous = id
        val roleName = row.string("role")
        val role = TeamPeopleRole.entries.firstOrNull { it.wireName == roleName }
        val signed = row.boolean("role_signed") ?: false
        TeamPerson(
            id = id,
            email = row.string("email")?.takeIf { it.isNotBlank() },
            role = role,
            roleSigned = signed && role != null,
            pending = row.boolean("pending") ?: false,
            me = me,
        )
    }
    require(!more || people.isNotEmpty())
    return TeamPeoplePage(people, people.lastOrNull()?.id?.takeIf { more })
}

private fun JsonObject.string(name: String): String? = get(name)?.let { value ->
    require(value is JsonPrimitive && value.isString)
    value.content
}

private fun JsonObject.boolean(name: String): Boolean? = get(name)?.let { value ->
    require(value is JsonPrimitive && !value.isString)
    when (value.content) {
        "true" -> true
        "false" -> false
        else -> throw IllegalArgumentException("invalid Team boolean")
    }
}

internal sealed interface TeamPeopleStatus {
    data class Host(val value: SidecarHostState) : TeamPeopleStatus
    data object Loading : TeamPeopleStatus
    data object Ready : TeamPeopleStatus
    data object Unavailable : TeamPeopleStatus
    data object RoleRefused : TeamPeopleStatus
}

internal data class TeamPeopleUi(
    val status: TeamPeopleStatus,
    val peopleOpen: Boolean = false,
    val page: TeamPeoplePage? = null,
    val canGoBackPage: Boolean = false,
    val pageVersion: Long = 0,
    val peopleRowFocus: Long = 0,
)

internal class TeamPeopleRequest<Authority : Any>(
    val cursors: List<String?>,
    val previousAuthority: Authority?,
) {
    val after: String? get() = cursors.last()

    @Volatile
    var active: Boolean = true
        private set

    fun retire() {
        active = false
    }
}

/** The current page and its request cursors belong to the Team back-stack entry. */
internal class TeamPeopleModel<Authority : Any>(private val current: (Authority) -> Boolean) {
    private class Loaded<Authority : Any>(
        val page: TeamPeoplePage,
        val cursors: List<String?>,
        val authority: Authority,
    )

    private var pending: TeamPeopleRequest<Authority>? = null
    private var loaded: Loaded<Authority>? = null
    private var retryCursors: List<String?>? = null
    private var state by mutableStateOf(TeamPeopleUi(TeamPeopleStatus.Loading))

    val ui: TeamPeopleUi
        get() = if (loaded?.let { !current(it.authority) } == true) {
            TeamPeopleUi(TeamPeopleStatus.Unavailable, pageVersion = state.pageVersion)
        } else {
            state
        }

    fun reset(status: TeamPeopleStatus) {
        cancelPending()
        loaded = null
        retryCursors = null
        state = TeamPeopleUi(status, pageVersion = state.pageVersion + 1)
    }

    fun start(): TeamPeopleRequest<Authority> = begin(firstPage, retain = false)

    fun openPeople(): TeamPeopleRequest<Authority>? {
        val page = authorizedPage() ?: return null
        if (state.peopleOpen || pending != null || state.status != TeamPeopleStatus.Ready) return null
        state = state.copy(peopleOpen = true)
        // The overview always opens the first page. Later pages are never cached behind it.
        return if (page.cursors.size == 1) null else begin(firstPage, retain = false)
    }

    fun closePeople(): Boolean {
        if (!state.peopleOpen) return false
        cancelPending()
        val page = authorizedPage()
        val status = when {
            page != null -> TeamPeopleStatus.Ready
            state.status == TeamPeopleStatus.Loading -> TeamPeopleStatus.Unavailable
            else -> state.status
        }
        retryCursors = null
        state = state.copy(peopleOpen = false, peopleRowFocus = state.peopleRowFocus + 1)
        present(status)
        return true
    }

    fun next(): TeamPeopleRequest<Authority>? {
        val page = pageForNavigation() ?: return null
        val after = page.page.next ?: return null
        return begin(page.cursors + after, retain = true)
    }

    fun previous(): TeamPeopleRequest<Authority>? {
        val page = pageForNavigation() ?: return null
        if (page.cursors.size == 1) return null
        return begin(page.cursors.dropLast(1), retain = true)
    }

    /** The page on the screen as it is now, once somebody of it was removed. */
    fun reload(): TeamPeopleRequest<Authority>? = pageForNavigation()?.let { begin(it.cursors, retain = true) }

    fun retry(): TeamPeopleRequest<Authority>? {
        if (pending != null || state.status != TeamPeopleStatus.Unavailable) return null
        val page = authorizedPage()
        val cursors = if (page == null) firstPage else retryCursors ?: return null
        return begin(cursors, retain = page != null)
    }

    fun complete(request: TeamPeopleRequest<Authority>, answer: TeamPeopleAnswer, authority: Authority? = null) {
        if (pending !== request) return
        cancelPending()
        if (answer == TeamPeopleAnswer.SignedOut) {
            reset(TeamPeopleStatus.Host(SidecarHostState.NotSignedIn))
            return
        }
        if (answer == TeamPeopleAnswer.ScopeLost || authority != null && !current(authority)) {
            reset(TeamPeopleStatus.Unavailable)
            return
        }
        when (answer) {
            is TeamPeopleAnswer.Page -> {
                if (authority == null) {
                    reset(TeamPeopleStatus.Unavailable)
                    return
                }
                loaded = Loaded(answer.value, request.cursors, authority)
                state = state.copy(pageVersion = state.pageVersion + 1)
                present(TeamPeopleStatus.Ready)
            }
            TeamPeopleAnswer.RoleRefused -> {
                loaded = null
                present(if (authority == null) TeamPeopleStatus.Unavailable else TeamPeopleStatus.RoleRefused)
            }
            TeamPeopleAnswer.Retry -> {
                val page = authorizedPage()
                if (authority == null || page?.authority !== request.previousAuthority) loaded = null
                retryCursors = request.cursors.takeIf { loaded != null }
                present(TeamPeopleStatus.Unavailable)
            }
            TeamPeopleAnswer.SignedOut, TeamPeopleAnswer.ScopeLost -> error("handled by scope guard")
        }
    }

    private fun pageForNavigation(): Loaded<Authority>? =
        authorizedPage()?.takeIf { state.peopleOpen && pending == null && state.status == TeamPeopleStatus.Ready }

    private fun authorizedPage(): Loaded<Authority>? {
        val page = loaded ?: return null
        if (current(page.authority)) return page
        reset(TeamPeopleStatus.Unavailable)
        return null
    }

    private fun begin(cursors: List<String?>, retain: Boolean): TeamPeopleRequest<Authority> {
        cancelPending()
        if (!retain) loaded = null
        retryCursors = null
        val request = TeamPeopleRequest(cursors, loaded?.authority)
        pending = request
        present(TeamPeopleStatus.Loading)
        return request
    }

    private fun cancelPending() {
        pending?.retire()
        pending = null
    }

    private fun present(status: TeamPeopleStatus) {
        state = state.copy(
            status = status,
            page = loaded?.page,
            canGoBackPage = (loaded?.cursors?.size ?: 0) > 1,
        )
    }

    private companion object {
        val firstPage = listOf<String?>(null)
    }
}
