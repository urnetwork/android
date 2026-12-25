package com.bringyour.network.ui.account.team

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** One person of a role. [rightsDue]: the role gives management rights their own signed role does not hold yet. */
internal data class TeamRolePerson(val email: String, val memberId: String?, val roleName: String, val rightsDue: Boolean) {
    val role: TeamPeopleRole? get() = teamRoleOf(roleName)
}

/** What a role reaches, in the words of the team's rules (DESIGN 8.4). */
internal data class TeamRoleReach(val to: List<String>, val ports: List<String> = emptyList(), val allow: List<String> = emptyList()) {
    /** As `ur admin roles --reach` takes it, the same in every language. */
    val line: String
        get() = buildString {
            append(to.joinToString(","))
            if (ports.isNotEmpty()) append(ports.joinToString(",", prefix = "#"))
            if (allow.isNotEmpty() && allow != dialing) append(allow.joinToString(", ", prefix = " (", postfix = ")"))
        }

    companion object {
        private val dialing = listOf("dial")

        /** `<to>[,<to>][#<ports>]`, or null where the line is none. */
        fun of(line: String): TeamRoleReach? {
            val sides = line.trim().split("#")
            val lists = sides.map { side -> side.split(",").map { it.trim() } }
            if (sides.size > 2 || lists.any { side -> side.any { it.isEmpty() || it.any(Char::isWhitespace) } }) return null
            return TeamRoleReach(lists[0], lists.getOrElse(1) { emptyList() })
        }
    }
}

/** One device whose first role it is. */
internal data class TeamRoleDevice(val id: String, val address: String?, val inRange: Boolean)

/** One of the team's own roles, as the newest verified log holds it (DESIGN-UI TM6). */
internal data class TeamOwnRole(
    val id: String,
    val name: String,
    val range: String,
    val hostCount: Int,
    val heldCount: Int,
    val managementName: String,
    val people: List<TeamRolePerson>,
    val reach: List<TeamRoleReach>,
    val further: Boolean,
    val devices: List<TeamRoleDevice>,
)

internal enum class TeamAddressMovesState(val wireName: String) { On("on"), Ready("ready"), Waiting("waiting") }

/** Whether a device's address moves with its first role (DESIGN 17.4), and while it waits which devices update first. */
internal data class TeamAddressMoves(
    val state: TeamAddressMovesState,
    val devices: List<String> = emptyList(),
    val more: Boolean = false,
)

internal data class TeamOwnRoles(val roles: List<TeamOwnRole>, val moves: TeamAddressMoves? = null)

/** What to say of addresses that do not move with their devices' roles yet. */
internal enum class TeamMovesNotice { None, FromThisSave, FromNextChange, UpdateFirst, Unknown }

/** [planned] is a change, whose save turns the moves on for good once every device can take one. */
internal fun teamMovesNotice(moves: TeamAddressMoves?, planned: Boolean): TeamMovesNotice = when {
    moves == null || moves.state == TeamAddressMovesState.On -> TeamMovesNotice.None
    moves.state == TeamAddressMovesState.Ready ->
        if (planned) TeamMovesNotice.FromThisSave else TeamMovesNotice.FromNextChange
    moves.devices.isEmpty() -> TeamMovesNotice.Unknown
    else -> TeamMovesNotice.UpdateFirst
}

internal enum class TeamRoleDeviceNotice { None, NoAddress, MovesOnceOn, MovesWithRoom, Outside }

/** Where [device] stands against the role's range, and whether it is on its way into it. */
internal fun TeamOwnRole.deviceNotice(device: TeamRoleDevice, moves: TeamAddressMoves?): TeamRoleDeviceNotice = when {
    device.address == null -> TeamRoleDeviceNotice.NoAddress
    device.inRange -> TeamRoleDeviceNotice.None
    moves?.state != TeamAddressMovesState.On -> TeamRoleDeviceNotice.Outside
    heldCount < hostCount -> TeamRoleDeviceNotice.MovesOnceOn
    else -> TeamRoleDeviceNotice.MovesWithRoom
}

/** A change to one role, as sidecar.TeamRoleRequest says it. */
internal data class TeamRoleChange(
    val name: String,
    val new: Boolean = false,
    val remove: Boolean = false,
    // an identity provider's <name>@<domain> whose people a new role takes, "" for a group of its own
    val group: String = "",
    val range: String = "",
    val addPeople: List<String> = emptyList(),
    val removePeople: List<String> = emptyList(),
    val addReach: List<TeamRoleReach> = emptyList(),
    val removeReach: List<TeamRoleReach> = emptyList(),
    // a built-in role's wire name, "none" for network access alone, "" for what the role says now
    val management: String = "",
) {
    /** The change alone is planned; with the digest of the plan the person confirmed it is saved. */
    fun json(digest: String = ""): String = buildJsonObject {
        put("name", name)
        if (new) put("new", true)
        if (remove) put("remove", true)
        if (group.isNotEmpty()) put("group", group)
        if (range.isNotEmpty()) put("range", range)
        if (addPeople.isNotEmpty()) put("add_people", texts(addPeople))
        if (removePeople.isNotEmpty()) put("remove_people", texts(removePeople))
        if (addReach.isNotEmpty()) put("add_reach", reaches(addReach))
        if (removeReach.isNotEmpty()) put("remove_reach", reaches(removeReach))
        if (management.isNotEmpty()) put("management_role", management)
        if (digest.isNotEmpty()) put("digest", digest)
    }.toString()

    private fun texts(values: List<String>): JsonArray = buildJsonArray { values.forEach { add(it) } }

    private fun reaches(values: List<TeamRoleReach>): JsonArray = buildJsonArray {
        for (reach in values) {
            add(buildJsonObject {
                put("to", texts(reach.to))
                if (reach.ports.isNotEmpty()) put("ports", texts(reach.ports))
                if (reach.allow.isNotEmpty()) put("allow", texts(reach.allow))
            })
        }
    }
}

/** What the person typed and chose, before it is a change. Emails and accesses stand one to a line. */
internal data class TeamRoleDraft(
    val name: String = "",
    val group: String = "",
    val range: String = "",
    val people: String = "",
    val reach: String = "",
    val leaving: Set<String> = emptySet(),
    val dropped: Set<TeamRoleReach> = emptySet(),
    val management: String = "",
) {
    val emails: List<String> get() = people.split(',', ';', ' ', '\n', '\t', '\r').filter { it.isNotEmpty() }.distinct()

    private val reachLines: List<String> get() = reach.lines().map { it.trim() }.filter { it.isNotEmpty() }

    /** Every line is an access. */
    val reachReads: Boolean get() = reachLines.all { TeamRoleReach.of(it) != null }

    /** The change to [role], or a new role with none; null while the draft asks for nothing or cannot be read. */
    fun change(role: TeamOwnRole?): TeamRoleChange? {
        if (!reachReads) return null
        val change = TeamRoleChange(
            name = role?.name ?: name.trim(),
            new = role == null,
            group = if (role == null) group.trim() else "",
            range = range.trim(),
            addPeople = emails,
            removePeople = role?.people.orEmpty().map { it.email }.filter { it in leaving },
            addReach = reachLines.mapNotNull(TeamRoleReach::of).distinct(),
            removeReach = role?.reach.orEmpty().filter { it in dropped },
            management = if (management == role?.managementName.orEmpty()) "" else management.ifEmpty { "none" },
        )
        return change.takeIf { it.name.isNotEmpty() && (it.new || it != TeamRoleChange(it.name)) }
    }
}

/** One name of the team's rules and what the save signs it as. The server says which member an email is. */
internal data class TeamRoleName(
    val text: String,
    val id: String,
    val previousId: String?,
    val roleName: String,
    val deviceCount: Int,
    val person: Boolean,
    val stranger: Boolean,
) {
    val role: TeamPeopleRole? get() = teamRoleOf(roleName)
}

internal data class TeamRoleReaders(val repoId: String, val added: Int, val removed: Int)

internal data class TeamRoleUnseated(val repoId: String, val devices: Int)

/** What a change does, which the person sees before a device signs it. */
internal data class TeamRolePlan(
    val digest: String,
    val previewOnly: Boolean,
    val previous: TeamOwnRole?,
    val role: TeamOwnRole?,
    val moves: TeamAddressMoves?,
    val failedTests: Int,
    val names: List<TeamRoleName>,
    val readers: List<TeamRoleReaders>,
    val unseated: List<TeamRoleUnseated>,
    val enclaves: List<String>,
    val rulesAdded: Int,
    val rulesRemoved: Int,
) {
    val canSave: Boolean get() = !previewOnly && failedTests == 0

    /** Who keeps the built-in role the team's role gave them rights by, which this change signs nobody out of. */
    val rightsKept: List<TeamRolePerson>
        get() {
            val before = previous?.takeIf { it.managementName.isNotEmpty() } ?: return emptyList()
            val still = role?.takeIf { it.managementName == before.managementName }?.people.orEmpty().map { it.email }
            return before.people.filter { it.memberId != null && it.roleName == before.managementName && it.email !in still }
        }
}

internal sealed interface TeamRolesAnswer<out Value> {
    data class Done<out Value>(val value: Value) : TeamRolesAnswer<Value>

    /** The core's own words for the person, empty where it gave none. */
    data class Refused(val message: String) : TeamRolesAnswer<Nothing>

    data object ScopeLost : TeamRolesAnswer<Nothing>
}

internal fun teamRoleOf(wireName: String): TeamPeopleRole? = TeamPeopleRole.entries.firstOrNull { it.wireName == wireName }

/** The built-in roles whose management rights a team's role can give: each but a plain member's, which has none. */
internal val teamRoleRights: List<TeamPeopleRole> = TeamPeopleRole.entries - TeamPeopleRole.Member

internal fun decodeTeamOwnRoles(json: String): TeamRolesAnswer<TeamOwnRoles> = teamRolesAnswer(json) { reply ->
    TeamOwnRoles(reply.rows("roles").map { it.ownRole() }, reply.child("address_moves")?.addressMoves())
}

internal fun decodeTeamRolePlan(json: String): TeamRolesAnswer<TeamRolePlan> = teamRolesAnswer(json) { reply ->
    val plan = requireNotNull(reply.child("plan"))
    // a plan with no digest or no preview of the rules is not whole, and nobody signs what they could not see
    val rules = requireNotNull(plan.child("rules"))
    val previous = plan.child("previous")?.ownRole()
    val role = plan.child("role")?.ownRole()
    require(previous != null || role != null)
    TeamRolePlan(
        digest = plan.text("digest").also { require(it.isNotEmpty()) },
        previewOnly = plan.flag("preview_only"),
        previous = previous,
        role = role,
        moves = plan.child("address_moves")?.addressMoves(),
        failedTests = plan.count("failed_test_count"),
        names = rules.rows("resolutions").map { row ->
            TeamRoleName(
                text = row.text("text"),
                id = row.text("id"),
                previousId = row.text("previous_id").takeIf { it.isNotEmpty() },
                roleName = row.text("role"),
                deviceCount = row.texts("sidecar_ids").size,
                person = row.text("kind") == "user",
                stranger = row.flag("member_unknown"),
            )
        },
        readers = rules.rows("readers").map {
            TeamRoleReaders(it.text("repo_id"), it.texts("added").size, it.texts("removed").size)
        },
        unseated = rules.rows("unseated").map { TeamRoleUnseated(it.text("repo_id"), it.texts("sidecar_ids").size) },
        enclaves = rules.rows("enclave_checks").map { it.texts("dst").joinToString(", ") },
        rulesAdded = rules.texts("rules_added").size,
        rulesRemoved = rules.texts("rules_removed").size,
    )
}

internal fun decodeTeamRoleSaved(json: String): TeamRolesAnswer<Unit> = teamRolesAnswer(json) { reply ->
    requireNotNull(reply.child("saved"))
    Unit
}

private fun <Value> teamRolesAnswer(json: String, read: (JsonObject) -> Value): TeamRolesAnswer<Value> = try {
    val reply = requireNotNull(SidecarJson.parseToJsonElement(json) as? JsonObject)
    if (requireNotNull((reply["ok"] as? JsonPrimitive)?.booleanOrNull)) {
        TeamRolesAnswer.Done(read(reply))
    } else {
        TeamRolesAnswer.Refused(reply.text("message"))
    }
} catch (_: IllegalArgumentException) {
    // what cannot be read is neither a role nor a plan
    TeamRolesAnswer.Refused("")
}

private fun JsonObject.ownRole() = TeamOwnRole(
    id = text("role_id").also { require(isTeamMemberId(it)) },
    name = text("name").also { require(it.isNotEmpty()) },
    range = text("range"),
    hostCount = count("host_count"),
    heldCount = count("held_count"),
    managementName = text("management_role"),
    people = rows("people").map { row ->
        TeamRolePerson(row.text("email"), row.text("member_id").takeIf { it.isNotEmpty() }, row.text("role"), row.flag("management_due"))
    },
    reach = rows("reach").map { TeamRoleReach(it.texts("to"), it.texts("ports"), it.texts("allow")) },
    further = flag("further"),
    devices = rows("devices").map { row ->
        TeamRoleDevice(row.text("sidecar_id"), row.text("address").takeIf { it.isNotEmpty() }, row.flag("in_range"))
    },
)

private fun JsonObject.addressMoves(): TeamAddressMoves {
    val state = text("state")
    return TeamAddressMoves(
        // a state this app does not know says of no address that it moves
        TeamAddressMovesState.entries.firstOrNull { it.wireName == state } ?: TeamAddressMovesState.Waiting,
        texts("devices"),
        flag("devices_more"),
    )
}

private fun JsonObject.present(name: String) = get(name)?.takeUnless { it is JsonNull }

private fun JsonObject.child(name: String): JsonObject? = present(name)?.let { requireNotNull(it as? JsonObject) }

private fun JsonObject.rows(name: String): List<JsonObject> =
    present(name)?.let { value -> requireNotNull(value as? JsonArray).map { requireNotNull(it as? JsonObject) } }.orEmpty()

private fun JsonObject.texts(name: String): List<String> = present(name)?.let { value ->
    requireNotNull(value as? JsonArray).map { entry -> requireNotNull((entry as? JsonPrimitive)?.takeIf { it.isString }).content }
}.orEmpty()

private fun JsonObject.text(name: String): String =
    present(name)?.let { value -> requireNotNull((value as? JsonPrimitive)?.takeIf { it.isString }).content }.orEmpty()

private fun JsonObject.flag(name: String): Boolean =
    present(name)?.let { value -> requireNotNull((value as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull) } ?: false

private fun JsonObject.count(name: String): Int =
    present(name)?.let { value -> requireNotNull((value as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull) } ?: 0

/** One captured Team enrollment's own roles. A plan changes nothing; a save signs exactly the plan it is given. */
internal interface TeamRolesController {
    val current: Boolean
    suspend fun roles(): TeamRolesAnswer<TeamOwnRoles>
    suspend fun plan(change: TeamRoleChange): TeamRolesAnswer<TeamRolePlan>
    suspend fun save(change: TeamRoleChange, digest: String): TeamRolesAnswer<Unit>
}

internal sealed interface TeamRolesPage {
    data object Opening : TeamRolesPage
    data class Failed(val message: String = "") : TeamRolesPage
    data class Roles(val all: TeamOwnRoles, val saved: Boolean = false) : TeamRolesPage
    data class Role(val all: TeamOwnRoles, val role: TeamOwnRole) : TeamRolesPage

    /** [role] is null for a new one. */
    data class Edit(val all: TeamOwnRoles, val role: TeamOwnRole?, val draft: TeamRoleDraft) : TeamRolesPage
    data class Review(val from: TeamRolesPage, val change: TeamRoleChange, val plan: TeamRolePlan) : TeamRolesPage
}

/** [refusal] is why the last plan or save was refused, "" where nothing said why. */
internal data class TeamRolesUi(
    val page: TeamRolesPage = TeamRolesPage.Opening,
    val busy: Boolean = false,
    val refusal: String? = null,
)

/** What a tap on the roles' pages does. */
internal interface TeamRolesActions {
    fun reload()
    fun show(role: TeamOwnRole)
    fun edit(role: TeamOwnRole?)
    fun draft(draft: TeamRoleDraft)
    fun review()
    fun takeAway(role: TeamOwnRole)
    fun save()
}

/** The roles, the draft and the plan belong to one open section and one enrollment. Nothing is signed but a shown plan. */
internal class TeamRolesModel {
    private var controller: TeamRolesController? = null
    private var state by mutableStateOf(TeamRolesUi())
    // an answer to a page the person has left is dropped
    private var turn = 0L
    private var saving = false

    val ui: TeamRolesUi
        get() {
            val snapshot = state
            return if (controller?.current == false) TeamRolesUi(TeamRolesPage.Failed()) else snapshot
        }

    fun clear() {
        turn++
        saving = false
        controller = null
        state = TeamRolesUi()
    }

    suspend fun open(source: TeamRolesController?) {
        clear()
        controller = source
        if (source == null || !source.current) state = TeamRolesUi(TeamRolesPage.Failed()) else load(source, saved = false)
    }

    private suspend fun load(source: TeamRolesController, saved: Boolean) {
        val asked = ++turn
        state = TeamRolesUi(TeamRolesPage.Opening, busy = true)
        val answer = source.roles()
        if (asked != turn) return
        state = TeamRolesUi(when (answer) {
            is TeamRolesAnswer.Done -> TeamRolesPage.Roles(answer.value, saved)
            is TeamRolesAnswer.Refused -> TeamRolesPage.Failed(answer.message)
            TeamRolesAnswer.ScopeLost -> TeamRolesPage.Failed()
        })
    }

    fun show(role: TeamOwnRole) {
        val page = idle() as? TeamRolesPage.Roles ?: return
        if (role in page.all.roles) state = TeamRolesUi(TeamRolesPage.Role(page.all, role))
    }

    /** A new role from the list, or a change from its own page. */
    fun edit(role: TeamOwnRole?) {
        val page = idle()
        val all = when {
            page is TeamRolesPage.Roles && role == null -> page.all
            page is TeamRolesPage.Role && role == page.role -> page.all
            else -> return
        }
        state = TeamRolesUi(TeamRolesPage.Edit(all, role, TeamRoleDraft(management = role?.managementName.orEmpty())))
    }

    fun draft(draft: TeamRoleDraft) {
        val page = idle() as? TeamRolesPage.Edit ?: return
        state = TeamRolesUi(page.copy(draft = draft))
    }

    suspend fun review() {
        val page = idle() as? TeamRolesPage.Edit ?: return
        plan(page, page.draft.change(page.role) ?: return)
    }

    suspend fun takeAway(role: TeamOwnRole) {
        val page = idle() as? TeamRolesPage.Role ?: return
        if (role == page.role) plan(page, TeamRoleChange(role.name, remove = true))
    }

    private suspend fun plan(from: TeamRolesPage, change: TeamRoleChange) {
        val source = controller ?: return
        val asked = ++turn
        state = TeamRolesUi(from, busy = true)
        val answer = source.plan(change)
        if (asked != turn) return
        state = when (answer) {
            is TeamRolesAnswer.Done -> {
                val plan = answer.value
                // the preview has to be of what was asked: the role gone, or the role as it will be
                val whole = if (change.remove) plan.role == null && plan.previous?.name == change.name else plan.role?.name == change.name
                if (whole) TeamRolesUi(TeamRolesPage.Review(from, change, plan)) else TeamRolesUi(from, refusal = "")
            }
            is TeamRolesAnswer.Refused -> TeamRolesUi(from, refusal = answer.message)
            TeamRolesAnswer.ScopeLost -> TeamRolesUi(TeamRolesPage.Failed())
        }
    }

    /** Signs the plan on the screen. Refused, the person is back at what they typed, to look at a new plan. */
    suspend fun save() {
        val page = idle() as? TeamRolesPage.Review ?: return
        val source = controller ?: return
        if (!page.plan.canSave) return
        val asked = ++turn
        saving = true
        state = TeamRolesUi(page, busy = true)
        val answer = source.save(page.change, page.plan.digest)
        if (asked != turn) return
        saving = false
        when (answer) {
            is TeamRolesAnswer.Done -> load(source, saved = true)
            is TeamRolesAnswer.Refused -> state = TeamRolesUi(page.from, refusal = answer.message)
            TeamRolesAnswer.ScopeLost -> state = TeamRolesUi(TeamRolesPage.Failed())
        }
    }

    /** False where the section itself is to be left. A save under way is waited for: its answer is the person's to see. */
    fun back(): Boolean {
        if (controller?.current == false) return false
        if (saving) return true
        val before = when (val page = state.page) {
            is TeamRolesPage.Role -> TeamRolesPage.Roles(page.all)
            is TeamRolesPage.Edit -> page.role?.let { TeamRolesPage.Role(page.all, it) } ?: TeamRolesPage.Roles(page.all)
            is TeamRolesPage.Review -> page.from
            TeamRolesPage.Opening, is TeamRolesPage.Failed, is TeamRolesPage.Roles -> return false
        }
        turn++
        state = TeamRolesUi(before)
        return true
    }

    private fun idle(): TeamRolesPage? = ui.takeUnless { it.busy }?.page
}
